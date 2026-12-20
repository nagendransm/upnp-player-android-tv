package com.personal.upnpplayer.upnp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SsdpParserTest {

    @Test
    fun `parses valid SSDP M-SEARCH response`() {
        val raw = """
            HTTP/1.1 200 OK
            CACHE-CONTROL: max-age=1800
            LOCATION: http://192.168.1.50:8200/rootDesc.xml
            ST: urn:schemas-upnp-org:device:MediaServer:1
            USN: uuid:4d696e69-444c-164e-9d41-b827eb123456::urn:schemas-upnp-org:device:MediaServer:1
            EXT:
        """.trimIndent().replace("\n", "\r\n")

        val result = SsdpParser.parseResponse(raw)
        assertNotNull(result)
        assertEquals("http://192.168.1.50:8200/rootDesc.xml", result!!.location)
        assertEquals("urn:schemas-upnp-org:device:MediaServer:1", result.searchTarget)
        assertEquals(
            "uuid:4d696e69-444c-164e-9d41-b827eb123456::urn:schemas-upnp-org:device:MediaServer:1",
            result.usn
        )
    }

    @Test
    fun `returns null when LOCATION is missing or non-http`() {
        val raw = """
            HTTP/1.1 200 OK
            ST: urn:schemas-upnp-org:device:MediaServer:1
        """.trimIndent()

        assertNull(SsdpParser.parseResponse(raw))
    }

    @Test
    fun `parses device description and resolves relative controlURL`() {
        val xml = """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Living Room NAS</friendlyName>
                <manufacturer>Synology</manufacturer>
                <UDN>uuid:nas-1234</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType>
                    <controlURL>/ctl/ContentDir</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()

        val server = DeviceDescriptionParser.parse(xml, "http://192.168.1.10:50001/desc.xml")
        assertNotNull(server)
        assertEquals("Living Room NAS", server!!.friendlyName)
        assertEquals("Synology", server.manufacturer)
        assertEquals("uuid:nas-1234", server.udn)
        assertEquals("http://192.168.1.10:50001/ctl/ContentDir", server.controlUrl)
    }
}
