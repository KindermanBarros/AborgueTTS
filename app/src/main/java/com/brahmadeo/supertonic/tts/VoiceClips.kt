package com.brahmadeo.supertonic.tts

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.net.Uri
import com.brahmadeo.supertonic.tts.utils.WavUtils
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

private const val RATE = 24000
private const val MAX = RATE * 15

fun checkedClip(samples: FloatArray): FloatArray {
    require(samples.size in RATE*3..MAX) { "Choose 3 to 15 seconds of speech" }
    require(samples.count { abs(it)>0.01f } > RATE/10) { "Too quiet. Move closer and try again." }
    require(samples.count { abs(it)>=0.999f } < samples.size/50) { "Clipped audio. Move farther away." }
    return samples
}

@SuppressLint("MissingPermission")
fun recordClip(stop: AtomicBoolean): FloatArray {
    val channel = AudioFormat.CHANNEL_IN_MONO
    val format = AudioFormat.ENCODING_PCM_16BIT
    val size = AudioRecord.getMinBufferSize(RATE,channel,format)
    require(size>0) { "Microphone does not support 24 kHz. Import a clip instead." }
    val recorder = AudioRecord(MediaRecorder.AudioSource.MIC,RATE,channel,format,maxOf(size*2,8192))
    try {
        val data = ShortArray(MAX)
        recorder.startRecording()
        check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING)
        var n=0
        while(n<MAX && !stop.get()) {
            val read = recorder.read(data,n,minOf(1024,MAX-n))
            check(read>0) { "Microphone unavailable" }
            n+=read
        }
        return checkedClip(FloatArray(n){ data[it]/32768f })
    } finally { recorder.release() }
}

fun Context.decodeClip(uri: Uri): FloatArray {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(this,uri,null)
        val index = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
        } ?: error("Choose a supported audio file")
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            decoder.configure(format,null,null,0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var ended=false
            val mono = FloatArray(192000*15)
            var n=0
            var rate=0
            val deadline=android.os.SystemClock.elapsedRealtime()+20000
            while(true) {
                check(android.os.SystemClock.elapsedRealtime()<deadline) { "Could not decode clip" }
                if(!ended) {
                    val input=decoder.dequeueInputBuffer(10000)
                    if(input>=0) {
                        val count=extractor.readSampleData(decoder.getInputBuffer(input)!!,0)
                        ended=count<0
                        decoder.queueInputBuffer(input,0,maxOf(0,count),maxOf(0L,extractor.sampleTime),
                            if(ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if(!ended) extractor.advance()
                    }
                }
                val output=decoder.dequeueOutputBuffer(info,10000)
                if(output<0) continue
                if(info.size>0) {
                    val f=decoder.getOutputFormat(output)
                    val channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    require(rate in 8000..192000 && channels in 1..8)
                    val encoding=if(f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                    require(encoding==AudioFormat.ENCODING_PCM_16BIT || encoding==AudioFormat.ENCODING_PCM_FLOAT)
                    val floats=encoding==AudioFormat.ENCODING_PCM_FLOAT
                    val bytes=decoder.getOutputBuffer(output)!!.order(ByteOrder.LITTLE_ENDIAN)
                    repeat(info.size / channels / (if(floats) 4 else 2)) {
                        require(n<rate*15) { "Trim the clip to 15 seconds or less" }
                        var sum=0f
                        repeat(channels) { sum+=if(floats) bytes.float else bytes.short/32768f }
                        mono[n++]=sum/channels
                    }
                }
                decoder.releaseOutputBuffer(output,false)
                if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            require(n>0)
            return checkedClip(FloatArray((n.toLong()*RATE/rate).toInt()) { i ->
                val x=i.toDouble()*rate/RATE
                val j=x.toInt()
                mono[j]+(mono[minOf(n-1,j+1)]-mono[j])*(x-j).toFloat()
            })
        } finally { decoder.release() }
    } finally { extractor.release() }
}

fun Context.saveClone(e: Engine, lang: String, name: String, text: String, pcm: FloatArray): String = synchronized(Speech) {
    require(e.clones(this,lang))
    require(name.matches(Regex("[\\p{L}0-9 _-]{1,40}"))) { "Use letters, numbers, spaces, _ or -" }
    checkedClip(pcm)
    Speech.unload()
    val root=e.dir(this,lang)
    val mini=e==Engine.mini
    val dir=File(root,if(mini) "clones/$lang" else "voices").apply { mkdirs() }
    val id="My - $name"
    val file=File(dir,if(mini) "$id.mtv" else "$id.wav")
    require(!file.exists()) { "That name is already taken" }
    val temp=File(dir,".pending")
    try {
        if(mini) {
            require(text.isNotBlank())
            Mini(root).use { it.create(lang,pcm,text,temp) }
            File(dir,"$id.txt").writeText(text)
        } else {
            val data=ByteBuffer.allocate(pcm.size*2).order(ByteOrder.LITTLE_ENDIAN)
            pcm.forEach { data.putShort((it.coerceIn(-1f,1f)*32767).toInt().toShort()) }
            WavUtils.saveWav(temp,data.array(),RATE)
        }
        check(temp.renameTo(file))
    } finally {
        temp.delete()
        if(mini && !file.exists()) File(dir,"$id.txt").delete()
    }
    if(mini) id else file.name
}

fun Context.removeClone(e: Engine,lang: String,id: String) = synchronized(Speech) {
    require(e.clones(this,lang) && id.startsWith("My - ") && id in e.voices(this,lang))
    Speech.unload()
    val root=e.dir(this,lang)
    if(e==Engine.mini) {
        check(File(root,"clones/$lang/$id.mtv").delete())
        File(root,"clones/$lang/$id.txt").delete()
    } else {
        check(File(root,"voices/$id").delete())
        File(root,"voices/.cache").deleteRecursively()
    }
    settings.edit().remove("$e.$lang.voice").apply()
}
