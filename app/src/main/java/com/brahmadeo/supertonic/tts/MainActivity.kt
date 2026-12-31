package com.brahmadeo.supertonic.tts

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.brahmadeo.supertonic.tts.ui.theme.SupertonicTheme
import com.brahmadeo.supertonic.tts.utils.*
import kotlinx.coroutines.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val preview = Preview()
    private var recording = AtomicBoolean()
    override fun onStop() {
        recording.set(true)
        preview.stop()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SupertonicTheme { Studio() } }
    }

    @Composable private fun Studio() {
        var lang by rememberSaveable { mutableStateOf(language(settings.getString("selected_lang","en")) ?: "en") }
        var engine by rememberSaveable { mutableStateOf(active(lang)) }
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var status by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var recordingNow by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf("") }
        var revision by remember { mutableIntStateOf(0) }
        val key = "$engine.$lang"
        val ready = remember(key,revision) { engine.ready(this,lang) }
        val voices = remember(key,revision) { if(ready) engine.voices(this,lang) else emptyList() }
        val selected = remember(key,revision) { if(voices.isEmpty()) "" else voice(engine,lang) }
        val current = remember(lang,revision) { active(lang) }
        val isActive = current==engine && ready
        var sample by rememberSaveable(lang) { mutableStateOf(if(lang=="pt")
            "Ela respirou fundo… “Você ouviu isso?” A chuva parou, e a cidade ficou em silêncio."
            else "She took a breath… “Did you hear that?” The rain stopped, and the city fell silent.") }
        var clip by remember(key) { mutableStateOf<FloatArray?>(null) }
        var consent by remember(key) { mutableStateOf(false) }
        var name by remember(key) { mutableStateOf("") }
        var transcript by remember(key) { mutableStateOf("") }
        var cloning by remember(key) { mutableStateOf(false) }
        fun resetClip() {
            clip?.fill(0f)
            clip=null
            name=""
            transcript=""
            consent=false
            cloning=false
        }
        fun runTask(message: String, work: suspend () -> String) {
            if(busy) return
            preview.stop()
            busy=true
            status=message
            lifecycleScope.launch {
                try { status=work() }
                catch(x: CancellationException) { throw x }
                catch(x: Throwable) { status=x.message ?: "Operation failed. Check the model files." }
                finally { busy=false; recordingNow=false; revision++ }
            }
        }
        val tokens = remember { HuggingFaceToken(applicationContext) }
        var savedToken by remember { mutableStateOf(tokens.exists()) }
        var editToken by remember { mutableStateOf(false) }
        if (editToken) {
            var input by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest={ editToken=false },
                title={ Text("Hugging Face token") },
                text={
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Aborgue encrypts your read token on this device and reuses it for restricted models.")
                        OutlinedTextField(input, { input=it.trim() }, singleLine=true,
                            label={ Text(if(savedToken) "New read token" else "Read token") },
                            visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType=androidx.compose.ui.text.input.KeyboardType.Password))
                        if(savedToken) TextButton({
                            editToken=false
                            runTask("Removing token…") {
                                withContext(Dispatchers.IO) { tokens.remove() }
                                savedToken=false
                                "Token removed from this device"
                            }
                        }) { Text("Remove saved token") }
                    }
                },
                confirmButton={ Button({
                    val value=input
                    editToken=false
                    runTask("Saving token…") {
                        withContext(Dispatchers.IO) { tokens.save(value) }
                        savedToken=true
                        "Token saved on this device"
                    }
                },enabled=input.isNotBlank()) { Text("Save") } },
                dismissButton={ TextButton({ editToken=false }) { Text("Cancel") } })
        }
        val pack = rememberLauncherForActivityResult(OpenMultipleDocuments()) { files ->
            if(files.isNotEmpty()) runTask("Checking model files…") {
                withContext(Dispatchers.IO) { importPack(engine,lang,files) }
                tab=1
                "Model installed"
            }
        }
        val audio = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if(uri!=null) runTask("Checking audio…") {
                clip?.fill(0f); clip=null
                clip=withContext(Dispatchers.IO) { decodeClip(uri) }
                "Reference ready"
            }
        }
        val mic = rememberLauncherForActivityResult(RequestPermission()) { allowed ->
            if(!allowed) status="Microphone permission denied. You can import a clip."
            else runTask("Recording • up to 15 seconds") {
                clip?.fill(0f); clip=null
                recording=AtomicBoolean()
                recordingNow=true
                clip=withContext(Dispatchers.IO) { recordClip(recording) }
                "Reference ready"
            }
        }
        fun selectVoice(id: String) {
            preview.stop()
            settings.edit().putString("$key.voice",id).apply()
            revision++
        }
        if(confirm.isNotEmpty()) AlertDialog(onDismissRequest={confirm=""},title={Text("Remove $confirm?")},
            text={Text(if(confirm=="model") "This removes the entire pack and all its saved voices, including other languages in this pack." else "The saved voice will be permanently removed.")},
            dismissButton={ TextButton({confirm=""}) { Text("Cancel") } },
            confirmButton={ TextButton({
                val model=confirm=="model"
                confirm=""
                runTask("Removing…") {
                    withContext(Dispatchers.IO) {
                        synchronized(Speech) {
                            Speech.unload()
                            if(model) {
                                check(engine.dir(this@MainActivity,lang).deleteRecursively())
                                if(engine.supertonic) AssetManager.clearModelPreferences(settings,engine.name)
                            } else removeClone(engine,lang,selected)
                        }
                    }
                    if(model) tab=0
                    resetClip()
                    "Removed"
                }
            }) { Text("Remove") } })
        Scaffold(bottomBar={
            NavigationBar {
                listOf("Setup","Test","Tune").forEachIndexed { i, label ->
                    NavigationBarItem(selected=tab==i,enabled=!busy && (i==0 || ready),
                        onClick={preview.stop(); tab=i; status=""; resetClip()},
                        icon={ Icon(listOf(Icons.Default.Settings,Icons.Default.PlayArrow,Icons.Default.Tune)[i],null) },
                        label={Text(label)})
                }
            }
        }) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal=20.dp)) {
                Spacer(Modifier.height(16.dp))
                Text("Aborgue",style=MaterialTheme.typography.headlineMedium)
                Text(if(current.ready(this@MainActivity,lang)) "Android • ${current.title} · ${lang.uppercase()}" else "Set up an offline voice",
                    color=MaterialTheme.colorScheme.primary)
                if(status.isNotBlank()) Text(status,style=MaterialTheme.typography.bodyMedium, maxLines=3)
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(recordingNow) Button({recording.set(true)}) { Text("Finish recording") }
                key(tab,key) {
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical=16.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        if(tab==0) {
                            Choice("Language",lang,languages,!busy,{ Locale.forLanguageTag(it).displayLanguage }) {
                                preview.stop(); lang=it; engine=active(it); status=""
                            }
                            val models=Engine.entries.filter { lang in it.codes && it.installed() }
                            models.forEach { e ->
                                val done=remember(e,lang,revision) { e.ready(this@MainActivity,lang) }
                                Card(onClick={engine=e; status=""}, enabled=!busy,modifier=Modifier.fillMaxWidth(),
                                    colors=CardDefaults.cardColors(containerColor=if(e==engine) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                                    Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(e.title,style=MaterialTheme.typography.titleMedium)
                                            Text(if(done) "Installed" else if(e.supertonic || e.source(lang)!=null) "Download" else "Import model",
                                                style=MaterialTheme.typography.bodySmall)
                                        }
                                        if(e==engine) Icon(Icons.Default.Check,null)
                                    }
                                }
                            }
                            if(models.isEmpty()) Text("No compatible engine in this build.")
                            else if(ready) {
                                Button({ tab=1 },enabled=!busy) { Text("Test ${engine.title}") }
                                TextButton({confirm="model"},enabled=!busy) { Text("Remove model") }
                            } else if(engine.supertonic) {
                                Button({ runTask("Starting download…") {
                                    val progress: (String,Float,Long,Long)->Unit = { file,percent,_,_ ->
                                        runOnUiThread { if(busy) status="$file · ${(percent*100).toInt()}%" }
                                    }
                                    when(engine) {
                                        Engine.v1 -> AssetManager.downloadV1(this@MainActivity,progress)
                                        Engine.v2 -> AssetManager.downloadV2(this@MainActivity,progress)
                                        else -> AssetManager.downloadV3(this@MainActivity,progress)
                                    }
                                    AssetManager.installBundledVoiceStyles(this@MainActivity,engine.name)
                                    tab=1
                                    "Model installed"
                                } },enabled=!busy) { Text("Download ${engine.title}") }
                            } else {
                                val source = remember(key) { engine.source(lang) }
                                if(source?.gated == true) {
                                    Text("Accept the model terms on Hugging Face. " +
                                        if(savedToken) "Your saved token will be used." else "Add a read token once for all restricted models.")
                                    TextButton({ startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(source.page))) },enabled=!busy) {
                                        Text("Open model terms")
                                    }
                                    if(!savedToken) Button({ editToken=true },enabled=!busy) { Text("Add Hugging Face token") }
                                }
                                if(source!=null) {
                                    Button({
                                        runTask("Starting download…") {
                                            withContext(Dispatchers.IO) {
                                                val credential=if(source.gated) tokens.read() else ""
                                                val job=currentCoroutineContext().job
                                                importPack(engine,lang,source=source,token=credential) { message ->
                                                    job.ensureActive()
                                                    runOnUiThread { if(busy) status=message }
                                                }
                                            }
                                            tab=1
                                            "Model installed"
                                        }
                                    },enabled=!busy && (!source.gated || savedToken)) {
                                        Text("Download ${engine.title}")
                                    }
                                } else Text("No official download for this language. Import a compatible Pocket ZIP.")
                                TextButton({pack.launch(arrayOf("*/*"))},enabled=!busy) { Text("Import local files") }
                            }
                            if(savedToken) TextButton({ editToken=true },enabled=!busy) { Text("Manage Hugging Face token") }
                            OutlinedButton({runCatching { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                                .onFailure { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }},enabled=!busy) { Text("Android TTS settings") }
                        } else if(ready) {
                            Text("${engine.title} · ${lang.uppercase()}",style=MaterialTheme.typography.titleLarge)
                            if(tab==1) {
                                if(!cloning) {
                                    if(voices.isNotEmpty()) Choice("Voice",selected,voices,!busy,{it.substringBeforeLast('.')},::selectVoice)
                                    if(engine.clones(this@MainActivity,lang)) {
                                        OutlinedButton({ preview.stop(); cloning=true },enabled=!busy) { Text("Create a voice") }
                                        if(selected.startsWith("My - ")) TextButton({confirm="voice"},enabled=!busy) { Text("Delete voice") }
                                    } else if(engine==Engine.mini) Text("This pack includes stock voices only. Add the Mini encoder to enable cloning.")
                                } else {
                                    Text("Use 5–8 seconds of one speaker in a quiet room. Everything stays on this phone.")
                                    if(isActive) Text("Saving selects this voice for apps using Aborgue in ${lang.uppercase()}.")
                                    Text(if(engine==Engine.mini) "Aborgue saves a voice file and transcript." else "Pocket stores a private WAV reference for synthesis.")
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Checkbox(consent,{ consent=it },enabled=!busy)
                                        Text("This is my voice or I have permission to use it.")
                                    }
                                    Row {
                                        TextButton({audio.launch(arrayOf("audio/*"))},enabled=consent && !busy) { Text("Import clip") }
                                        TextButton({mic.launch(Manifest.permission.RECORD_AUDIO)},enabled=consent && !busy) { Text("Record") }
                                    }
                                    clip?.let { data ->
                                        Text("Reference · %.1f s".format(data.size/24000f))
                                        OutlinedTextField(name,{name=it.take(40)},label={Text("Voice name")},enabled=!busy)
                                        if(engine==Engine.mini) OutlinedTextField(transcript,{ transcript=it.take(600) },
                                            label={Text("Exact words in the clip")},enabled=!busy)
                                        Button({ runTask("Preparing voice…") {
                                            val id=withContext(Dispatchers.IO) { saveClone(engine,lang,name.trim(),transcript.trim(),data) }
                                            selectVoice(id)
                                            resetClip()
                                            "Voice saved. Test it below."
                                        } },enabled=consent && name.isNotBlank() && (engine!=Engine.mini || transcript.isNotBlank()) && !busy) { Text("Save and select") }
                                    }
                                    TextButton({resetClip()},enabled=!busy) { Text("Cancel") }
                                }
                            } else Tuning(engine,lang,voices)
                            if(!cloning && voices.isNotEmpty()) {
                                OutlinedTextField(sample,{sample=it.take(1200)},label={Text("Test phrase")},minLines=3,modifier=Modifier.fillMaxWidth())
                                Row {
                                    Button({status="Playing…"; preview.play(this@MainActivity,engine,lang,sample){status=it}},
                                        enabled=sample.isNotBlank() && !busy) { Text("Play") }
                                    TextButton({ preview.stop(); status="" }) { Text("Stop") }
                                }
                                if(!isActive || settings.getString("selected_lang","en")!=lang) OutlinedButton({
                                    settings.edit().putString("active.$lang",engine.name).putString("selected_lang",lang).apply()
                                    revision++; status="Saved for ${lang.uppercase()}"
                                }) { Text("Use for ${lang.uppercase()}") }
                                else Text("Active for ${lang.uppercase()}. Changes apply to new requests.")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Choice(label: String,value: String,items: List<String>,enabled: Boolean=true,
    display: (String)->String={it}, choose: (String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({open=true},enabled=enabled,modifier=Modifier.fillMaxWidth()) {
            Text("$label · ${display(value)}")
            Icon(Icons.Default.ArrowDropDown,null)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=360.dp)) {
            items.forEach { entry ->
                DropdownMenuItem(text={Text(display(entry))},onClick={ open=false; choose(entry) })
            }
        }
    }
}

