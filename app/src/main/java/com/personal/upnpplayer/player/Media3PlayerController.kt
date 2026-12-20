package com.personal.upnpplayer.player

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.personal.upnpplayer.model.AspectRatioMode
import com.personal.upnpplayer.model.MediaTrack
import com.personal.upnpplayer.model.PlaybackProgress
import com.personal.upnpplayer.model.PlayerUiState
import com.personal.upnpplayer.model.SubtitleBackground
import com.personal.upnpplayer.model.SubtitleSize
import com.personal.upnpplayer.model.UpnpItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class Media3PlayerController(
    private val context: Context
) {
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var positionJob: Job? = null
    private var isOsdVisible = true

    private var exoPlayer: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var currentItem: UpnpItem.VideoItem? = null
    private val customSubtitleUris = mutableListOf<Uri>()
    private var playStartElapsedMs: Long = 0L
    private var loggedFirstFrame = false

    private data class TrackRef(
        val id: Int,
        val group: Tracks.Group,
        val trackIndex: Int
    )

    private var audioTrackRefs: List<TrackRef> = emptyList()
    private var subtitleTrackRefs: List<TrackRef> = emptyList()

    fun attachAndPlay(view: PlayerView, item: UpnpItem.VideoItem) {
        playerView = view
        currentItem = item
        playStartElapsedMs = SystemClock.elapsedRealtime()
        loggedFirstFrame = false
        Log.d("UpnpPlayer", "attachAndPlay: ${item.title}")
        _progress.value = PlaybackProgress(currentTimeMs = 0L, durationMs = item.durationMs)
        _uiState.update {
            it.copy(
                title = item.title,
                isBuffering = true,
                errorMessage = null
            )
        }

        val player = exoPlayer ?: createPlayer(item).also { p -> exoPlayer = p }

        view.player = player
        applyResizeMode(view, _uiState.value.aspectRatio)
        applySubtitleStyle(view, _uiState.value.subtitleSize, _uiState.value.subtitleBackground)

        player.setMediaItem(buildMediaItem(item))
        player.prepare()
        player.playWhenReady = true
        updatePollingState()
    }

    private fun createPlayer(item: UpnpItem.VideoItem): ExoPlayer {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(4_000)
            .setReadTimeoutMs(5_000)
        val dataSourceFactory = DefaultDataSource.Factory(
            context.applicationContext,
            httpDataSourceFactory
        )
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(1))

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                8_000,  // minBufferMs
                20_000, // maxBufferMs
                500,    // bufferForPlaybackMs (fast LAN start)
                1_000   // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context.applicationContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context.applicationContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY && playStartElapsedMs > 0L) {
                            val elapsed = SystemClock.elapsedRealtime() - playStartElapsedMs
                            Log.d("UpnpPlayer", "STATE_READY in ${elapsed}ms")
                        }
                        val dur = duration.takeIf { d -> d > 0L } ?: _progress.value.durationMs
                        _progress.update { it.copy(durationMs = dur.coerceAtLeast(item.durationMs)) }
                        _uiState.update {
                            it.copy(isBuffering = playbackState == Player.STATE_BUFFERING)
                        }
                    }

                    override fun onRenderedFirstFrame() {
                        if (!loggedFirstFrame && playStartElapsedMs > 0L) {
                            loggedFirstFrame = true
                            val elapsed = SystemClock.elapsedRealtime() - playStartElapsedMs
                            Log.d("UpnpPlayer", "First frame rendered in ${elapsed}ms")
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _uiState.update { it.copy(isPlaying = isPlaying) }
                        updatePollingState()
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        refreshTracks(tracks)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        _uiState.update {
                            it.copy(
                                isPlaying = false,
                                isBuffering = false,
                                errorMessage = error.message ?: "Unable to play UPnP stream"
                            )
                        }
                    }
                })
            }
    }

    fun setOsdVisible(visible: Boolean) {
        if (isOsdVisible == visible) return
        isOsdVisible = visible
        if (visible) {
            syncProgressNow()
        }
        updatePollingState()
    }

    private fun syncProgressNow() {
        exoPlayer?.let { p ->
            val pos = p.currentPosition.coerceAtLeast(0L)
            val dur = p.duration.takeIf { it > 0L } ?: _progress.value.durationMs
            _progress.value = PlaybackProgress(currentTimeMs = pos, durationMs = dur)
        }
    }

    private fun updatePollingState() {
        if (!isOsdVisible) {
            positionJob?.cancel()
            positionJob = null
            return
        }
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive && isOsdVisible) {
                syncProgressNow()
                delay(500L)
            }
        }
    }

    private fun buildMediaItem(item: UpnpItem.VideoItem): MediaItem {
        val subtitleConfigs = buildList {
            item.subtitleUrls.forEachIndexed { index, sub ->
                add(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(guessSubtitleMime(sub.url, sub.mimeType))
                        .setLabel(sub.label.ifBlank { "External ${index + 1}" })
                        .setLanguage(sub.language.ifBlank { null })
                        .build()
                )
            }
            customSubtitleUris.forEachIndexed { index, uri ->
                add(
                    MediaItem.SubtitleConfiguration.Builder(uri)
                        .setMimeType(guessSubtitleMime(uri.toString(), ""))
                        .setLabel("Local Subtitle ${index + 1}")
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            }
        }

        return MediaItem.Builder()
            .setUri(item.streamUrl)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()
    }

    private fun guessSubtitleMime(url: String, fallbackMime: String): String {
        val lower = url.substringBefore('?').lowercase()
        return when {
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            lower.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            fallbackMime.isNotBlank() -> fallbackMime
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun refreshTracks(tracks: Tracks) {
        val audioRefs = mutableListOf<TrackRef>()
        val audioUi = mutableListOf<MediaTrack>()
        val subRefs = mutableListOf<TrackRef>()
        val subUi = mutableListOf<MediaTrack>()

        var anySubSelected = false
        var audioId = 1
        var subId = 1

        for (group in tracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val label = buildTrackLabel(
                            format.label,
                            format.language,
                            "Audio $audioId"
                        )
                        val selected = group.isTrackSelected(i)
                        audioRefs.add(TrackRef(audioId, group, i))
                        audioUi.add(MediaTrack(audioId, label, selected))
                        audioId++
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val label = buildTrackLabel(
                            format.label,
                            format.language,
                            "Subtitle $subId"
                        )
                        val selected = group.isTrackSelected(i)
                        if (selected) anySubSelected = true
                        subRefs.add(TrackRef(subId, group, i))
                        subUi.add(MediaTrack(subId, label, selected))
                        subId++
                    }
                }
            }
        }

        val finalSubUi = if (subUi.isNotEmpty()) {
            listOf(MediaTrack(-1, "Disable", !anySubSelected)) + subUi
        } else {
            emptyList()
        }

        audioTrackRefs = audioRefs
        subtitleTrackRefs = subRefs
        _uiState.update { it.copy(audioTracks = audioUi, subtitleTracks = finalSubUi) }
    }

    private fun buildTrackLabel(label: String?, language: String?, fallback: String): String {
        val parts = listOfNotNull(
            label?.takeIf { it.isNotBlank() },
            language?.takeIf { it.isNotBlank() && it != label }
        )
        return if (parts.isNotEmpty()) parts.joinToString(" • ") else fallback
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekBy(deltaMs: Long) {
        val player = exoPlayer ?: return
        val duration = player.duration.takeIf { it > 0 } ?: _progress.value.durationMs
        val target = (player.currentPosition + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L))
        player.seekTo(target)
        _progress.update { it.copy(currentTimeMs = target, durationMs = duration) }
    }

    fun adjustVolume(delta: Int) {
        val newVol = (_uiState.value.volume + delta).coerceIn(0, 100)
        exoPlayer?.volume = newVol / 100f
        _uiState.update { it.copy(volume = newVol, isMuted = newVol == 0) }
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.isMuted
        exoPlayer?.volume = if (nextMuted) 0f else _uiState.value.volume / 100f
        _uiState.update { it.copy(isMuted = nextMuted) }
    }

    fun setPlaybackSpeed(speed: Float) {
        exoPlayer?.setPlaybackSpeed(speed)
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun cycleAspectRatio() {
        val modes = AspectRatioMode.entries
        val next = modes[(_uiState.value.aspectRatio.ordinal + 1) % modes.size]
        playerView?.let { applyResizeMode(it, next) }
        _uiState.update { it.copy(aspectRatio = next) }
    }

    private fun applyResizeMode(view: PlayerView, mode: AspectRatioMode) {
        view.resizeMode = when (mode) {
            AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        }
    }

    fun selectAudioTrack(trackId: Int) {
        val player = exoPlayer ?: return
        val ref = audioTrackRefs.firstOrNull { it.id == trackId } ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(ref.group.mediaTrackGroup, ref.trackIndex))
            .build()
        _uiState.update { state ->
            state.copy(
                audioTracks = state.audioTracks.map { it.copy(isSelected = it.id == trackId) }
            )
        }
    }

    fun selectSubtitleTrack(trackId: Int) {
        val player = exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (trackId == -1) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val ref = subtitleTrackRefs.firstOrNull { it.id == trackId } ?: return
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(ref.group.mediaTrackGroup, ref.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
        _uiState.update { state ->
            state.copy(
                subtitleTracks = state.subtitleTracks.map { it.copy(isSelected = it.id == trackId) }
            )
        }
    }

    fun addExternalSubtitleUri(uri: Uri) {
        if (uri in customSubtitleUris) return
        val player = exoPlayer ?: return
        val item = currentItem ?: return
        customSubtitleUris.add(uri)
        val pos = player.currentPosition
        val wasPlaying = player.isPlaying
        player.setMediaItem(buildMediaItem(item), pos)
        player.prepare()
        player.playWhenReady = wasPlaying
    }

    fun updateSubtitleStyle(size: SubtitleSize, background: SubtitleBackground) {
        playerView?.let { applySubtitleStyle(it, size, background) }
        _uiState.update { it.copy(subtitleSize = size, subtitleBackground = background) }
    }

    private fun applySubtitleStyle(
        view: PlayerView,
        size: SubtitleSize,
        background: SubtitleBackground
    ) {
        val subView = view.subtitleView ?: return
        subView.setFractionalTextSize(size.fraction)
        val bgColor = Color.argb(background.alpha, 0, 0, 0)
        subView.setStyle(
            CaptionStyleCompat(
                Color.WHITE,
                bgColor,
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                null
            )
        )
    }

    fun release() {
        positionJob?.cancel()
        positionJob = null
        playerView?.player = null
        playerView = null
        exoPlayer?.release()
        exoPlayer = null
    }
}
