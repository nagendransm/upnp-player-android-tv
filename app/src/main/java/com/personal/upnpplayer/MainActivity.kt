package com.personal.upnpplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.personal.upnpplayer.model.UpnpItem
import com.personal.upnpplayer.model.UpnpServer
import com.personal.upnpplayer.ui.browser.FolderBrowserScreen
import com.personal.upnpplayer.ui.browser.ServerListScreen
import com.personal.upnpplayer.ui.player.PlayerScreen
import com.personal.upnpplayer.ui.theme.UpnpTvTheme
import com.personal.upnpplayer.upnp.ContentDirectoryClient
import com.personal.upnpplayer.upnp.SsdpClient
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private data class FolderCrumb(
    val objectId: String,
    val title: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        val ssdpClient = SsdpClient(applicationContext, httpClient)
        val contentClient = ContentDirectoryClient(httpClient)

        setContent {
            UpnpTvTheme {
                UpnpPlayerApp(
                    ssdpClient = ssdpClient,
                    contentClient = contentClient
                )
            }
        }
    }
}

@Composable
private fun UpnpPlayerApp(
    ssdpClient: SsdpClient,
    contentClient: ContentDirectoryClient
) {
    val scope = rememberCoroutineScope()

    var servers by remember { mutableStateOf<List<UpnpServer>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }

    var selectedServer by remember { mutableStateOf<UpnpServer?>(null) }
    val folderStack = remember { mutableStateListOf<FolderCrumb>() }
    var folderItems by remember { mutableStateOf<List<UpnpItem>>(emptyList()) }
    var isBrowsing by remember { mutableStateOf(false) }
    var browseError by remember { mutableStateOf<String?>(null) }

    var activeVideo by remember { mutableStateOf<UpnpItem.VideoItem?>(null) }

    fun scanLan() {
        scope.launch {
            isScanning = true
            scanError = null
            runCatching { ssdpClient.discoverServers() }
                .onSuccess { servers = it }
                .onFailure { scanError = it.message ?: "LAN discovery failed" }
            isScanning = false
        }
    }

    fun loadFolder(server: UpnpServer, objectId: String) {
        scope.launch {
            isBrowsing = true
            browseError = null
            contentClient.browseChildren(server, objectId)
                .onSuccess { folderItems = it }
                .onFailure { browseError = it.message ?: "Failed to browse folder" }
            isBrowsing = false
        }
    }

    LaunchedEffect(Unit) {
        scanLan()
    }

    when {
        activeVideo != null -> {
            PlayerScreen(
                videoItem = activeVideo!!,
                onExit = { activeVideo = null }
            )
        }

        selectedServer != null -> {
            val server = selectedServer!!
            val currentFolder = folderStack.lastOrNull() ?: FolderCrumb("0", "Root")
            FolderBrowserScreen(
                serverName = server.friendlyName,
                folderTitle = currentFolder.title,
                items = folderItems,
                isLoading = isBrowsing,
                errorMessage = browseError,
                onBack = {
                    if (folderStack.size > 1) {
                        folderStack.removeAt(folderStack.lastIndex)
                        loadFolder(server, folderStack.last().objectId)
                    } else {
                        folderStack.clear()
                        selectedServer = null
                    }
                },
                onOpenContainer = { container ->
                    folderStack.add(FolderCrumb(container.id, container.title))
                    loadFolder(server, container.id)
                },
                onPlayVideo = { video ->
                    activeVideo = video
                }
            )
        }

        else -> {
            ServerListScreen(
                servers = servers,
                isScanning = isScanning,
                errorMessage = scanError,
                onRefresh = ::scanLan,
                onSelectServer = { server ->
                    selectedServer = server
                    folderStack.clear()
                    folderStack.add(FolderCrumb("0", "Root"))
                    loadFolder(server, "0")
                }
            )
        }
    }
}
