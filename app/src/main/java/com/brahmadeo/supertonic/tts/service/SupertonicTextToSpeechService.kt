package com.brahmadeo.supertonic.tts.service

import android.media.AudioFormat
import android.speech.tts.*
import com.brahmadeo.supertonic.tts.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class SupertonicTextToSpeechService : TextToSpeechService() {
    @Volatile private var cancellation = AtomicBoolean()

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val code = language(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        return if (active(code).ready(this,code)) TextToSpeech.LANG_AVAILABLE else TextToSpeech.LANG_MISSING_DATA
    }
    override fun onLoadLanguage(lang: String?, country: String?, variant: String?) =
        onIsLanguageAvailable(lang,country,variant)

    override fun onGetLanguage(): Array<String> {
        val saved = language(settings.getString("selected_lang","en")) ?: "en"
        val code = if(active(saved).ready(this,saved)) saved else languages.firstOrNull { active(it).ready(this,it) } ?: saved
        return arrayOf(Locale.forLanguageTag(code).isO3Language,"","")
    }

    // Only the approved per-language profile is exposed. Client apps cannot enumerate private recordings.
    override fun onGetVoices(): List<Voice> = languages.filter { active(it).ready(this,it) }.map {
        Voice("aborgue-$it",Locale.forLanguageTag(it),Voice.QUALITY_HIGH,Voice.LATENCY_NORMAL,false, emptySet())
    }
    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? =
        language(lang)?.takeIf { active(it).ready(this,it) }?.let { "aborgue-$it" }
    override fun onIsValidVoiceName(voiceName: String?): Int =
        if(onGetVoices().any { it.name==voiceName }) TextToSpeech.SUCCESS else TextToSpeech.ERROR
    override fun onLoadVoice(voiceName: String?) = onIsValidVoiceName(voiceName)
    override fun onStop() { cancellation.set(true) }
    override fun onDestroy() {
        onStop()
        kotlin.concurrent.thread { Speech.unload() }
        super.onDestroy()
    }
    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        val stop = AtomicBoolean()
        cancellation=stop
        val ok = runCatching {
            val code = requireNotNull(language(request.voiceName?.takeIf { it.startsWith("aborgue-") }?.removePrefix("aborgue-"))
                ?: language(request.language))
            Speech.render(this,active(code),code,request.charSequenceText.toString(),stop,request.speechRate,request.pitch,
                start={ check(callback.start(it,AudioFormat.ENCODING_PCM_16BIT,1)==TextToSpeech.SUCCESS) }) { bytes ->
                var offset=0
                while(offset<bytes.size && !stop.get()) {
                    val size=minOf(bytes.size-offset,callback.maxBufferSize)
                    if(size<=0 || callback.audioAvailable(bytes,offset,size)!=TextToSpeech.SUCCESS) break
                    offset+=size
                }
                offset==bytes.size
            }
        }.isSuccess
        if(!stop.get()) {
            if(!ok) callback.error()
            callback.done()
        }
    }
}
