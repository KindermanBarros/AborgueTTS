package com.brahmadeo.supertonic.tts.utils

import android.content.SharedPreferences

object PunctuationSettings {
    val defaults: Map<String, Int> = linkedMapOf(
        "continuation" to 100, "comma" to 180, "semicolon" to 240,
        "colon" to 280, "interruption" to 250, "sentence" to 300,
        "question" to 300, "exclamation" to 300, "ellipsis" to 550,
        "paragraph" to 650
    )

    fun read(prefs: SharedPreferences): Map<String, Int> =
        defaults.mapValues { (key, value) ->
            prefs.getInt("punctuation_pause_$key", value).coerceIn(0, 2000)
        }

    fun write(prefs: SharedPreferences, values: Map<String, Int>) {
        val editor = prefs.edit()
        defaults.forEach { (key, fallback) ->
            editor.putInt("punctuation_pause_$key", (values[key] ?: fallback).coerceIn(0, 2000))
        }
        editor.apply()
    }

    fun target(base: Int, boundary: String, profile: String, custom: Map<String, Int>): Int {
        val scale = when (profile) {
            "compact" -> 0.65
            "audiobook" -> 1.35
            else -> 1.0
        }
        val value = if (profile == "custom") custom[boundary] ?: base
                    else (base.coerceIn(0, 2000) * scale).toInt()
        return value.coerceIn(0, 2000)
    }
}
