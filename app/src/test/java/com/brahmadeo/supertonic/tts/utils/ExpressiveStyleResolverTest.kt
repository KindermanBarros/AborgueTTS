package com.brahmadeo.supertonic.tts.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExpressiveStyleResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun prepareStyleDir(): File {
        val dir = tempFolder.newFolder("v3", "voice_styles")
        listOf(
            "F1.json",
            "F1_Expressive_PTBR.json",
            "F1_Expressive_Sad.json",
            "F1_Expressive_Happy.json",
            "F1_Expressive_Angry.json",
            "F1_Expressive_Fearful.json",
            "F1_Expressive_Emphasis.json",
        ).forEach { File(dir, it).writeText("{}") }
        return dir
    }

    @Test
    fun parsesExplicitTagAndBlendsAlpha() {
        val dir = prepareStyleDir()
        val base = File(dir, "F1_Expressive_PTBR.json").absolutePath
        val sad = File(dir, "F1_Expressive_Sad.json").absolutePath

        val res = ExpressiveStyleResolver.resolve("[sad:0.7] Eu... pensei que você nunca voltaria.", base)
        assertEquals("Eu... pensei que você nunca voltaria.", res.text)
        assertEquals("$base;$sad;0.70", res.stylePath)
    }

    @Test
    fun fullStrengthUsesTargetDirectly() {
        val dir = prepareStyleDir()
        val base = File(dir, "F1.json").absolutePath
        val angry = File(dir, "F1_Expressive_Angry.json").absolutePath

        val res = ExpressiveStyleResolver.resolve("[angry:1.0] Enough!", base)
        assertEquals("Enough!", res.text)
        assertEquals(angry, res.stylePath)
    }

    @Test
    fun stripsUnknownTagsSafely() {
        val dir = prepareStyleDir()
        val base = File(dir, "F1_Expressive_PTBR.json").absolutePath

        val res = ExpressiveStyleResolver.resolve("[unknown][angry:nan] Você voltou?", base)
        assertEquals("Você voltou?", res.text)
        assertEquals(base, res.stylePath)
    }

    @Test
    fun autoBlendsEmphasisOnExclamationForF1Bases() {
        val dir = prepareStyleDir()
        val base = File(dir, "F1_Expressive_PTBR.json").absolutePath
        val emphasis = File(dir, "F1_Expressive_Emphasis.json").absolutePath

        val res = ExpressiveStyleResolver.resolve("You came back!", base)
        assertEquals("You came back!", res.text)
        assertEquals("$base;$emphasis;0.60", res.stylePath)
    }

    @Test
    fun neutralResetsToF1Baseline() {
        val dir = prepareStyleDir()
        val base = File(dir, "F1_Expressive_Sad.json").absolutePath
        val f1 = File(dir, "F1.json").absolutePath

        val res = ExpressiveStyleResolver.resolve("[neutral] Back to normal.", base)
        assertEquals("Back to normal.", res.text)
        assertEquals(f1, res.stylePath)
    }

    @Test
    fun keepsManualMixPathUntouched() {
        val dir = prepareStyleDir()
        val mix = "${File(dir, "F1.json").absolutePath};${File(dir, "F1_Expressive_Happy.json").absolutePath};0.5"

        val res = ExpressiveStyleResolver.resolve("[sad] Hello!", mix)
        assertEquals("Hello!", res.text)
        assertEquals(mix, res.stylePath)
        assertTrue(res.stylePath.contains(";"))
    }
}
