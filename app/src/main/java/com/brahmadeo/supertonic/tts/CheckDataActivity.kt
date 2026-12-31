package com.brahmadeo.supertonic.tts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech.Engine
import java.util.Locale

class CheckDataActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (yes,no) = languages.partition { active(it).ready(this,it) }
        fun codes(items: List<String>) = ArrayList(items.map { Locale.forLanguageTag(it).isO3Language })
        setResult(if(yes.isEmpty()) Engine.CHECK_VOICE_DATA_FAIL else Engine.CHECK_VOICE_DATA_PASS,
            Intent().putStringArrayListExtra(Engine.EXTRA_AVAILABLE_VOICES,codes(yes))
                .putStringArrayListExtra(Engine.EXTRA_UNAVAILABLE_VOICES,codes(no)))
        finish()
    }
}
