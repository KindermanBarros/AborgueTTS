package com.brahmadeo.supertonic.tts

import android.content.Context
import android.net.Uri
import com.brahmadeo.supertonic.tts.utils.AssetManager
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream
import org.json.JSONObject

val Context.settings get() = getSharedPreferences("SupertonicPrefs", Context.MODE_PRIVATE)
val languages = (AssetManager.V3_LANGUAGES - "na" + setOf("zh","no","fi")).sorted()
fun language(code: String?): String? {
    val base = code?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_')
    return languages.find { it == base || Locale.forLanguageTag(it).isO3Language == base }
}

enum class Engine(val title: String, val codes: Set<String>, val lib: String = "", val url: String = "") {
    v3("Supertonic 3", AssetManager.V3_LANGUAGES),
    v2("Supertonic 2", AssetManager.V2_LANGUAGES),
    v1("Supertonic 1", AssetManager.V1_LANGUAGES),
    mini("NeuTTS Mini 1", setOf("en","pt","de","fr","it","es","ko","zh","ja"), "neutts",
        "https://huggingface.co/neuphonic/neutts-mini-1"),
    phonon("Gradium Phonon", setOf("en","fr","de","es","pt","ar","nl","fi","hi","it","ja","ko","no","pl","sv"), "ptts_ffi",
        "https://gradium.ai/phonon"),
    pocket("Pocket TTS", setOf("en","pt","fr","de","it","es","pl","nl"), "pockettts_jni",
        "https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine#language-packs");

    val supertonic get() = lib.isEmpty()
    private val supported by lazy {
        supertonic || (android.os.Process.is64Bit() && runCatching { System.loadLibrary(lib) }.isSuccess)
    }
    fun installed() = supported
    fun dir(c: Context, lang: String) = if (supertonic) File(c.filesDir, name)
        else if (this == phonon) {
            val legacy = File(c.noBackupFilesDir,name)
            val marker = File(legacy,".languages")
            if (marker.isFile && lang in marker.readLines()) legacy else File(c.noBackupFilesDir,"phonon-$lang")
        } else File(c.noBackupFilesDir, if (this == pocket) "pocket-$lang" else name)
    fun ready(c: Context, lang: String): Boolean {
        if (lang !in codes) return false
        if (supertonic) return AssetManager.isVersionReady(c, name)
        val folder = dir(c,lang)
        return File(folder,".languages").let { it.isFile && lang in it.readLines() } && installed()
    }
    fun clones(c: Context, lang: String) = ready(c,lang) &&
        (this == pocket || this == mini && File(dir(c,lang), encoder).isFile)
    fun voices(c: Context, lang: String): List<String> {
        val root = dir(c,lang)
        return when (this) {
            mini -> File(root,"mini-voices/voices.json").json().let { data ->
                data.keys().asSequence().filter { key ->
                    val v = data.getJSONObject(key)
                    v.getString("language")==lang && !v.has("replaced_by")
                }.toList() + File(root,"clones/$lang").listFiles().orEmpty().filter { it.extension=="mtv" }.map { it.nameWithoutExtension }
            }
            phonon -> File(root,".voices").readLines()
            else -> File(root, if(supertonic) "voice_styles" else "voices").listFiles().orEmpty()
                .filter { it.extension == (if(supertonic) "json" else "wav") && it.isFile }.map { it.name }
        }.sorted()
    }
}
const val encoder = "neutts-voice-encoder-q8_0.gguf"
fun File.json() = JSONObject(readText())
fun Context.active(lang: String): Engine {
    val preferred = settings.getString("active.$lang", AssetManager.preferredEngine(settings,lang))
    return Engine.entries.find { it.name == preferred && it.ready(this,lang) }
        ?: Engine.entries.find { it.ready(this,lang) } ?: Engine.v3
}
fun Context.voice(e: Engine, lang: String): String {
    val options = e.voices(this,lang)
    val old = if(e.supertonic) settings.getString("selected_voice", "F1_Expressive_PTBR.json") else "default"
    return settings.getString("$e.$lang.voice", old)?.takeIf { it in options }
        ?: options.firstOrNull() ?: error("Add a voice first")
}

fun safeEntry(path: String): Boolean = path.length in 1..240 && path.split('/').all {
    it.isNotBlank() && it != "." && it != ".." && !it.contains('\\') && !it.startsWith(".") && !it.contains('\u0000')
}

