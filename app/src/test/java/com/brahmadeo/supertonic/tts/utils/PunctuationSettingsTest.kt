package com.brahmadeo.supertonic.tts.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class PunctuationSettingsTest {
    @Test fun customTargetsAreIndependent() {
        val custom = mapOf("question" to 700, "sentence" to 250)
        assertEquals(700, PunctuationSettings.target(300, "question", "custom", custom))
        assertEquals(250, PunctuationSettings.target(300, "sentence", "custom", custom))
        assertEquals(550, PunctuationSettings.target(550, "ellipsis", "custom", custom))
    }

    @Test fun presetsIgnoreCustomValues() {
        val custom = mapOf("sentence" to 900)
        assertEquals(300, PunctuationSettings.target(300, "sentence", "natural", custom))
        assertEquals(195, PunctuationSettings.target(300, "sentence", "compact", custom))
        assertEquals(405, PunctuationSettings.target(300, "sentence", "audiobook", custom))
    }

    @Test fun customTargetsAreBounded() {
        assertEquals(0, PunctuationSettings.target(300, "question", "custom", mapOf("question" to -10)))
        assertEquals(2000, PunctuationSettings.target(300, "question", "custom", mapOf("question" to 5000)))
    }
}
