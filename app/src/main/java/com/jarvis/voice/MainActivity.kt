package com.jarvis.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Volume2
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import android.util.Base64

private val Background = Color(0xFF050B14)
private val SurfaceA = Color(0xFF0D1928)
private val SurfaceB = Color(0xFF12243A)
private val Cyan = Color(0xFF55E6F5)
private val CyanDim = Color(0xFF1C7185)
private val TextMain = Color(0xFFEAF7FC)
private val TextMuted = Color(0xFF8DA8B8)

private data class Attachment(
    val name: String,
    val mime: String,
    val bytes: ByteArray,
    val dataUrl: String
) {
    val sizeLabel: String get() = if (bytes.size >= 1024 * 1024) "%.1f Mo".format(bytes.size / 1048576f) else "${(bytes.size / 1024).coerceAtLeast(1)} Ko"
}
private data class ChatLine(val role: String, val text: String, val attachments: List<Attachment> = emptyList())

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale.FRANCE
        }
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        }
        setContent {
            JarvisScreen(
                onSpeak = { text -> tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-reply") },
                onListen = { onResult -> startListening(onResult) },
                hasMicPermission = {
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                },
                readAttachment = { uri -> readAttachment(uri) }
            )
        }
    }

    private fun readAttachment(uri: Uri): Attachment? {
        return try {
            val resolver = contentResolver
            val name = resolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
            } ?: uri.lastPathSegment ?: "fichier"
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) return null
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            Attachment(name, mime, bytes, "data:$mime;base64,$encoded")
        } catch (_: Exception) { null }
    }

    private fun startListening(onResult: (String) -> Unit) {
        val r = recognizer ?: return
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                onResult(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            }
            override fun onError(error: Int) { onResult("") }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Je vous écoute")
        }
        r.startListening(intent)
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun JarvisScreen(
    onSpeak: (String) -> Unit,
    onListen: ((String) -> Unit) -> Unit,
    hasMicPermission: () -> Boolean,
    readAttachment: (Uri) -> Attachment?
) {
    var messages by remember { mutableStateOf(listOf(ChatLine("assistant", "Bonjour. Je suis opérationnel. Que puis-je faire pour vous ?"))) }
    var input by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(listOf<Attachment>()) }
    var busy by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var voiceReplies by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            listening = true
            onListen { spoken -> listening = false; if (spoken.isNotBlank()) sendJarvis(spoken, emptyList(), true, messages, { messages = it }, { busy = it }, scope, onSpeak) }
        }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val imported = uris.mapNotNull(readAttachment)
        pending = (pending + imported).distinctBy { it.name + it.mime + it.bytes.size }
        notice = if (imported.size < uris.size) "Certains fichiers dépassent 8 Mo ou n'ont pas pu être lus." else "${imported.size} fichier(s) ajouté(s)."
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Background, surface = SurfaceA, onSurface = TextMain)) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1C2D), Background, Color(0xFF050911))))
                .statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Cyan.copy(.25f), SurfaceB))), contentAlignment = Alignment.Center) {
                    Text("J", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("JARVIS", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                    Text("ASSISTANT PERSONNEL  /  ANDROID", color = TextMuted, fontSize = 9.sp, letterSpacing = 1.4.sp)
                }
                Surface(color = Color(0xFF0D2B31), shape = RoundedCornerShape(30.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(.22f))) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).background(if (busy) Color(0xFFFFC46B) else Color(0xFF65E6A4), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(if (busy) "ACTIF" else "EN LIGNE", color = Cyan, fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                }
            }

            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF10283A), Color(0xFF0A1726))))
                .border(1.dp, Cyan.copy(.13f), RoundedCornerShape(22.dp)).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Orb(isActive = busy || listening)
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (busy) "TRAITEMENT EN COURS" else if (listening) "JE VOUS ÉCOUTE" else "SYSTÈME OPÉRATIONNEL", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                    Spacer(Modifier.height(5.dp))
                    Text(if (busy) "Je prépare une réponse…" else if (listening) "Parlez maintenant." else "Prêt à recevoir vos instructions." , color = TextMuted, fontSize = 12.sp)
                }
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Cyan.copy(.65f), modifier = Modifier.size(24.dp))
            }

            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("CONVERSATION", color = TextMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                Spacer(Modifier.weight(1f))
                Text("${messages.size} messages", color = TextMuted, fontSize = 10.sp)
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                items(messages) { line ->
                    MessageBubble(line)
                }
                if (busy) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(15.dp), color = Cyan, strokeWidth = 2.dp)
                        Spacer(Modifier.width(9.dp))
                        Text("JARVIS réfléchit…", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }

            if (notice.isNotBlank()) {
                Text(notice, color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            }
            if (pending.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    pending.forEachIndexed { index, file ->
                        Surface(color = SurfaceB, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(.2f))) {
                            Row(Modifier.widthIn(max = 190.dp).padding(horizontal = 9.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (file.mime.startsWith("image/")) "▧" else "▤", color = Cyan, fontSize = 16.sp)
                                Spacer(Modifier.width(6.dp))
                                Column(Modifier.weight(1f, fill = false)) {
                                    Text(file.name, color = TextMain, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(file.sizeLabel, color = TextMuted, fontSize = 9.sp)
                                }
                                Spacer(Modifier.width(4.dp))
                                IconButton(onClick = { pending = pending.filterIndexed { i, _ -> i != index } }, modifier = Modifier.size(20.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Retirer", tint = TextMuted, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }

            Surface(color = SurfaceA, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(.16f)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { fileLauncher.launch(arrayOf("image/*", "application/pdf", "text/*", "application/*")) }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.AttachFile, contentDescription = "Joindre un fichier", tint = Cyan)
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).heightIn(min = 42.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(color = TextMain, fontSize = 14.sp),
                            cursorBrush = Brush.verticalGradient(listOf(Cyan, Cyan)),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (input.isBlank()) Text("Écrire un message à Jarvis…", color = TextMuted, fontSize = 13.sp)
                                    inner()
                                }
                            }
                        )
                        IconButton(onClick = {
                            if (hasMicPermission()) {
                                listening = true
                                onListen { spoken ->
                                    listening = false
                                    if (spoken.isNotBlank()) sendJarvis(spoken, emptyList(), true, messages, { messages = it }, { busy = it }, scope, onSpeak)
                                }
                            } else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }, modifier = Modifier.size(40.dp).clip(CircleShape).background(SurfaceB)) {
                            Icon(Icons.Default.Mic, contentDescription = "Parler", tint = Cyan)
                        }
                        Spacer(Modifier.width(5.dp))
                        IconButton(
                            onClick = {
                                sendJarvis(input, pending, voiceReplies, messages, { messages = it }, { busy = it }, scope, onSpeak)
                                input = ""
                                pending = emptyList()
                                notice = ""
                            },
                            enabled = (input.isNotBlank() || pending.isNotEmpty()) && !busy,
                            modifier = Modifier.size(42.dp).clip(CircleShape).background(if ((input.isNotBlank() || pending.isNotEmpty()) && !busy) Cyan else Cyan.copy(.2f))
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Envoyer", tint = Background)
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(.06f))
                    Row(Modifier.fillMaxWidth().padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("MODE TEXTE", color = TextMuted, fontSize = 9.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.weight(1f))
                        Icon(if (voiceReplies) Icons.Default.Volume2 else Icons.Default.VolumeOff, contentDescription = null, tint = if (voiceReplies) Cyan else TextMuted, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Réponses vocales", color = TextMuted, fontSize = 10.sp)
                        Spacer(Modifier.width(6.dp))
                        Switch(checked = voiceReplies, onCheckedChange = { voiceReplies = it }, modifier = Modifier.height(26.dp), colors = SwitchDefaults.colors(checkedThumbColor = Background, checkedTrackColor = Cyan, uncheckedThumbColor = TextMuted, uncheckedTrackColor = SurfaceB))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Orb(isActive: Boolean) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(initialValue = .78f, targetValue = 1.12f, animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Cyan.copy(alpha = .08f), radius = size.minDimension * .48f * pulse)
            drawCircle(Cyan.copy(alpha = .18f), radius = size.minDimension * .37f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
            drawCircle(Cyan.copy(alpha = .65f), radius = size.minDimension * .27f)
        }
        Text("J", color = TextMain, fontSize = 25.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun MessageBubble(line: ChatLine) {
    val user = line.role == "user"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        Column(Modifier.widthIn(max = 310.dp), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
            Text(if (user) "VOUS" else "JARVIS", color = if (user) TextMuted else Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp))
            Surface(
                color = if (user) Color(0xFF12364A) else SurfaceA,
                shape = RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp, bottomStart = if (user) 17.dp else 5.dp, bottomEnd = if (user) 5.dp else 17.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, if (user) Cyan.copy(.15f) else Color.White.copy(.06f))
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    if (line.text.isNotBlank()) Text(line.text, color = TextMain, fontSize = 13.sp, lineHeight = 19.sp)
                    line.attachments.forEach { file ->
                        Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(.16f)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (file.mime.startsWith("image/")) "▧" else "▤", color = Cyan, fontSize = 16.sp)
                            Spacer(Modifier.width(7.dp))
                            Column {
                                Text(file.name, color = TextMain, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${file.mime} · ${file.sizeLabel}", color = TextMuted, fontSize = 9.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun sendJarvis(
    prompt: String,
    attachments: List<Attachment>,
    speakReply: Boolean,
    currentMessages: List<ChatLine>,
    updateMessages: (List<ChatLine>) -> Unit,
    updateBusy: (Boolean) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    onSpeak: (String) -> Unit
) {
    if ((prompt.isBlank() && attachments.isEmpty()) || currentMessages.isEmpty() && prompt.isBlank()) return
    val userLine = ChatLine("user", prompt, attachments)
    val history = currentMessages + userLine
    updateMessages(history)
    updateBusy(true)
    scope.launch {
        val answer = withContext(Dispatchers.IO) { askJarvis(history) }
        updateMessages(history + ChatLine("assistant", answer))
        updateBusy(false)
        if (speakReply) onSpeak(answer)
    }
}

private fun askJarvis(history: List<ChatLine>): String {
    return try {
        val connection = (URL("https://jarvis-ai.economie.workers.dev/api/chat").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        val array = JSONArray()
        history.takeLast(20).forEach { line ->
            val message = JSONObject().put("role", line.role)
            if (line.role == "user" && line.attachments.isNotEmpty()) {
                val parts = JSONArray()
                if (line.text.isNotBlank()) parts.put(JSONObject().put("type", "text").put("text", line.text))
                line.attachments.forEach { file ->
                    if (file.mime.startsWith("image/")) {
                        parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", file.dataUrl)))
                    } else {
                        parts.put(JSONObject().put("type", "file").put("file", JSONObject().put("filename", file.name).put("file_data", file.dataUrl)))
                    }
                }
                message.put("content", parts)
            } else {
                message.put("content", line.text)
            }
            array.put(message)
        }
        connection.outputStream.use { it.write(JSONObject().put("messages", array).toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (code !in 200..299) return "Erreur du serveur ($code) : ${body.take(300)}"
        JSONObject(body).optString("answer").ifBlank { "Je n'ai pas reçu de réponse exploitable." }
    } catch (e: Exception) {
        "Connexion impossible : ${e.localizedMessage ?: "erreur réseau"}"
    }
}