internal fun Context.importPack(e: Engine, lang: String, files: List<Uri> = emptyList(),
    source: ModelSource? = null, token: String = "", progress: (String) -> Unit = {}) {
    require(!e.supertonic && e.installed())
    val target = e.dir(this,lang)
    require(!target.exists()) { "Remove the old pack first" }
    val stage = File(noBackupFilesDir,"stage-${java.util.UUID.randomUUID()}")
    check(stage.mkdir())
    try {
        var total = 0L
        var count = 0
        val buf = ByteArray(65536)
        fun copy(path: String, input: java.io.InputStream) {
            require(safeEntry(path) && path.substringBefore('/') !in setOf("clones","mini-voices","neutts-data"))
            val f = File(stage,path)
            f.parentFile!!.mkdirs()
            check(f.createNewFile()) { "Duplicate entry $path" }
            f.outputStream().use { out ->
                while (true) {
                    val n = input.read(buf)
                    if (n<0) break
                    total += n
                    require(total <= 1500000000L) { "Pack exceeds 1.5 GB" }
                    out.write(buf,0,n)
                }
            }
        }
        fun unpackZip(input: java.io.InputStream) {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val item = zip.nextEntry ?: break
                    require(++count <= 512)
                    if (!item.isDirectory) copy(item.name,zip)
                }
            }
        }
        if (source != null) {
            for ((path,address) in source.files) {
                progress("Downloading $path…")
                fetchModelFile(address,token,{ bytes,size ->
                    val amount = if (size > 0) "${bytes*100/size}%" else "${bytes/1048576} MB"
                    progress("$path · $amount")
                }) { input ->
                    if (e == Engine.pocket) unpackZip(input) else copy(path,input)
                }
            }
            progress("Checking model…")
        } else if (files.size == 1) {
            checkNotNull(contentResolver.openInputStream(files.single())).buffered().use { unpackZip(it) }
        } else {
            require(files.size in 2..512)
            require(e!=Engine.pocket) { "Choose one Pocket ZIP" }
            for(uri in files) {
                val column = android.provider.OpenableColumns.DISPLAY_NAME
                val name = requireNotNull(contentResolver.query(uri,arrayOf(column),null,null,null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                })
                require('/' !in name && safeEntry(name))
                val path = if (e==Engine.phonon && name.endsWith(".safetensors") &&
                    name !in listOf("default-voice.safetensors","model.safetensors")) "voices/$name" else name
                checkNotNull(contentResolver.openInputStream(uri)).use { copy(path,it) }
            }
        }
        fun needed(path: String) = File(stage,path).also {
            require(it.isFile && it.length()>0) { "Missing $path in model pack" }
            if(it.extension=="json") require(it.length()<4000000)
        }
        synchronized(Speech) {
            Speech.unload()
            val supported = when(e) {
                Engine.mini -> {
                    needed("neutts-backbone-q8_0.gguf")
                    needed("neutts-decoder-q8_0.gguf")
                    fun unpack(path: String) {
                        val children = assets.list(path).orEmpty()
                        if (children.isEmpty()) assets.open(path).use { src ->
                            File(stage,path).apply { parentFile!!.mkdirs() }.outputStream().use { src.copyTo(it) }
                        } else children.forEach { unpack("$path/$it") }
                    }
                    unpack("mini-voices")
                    unpack("neutts-data")
                    Mini(stage).use { mini -> e.codes.filter { mini.supports(it) } }
                }
                Engine.phonon -> {
                    needed("tokenizer.json")
                    val list = needed("config.json").json().optJSONArray("languages")
                    openPhonon(stage,lang).use { tts ->
                        require(tts.voices.isNotEmpty()) { "Include the voice files" }
                        File(stage,".voices").writeText(tts.voices.joinToString("\n"))
                        if(list==null || list.length()==0) listOf(lang) else (0 until list.length()).map { list.getString(it) }
                    }
                }
                Engine.pocket -> {
                    val meta = needed("manifest.json").json()
                    require(language(meta.getString("languageTag"))==lang) { "Select the pack language first" }
                    require(meta.getString("precision") in listOf("fp32","int8"))
                    needed("models/tokenizer.model")
                    needed("models/mimi_encoder.onnx")
                    needed("models/text_conditioner.onnx")
                    for (model in listOf("flow_lm_main","flow_lm_flow","mimi_decoder"))
                        if (!File(stage,"models/$model.onnx").isFile) needed("models/${model}_int8.onnx")
                    require(File(stage,"voices").listFiles().orEmpty().any { it.isFile && it.extension=="wav" }) {
                        "Choose a language pack containing a reference WAV"
                    }
                    openPocket(stage,0.3f, 1).close()
                    listOf(lang)
                }
                else -> error("Unsupported model")
            }
            require(lang in supported) { "Pack does not support $lang" }
            File(stage,".languages").writeText(supported.joinToString("\n"))
            check(stage.renameTo(target))
        }
    } finally { stage.deleteRecursively() }
}
