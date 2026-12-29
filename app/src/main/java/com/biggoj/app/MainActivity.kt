package com.biggoj.app

import android.app.Activity
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var address: EditText
    private var webView: WebView? = null
    private val prefs by lazy { getSharedPreferences("biggoj", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showConnectScreen()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun showConnectScreen() {
        webView?.destroy()
        webView = null
        window.statusBarColor = Color.rgb(11, 16, 32)
        window.navigationBarColor = Color.rgb(11, 16, 32)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), dp(38), dp(26), dp(24))
            setBackgroundColor(Color.rgb(11, 16, 32))
        }

        val logo = TextView(this).apply {
            text = "B✦"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.rgb(126, 113, 244), 18)
        }
        root.addView(logo, LinearLayout.LayoutParams(dp(66), dp(66)))
        root.addView(label("BIGGOJ", 12f, Color.rgb(157, 166, 198), true).apply {
            letterSpacing = 0.22f
            setPadding(0, dp(26), 0, dp(8))
        })
        root.addView(label("तुम्हारा AI रिसर्च साथी", 27f, Color.WHITE, true))
        root.addView(label(
            "वेब पर खोजो, वेबसाइट पढ़ो और स्रोतों के साथ जवाब पाओ। शुरू करने के लिए अपना Biggoj server address जोड़ो।",
            15f, Color.rgb(174, 184, 211)
        ).apply { setPadding(0, dp(12), 0, dp(26)) })

        root.addView(label("SERVER ADDRESS", 11f, Color.rgb(157, 166, 198), true))
        address = EditText(this).apply {
            setSingleLine(true)
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(126, 137, 166))
            hint = "https://your-biggoj-server.example"
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(Color.rgb(24, 32, 55), 14)
            setText(prefs.getString("server_url", "http://127.0.0.1:8000"))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        root.addView(address, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(54)
        ).apply { topMargin = dp(10) })

        val connect = Button(this).apply {
            text = "Biggoj खोलें  →"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(126, 113, 244), 14)
            setOnClickListener { connect() }
        }
        root.addView(connect, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(54)
        ).apply { topMargin = dp(16) })

        root.addView(label(
            "फोन पर Termux server चल रहा हो तो http://127.0.0.1:8000 इस्तेमाल करें। Live server के लिए HTTPS address डालें।",
            12f, Color.rgb(133, 145, 174)
        ).apply { setPadding(2, dp(18), 2, 0) })
        setContentView(root)
    }

    private fun connect() {
        var url = address.text.toString().trim().trimEnd('/')
        if (url.isBlank()) {
            Toast.makeText(this, "पहले server address लिखें", Toast.LENGTH_SHORT).show()
            return
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        if (!android.util.Patterns.WEB_URL.matcher(url.removePrefix("https://").removePrefix("http://")).matches()) {
            Toast.makeText(this, "सही server URL लिखें", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.edit().putString("server_url", url).apply()
        showWebApp(url)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showWebApp(url: String) {
        window.statusBarColor = Color.rgb(11, 16, 32)
        val page = WebView(this).apply {
            setBackgroundColor(Color.rgb(11, 16, 32))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.allowFileAccess = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(
                    view: WebView, request: android.webkit.WebResourceRequest,
                    error: android.webkit.WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        Toast.makeText(this@MainActivity, "Server से कनेक्शन नहीं हुआ। Address और server जाँचें।", Toast.LENGTH_LONG).show()
                    }
                }
            }
            loadUrl(url)
        }
        webView = page
        setContentView(page)
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        val page = webView
        if (page != null && page.canGoBack()) page.goBack()
        else showConnectScreen()
    }

    override fun onDestroy() {
        webView?.destroy()
        super.onDestroy()
    }
}
