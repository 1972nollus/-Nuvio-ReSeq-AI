package com.nuvio.tv.ui.screens.player.audiosync

import com.nuvio.tv.ui.screens.player.audiosync.asr.SpeechSegmenter
import org.junit.Assert.*
import org.junit.Test

class CaptionTimelineTest {
    @Test fun resolvesAndroidPreferencesAndExplicitOverrides() {
        assertEquals("nl", captionLanguage("auto", "nl", "de"))
        assertEquals("fr", captionLanguage("auto", null, "fr"))
        assertEquals("en", captionLanguage("auto", "sv", "pl"))
        assertEquals("de", captionLanguage("de", "nl", "en"))
    }

    @Test fun usesMediaTimeForForwardAndBackwardSeeks() {
        val cues = CaptionTimeline()
        cues.add(4000, 6000, "two", 0)
        cues.add(1000, 2000, "one", 0)
        assertEquals("", cues.at(999))
        assertEquals("two", cues.at(4250))
        assertEquals("one", cues.at(1000))
        assertEquals("", cues.at(2500))
        assertEquals("", cues.at(80000))
    }

    @Test fun grantsReadingTimeForLagAndDropsStaleSpeech() {
        val cues = CaptionTimeline()
        cues.add(1000, 2100, "late", 3500)
        assertEquals("late", cues.at(4700))
        cues.add(3600, 4000, "next", 3800)
        assertEquals("next", cues.at(4700))
        cues.add(9000, 10000, "stale", 16000)
        assertEquals("", cues.at(16000))
    }

    @Test fun formatsRecognizedWords() {
        assertEquals("Today I work", captionSentence(listOf(0.0 to "TODAY", 0.3 to "I", 0.5 to "WORK")))
        assertEquals("", captionSentence(emptyList()))
    }

    @Test fun splitsContinuousSpeechIntoShortChunks() {
        val starts = mutableListOf<Int>()
        val cutter = SpeechSegmenter(maxSegmentFrames = 76) { start, _ -> starts.add(start) }
        val samples = FloatArray(SileroVad.CHUNK_SAMPLES)
        repeat(152) { cutter.onChunk(it, samples, 0.9f) }
        assertEquals(listOf(0, 76), starts)
    }
}
