package com.personal.upnpplayer.player

import java.util.Locale

object SubtitleUtils {

    private val SUPPORTED_EXTENSIONS = setOf("srt", "ass", "ssa", "vtt", "sub", "smi")

    fun isSupportedSubtitlePath(pathOrUrl: String): Boolean {
        val clean = pathOrUrl.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in SUPPORTED_EXTENSIONS
    }

    fun formatDelayMs(delayMs: Long): String {
        return when {
            delayMs > 0L -> "+${delayMs} ms"
            delayMs < 0L -> "${delayMs} ms"
            else -> "0 ms"
        }
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    fun clampDelayMs(delayMs: Long, minMs: Long = -30_000L, maxMs: Long = 30_000L): Long {
        return delayMs.coerceIn(minMs, maxMs)
    }

    fun parseSrtTimestampMs(timestamp: String): Long? {
        val trimmed = timestamp.trim().replace('.', ',')
        val mainParts = trimmed.split(',')
        if (mainParts.size != 2) return null
        val hms = mainParts[0].split(':')
        if (hms.size != 3) return null
        return try {
            val h = hms[0].toLong()
            val m = hms[1].toLong()
            val s = hms[2].toLong()
            val ms = mainParts[1].padEnd(3, '0').take(3).toLong()
            ((h * 3600L + m * 60L + s) * 1000L) + ms
        } catch (_: NumberFormatException) {
            null
        }
    }
}
