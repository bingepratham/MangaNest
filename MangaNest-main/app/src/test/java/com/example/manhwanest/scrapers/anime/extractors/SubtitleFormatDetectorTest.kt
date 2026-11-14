package com.example.manhwanest.scrapers.anime.extractors

import com.example.manhwanest.scrapers.SubtitleType
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleFormatDetectorTest {

    @Test
    fun detectsAssEvenWhenProviderDoesNotUseAssExtension() {
        val payload = """
            [Script Info]
            Title: Full Subtitles
            ScriptType: v4.00+
            [V4+ Styles]
            Format: Name, Fontname, Fontsize
            [Events]
            Format: Layer, Start, End, Style, Text
            Dialogue: 0,0:00:01.00,0:00:02.00,Default,Hello
        """.trimIndent()

        assertEquals(SubtitleType.ASS, SubtitleFormatDetector.typeFromContent(payload))
    }

    @Test
    fun detectsWebVttPayload() {
        val payload = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello"
        assertEquals(SubtitleType.VTT, SubtitleFormatDetector.typeFromContent(payload))
    }

    @Test
    fun detectsSrtPayload() {
        val payload = "1\n00:00:01,000 --> 00:00:02,000\nHello"
        assertEquals(SubtitleType.SRT, SubtitleFormatDetector.typeFromContent(payload))
    }
}
