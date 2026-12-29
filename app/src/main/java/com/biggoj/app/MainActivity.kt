package com.biggoj.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Ink = Color(0xFF101827)
private val Violet = Color(0xFF7057E8)
private val Muted = Color(0xFF8792A5)
private val Surface = Color(0xFFF5F6FB)
private const val API_BASE = "https://om-namahshivay.bibekgc07.workers.dev/v1"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Violet, background = Surface)) {
                OmApp()
            }
        }
    }
}

private data class ChatLine(val text: String, val fromUser: Boolean)

@Composable
private fun OmApp() {
    var selected by remember { mutableStateOf("Home") }
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Backend अभी जोड़ा नहीं गया है") }
    val messages = remember {
        mutableStateListOf(
            ChatLine("नमस्ते! मैं ॐ नमः शिवाय AI हूँ। अभी मेरा अपना Student Model तैयार किया जा रहा है।", false)
        )
    }
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = Surface,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                listOf("Home", "Learn", "Create", "Chat").forEach { tab ->
                    NavigationBarItem(
                        selected = selected == tab,
                        onClick = { selected = tab },
                        icon = {
                            Icon(
                                when (tab) {
                                    "Learn" -> Icons.Default.School
                                    "Create" -> Icons.Default.AutoAwesome
                                    "Chat" -> Icons.Default.ChatBubbleOutline
                                    else -> Icons.Default.Home
                                },
                                contentDescription = tab
                            )
                        },
                        label = { Text(tab) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(44.dp).background(
                        Brush.linearGradient(listOf(Violet, Color(0xFF29B6A6))), CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) { Text("ॐ", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("ॐ नमः शिवाय AI", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("PERSONAL SCIENCE INTELLIGENCE", color = Muted, fontSize = 9.sp, letterSpacing = 1.1.sp)
                }
                Icon(Icons.Default.AccountCircle, contentDescription = "Account", tint = Violet, modifier = Modifier.size(28.dp))
            }

            if (selected == "Home") {
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = Ink),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.background(Brush.linearGradient(listOf(Ink, Color(0xFF30245D)))).padding(20.dp)
                    ) {
                        Text("YOUR PRIVATE AI LAB", color = Color(0xFFBDB2FF), fontSize = 10.sp, letterSpacing = 1.5.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("सीखो। समझो।\nनया बनाओ।", color = Color.White, fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("Science • Technology • Creativity", color = Color(0xFFD4D9E8), fontSize = 13.sp)
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Vision", "Voice", "Video").forEach { label ->
                                Surface(color = Color.White.copy(alpha = .13f), shape = CircleShape) {
                                    Text(label, Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = Color.White, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("तुम आज क्या करना चाहते हो?", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                listOf(
                    "Learn Science" to "पढ़ो और समझो",
                    "Create Image" to "वैज्ञानिक चित्र",
                    "Make Video" to "एनिमेशन और वीडियो",
                    "Talk to AI" to "आवाज़ और बातचीत"
                ).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (title, subtitle) ->
                            Card(
                                onClick = { selected = if (title == "Talk to AI") "Chat" else "Learn" },
                                modifier = Modifier.weight(1f).padding(bottom = 10.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(Modifier.padding(15.dp)) {
                                    Icon(
                                        when (title) {
                                            "Create Image" -> Icons.Default.Image
                                            "Make Video" -> Icons.Default.PlayCircle
                                            "Talk to AI" -> Icons.Default.Mic
                                            else -> Icons.Default.Science
                                        },
                                        contentDescription = null, tint = Violet, modifier = Modifier.size(25.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(title, color = Ink, fontWeight = FontWeight.SemiBold)
                                    Text(subtitle, color = Muted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("SYSTEM STATUS", color = Muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Color(0xFFE5A23B), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(status, color = Muted, fontSize = 12.sp)
                }
            } else if (selected == "Chat") {
                Text("AI से बातचीत", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Backend जुड़ने के बाद अपना Student Model जवाब देगा।", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(messages) { line ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(color = if (line.fromUser) Violet else Color.White, shape = RoundedCornerShape(18.dp)) {
                                Text(line.text, Modifier.widthIn(max = 290.dp).padding(13.dp), color = if (line.fromUser) Color.White else Ink, fontSize = 14.sp)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                    OutlinedTextField(
                        value = prompt, onValueChange = { prompt = it }, modifier = Modifier.weight(1f),
                        placeholder = { Text("कुछ पूछो…") }, shape = RoundedCornerShape(22.dp), maxLines = 3
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            val q = prompt.trim()
                            if (q.isNotEmpty() && !busy) {
                                messages.add(ChatLine(q, true)); prompt = ""; busy = true
                                scope.launch {
                                    val answer = askBackend(q)
                                    messages.add(ChatLine(answer, false))
                                    status = if (answer.startsWith("Backend connection")) "Backend connection pending" else "Connected response received"
                                    busy = false
                                }
                            }
                        }, enabled = !busy
                    ) { Icon(Icons.Default.Send, contentDescription = "Send") }
                }
            } else {
                Text(if (selected == "Create") "Create Studio" else "Science Learning Lab", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("यह सेक्शन चरणबद्ध तरीके से जोड़ा जाएगा। पहले native app और APK build तैयार कर रहे हैं।", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                listOf("Physics & Space", "Electronics & Robotics", "Biology & Chemistry", "Image understanding", "Voice lessons", "Video explanations", "Image & video creation").forEach { item ->
                    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Violet)
                            Spacer(Modifier.width(12.dp)); Text(item, color = Ink, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

private suspend fun askBackend(prompt: String): String = withContext(Dispatchers.IO) {
    try {
        val connection = (URL("$API_BASE/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 12000; readTimeout = 20000; doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        val body = JSONObject().put("model", "om-namah-shivay-student").put(
            "messages", org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
        ).toString()
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (code in 200..299) {
            val json = JSONObject(response)
            json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                ?: "Server से जवाब का format समझ नहीं आया।"
        } else {
            "Backend connection: HTTP $code. अपना Student Model backend अभी deploy/configure नहीं हुआ है।"
        }
    } catch (_: Exception) {
        "Backend connection pending. अभी सर्वर उपलब्ध नहीं है; backend जुड़ने पर यहीं से chat चलेगी।"
    }
}