package com.biggoj.app

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private suspend fun mcpTools(url: String, key: String): String = withContext(Dispatchers.IO) {
    try {
        require(url.startsWith("https://"))
        var session: String? = null
        fun post(body: JSONObject): String {
            val con = URL(url).openConnection() as HttpURLConnection
            con.requestMethod = "POST"
            con.connectTimeout = 15000
            con.readTimeout = 30000
            con.doOutput = true
            con.setRequestProperty("Content-Type", "application/json")
            con.setRequestProperty("Accept", "application/json, text/event-stream")
            if (key.isNotBlank()) con.setRequestProperty("Authorization", "Bearer $key")
            session?.let { con.setRequestProperty("Mcp-Session-Id", it) }
            con.outputStream.use { it.write(body.toString().toByteArray()) }
            if (con.responseCode !in 200..299) error("HTTP ${con.responseCode}")
            con.getHeaderField("Mcp-Session-Id")?.let { session = it }
            if (!body.has("id")) return ""
            val reader = con.inputStream.bufferedReader()
            val first = generateSequence { reader.readLine() }.firstOrNull { it.startsWith("{") || (it.startsWith("data:") && it.contains("\"id\"")) }.orEmpty()
            val text = if (first.startsWith("{")) first + reader.readText() else first.removePrefix("data:")
            con.disconnect()
            return text
        }
        fun rpc(method: String) = JSONObject().put("jsonrpc", "2.0").put("method", method)
        post(rpc("initialize").put("id", 1).put("params", JSONObject().put("protocolVersion", "2025-06-18")
            .put("capabilities", JSONObject()).put("clientInfo", JSONObject().put("name", "Biggoj").put("version", "1.0"))))
        post(rpc("notifications/initialized"))
        val tools = JSONObject(post(rpc("tools/list").put("id", 2))).getJSONObject("result").getJSONArray("tools")
        "जुड़ गया। ${tools.length()} tools:\n" + (0 until tools.length()).joinToString("\n") { "• " + tools.getJSONObject(it).getString("name") }
    } catch (e: Exception) { "MCP से connection नहीं हुआ: ${e.message}" }
}

@Composable
fun SettingsScreen(onClear: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("biggoj", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var apiUrl by remember { mutableStateOf(prefs.getString("apiUrl", "").orEmpty()) }
    var apiKey by remember { mutableStateOf(prefs.getString("apiKey", "").orEmpty()) }
    var apiModel by remember { mutableStateOf(prefs.getString("apiModel", "").orEmpty()) }
    var mcpUrl by remember { mutableStateOf(prefs.getString("mcpUrl", "").orEmpty()) }
    var mcpKey by remember { mutableStateOf(prefs.getString("mcpKey", "").orEmpty()) }
    var apiStatus by remember { mutableStateOf("ख़ाली छोड़ें तो Biggoj server इस्तेमाल होगा") }
    var mcpStatus by remember { mutableStateOf("अभी सिर्फ़ tools की सूची। AI इन्हें अभी नहीं चलाता।") }

    @Composable
    fun field(value: String, label: String, secret: Boolean = false, change: (String) -> Unit) =
        OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccountSection()
        Text("API connector", style = MaterialTheme.typography.titleMedium)
        field(apiUrl, "Chat completions URL (https)") { apiUrl = it.trim() }
        field(apiKey, "API key", true) { apiKey = it.trim() }
        field(apiModel, "Model नाम") { apiModel = it.trim() }
        Button({
            if (apiUrl.isNotEmpty() && !apiUrl.startsWith("https://")) apiStatus = "URL https:// से शुरू होना चाहिए"
            else {
                prefs.edit().putString("apiUrl", apiUrl).putString("apiKey", apiKey).putString("apiModel", apiModel).apply()
                apiStatus = "Save हो गया"
            }
        }) { Text("API save करें") }
        Text(apiStatus)
        HorizontalDivider()
        Text("MCP connector", style = MaterialTheme.typography.titleMedium)
        field(mcpUrl, "MCP server URL (https)") { mcpUrl = it.trim() }
        field(mcpKey, "Token (अगर चाहिए)", true) { mcpKey = it.trim() }
        Button({
            prefs.edit().putString("mcpUrl", mcpUrl).putString("mcpKey", mcpKey).apply()
            mcpStatus = "जुड़ रहा है…"
            scope.launch { mcpStatus = mcpTools(mcpUrl, mcpKey) }
        }) { Text("जोड़ें और test करें") }
        Text(mcpStatus)
        HorizontalDivider()
        OutlinedButton(onClear) { Text("सारी chat history मिटाएँ") }
    }
}

private const val AUTH = "https://biggoj-ai.bsl-video-call.workers.dev/auth/"

private fun auth(c: Context, path: String, body: JSONObject): String = try {
    val con = URL(AUTH + path).openConnection() as HttpURLConnection
    con.requestMethod = "POST"
    con.connectTimeout = 15000
    con.readTimeout = 30000
    con.doOutput = true
    con.setRequestProperty("Content-Type", "application/json")
    con.outputStream.use { it.write(body.toString().toByteArray()) }
    val ok = con.responseCode in 200..299
    val json = JSONObject((if (ok) con.inputStream else con.errorStream).bufferedReader().use { it.readText() })
    if (!ok) "नहीं हुआ: " + json.optString("error")
    else if (json.optString("access_token").isEmpty()) "Account बन गया। Email में link से confirm करें, फिर login करें।"
    else {
        c.getSharedPreferences("biggoj", 0).edit()
            .putString("access", json.getString("access_token"))
            .putString("refresh", json.getString("refresh_token"))
            .putLong("expires", System.currentTimeMillis() + json.getLong("expires_in") * 1000).apply()
        "Login हो गया"
    }
} catch (e: Exception) { "Connection error: ${e.message}" }

fun sessionToken(c: Context): String {
    val prefs = c.getSharedPreferences("biggoj", 0)
    val refresh = prefs.getString("refresh", "").orEmpty()
    if (refresh.isNotEmpty() && System.currentTimeMillis() > prefs.getLong("expires", 0) - 60000)
        auth(c, "refresh", JSONObject().put("refresh_token", refresh))
    return prefs.getString("access", "").orEmpty()
}

@Composable
fun AccountSection() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("biggoj", 0) }
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if (prefs.getString("access", "").isNullOrEmpty()) "Login नहीं है" else "Login हो गया") }
    fun go(path: String) {
        status = "रुकिए…"
        scope.launch {
            status = withContext(Dispatchers.IO) { auth(context, path, JSONObject().put("email", email.trim()).put("password", password)) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Account", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ go("login") }) { Text("Login") }
            OutlinedButton({ go("signup") }) { Text("नया account") }
            TextButton({ prefs.edit().remove("access").remove("refresh").remove("expires").apply(); status = "Logout हो गया" }) { Text("Logout") }
        }
        Text(status)
        HorizontalDivider()
    }
}
