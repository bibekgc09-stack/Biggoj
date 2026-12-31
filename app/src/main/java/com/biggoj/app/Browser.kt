package com.biggoj.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

const val LOGIN_MESSAGE = "इस पेज पर पहले साइन-इन करें — एक बार लॉगिन होने के बाद यही सेशन हमेशा आगे चलेगा।"

/** पूरे app का एक ही WebView और एक ही cookie session। */
@SuppressLint("StaticFieldLeak")
object BrowserSession {
    private var view: WebView? = null
    private var wrapper: MutableContextWrapper? = null

    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var loading by mutableStateOf(false)
    var fullScreen by mutableStateOf(false)
    var used by mutableStateOf(false)
    val steps = mutableStateListOf<String>()
    var pendingChat = 0L
    var desktop by mutableStateOf(false)
    private var mobileAgent = ""

    private fun applyMode(web: WebView) {
        web.settings.userAgentString = if (desktop)
            mobileAgent.replace(Regex("\\(Linux; Android[^)]*\\)"), "(X11; Linux x86_64)")
                .replace("; wv", "").replace("Version/4.0 ", "").replace("Mobile ", "")
        else mobileAgent
    }

    fun toggleDesktop(context: Context) {
        desktop = !desktop
        context.getSharedPreferences("biggoj_browser", 0).edit().putBoolean("desktop", desktop).apply()
        val web = view ?: return
        applyMode(web)
        web.reload()
    }

    fun saved(context: Context, key: String): List<String> {
        val a = JSONArray(context.getSharedPreferences("biggoj_browser", 0).getString(key, "[]"))
        return (0 until a.length()).map { a.getString(it) }
    }

    fun remember(context: Context, key: String, value: String) {
        if (!value.startsWith("http")) return
        val list = listOf(value) + saved(context, key).filter { it != value }
        context.getSharedPreferences("biggoj_browser", 0).edit().putString(key, JSONArray(list.take(50)).toString()).apply()
    }

    fun close() {
        closePopup()
        view?.loadUrl("about:blank")
        url = ""; title = ""; preview = null; fullScreen = false; allowedHost = ""
        steps.clear()
    }
    /** login popup; cookies मुख्य WebView वाली ही रहती हैं। */
    var popup by mutableStateOf<WebView?>(null)

