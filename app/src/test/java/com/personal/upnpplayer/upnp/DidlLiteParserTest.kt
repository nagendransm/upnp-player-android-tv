package com.personal.upnpplayer.upnp

import com.personal.upnpplayer.model.UpnpItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DidlLiteParserTest {

    @Test
    fun `parses containers, video items, and DLNA external subtitle resources`() {
        val didl = """
            <DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/"
                       xmlns:dc="http://purl.org/dc/elements/1.1/"
                       xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"
                       xmlns:sec="http://www.sec.co.kr/">
              <container id="1" parentID="0" childCount="12">
                <dc:title>Movies</dc:title>
                <upnp:class>object.container.storageFolder</upnp:class>
              </container>
              <item id="101" parentID="1">
                <dc:title>Blade.Runner.2049.mkv</dc:title>
                <upnp:class>object.item.videoItem.movie</upnp:class>
                <res protocolInfo="http-get:*:video/x-matroska:*" duration="2:43:30.000" resolution="3840x2160" size="123456789">http://192.168.1.50:8200/MediaItems/101.mkv</res>
                <res protocolInfo="http-get:*:text/srt:*">http://192.168.1.50:8200/MediaItems/101.srt</res>
                <sec:CaptionInfoEx sec:type="srt">http://192.168.1.50:8200/Captions/101.en.srt</sec:CaptionInfoEx>
              </item>
            </DIDL-Lite>
        """.trimIndent()

        val items = DidlLiteParser.parse(didl)
        assertEquals(2, items.size)

        val folder = items[0] as UpnpItem.Container
        assertEquals("1", folder.id)
        assertEquals("Movies", folder.title)
        assertEquals(12, folder.childCount)

        val video = items[1] as UpnpItem.VideoItem
        assertEquals("101", video.id)
        assertEquals("Blade.Runner.2049.mkv", video.title)
        assertEquals("http://192.168.1.50:8200/MediaItems/101.mkv", video.streamUrl)
        assertEquals("3840x2160", video.resolution)
        assertEquals(9_810_000L, video.durationMs)
        assertEquals(2, video.subtitleUrls.size)
        assertTrue(video.subtitleUrls.any { it.url.endsWith("101.srt") })
        assertTrue(video.subtitleUrls.any { it.url.endsWith("101.en.srt") })
    }

    @Test
    fun `pairs sibling standalone subtitle item to matching video`() {
        val didl = """
            <DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/"
                       xmlns:dc="http://purl.org/dc/elements/1.1/"
                       xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
              <item id="201" parentID="1">
                <dc:title>Dune.mp4</dc:title>
                <upnp:class>object.item.videoItem</upnp:class>
                <res protocolInfo="http-get:*:video/mp4:*">http://192.168.1.50:8200/Dune.mp4</res>
              </item>
              <item id="202" parentID="1">
                <dc:title>Dune.en.srt</dc:title>
                <upnp:class>object.item.textItem</upnp:class>
                <res protocolInfo="http-get:*:application/x-subrip:*">http://192.168.1.50:8200/Dune.en.srt</res>
              </item>
            </DIDL-Lite>
        """.trimIndent()

        val items = DidlLiteParser.parse(didl)
        assertEquals(1, items.size)
        val video = items[0] as UpnpItem.VideoItem
        assertEquals(1, video.subtitleUrls.size)
        assertEquals("http://192.168.1.50:8200/Dune.en.srt", video.subtitleUrls[0].url)
    }
}
