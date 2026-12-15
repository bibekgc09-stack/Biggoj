package com.biggoj.bsl

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.ValueCallback
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

class BslBrowserController(private val webView: WebView) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastFinishedUrl: String = ""

    init {
        configureFor4GbRam(webView)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureFor4GbRam(wv: WebView) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            loadsImagesAutomatically = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_POLICY
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = true
        }
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                lastFinishedUrl = url ?: ""
            }
        }
    }

    fun trimMemory() {
        mainHandler.post {
            try {
                webView.clearCache(false)
                webView.freeMemory()
            } catch (_: Throwable) {
            }
        }
    }

    fun currentUrl(): String {
        var url = ""
        if (Looper.myLooper() == Looper.getMainLooper()) {
            url = webView.url ?: lastFinishedUrl
        } else {
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                url = webView.url ?: lastFinishedUrl
                latch.countDown()
            }
            latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        return url
    }

    fun pageTitle(): String {
        var title = ""
        if (Looper.myLooper() == Looper.getMainLooper()) {
            title = webView.title ?: ""
        } else {
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                title = webView.title ?: ""
                latch.countDown()
            }
            latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        return title
    }

    suspend fun navigateAndWait(urlOrQuery: String, timeoutMs: Long = 8000L): JSONObject {
        val clean = urlOrQuery.trim()
        val finalUrl = when {
            clean.isEmpty() -> "https://lite.duckduckgo.com/lite/"
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            clean.contains(".") && !clean.contains(" ") -> "https://$clean"
            else -> "https://lite.duckduckgo.com/lite/?q=${Uri.encode(clean)}"
        }
        mainHandler.post { webView.loadUrl(finalUrl) }

        var elapsed = 0L
        while (elapsed < timeoutMs) {
            delay(350L)
            elapsed += 350L
            val activeUrl = currentUrl()
            val ready = evalJs("(function(){ return document.readyState || 'loading'; })()")
                .getOrDefault("\"loading\"")
                .contains("complete") || activeUrl.startsWith("https://") || activeUrl.startsWith("http://")
            if (activeUrl.isNotBlank() && ready && elapsed >= 1050L) {
                return JSONObject()
                    .put("ok", true)
                    .put("url", activeUrl)
                    .put("title", pageTitle())
                    .put("waited_ms", elapsed)
            }
        }
        return JSONObject()
            .put("ok", currentUrl().isNotBlank())
            .put("url", currentUrl().ifBlank { finalUrl })
            .put("title", pageTitle())
            .put("waited_ms", elapsed)
    }

    fun goBack(): JSONObject {
        var canGo = false
        val latch = java.util.concurrent.CountDownLatch(1)
        mainHandler.post {
            canGo = webView.canGoBack()
            if (canGo) webView.goBack()
            latch.countDown()
        }
        latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
        return JSONObject().put("ok", true).put("navigated_back", canGo)
    }

    fun goForward(): JSONObject {
        var canGo = false
        val latch = java.util.concurrent.CountDownLatch(1)
        mainHandler.post {
            canGo = webView.canGoForward()
            if (canGo) webView.goForward()
            latch.countDown()
        }
        latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
        return JSONObject().put("ok", true).put("navigated_forward", canGo)
    }

    fun reload(): JSONObject {
        mainHandler.post { webView.reload() }
        return JSONObject().put("ok", true).put("reloaded", true)
    }

    suspend fun evalJs(rawJs: String, timeoutMs: Long = 6500L): Result<String> =
        suspendCancellableCoroutine { cont ->
            var done = false
            val timeout = Runnable {
                if (!done && cont.isActive) {
                    done = true
                    cont.resume(Result.failure(RuntimeException("JS evaluation timeout")))
                }
            }
            mainHandler.postDelayed(timeout, timeoutMs)
            mainHandler.post {
                try {
                    webView.evaluateJavascript(rawJs, ValueCallback { raw ->
                        if (done) return@ValueCallback
                        done = true
                        mainHandler.removeCallbacks(timeout)
                        if (cont.isActive) cont.resume(Result.success(raw ?: "null"))
                    })
                } catch (t: Throwable) {
                    if (!done) {
                        done = true
                        mainHandler.removeCallbacks(timeout)
                        if (cont.isActive) cont.resume(Result.failure(t))
                    }
                }
            }
        }
}

