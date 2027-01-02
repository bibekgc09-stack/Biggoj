package com.biggoj.app

import android.content.Context
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class McpClient(private val url: String, private val key: String) {
    private var session: String? = null
    private var nextId = 1

    private fun post(body: JSONObject): String {
        require(url.startsWith("https://")) { "https URL चाहिए" }
        val con = URL(url).openConnection() as HttpURLConnection
        con.requestMethod = "POST"
        con.connectTimeout = 15000
        con.readTimeout = 120000
        con.doOutput = true
        con.setRequestProperty("Content-Type", "application/json")
        con.setRequestProperty("Accept", "application/json, text/event-stream")
        if (key.isNotBlank()) con.setRequestProperty("Authorization", "Bearer $key")
        session?.let { con.setRequestProperty("Mcp-Session-Id", it) }
        con.outputStream.use { it.write(body.toString().toByteArray()) }
        if (con.responseCode !in 200..299) error("MCP HTTP ${con.responseCode}")
        con.getHeaderField("Mcp-Session-Id")?.let { session = it }
        if (!body.has("id")) return ""
        val reader = con.inputStream.bufferedReader()
        val first = generateSequence { reader.readLine() }
            .firstOrNull { it.startsWith("{") || (it.startsWith("data:") && it.contains("\"id\"")) }.orEmpty()
        val text = if (first.startsWith("{")) first + reader.readText() else first.removePrefix("data:")
        con.disconnect()
        return text
    }

    private fun rpc(method: String, params: JSONObject? = null): JSONObject {
        val body = JSONObject().put("jsonrpc", "2.0").put("method", method).put("id", nextId++)
        if (params != null) body.put("params", params)
        val json = JSONObject(post(body))
        json.optJSONObject("error")?.let { error(it.optString("message")) }
        return json.getJSONObject("result")
    }

    fun connect() {
        rpc("initialize", JSONObject().put("protocolVersion", "2025-06-18").put("capabilities", JSONObject())
            .put("clientInfo", JSONObject().put("name", "Biggoj").put("version", "1.0")))
        post(JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized"))
    }

    fun tools(): JSONArray = rpc("tools/list").getJSONArray("tools")

    fun call(name: String, args: JSONObject): String =
        rpc("tools/call", JSONObject().put("name", name).put("arguments", args)).toString()
}

private fun slim(value: Any, depth: Int): Any = when (value) {
    is JSONObject -> JSONObject().also { out ->
        value.keys().forEach { k ->
            if (k == "description" && value.get(k) is String) {
                if (depth < 3) out.put(k, value.getString(k).take(200))
            } else if (k != "examples") out.put(k, slim(value.get(k), depth + 1))
        }
    }
    is JSONArray -> JSONArray().also { out -> for (i in 0 until value.length()) out.put(slim(value.get(i), depth + 1)) }
    else -> value
}

suspend fun agentRun(
    c: Context,
    endpoint: String,
    bearer: String,
    model: String,
    messages: JSONArray,
    approve: suspend (String, String) -> Boolean
): Pair<String, String> = withContext(Dispatchers.IO) {
    val prefs = c.getSharedPreferences("biggoj", 0)
    val mcpUrl = prefs.getString("mcpUrl", "").orEmpty()
    val mcp = McpClient(mcpUrl, prefs.getString("mcpKey", "").orEmpty())
    val list = if (mcpUrl.isEmpty()) JSONArray() else { mcp.connect(); mcp.tools() }
    val tools = JSONArray()
    val allowed = mutableSetOf<String>()
    for (i in 0 until list.length()) {
        val t = list.getJSONObject(i)
        val name = t.getString("name")
        if (listOf("BASH", "WORKBENCH", "PROXY").any { name.contains(it, true) }) continue
        allowed.add(name)
        tools.put(JSONObject().put("type", "function").put("function", JSONObject()
            .put("name", name)
            .put("description", t.optString("description").take(600))
            .put("parameters", slim(t.optJSONObject("inputSchema") ?: JSONObject().put("type", "object"), 0))))
    }
    if (Builder.token(c).isNotEmpty()) {
        Builder.tools().forEach { tools.put(it) }
        messages.put(JSONObject().put("role", "system").put("content", Builder.instructions(c)))
        // system message सबसे ऊपर रहे
        val reordered = JSONArray().put(messages.getJSONObject(messages.length() - 1))
        for (i in 0 until messages.length() - 1) reordered.put(messages.get(i))
        while (messages.length() > 0) messages.remove(0)
        for (i in 0 until reordered.length()) messages.put(reordered.get(i))
    }
    Builder.approved = false
    Builder.builds = 0
    WebTools.tools().forEach { tools.put(it) }
    BrowserSession.tools().forEach { tools.put(it) }
    repeat(30) {
        ensureActive()
        val started = System.currentTimeMillis()
        val con = URL(endpoint).openConnection() as HttpURLConnection
        con.requestMethod = "POST"
        con.connectTimeout = 15000
        con.readTimeout = 120000
        con.doOutput = true
        con.setRequestProperty("Content-Type", "application/json")
        if (bearer.isNotEmpty()) con.setRequestProperty("Authorization", "Bearer $bearer")
        con.outputStream.use { it.write(JSONObject().put("model", model).put("messages", messages).put("tools", tools).toString().toByteArray()) }
        if (con.responseCode !in 200..299) error("AI HTTP ${con.responseCode}")
        val json = JSONObject(con.inputStream.bufferedReader().use { r -> r.readText() })
        val msg = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        val calls = msg.optJSONArray("tool_calls")
        val thought = msg.optString("reasoning_content", msg.optString("reasoning", "")).take(400)
        val seconds = String.format("%.1f", (System.currentTimeMillis() - started) / 1000.0)
        val tokens = json.optJSONObject("usage")?.optInt("total_tokens") ?: 0
        BrowserSession.steps.add("💭 सोचा ${seconds}s" + (if (tokens > 0) " · $tokens tokens" else "") +
            (if (thought.isNotBlank() && thought != "null") "\n$thought" else ""))
        if (calls == null || calls.length() == 0) {
            return@withContext msg.optString("content") to json.optString("model")
        }
        messages.put(msg)
        for (i in 0 until calls.length()) {
            ensureActive()
            val call = calls.getJSONObject(i)
            val fn = call.getJSONObject("function")
            val name = fn.getString("name")
            val args = fn.optString("arguments", "{}")
            val readOnly = name.endsWith("SEARCH_TOOLS") || name.endsWith("GET_TOOL_SCHEMAS")
            val web = name == "web_search" || name == "read_page"
            if (!web && !Builder.handles(name) && !name.startsWith("browser_")) BrowserSession.steps.add("🔧 $name")
            val result = if (Builder.handles(name)) try {
                Builder.run(c, name, JSONObject(args.ifBlank { "{}" }), approve)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { "Tool error: ${e.message}" }
            else if (web) try {
                val input = JSONObject(args.ifBlank { "{}" })
                val value = input.optString(if (name == "web_search") "query" else "url")
                val risky = BrowserSession.used || (name == "read_page" && value.contains("?"))
                if (risky && !approve(name, value)) "User denied this action"
                else if (name == "web_search") { BrowserSession.steps.add("🔎 Searched the web: $value"); WebTools.search(value) }
                else { BrowserSession.steps.add("📄 Read a page: $value"); WebTools.read(value) }
            } catch (e: Exception) { "Tool error: ${e.message}" }
            else if (name.startsWith("browser_")) try {
                BrowserSession.run(c, name, JSONObject(args.ifBlank { "{}" }), approve)
            } catch (e: Exception) { "Tool error: ${e.message}" }
            else if (name !in allowed) "Tool not allowed"
            else if (!readOnly && !approve(name, args)) "User denied this action"
            else try { mcp.call(name, JSONObject(args.ifBlank { "{}" })) } catch (e: Exception) { "Tool error: ${e.message}" }
            if (result == LOGIN_MESSAGE) return@withContext LOGIN_MESSAGE to json.optString("model")
            messages.put(JSONObject().put("role", "tool").put("tool_call_id", call.getString("id")).put("content", result.take(7000)))
        }
    }
    "काम 30 steps में पूरा नहीं हुआ। छोटा काम देकर फिर कोशिश करें।" to model
}
