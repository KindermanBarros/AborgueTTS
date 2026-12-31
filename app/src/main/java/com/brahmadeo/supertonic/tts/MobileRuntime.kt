package com.brahmadeo.supertonic.tts

import ai.gradium.phonon.PhononTTS
import com.sun.jna.*
import com.sun.jna.ptr.PointerByReference
import java.io.File
import org.pockettts.android.engine.NativePocketTts

internal fun openPocket(dir: File, temperature: Float, steps: Int) =
    NativePocketTts(File(dir,"models").path, File(dir,"voices").path,
        File(dir,"manifest.json").json().getString("precision"), temperature, steps, 2, 0, 80)

fun openPhonon(dir: File, lang: String): PhononTTS {
    android.system.Os.setenv("RAYON_NUM_THREADS", "2", false)
    return PhononTTS(dir.path,lang)
}

// ABI pinned by scripts/android-engines.sh. size_t is 64 bits on arm64.
interface Neu : Library {
    @Structure.FieldOrder("threads","data","accelerator","telemetry","reserved")
    class Options : Structure() {
        @JvmField var threads = 0
        @JvmField var data: String? = null
        @JvmField var accelerator = 2
        @JvmField var telemetry = 0
        @JvmField var reserved = IntArray(4)
    }
    fun interface Stream : Callback { fun invoke(samples: Pointer, count: Long, user: Pointer?): Int }
    fun neutts_last_error(): String?
    fun neutts_model_open(backbone: String, decoder: String, options: Options, out: PointerByReference): Int
    fun neutts_model_close(model: Pointer)
    fun neutts_supports_language(model: Pointer, lang: String): Int
    fun neutts_voice_create(model: Pointer, encoder: String, pcm: FloatArray, count: Long, rate: Int,
                            transcript: String, language: String, output: String): Int
    fun neutts_voice_open(model: Pointer, path: String, text: String, lang: String, out: PointerByReference): Int
    fun neutts_voice_close(voice: Pointer)
    fun neutts_synthesize_stream(model: Pointer, voice: Pointer, text: String, language: String, seed: Long,
                                 onAudio: Stream, user: Pointer?, audio: Pointer?): Int
}

class Mini(private val dir: File) : AutoCloseable {
    private val api = Native.load("neutts", Neu::class.java)
    private fun verify(status: Int) = check(status==0) { api.neutts_last_error() ?: "NeuTTS error $status" }
    private val model = PointerByReference().also { out ->
        verify(api.neutts_model_open(File(dir,"neutts-backbone-q8_0.gguf").path,
            File(dir,"neutts-decoder-q8_0.gguf").path,Neu.Options().apply {
                data = File(dir,"neutts-data").path
            },out))
    }.value
    fun supports(lang: String) = api.neutts_supports_language(model,lang)!=0
    fun create(lang: String, pcm: FloatArray, transcript: String, file: File) {
        verify(api.neutts_voice_create(model,File(dir,encoder).path,pcm,pcm.size.toLong(),24000,
            transcript,lang,file.path))
    }
    fun speak(lang: String, name: String, text: String, emit: (FloatArray)->Boolean) {
        val stock = File(dir,"mini-voices/voices.json").json().optJSONObject(name)
        val base = if(stock==null) File(dir,"clones/$lang") else File(dir,"mini-voices")
        val transcript = stock?.getString("transcript") ?: File(base,"$name.txt").readText()
        val out = PointerByReference()
        verify(api.neutts_voice_open(model,File(base,"$name.mtv").path,transcript,lang,out))
        var failure: Throwable? = null
        try {
            val status = api.neutts_synthesize_stream(model,out.value,text,lang,0,Neu.Stream { samples,n,_ ->
                try { if (emit(samples.getFloatArray(0,n.toInt()))) 1 else 0 }
                catch(t: Throwable) { failure=t; 0 }
            },null,null)
            failure?.let { throw it }
            verify(status)
        } finally { api.neutts_voice_close(out.value) }
    }
    override fun close() = api.neutts_model_close(model)
}