class SafetyGuard(
    private val promptApproval: suspend (summary: String, risk: String) -> Boolean
) {
    private val sensitiveKeywords = listOf(
        "login", "log in", "signin", "sign in", "password", "otp",
        "delete", "remove", "publish", "push", "submit", "pay", "checkout"
    )
    private val auditEntries = ArrayDeque<String>(200)

    fun isSensitive(tool: String, args: JSONObject): Boolean {
        val combined = "${tool.lowercase()} ${args.toString().lowercase()}"
        return sensitiveKeywords.any { combined.contains(it) }
    }

    suspend fun authorize(tool: String, args: JSONObject): Boolean {
        val sensitive = isSensitive(tool, args)
        val line = "${System.currentTimeMillis()} | $tool | sensitive=$sensitive | $args"
        if (auditEntries.size >= 200) auditEntries.removeFirst()
        auditEntries.addLast(line)
        if (!sensitive) return true
        return promptApproval("Sensitive action requested: $tool\nArgs: $args", "HIGH")
    }

    fun getAuditLog(limit: Int = 30): List<String> = auditEntries.toList().takeLast(limit)
}

class BrowserToolRegistry(
    private val controller: BslBrowserController,
    private val safetyGuard: SafetyGuard
) {
    val tools: List<String> = listOf(
        "navigate_url",
        "go_back",
        "go_forward",
        "reload_page",
        "get_current_url",
        "get_page_title",
        "extract_page_summary",
        "get_interactive_elements",
        "click_element",
        "type_text",
        "press_key",
        "scroll_page",
        "find_text",
        "wait_for_text"
    )

    suspend fun execute(tool: String, args: JSONObject = JSONObject()): JSONObject {
        if (tool !in tools) {
            return JSONObject().put("ok", false).put("error", "Unknown tool: $tool")
        }
        if (!safetyGuard.authorize(tool, args)) {
            return JSONObject().put("ok", false).put("error", "Blocked or rejected by SafetyGuard")
        }

        return when (tool) {
            "navigate_url" -> controller.navigateAndWait(args.optString("url", ""))
            "go_back" -> controller.goBack()
            "go_forward" -> controller.goForward()
            "reload_page" -> controller.reload()
            "get_current_url" -> JSONObject().put("ok", true).put("url", controller.currentUrl())
            "get_page_title" -> JSONObject().put("ok", true).put("title", controller.pageTitle())

            "extract_page_summary" -> {
                val maxChars = args.optInt("max_chars", 1600).coerceIn(200, 5000)
                val js = """
                    (function(){
                      const txt = (document.body && document.body.innerText ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
                      return JSON.stringify({
                        ok: true,
                        url: location.href || '',
                        title: document.title || '',
                        text: txt.slice(0, $maxChars)
                      });
                    })();
                """.trimIndent()
                evalToJson(js)
            }

            "get_interactive_elements" -> {
                val limit = args.optInt("limit", 24).coerceIn(1, 50)
                val js = """
                    (function(){
                      const nodes = Array.from(document.querySelectorAll('a,button,input,textarea,select,[role=button]'));
                      const list = [];
                      for (let i = 0; i < nodes.length && list.length < $limit; i++) {
                        const el = nodes[i];
                        const r = el.getBoundingClientRect();
                        if (r.width <= 0 && r.height <= 0) continue;
                        const label = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.name || '').trim().slice(0, 60);
                        const href = el.tagName.toLowerCase() === 'a' ? (el.getAttribute('href') || '').slice(0, 120) : '';
                        list.push({ idx: list.length, tag: el.tagName.toLowerCase(), type: el.getAttribute('type') || '', id: el.id || '', label: label, href: href });
                      }
                      return JSON.stringify({ ok: true, count: list.length, elements: list });
                    })();
                """.trimIndent()
                evalToJson(js)
            }

            "click_element" -> {
                val sel = JSONObject.quote(args.optString("selector", ""))
                val txt = JSONObject.quote(args.optString("text", "").lowercase())
                val js = """
                    (function(){
                      const selector = $sel;
                      const hint = $txt;
                      let el = selector ? document.querySelector(selector) : null;
                      if (!el && hint) {
                        const all = Array.from(document.querySelectorAll('a,button,input[type=submit],input[type=button],[role=button]'));
                        el = all.find(n => ((n.innerText || n.value || n.getAttribute('aria-label') || '').toLowerCase().includes(hint)));
                      }
                      if (!el) return JSON.stringify({ ok: false, error: 'Target element not found; fallback to scroll or text search' });
                      el.scrollIntoView({ block: 'center', behavior: 'instant' });
                      el.click();
                      return JSON.stringify({ ok: true, clicked: (el.innerText || el.value || selector || hint).slice(0, 60) });
                    })();
                """.trimIndent()
                evalToJson(js)
            }

            "type_text" -> {
                val sel = JSONObject.quote(args.optString("selector", ""))
                val hint = JSONObject.quote(args.optString("hint", "").lowercase())
                val text = JSONObject.quote(args.optString("text", ""))
                val submit = args.optBoolean("submit", false)
                val js = """
                    (function(){
                      const selector = $sel;
                      const hint = $hint;
                      const val = $text;
                      let input = selector ? document.querySelector(selector) : null;
                      if (!input) {
                        const inputs = Array.from(document.querySelectorAll('input,textarea'));
                        input = inputs.find(i => !i.disabled && i.type !== 'hidden' && (
                          !hint || (i.placeholder || '').toLowerCase().includes(hint) ||
                          (i.name || '').toLowerCase().includes(hint) ||
                          (i.getAttribute('aria-label') || '').toLowerCase().includes(hint)
                        )) || inputs.find(i => !i.disabled && i.type !== 'hidden');
                      }
                      if (!input) return JSON.stringify({ ok: false, error: 'No input element found' });
                      input.focus();
                      input.value = val;
                      input.dispatchEvent(new Event('input', { bubbles: true }));
                      input.dispatchEvent(new Event('change', { bubbles: true }));
                      if ($submit && input.form) {
                        input.form.dispatchEvent(new Event('submit', { bubbles: true }));
                        if (typeof input.form.submit === 'function') input.form.submit();
                      }
                      return JSON.stringify({ ok: true, typed: val.length, submitted: $submit });
                    })();
                """.trimIndent()
                evalToJson(js)
            }

            "press_key" -> {
                val key = JSONObject.quote(args.optString("key", "Enter"))
                val js = """
                    (function(){
                      const k = $key;
                      const active = document.activeElement || document.body;
                      active.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
                      active.dispatchEvent(new KeyboardEvent('keyup', { key: k, bubbles: true }));
                      if (k === 'Enter' && active && active.form) {
                        active.form.dispatchEvent(new Event('submit', { bubbles: true }));
                        if (typeof active.form.submit === 'function') active.form.submit();
                      }
                      return JSON.stringify({ ok: true, key: k });
                    })();
                """.trimIndent()
                evalToJson(js)
            }

            "scroll_page" -> {
                val dy = args.optInt("dy", 550).coerceIn(-2500, 2500)
                evalToJson("window.scrollBy(0, $dy); JSON.stringify({ ok: true, dy: $dy, scrollY: Math.round(window.scrollY || 0) });")
            }

            "find_text" -> {
                val q = JSONObject.quote(args.optString("text", "").lowercase())
                val js = """
                    (function(){
                      const target = $q;
                      if (!target) return JSON.stringify({ ok: false, error: 'text required' });
                      const body = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
                      const idx = body.indexOf(target);
                      return JSON.stringify({
                        ok: true,
                        found: idx >= 0,
                        index: idx,
                        excerpt: idx >= 0 ? body.slice(Math.max(0, idx - 50), Math.min(body.length, idx + 140)) : ''
                      });
                    })();
                """.trimIndent()
                evalToJson(js)
            }

            "wait_for_text" -> {
                val target = args.optString("text", "")
                val timeoutMs = args.optInt("timeout_ms", 4000).coerceIn(500, 10000)
                var waited = 0L
                while (waited <= timeoutMs) {
                    val found = execute("find_text", JSONObject().put("text", target))
                    if (found.optBoolean("found", false)) {
                        return JSONObject().put("ok", true).put("found", true).put("waited_ms", waited)
                    }
                    delay(500L)
                    waited += 500L
                }
                JSONObject().put("ok", false).put("found", false).put("error", "Timed out waiting for: $target")
            }

            else -> JSONObject().put("ok", false).put("error", "Unsupported tool")
        }
    }

    private suspend fun evalToJson(js: String): JSONObject {
        return controller.evalJs(js).fold(
            onSuccess = { raw ->
                try {
                    val trimmed = raw.trim()
                    val decoded = if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                        JSONObject("{\"v\":$trimmed}").optString("v", "{}")
                    } else {
                        trimmed
                    }
                    JSONObject(decoded)
                } catch (e: Throwable) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Parse error")
                }
            },
            onFailure = { err ->
                JSONObject().put("ok", false).put("error", err.message ?: "JS execution failed")
            }
        )
    }
}
