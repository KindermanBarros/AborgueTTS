package com.brahmadeo.supertonic.tts.utils

/**
 * Adds only missing inter-utterance silence to mono PCM16 little-endian audio.
 * One instance per playback, export or system synthesis request.
 * The pause target comes from the native text planner, before normalization.
 */
class AdaptivePauseAssembler {
    private var previousTrailing = 0
    private var previousTargetMs = 0
    private var previousRate = 0

    fun append(audio: ByteArray, sampleRate: Int, speed: Float, pauseAfterMs: Int): ByteArray {
        if (audio.isEmpty() || sampleRate <= 0 || audio.size % 2 != 0) return audio
        if (previousRate != sampleRate) {
            previousTrailing = 0
            previousTargetMs = 0
        }
        val leading = edgeQuiet(audio, sampleRate, true)
        val safeSpeed = if (speed.isFinite()) speed.coerceIn(0.5f, 3f) else 1f
        val target = (previousTargetMs.coerceIn(0, 2000) / 1000.0 * sampleRate / safeSpeed).toInt()
        val missing = (target - previousTrailing - leading).coerceAtLeast(0)
        previousTrailing = edgeQuiet(audio, sampleRate, false)
        previousTargetMs = pauseAfterMs
        previousRate = sampleRate
        if (missing == 0) return audio
        return ByteArray(missing * 2 + audio.size).also {
            audio.copyInto(it, missing * 2)
        }
    }

    private fun edgeQuiet(audio: ByteArray, rate: Int, leading: Boolean): Int {
        val samples = audio.size / 2
        val window = (rate / 100).coerceAtLeast(1)
        val limit = minOf(samples, rate)
        var quiet = 0
        while (quiet + window <= limit) {
            val start = if (leading) quiet else samples - quiet - window
            var energy = 0.0
            for (i in start until start + window) {
                val offset = i * 2
                val value = ((audio[offset].toInt() and 0xff) or
                    (audio[offset + 1].toInt() shl 8)).toShort().toInt() / 32768.0
                energy += value * value
            }
            if (energy / window > 0.003 * 0.003) break
            quiet += window
        }
        return quiet
    }
}
