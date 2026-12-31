package com.brahmadeo.supertonic.tts

import java.io.FilterInputStream
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class ModelSource(val page: String, val gated: Boolean, val files: Map<String, String>)

internal fun Engine.source(lang: String): ModelSource? {
    if (lang !in codes || supertonic) return null
    if (this == Engine.pocket) {
        val pack = mapOf("en" to "english", "de" to "german", "es" to "spanish",
            "it" to "italian", "pt" to "portuguese", "pl" to "polish-6L")[lang] ?: return null
        val version = if (lang == "pl") "v0.5.11" else "v0.5.5"
        val name = "PocketTTS-$pack-FP32.zip"
        return ModelSource(url, false, mapOf(name to
            "${url.substringBefore('#')}/releases/download/$version/$name"))
    }
    val repo = when {
        this == Engine.mini -> url
        lang == "en" -> "https://huggingface.co/gradium/phonon-31m-en"
        else -> "https://huggingface.co/gradium/phonon-40m-$lang"
    }
    val names = if (this == Engine.mini) {
        listOf("neutts-backbone-q8_0.gguf", "neutts-decoder-q8_0.gguf", encoder) +
            listOf("COPYING","char.bin","left-id.def","matrix.bin","pos-id.def","rewrite.def",
                "right-id.def","sys.dic","unk.dic").map { "japanese/$it" }
    } else listOf("config.json", "tokenizer.json", "default-voice.safetensors", "model.q8.gguf")
    return ModelSource(repo, this == Engine.mini || lang != "en",
        names.associateWith { "$repo/resolve/main/$it" })
}

internal fun fetchModelFile(address: String, token: String, progress: (Long,Long) -> Unit,
                            consume: (InputStream) -> Unit) {
    var url = URL(address)
    repeat(8) {
        require(url.protocol == "https")
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (token.isNotBlank() && url.host == "huggingface.co" && url.port in listOf(-1,443))
                connection.setRequestProperty("Authorization", "Bearer $token")
            when (val code = connection.responseCode) {
                301,302,303,307,308 -> {
                    url = URL(url, requireNotNull(connection.getHeaderField("Location")))
                    return@repeat
                }
                401,403 -> error("Access denied. Check model access and your Hugging Face read token.")
                200 -> Unit
                else -> error("Model download failed (HTTP $code). Try again later.")
            }
            val size = connection.contentLengthLong
            var bytes = 0L
            var next = 0L
            connection.inputStream.use { stream ->
                val tracked = object : FilterInputStream(stream) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b,off,len)
                        if (n > 0) bytes += n
                        if (bytes >= next) {
                            progress(bytes,size)
                            next = bytes + 1024 * 1024
                        }
                        return n
                    }
                }
                consume(tracked.buffered(65536))
            }
            return
        } finally {
            connection.disconnect()
        }
    }
    error("Too many download redirects")
}
