package com.brahmadeo.supertonic.tts

import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Test

class HuggingFaceTokenTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun storedBytesCanBeReadAfterReload() {
        val value = "hf_example_for_test_only"
        val stored = encryptToken(key, value)
        assertFalse(stored.decodeToString().contains(value))
        assertEquals(value, decryptToken(key, stored.copyOf()))
        assertFalse(stored.contentEquals(encryptToken(key, value)))
    }

    @Test fun rejectsIncompleteStorage() {
        assertThrows(IllegalArgumentException::class.java) { decryptToken(key, ByteArray(5)) }
    }
}
