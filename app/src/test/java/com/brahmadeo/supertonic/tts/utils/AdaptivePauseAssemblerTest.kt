package com.brahmadeo.supertonic.tts.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptivePauseAssemblerTest {
    private fun pcm(vararg blocks: Pair<Int, Int>): ByteArray {
        val result = ByteArray(blocks.sumOf { it.first } * 2)
        var offset = 0
        for ((count, value) in blocks) repeat(count) {
            result[offset++] = value.toByte()
            result[offset++] = (value shr 8).toByte()
        }
        return result
    }

    @Test fun addsOnlyMissingSilence() {
        val assembler = AdaptivePauseAssembler()
        val first = pcm(100 to 12000, 100 to 0)
        val second = pcm(50 to 0, 100 to 12000)
        assertArrayEquals(first, assembler.append(first, 1000, 1f, 300))
        val result = assembler.append(second, 1000, 1f, 100)
        assertEquals(second.size + 300, result.size)
        assertArrayEquals(ByteArray(300), result.copyOfRange(0, 300))
        assertArrayEquals(second, result.copyOfRange(300, result.size))
    }

    @Test fun preservesExistingLongerPause() {
        val assembler = AdaptivePauseAssembler()
        assembler.append(pcm(100 to 12000, 400 to 0), 1000, 1f, 300)
        val second = pcm(50 to 0, 100 to 12000)
        assertArrayEquals(second, assembler.append(second, 1000, 1f, 100))
    }

    @Test fun scalesPauseForNeuralSpeedAndResetsOnRateChange() {
        val assembler = AdaptivePauseAssembler()
        val audio = pcm(100 to 12000)
        assembler.append(audio, 1000, 2f, 300)
        assertEquals(audio.size + 300, assembler.append(audio, 1000, 2f, 300).size)
        assertArrayEquals(audio, assembler.append(audio, 2000, 1f, 300))
    }
    @Test fun insertedPauseDoesNotAccumulateAcrossChunks() {
        val assembler = AdaptivePauseAssembler()
        val audio = pcm(50 to 0, 100 to 12000, 50 to 0)
        assertArrayEquals(audio, assembler.append(audio, 1000, 1f, 300))
        val expected = ByteArray(400) + audio
        assertArrayEquals(expected, assembler.append(audio, 1000, 1f, 300))
        assertArrayEquals(expected, assembler.append(audio, 1000, 1f, 300))
    }
}
