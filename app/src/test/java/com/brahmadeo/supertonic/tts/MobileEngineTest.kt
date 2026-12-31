package com.brahmadeo.supertonic.tts

import org.junit.Assert.*
import org.junit.Test

class MobileEngineTest {
    @Test fun acceptsAndroidLanguageCodes() {
        assertEquals("pt",language("por"))
        assertEquals("pt",language("pt-BR"))
        assertEquals("en",language("eng_USA"))
        assertNull(language("zzz"))
        assertNull(language(null))
    }
    @Test fun supportedLanguagesMatchModelFamilies() {
        assertFalse("pt" in Engine.v1.codes)
        assertTrue("pt" in Engine.pocket.codes)
        assertTrue("pt" in Engine.mini.codes)
        assertFalse("zh" in Engine.pocket.codes)
        assertTrue("zh" in Engine.mini.codes)
    }
    @Test fun directDownloadsMatchModelAccess() {
        val pt = requireNotNull(Engine.pocket.source("pt"))
        assertFalse(pt.gated)
        assertTrue(pt.files.values.single().endsWith("/v0.5.5/PocketTTS-portuguese-FP32.zip"))
        assertTrue(Engine.pocket.source("pl")!!.files.values.single().contains("v0.5.11"))
        assertNull(Engine.pocket.source("fr"))
        assertNull(Engine.pocket.source("nl"))
        val mini = requireNotNull(Engine.mini.source("pt"))
        assertTrue(mini.gated)
        assertTrue(encoder in mini.files && "japanese/sys.dic" in mini.files)
        for (lang in Engine.phonon.codes) {
            val source = requireNotNull(Engine.phonon.source(lang))
            assertEquals(lang != "en",source.gated)
            assertTrue(source.page.endsWith("-$lang"))
            assertTrue("model.q8.gguf" in source.files)
        }
    }
    @Test fun packsStayInsideStaging() {
        for (path in listOf("../a","/a","models/../../x","x\\y","a//b","a/.cache/file",".languages"))
            assertFalse(path,safeEntry(path))
        assertTrue(safeEntry("models/flow_lm_main_int8.onnx"))
    }
    @Test fun checksReferencesBeforeNativeUse() {
        for (clip in listOf(FloatArray(100),FloatArray(72000),FloatArray(72000){1f},FloatArray(360001){0.3f}))
            assertThrows(IllegalArgumentException::class.java) { checkedClip(clip) }
        assertEquals(72000,checkedClip(FloatArray(72000){0.2f}).size)
    }
}
