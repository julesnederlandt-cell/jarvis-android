package com.jarvis.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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

private val Night = Color(0xFF07111F)
private val Panel = Color(0xFF101F32)
private val Cyan = Color(0xFF36D9F5)
private data class ChatLine(val role: String, val text: String)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status -> if (status == TextToSpeech.SUCCESS) tts?.language = Locale.FRANCE }
        if (SpeechRecognizer.isRecognitionAvailable(this)) recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        setContent { JarvisScreen(
            onSpeak = { text -> tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis") },
            onListen = { onResult -> startListening(onResult) },
            hasMicPermission = { ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
        ) }
    }
    private fun startListening(onResult: (String) -> Unit) {
        val r = recognizer ?: return
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) { onResult(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()) }
            override fun onError(error: Int) {}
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
    override fun onDestroy() { recognizer?.destroy(); tts?.shutdown(); super.onDestroy() }
}

@Composable
private fun JarvisScreen(onSpeak: (String) -> Unit, onListen: ((String) -> Unit) -> Unit, hasMicPermission: () -> Boolean) {
    var messages by remember { mutableStateOf(listOf(ChatLine("assistant", "Bonjour. Je suis prêt."))) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onListen { spoken -> listening = false; if (spoken.isNotBlank()) { input = spoken } }
    }
    fun send(text: String) {
        if (text.isBlank() || busy) return
        val prompt = text.trim()
        messages = messages + ChatLine("user", prompt)
        input = ""
        busy = true
        scope.launch {
            val answer = withContext(Dispatchers.IO) { askJarvis(messages.dropLast(1) + ChatLine("user", prompt)) }
            messages = messages + ChatLine("assistant", answer)
            busy = false
            onSpeak(answer)
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Night, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1D31), Night))).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("JARVIS", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
                    Text("VOICE ASSISTANT  •  ANDROID", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Box(Modifier.size(12.dp).background(if (busy) Color(0xFFFFB74D) else Cyan, CircleShape))
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth().height(150.dp).background(Panel, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(76.dp).background(Cyan.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
                        Text("◉", color = Cyan, fontSize = 48.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(if (busy) "ANALYSE EN COURS" else if (listening) "ÉCOUTE..." else "SYSTÈME EN LIGNE", color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("CONVERSATION", color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(messages) { line ->
                    val isUser = line.role == "user"
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
                        Text(if (isUser) "VOUS" else "JARVIS", color = if (isUser) Color.LightGray else Cyan, fontSize = 9.sp, letterSpacing = 1.5.sp)
                        Surface(color = if (isUser) Color(0xFF16364A) else Panel, shape = RoundedCornerShape(16.dp)) {
                            Text(line.text, Modifier.padding(12.dp), color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), placeholder = { Text("Parler à Jarvis...") }, singleLine = true)
                Spacer(Modifier.width(8.dp))
                Button(onClick = { send(input) }, enabled = input.isNotBlank() && !busy, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)) { Text("➤") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                if (hasMicPermission()) { listening = true; onListen { spoken -> listening = false; if (spoken.isNotBlank()) send(spoken) } }
                else launcher.launch(Manifest.permission.RECORD_AUDIO)
            }, modifier = Modifier.fillMaxWidth()) { Text(if (listening) "ÉCOUTE EN COURS" else "🎙  PARLER À JARVIS") }
        }
    }
}

private fun askJarvis(history: List<ChatLine>): String {
    return try {
        val connection = (URL("https://jarvis-ai.economie.workers.dev/api/chat").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 15000; readTimeout = 30000; doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        val array = JSONArray()
        history.takeLast(20).forEach { array.put(JSONObject().put("role", it.role).put("content", it.text)) }
        connection.outputStream.use { it.write(JSONObject().put("messages", array).toString().toByteArray(Charsets.UTF_8)) }
        val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader().use { it.readText() }
        connection.disconnect()
        JSONObject(body).optString("answer").ifBlank { "Je n'ai pas reçu de réponse exploitable." }
    } catch (e: Exception) { "Connexion impossible : ${e.localizedMessage ?: "erreur réseau"}" }
}