@Composable private fun Level(label: String,initial: Float,range: ClosedFloatingPointRange<Float>,
    integral: Boolean=false,save: (Float)->Unit) {
    var value by remember { mutableFloatStateOf(initial.coerceIn(range)) }
    Text("$label · "+if(integral) value.roundToInt().toString() else "%.2f".format(value))
    Slider(value,{value=it},valueRange=range,onValueChangeFinished={ save(value) })
}

@Composable private fun MainActivity.Tuning(e: Engine,lang: String,voices: List<String>) {
    val p=settings
    val prefix="$e.$lang"
    Level("Speed",p.getFloat("$prefix.speed",1f),0.5f..(if(Engine.pocket.installed()) 3f else 1.4f)) {
        p.edit().putFloat("$prefix.speed",it).apply()
    }
    if(e.supertonic || e==Engine.pocket) {
        val old=if(e.supertonic) p.getInt("diffusion_steps",8) else 1
        Level(if(e.supertonic) "Diffusion steps" else "Flow steps",p.getInt("$prefix.steps",old).toFloat(),1f..10f,true) {
            p.edit().putInt("$prefix.steps",it.roundToInt()).apply()
        }
    }
    if(e==Engine.phonon || e==Engine.pocket) {
        Level("Temperature",p.getFloat("$prefix.temperature",0.3f),0f..1f) {
            p.edit().putFloat("$prefix.temperature",it).apply()
        }
    }
    if(e.supertonic) {
        Level("Gain",p.getFloat("$prefix.gain",2.5f),0.5f..3f) { p.edit().putFloat("$prefix.gain",it).apply() }
        Level("Sibilance reduction",p.getInt("$prefix.sibilance",p.getInt("sibilance_reduction_mode",1)).toFloat(),0f..2f,true) {
            p.edit().putInt("$prefix.sibilance",it.roundToInt()).apply()
        }
        var second by remember { mutableStateOf(p.getString("$prefix.mix",null)?.takeIf { it in voices } ?: "Off") }
        Choice("Blend with",second,listOf("Off")+voices) {
            second=it
            p.edit().putString("$prefix.mix",it.takeUnless { v -> v=="Off" }).apply()
        }
        if(second!="Off") Level("Blend",p.getFloat("$prefix.alpha",0.5f),0f..1f) {
            p.edit().putFloat("$prefix.alpha",it).apply()
        }
        var advanced by remember { mutableStateOf(p.getBoolean("is_advanced_normalization",false)) }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(advanced,{advanced=it; p.edit().putBoolean("is_advanced_normalization",it).apply()})
            Text("Advanced normalization · all Supertonic models")
        }
    }
    var profile by remember { mutableStateOf(p.getString("$prefix.profile",p.getString("narration_profile","natural")) ?: "natural") }
    Choice("Pauses",profile,listOf("compact","natural","audiobook","custom")) {
        profile=it
        p.edit().putString("$prefix.profile",it).apply()
    }
    if(profile=="custom") {
        Text("Shared pause lengths in milliseconds")
        PunctuationSettings.read(p).forEach { (boundary,delay) ->
            key(boundary) {
                Level(boundary,delay.toFloat(),0f..2000f,true) {
                    p.edit().putInt("punctuation_pause_$boundary",it.roundToInt()).apply()
                }
            }
        }
    }
    OutlinedButton({startActivity(Intent(this,LexiconActivity::class.java))}) { Text("Pronunciation dictionary") }
}
