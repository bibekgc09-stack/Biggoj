package com.biggoj.bsl

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class McpBridgeClient(
    private val baseUrl: String = "http://localhost:8000",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun planGoal(goal: String, currentUrl: String? = null): JSONArray =
        withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject()
                    .put("goal", goal)
                    .put("current_url", currentUrl ?: JSONObject.NULL)
                    .put("max_steps", 6)

                val req = Request.Builder()
                    .url("$baseUrl/agent/plan")
                    .post(payload.toString().toRequestBody(jsonType))
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext defaultLocalPlan(goal)
                    val body = resp.body?.string().orEmpty()
                    JSONObject(body).optJSONArray("steps") ?: defaultLocalPlan(goal)
                }
            } catch (_: Throwable) {
                defaultLocalPlan(goal)
            }
        }

    private fun defaultLocalPlan(goal: String): JSONArray = JSONArray().apply {
        put(
            JSONObject()
                .put("step", 1)
                .put("phase", "Plan")
                .put("tool", "navigate_url")
                .put("args", JSONObject().put("url", goal))
        )
        put(
            JSONObject()
                .put("step", 2)
                .put("phase", "Observe")
                .put("tool", "extract_page_summary")
                .put("args", JSONObject().put("max_chars", 1600))
        )
    }
}

class BslAgentLoop(
    private val registry: BrowserToolRegistry,
    private val mcpClient: McpBridgeClient,
    private val controller: BslBrowserController,
    private val onProgress: (phase: String, detail: String) -> Unit
) {
    @Volatile
    var isStopped: Boolean = false

    fun stop() {
        isStopped = true
        controller.trimMemory()
        onProgress("Stopped", "Agent stopped by user; WebView memory trimmed.")
    }

    suspend fun runGoal(goal: String): String = withContext(Dispatchers.Main) {
        isStopped = false
        onProgress("Plan", "Planning steps for: $goal")
        val steps = mcpClient.planGoal(goal, controller.currentUrl())
        val observations = mutableListOf<String>()

        for (i in 0 until steps.length()) {
            ensureActive()
            if (isStopped) return@withContext "Stopped by user."

            val stepObj = steps.getJSONObject(i)
            val tool = stepObj.optString("tool", "extract_page_summary")
            val args = stepObj.optJSONObject("args") ?: JSONObject()

            onProgress("Execute", "Running $tool (step ${i + 1}/${steps.length()})")
            val execResult = registry.execute(tool, args)

            onProgress("Observe", "Observing result from $tool")
            val summary = registry.execute("extract_page_summary", JSONObject().put("max_chars", 1200))
            val snippet = summary.optString("text", execResult.toString()).take(500)
            observations.add("[$tool] -> $snippet")

            onProgress("Verify", "Verifying step ${i + 1}")
            if (!execResult.optBoolean("ok", false)) {
                val fallbackRes = registry.execute("scroll_page", JSONObject().put("dy", 500))
                observations.add("[Fallback scroll] -> $fallbackRes")
            }

            if (i % 2 == 1) {
                controller.trimMemory()
            }
        }

        onProgress("Report", "Task completed.")
        "BSL Report for '$goal':\n" + observations.joinToString("\n")
    }
}