    fun closePopup() {
        val p = popup ?: return
        popup = null
        (p.parent as? ViewGroup)?.removeView(p)
        p.destroy()
        CookieManager.getInstance().flush()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openPopup(context: Context, result: Message) {
        closePopup()
        val child = WebView(context)
        child.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        child.settings.javaScriptEnabled = true
        child.settings.domStorageEnabled = true
        child.settings.allowFileAccess = false
        child.settings.allowContentAccess = false
        CookieManager.getInstance().setAcceptThirdPartyCookies(child, true)
        child.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean =
                request.url.scheme != "https" && request.url.scheme != "http"
            override fun onPageFinished(v: WebView, u: String) { CookieManager.getInstance().flush() }
        }
        child.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView) { closePopup() }
        }
        popup = child
        (result.obj as WebView.WebViewTransport).webView = child
        result.sendToTarget()
    }
    var chatId by mutableStateOf(0L)
    var preview by mutableStateOf<Bitmap?>(null)
    /** वह host जिसे पढ़ने की अनुमति user दे चुका है। */
    var allowedHost = ""

    fun host(): String = Uri.parse(url).host.orEmpty()

    @SuppressLint("SetJavaScriptEnabled")
    fun webView(activity: Context): WebView {
        view?.let {
            if (activity is Activity) wrapper?.baseContext = activity
            return it
        }
        val w = MutableContextWrapper(activity)
        wrapper = w
        val web = WebView(w)
        web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.settings.setSupportMultipleWindows(true)
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = true
        web.settings.builtInZoomControls = true
        web.settings.displayZoomControls = false
        web.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                if (!isUserGesture) return false
                openPopup(w, resultMsg)
                return true
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean =
                request.url.scheme != "https" && request.url.scheme != "http"
            override fun onPageStarted(v: WebView, u: String, icon: Bitmap?) { loading = true; url = u }
            override fun onPageFinished(v: WebView, u: String) {
                loading = false
                url = u
                title = v.title.orEmpty()
                if (desktop) v.evaluateJavascript("(function(){var t=document.querySelector('meta[name=viewport]');" +
                    "if(!t){t=document.createElement('meta');t.name='viewport';document.head.appendChild(t);}" +
                    "t.setAttribute('content','width=1280');})()", null)
                if (u == "about:blank") url = "" else remember(v.context, "history", u)
                CookieManager.getInstance().flush()
            }
            override fun doUpdateVisitedHistory(v: WebView, u: String, reload: Boolean) { url = u }
        }
        mobileAgent = web.settings.userAgentString
        desktop = activity.getSharedPreferences("biggoj_browser", 0).getBoolean("desktop", false)
        applyMode(web)
        val m = activity.resources.displayMetrics
        web.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY))
        web.layout(0, 0, m.widthPixels, m.heightPixels)
        view = web
        return web
    }

    fun load(context: Context, input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val target = when {
            text.startsWith("https://") || text.startsWith("http://") -> text
            text.contains(".") && !text.contains(" ") -> "https://$text"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(text)
        }
        used = true
        url = target
        loading = true
        webView(context).loadUrl(target)
    }

    fun back() { view?.let { if (it.canGoBack()) it.goBack() } }
    fun forward() { view?.let { if (it.canGoForward()) it.goForward() } }
    fun reload() { view?.reload() }

    fun capture() {
        val web = view ?: return
        if (web.width <= 0) return
        val scale = 0.25f
        val height = minOf(web.height, web.width * 3 / 4)
        if (height <= 0) return
        val bitmap = Bitmap.createBitmap((web.width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.translate(-web.scrollX.toFloat(), -web.scrollY.toFloat())
        web.draw(canvas)
        preview = bitmap
    }

    private suspend fun js(context: Context, script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> webView(context).evaluateJavascript(script) { c.resume(it ?: "null") } }
    }

    private suspend fun jsText(context: Context, script: String): String =
        JSONTokener(js(context, script)).nextValue() as? String ?: ""

    private suspend fun settle() {
        delay(800)
        var waited = 0
        while (loading && waited < 15000) { delay(250); waited += 250 }
    }

    /** पेज का snapshot। input की values कभी नहीं भेजी जातीं। */
    suspend fun snapshot(context: Context): JSONObject {
        val raw = jsText(context, """
(function(){
  function seen(e){var r=e.getBoundingClientRect();var s=getComputedStyle(e);return r.width>0&&r.height>0&&s.visibility!=='hidden'&&s.display!=='none';}
  var all=document.querySelectorAll('a[href],button,input,textarea,select,[role=button],[contenteditable=true]');
  var out=[];var n=0;
  document.querySelectorAll('[data-biggoj-id]').forEach(function(e){e.removeAttribute('data-biggoj-id');});
  for(var i=0;i<all.length&&n<80;i++){
    var e=all[i];
    if(e.type==='hidden'||!seen(e))continue;
    n++;e.setAttribute('data-biggoj-id',n);
    var label=e.getAttribute('aria-label')||e.innerText||e.placeholder||e.name||e.title||'';
    out.push({id:n,tag:e.tagName.toLowerCase(),type:e.type||'',label:label.trim().slice(0,80)});
  }
  var login=Array.prototype.some.call(document.querySelectorAll('input[type=password]'),seen);
  var text=(document.body?document.body.innerText:'').slice(0,3000);
  return JSON.stringify({url:location.origin+location.pathname,title:document.title,login:login,text:text,elements:out});
})()
""")
        return if (raw.isEmpty()) JSONObject().put("error", "पेज पढ़ा नहीं जा सका") else JSONObject(raw)
    }

    private fun tool(name: String, about: String, vararg fields: String): JSONObject {
        val props = JSONObject()
        fields.forEach { props.put(it, JSONObject().put("type", if (it == "id") "integer" else "string")) }
        return JSONObject().put("type", "function").put("function", JSONObject()
            .put("name", name).put("description", about)
            .put("parameters", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(fields.toList()))))
    }

    fun tools(): List<JSONObject> = listOf(
        tool("browser_open", "Open a URL in the in-app browser", "url"),
        tool("browser_read_page", "Read the current page: text and numbered elements"),
        tool("browser_click", "Click an element by its id from browser_read_page", "id"),
        tool("browser_type", "Type text into an input by its id", "id", "text"),
        tool("browser_scroll", "Scroll the page, direction is up or down", "direction")
    )

    suspend fun run(context: Context, name: String, args: JSONObject, approve: suspend (String, String) -> Boolean): String {
        used = true
        chatId = pendingChat
        steps.add(when (name) {
            "browser_open" -> "Page खोला"
            "browser_read_page" -> "Page पढ़ा"
            "browser_click" -> "Click किया"
            "browser_type" -> "Text लिखा"
            else -> "Scroll किया"
        })
        if (name == "browser_open") {
            val target = args.optString("url")
            if (!target.startsWith("https://")) return "Only https URLs are allowed"
            val next = Uri.parse(target)
            val trusted = allowedHost.isNotEmpty() && next.host == allowedHost && next.query == null
            if (!trusted && !approve(name, target)) return "User denied this action"
            withContext(Dispatchers.Main) { load(context, target) }
            settle()
            allowedHost = host()
            return snapshot(context).toString()
        }
        if (url.isEmpty()) return "No page is open. Use browser_open first."
        if (host() != allowedHost) {
            if (!approve("इस साइट को AI पढ़े?", host())) return "User denied this action"
            allowedHost = host()
        }
        val page = snapshot(context)
        if (page.optBoolean("login")) return LOGIN_MESSAGE
        when (name) {
            "browser_read_page" -> return page.toString()
            "browser_scroll" -> {
                val sign = if (args.optString("direction") == "up") -1 else 1
                js(context, "window.scrollBy(0,$sign*window.innerHeight*0.8)")
            }
            "browser_click", "browser_type" -> {
                // ids पिछले read से हैं; ऊपर का snapshot उन्हीं को उसी क्रम में दोबारा लगाता है
                val id = args.optInt("id", -1)
                val items = page.optJSONArray("elements") ?: JSONArray()
                val item = (0 until items.length()).map { items.getJSONObject(it) }.firstOrNull { it.optInt("id") == id }
                    ?: return "Element not found. Read the page again."
                val text = args.optString("text")
                val detail = "${host()}\n${item.optString("tag")}: ${item.optString("label")}" +
                    if (name == "browser_type") "\nText: $text" else ""
                if (!approve(name, detail)) return "User denied this action"
                val find = "var e=document.querySelector('[data-biggoj-id=\"$id\"]');if(!e)return 'missing';"
                val script = if (name == "browser_click") "(function(){$find e.click();return 'ok';})()"
                else "(function(){$find if(e.type==='password')return 'blocked';e.focus();" +
                    "if(e.isContentEditable){e.textContent=${JSONObject.quote(text)};}else{" +
                    "var p=e.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:e.tagName==='SELECT'?HTMLSelectElement.prototype:HTMLInputElement.prototype;" +
                    "Object.getOwnPropertyDescriptor(p,'value').set.call(e,${JSONObject.quote(text)});}" +
                    "e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return 'ok';})()"
                val result = jsText(context, script)
                if (result != "ok") return "Action failed: $result"
            }
            else -> return "Unknown browser tool"
        }
        settle()
        val after = snapshot(context)
        return if (after.optBoolean("login")) LOGIN_MESSAGE else after.toString()
    }
}

