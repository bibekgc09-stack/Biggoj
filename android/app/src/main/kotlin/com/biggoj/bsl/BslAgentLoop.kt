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
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun isBackendHealthy(): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("$baseUrl/health").get().build()
            client.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun planGoal(
        goal: String,
        currentUrl: String? = null,
        domSummary: String? = null
    ): JSONArray = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("goal", goal)
                .put("current_url", currentUrl ?: JSONObject.NULL)
                .put("dom_summary", (domSummary ?: "").take(1200))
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

    suspend fun verifyStep(
        goal: String,
        stepAction: String,
        toolResult: JSONObject,
        urlAfter: String?
    ): JSONObject = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("goal", goal)
                .put("step_action", stepAction)
                .put("tool_result", toolResult)
                .put("url_after", urlAfter ?: JSONObject.NULL)

            val req = Request.Builder()
                .url("$baseUrl/agent/verify")
                .post(payload.toString().toRequestBody(jsonType))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext JSONObject()
                        .put("verified", toolResult.optBoolean("ok", false))
                        .put("should_retry_with_fallback", !toolResult.optBoolean("ok", false))
                }
                JSONObject(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            JSONObject()
                .put("verified", toolResult.optBoolean("ok", false))
                .put("should_retry_with_fallback", !toolResult.optBoolean("ok", false))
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
                .put("phase", "Execute")
                .put("tool", "get_interactive_elements")
                .put("args", JSONObject().put("limit", 20))
        )
        put(
            JSONObject()
                .put("step", 3)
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
        onProgress("Stopped", "Agent stopped immediately; WebView memory trimmed.")
    }

    suspend fun runGoal(goal: String): String = withContext(Dispatchers.Main) {
        isStopped = false
        val backendAlive = mcpClient.isBackendHealthy()
        val initialDom = registry.execute("extract_page_summary", JSONObject().put("max_chars", 1000))
            .optString("text", "")

        onProgress(
            "Plan",
            if (backendAlive) "Planning via Brain Bridge for: $goal"
            else "Backend offline — using real local WebView plan for: $goal"
        )
        val steps = mcpClient.planGoal(goal, controller.currentUrl(), initialDom)
        val observations = mutableListOf<String>()

        for (i in 0 until steps.length()) {
            ensureActive()
            if (isStopped) return@withContext "Stopped by user."

            val stepObj = steps.getJSONObject(i)
            val tool = stepObj.optString("tool", "extract_page_summary")
            val args = stepObj.optJSONObject("args") ?: JSONObject()

            onProgress("Execute", "Step ${i + 1}/${steps.length()}: $tool")
            val execResult = registry.execute(tool, args)
            if (isStopped) return@withContext "Stopped by user."

            onProgress("Observe", "Reading actual page state after $tool")
            val summary = registry.execute("extract_page_summary", JSONObject().put("max_chars", 1400))
            val activeUrl = summary.optString("url", controller.currentUrl())
            val title = summary.optString("title", controller.pageTitle())
            val snippet = summary.optString("text", execResult.toString()).take(420)

            onProgress("Verify", "Verifying step ${i + 1} (${if (execResult.optBoolean("ok", false)) "OK" else "Fallback"})")
            val verification = mcpClient.verifyStep(goal, tool, execResult, activeUrl)
            val shouldFallback = verification.optBoolean("should_retry_with_fallback", !execResult.optBoolean("ok", false))

            if (shouldFallback && !isStopped) {
                val scrollRes = registry.execute("scroll_page", JSONObject().put("dy", 550))
                val retrySummary = registry.execute("extract_page_summary", JSONObject().put("max_chars", 1200))
                observations.add(
                    "[$tool -> fallback scroll=${scrollRes.optBoolean("ok")}] url=$activeUrl | ${retrySummary.optString("text").take(320)}"
                )
            } else {
                observations.add("[$tool -> ok=${execResult.optBoolean("ok")}] title='$title' url=$activeUrl | $snippet")
            }

            if (i % 2 == 1) {
                controller.trimMemory()
            }
        }

        controller.trimMemory()
        onProgress("Report", "Completed ${steps.length()} real browser steps.")
        "BSL Real-Browser Report\nGoal: $goal\nBackend: ${if (backendAlive) "Connected" else "Local Fallback"}\n\n" +
            observations.joinToString("\n\n")
    }
}
