package com.brahmadeo.supertonic.tts

import android.content.Context
import android.media.*
import android.os.Handler
import android.os.Looper
import com.brahmadeo.supertonic.tts.utils.*
import ai.gradium.phonon.PhononTTS
import org.pockettts.android.engine.NativePocketTts
import org.pockettts.android.engine.NativeSpeechEffects
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

// Preview and Android's synthesis thread share one loaded model. All native lifetimes
// (including model removal and voice creation) use the same monitor.
object Speech {
    private var loaded = ""
    private var runtime: AutoCloseable? = null

    @Synchronized fun unload() {
        runtime?.close()
        runtime = null
        loaded = ""
        SupertonicTTS.release()
    }

    @Synchronized fun render(c: Context, e: Engine, lang: String, text: String,
        stopped: AtomicBoolean, rate: Int = 100, pitch: Int = 100,
        start: (Int)->Unit, write: (ByteArray)->Boolean) {
        if (stopped.get()) return
        require(e.ready(c,lang)) { "Install the model first" }
        val p = c.settings
        val key = "$e.$lang"
        val dir = e.dir(c,lang)
        val voice = c.voice(e,lang)
        val temp = p.getFloat("$key.temperature",0.3f)
        val steps = p.getInt("$key.steps",if(e.supertonic) p.getInt("diffusion_steps",8) else 1)
        val speed = (rate * p.getFloat("$key.speed",1f) / 100f).coerceIn(0.5f,3f)
        val identity = if (e==Engine.pocket) "$key.$temp.$steps" else e.name
        if (loaded!=identity) {
            unload()
            runtime = when(e) {
                Engine.mini -> Mini(dir)
                Engine.phonon -> openPhonon(dir,lang)
                Engine.pocket -> openPocket(dir,temp,steps)
                else -> {
                    AssetManager.installBundledVoiceStyles(c,e.name)
                    check(SupertonicTTS.initialize(File(dir,"onnx").path,c.applicationInfo.nativeLibraryDir+"/libonnxruntime.so"))
                    null
                }
            }
            loaded = identity
        }
        SupertonicTTS.setCancelled(false)
        val hz = if(e.supertonic) SupertonicTTS.getAudioSampleRate() else 24000
        start(hz)
        LexiconManager.load(c)
        val planner = SupertonicTTS.planText(text,lang,p.getString("$key.profile",p.getString("narration_profile","natural")) ?: "natural",PunctuationSettings.read(p))
        val normalizer = TextNormalizer()
        val assembly = AdaptivePauseAssembler()
        val neuralSpeed = if(e.supertonic) speed.coerceAtMost(1.4f) else 1f
        val effects = if ((speed!=neuralSpeed || pitch!=100) && Engine.pocket.installed())
            NativeSpeechEffects(hz,(speed/neuralSpeed*100).toInt(),pitch) else null
        var produced = false
        fun output(data: ByteArray): Boolean {
            if (stopped.get()) return false
            if (data.isEmpty()) return true
            produced=true
            if (!write(data)) stopped.set(true)
            return !stopped.get()
        }
        fun pcm(data: FloatArray): Boolean {
            val b = ByteBuffer.allocate(data.size*2).order(ByteOrder.LITTLE_ENDIAN)
            data.forEach { b.putShort((it.coerceIn(-1f,1f)*32767).toInt().toShort()) }
            return output(b.array())
        }
        var pause = 0
        fun emit(samples: FloatArray): Boolean {
            if (stopped.get()) return false
            if (pause>0) {
                val silence = FloatArray(pause*24)
                pause=0
                if(!pcm(effects?.process(silence) ?: silence)) return false
            }
            return pcm(effects?.process(samples) ?: samples)
        }
        try {
            for (part in planner) {
                if (stopped.get()) break
                val line = if (e.supertonic) part.text else LexiconManager.apply(part.text)
                if(line.isBlank()) continue
                when(val rt = runtime) {
                    is Mini -> rt.speak(lang,voice,line,::emit)
                    is PhononTTS -> {
                        rt.setLanguage(lang)
                        rt.setVoice(voice)
                        rt.setTemperature(temp)
                        rt.speak(line,::emit)
                    }
                    is NativePocketTts -> check(rt.synthesize(line,voice,object : NativePocketTts.AudioSink {
                        override fun onAudio(samples: FloatArray) = emit(samples)
                    }) || stopped.get())
                    else -> {
                        val styles = File(dir,"voice_styles")
                        val second = p.getString("$key.mix",null)
                        val base = File(styles,voice).path
                        val style = if(second!=null && second in e.voices(c,lang))
                            "$base;${File(styles,second).path};${p.getFloat("$key.alpha",0.5f)}" else base
                        val resolved = ExpressiveStyleResolver.resolve(line,style)
                        val normalized = normalizer.normalize(resolved.text,lang,p.getBoolean("is_advanced_normalization",false))
                        val data = checkNotNull(SupertonicTTS.generateAudio(normalized,lang,resolved.stylePath,neuralSpeed,
                            0f,steps,p.getFloat("$key.gain",2.5f),null,p.getInt("$key.sibilance",p.getInt("sibilance_reduction_mode",1))))
                        val audio = assembly.append(data,hz,neuralSpeed,part.pauseMs)
                        if(effects==null) output(audio) else {
                            val raw = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN)
                            pcm(effects.process(FloatArray(audio.size/2){raw.short/32768f}))
                        }
                    }
                }
                pause = part.pauseMs.coerceIn(0,2000)
            }
            if(!stopped.get()) effects?.let { pcm(it.finish()) }
            check(produced || stopped.get()) { "No audio returned" }
        } finally { effects?.close() }
    }
}

class Preview {
    private var cancel = AtomicBoolean()
    fun stop() { cancel.set(true) }
    fun play(c: Context, e: Engine, lang: String, text: String, result: (String)->Unit) {
        stop()
        val token = AtomicBoolean()
        cancel=token
        kotlin.concurrent.thread {
            var track: AudioTrack? = null
            var frames=0L
            val message = runCatching {
                Speech.render(c.applicationContext,e,lang,text,token,start={ hz ->
                    val size = AudioTrack.getMinBufferSize(hz,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)
                    track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(hz).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(size*2).build()
                    track.play()
                }) { data ->
                    var at=0
                    while(at<data.size && !token.get()) {
                        val n=track!!.write(data,at,minOf(4096,data.size-at))
                        check(n>0)
                        at+=n
                    }
                    frames+=at/2
                    !token.get()
                }
                while(!token.get() && (track?.playbackHeadPosition ?: 0)<frames) Thread.sleep(20)
                "Preview finished"
            }.getOrElse { it.message ?: "Synthesis failed" }
            track?.release()
            Handler(Looper.getMainLooper()).post { if(!token.get()) result(message) }
        }
    }
}