@Composable
fun ActivityBlock(running: Boolean) {
    var open by remember { mutableStateOf<Boolean?>(null) }
    val expanded = open ?: running
    val steps = BrowserSession.steps
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), tonalElevation = 1.dp) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val done = listOfNotNull(
                "Searched the web".takeIf { steps.any { it.startsWith("🔎") } },
                "read a page".takeIf { steps.any { it.startsWith("📄") } },
                "used the browser".takeIf { steps.any { it.startsWith("Page") } }
            ).joinToString(", ").replaceFirstChar { it.uppercase() }
            val heading = if (running) "काम चल रहा है" else done.ifEmpty { "काम के steps" }
            Text("✦ $heading  ·  ${steps.size}  " + if (expanded) "⌃" else "⌄",
                Modifier.fillMaxWidth().clickable { open = !expanded }, style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            if (expanded) steps.forEach { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis) }
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun BrowserCard() {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(BrowserSession.fullScreen) {
        while (!BrowserSession.fullScreen) { BrowserSession.capture(); delay(1500) }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val steps = BrowserSession.steps
        Surface(Modifier.fillMaxWidth().clickable { BrowserSession.fullScreen = true },
            shape = RoundedCornerShape(14.dp), tonalElevation = 3.dp) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(76.dp, 56.dp), contentAlignment = Alignment.BottomStart) {
                    BrowserSession.preview?.let {
                        Image(it.asImageBitmap(), "Live preview", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(6.dp)) {
                        Text("● Live", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(BrowserSession.title.ifEmpty { BrowserSession.host() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (BrowserSession.loading) "Page खुल रहा है…" else steps.lastOrNull()?.substringBefore('\n') ?: BrowserSession.host(),
                        maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
                Text("Open >", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun BrowserScreen(onAiWork: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var address by remember { mutableStateOf(BrowserSession.url) }
    var editing by remember { mutableStateOf(BrowserSession.url.isEmpty()) }
    var menu by remember { mutableStateOf(false) }
    var listKey by remember { mutableStateOf("") }
    LaunchedEffect(BrowserSession.url) { address = BrowserSession.url }
    BackHandler {
        val p = BrowserSession.popup
        if (p != null) { if (p.canGoBack()) p.goBack() else BrowserSession.closePopup() }
        else BrowserSession.fullScreen = false
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            if (BrowserSession.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(Modifier.weight(1f).fillMaxWidth()) {
                val popup = BrowserSession.popup
                if (popup != null) {
                    TextButton({ BrowserSession.closePopup() }) { Text("✕ Login window बंद करें") }
                    key(popup) {
                        AndroidView(factory = { popup.also { (it.parent as? ViewGroup)?.removeView(it) } },
                            modifier = Modifier.weight(1f).fillMaxWidth())
                    }
                } else {
                    AndroidView(
                        factory = { ctx -> BrowserSession.webView(ctx).also { (it.parent as? ViewGroup)?.removeView(it) } },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onRelease = { (it.parent as? ViewGroup)?.removeView(it) }
                    )
                }
            }
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ BrowserSession.back() }) { Icon(Icons.Rounded.ChevronLeft, "Back") }
                if (editing) {
                    OutlinedTextField(address, { address = it }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("URL या search") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { editing = false; BrowserSession.load(context, address) }))
                } else {
                    Surface(Modifier.weight(1f).clickable { editing = true }, shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp) {
                        Text(BrowserSession.host(), Modifier.padding(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                IconButton({ BrowserSession.reload() }) { Icon(Icons.Rounded.Refresh, "Refresh") }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreHoriz, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        fun item(label: String, action: () -> Unit) = @Composable {
                            DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                        }
                        item("Add bookmark") { BrowserSession.remember(context, "bookmarks", BrowserSession.url) }()
                        item("Bookmarks") { listKey = "bookmarks" }()
                        item("History") { listKey = "history" }()
                        item("✦ Let AI work on this page") { if (BrowserSession.url.isNotEmpty()) onAiWork() }()
                        item(if (BrowserSession.desktop) "✓ Desktop site" else "Desktop site") { BrowserSession.toggleDesktop(context) }()
                        item("Chat पर वापस") { BrowserSession.fullScreen = false }()
                        item("✕ Close browser") { BrowserSession.close() }()
                    }
                }
            }
        }
    }
    if (listKey.isNotEmpty()) {
        val entries = BrowserSession.saved(context, listKey)
        AlertDialog(onDismissRequest = { listKey = "" },
            title = { Text(if (listKey == "history") "History" else "Bookmarks") },
            text = {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(entries) { u ->
                        Text(u, Modifier.fillMaxWidth().clickable { listKey = ""; editing = false; BrowserSession.load(context, u) }.padding(vertical = 8.dp), maxLines = 2)
                    }
                }
            },
            confirmButton = { TextButton({ listKey = "" }) { Text("बंद करें") } })
    }
}
