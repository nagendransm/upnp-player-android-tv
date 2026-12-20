package com.personal.upnpplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleUtilsTest {

    @Test
    fun `detects supported subtitle extensions with or without query params`() {
        assertTrue(SubtitleUtils.isSupportedSubtitlePath("http://192.168.1.2/movie.srt"))
        assertTrue(SubtitleUtils.isSupportedSubtitlePath("http://192.168.1.2/movie.ASS?token=1"))
        assertTrue(SubtitleUtils.isSupportedSubtitlePath("movie.vtt"))
        assertFalse(SubtitleUtils.isSupportedSubtitlePath("http://192.168.1.2/movie.mkv"))
    }

    @Test
    fun `formats subtitle delay offset cleanly`() {
        assertEquals("+200 ms", SubtitleUtils.formatDelayMs(200L))
        assertEquals("-150 ms", SubtitleUtils.formatDelayMs(-150L))
        assertEquals("0 ms", SubtitleUtils.formatDelayMs(0L))
    }

    @Test
    fun `clamps subtitle delay within 30 second bounds`() {
        assertEquals(30_000L, SubtitleUtils.clampDelayMs(45_000L))
        assertEquals(-30_000L, SubtitleUtils.clampDelayMs(-35_000L))
        assertEquals(-500L, SubtitleUtils.clampDelayMs(-500L))
    }

    @Test
    fun `formats duration for short and long videos`() {
        assertEquals("00:00", SubtitleUtils.formatDuration(0L))
        assertEquals("05:09", SubtitleUtils.formatDuration(309_000L))
        assertEquals("1:02:03", SubtitleUtils.formatDuration(3_723_000L))
    }

    @Test
    fun `parses SRT and VTT timestamps to milliseconds`() {
        assertEquals(3_723_450L, SubtitleUtils.parseSrtTimestampMs("01:02:03,450"))
        assertEquals(65_120L, SubtitleUtils.parseSrtTimestampMs("00:01:05.120"))
    }
}
