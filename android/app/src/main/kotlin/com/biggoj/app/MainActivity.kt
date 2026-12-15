package com.biggoj.app

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class WorkspaceTab {
    CHAT_ROOMS,
    WEB_RESEARCH,
    BROWSER_AGENT,
    MCP_SETTINGS
}

data class ChatRoom(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String
)

data class UiMessage(
    val sender: String,
    val body: String,
    val isAgent: Boolean
)

class MainActivity : AppCompatActivity() {

    private var adView: AdView? = null
    private var currentTab = WorkspaceTab.CHAT_ROOMS
    private var selectedRoomId = "room_core"
    private var backendBaseUrl = "http://10.0.2.2:8000"
    private var useLocalLlama = true

    private val uiJob = Job()
    private val uiScope = CoroutineScope(Dispatchers.Main + uiJob)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val rooms = listOf(
        ChatRoom("room_core", "Core AI Studio", "Web + Local Llama + Python reader", "LIVE"),
        ChatRoom("room_browser", "Browser Engine Lab", "Search -> inspect -> code synthesis", "ENGINE"),
        ChatRoom("room_python", "Python Code Reader", "Reads & indexes Python libs/files", "PY-READ")
    )

    private val roomMessages = mutableMapOf(
        "room_core" to mutableListOf(
            UiMessage("Biggoj Brain", "Ready. Set your Python Brain backend URL in MCP & UI if running on Termux/PC.", true),
            UiMessage("Offline Capability", "Supports local Llama (via Ollama) + offline Python module/file inspection.", true)
        ),
        "room_browser" to mutableListOf(
            UiMessage("Browser Agent", "Enter a goal to search web context, inspect sources, and draft code.", true)
        ),
        "room_python" to mutableListOf(
            UiMessage("Python Code Reader", "Enter a Python module name (e.g. json, pathlib, fastapi) or .py path to inspect.", true)
        )
    )

    private lateinit var contentContainer: LinearLayout
    private lateinit var navButtons: Map<WorkspaceTab, LinearLayout>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        MobileAds.initialize(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.bg_obsidian))
        }

        root.addView(buildTopBar())

        val scrollArea = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        scrollArea.addView(contentContainer)
        root.addView(scrollArea)

        root.addView(buildBannerAd())
        root.addView(buildBottomNav())

        setContentView(root)
        renderTab(WorkspaceTab.CHAT_ROOMS)
    }

    private fun buildTopBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.color.surface_slate))
            setPadding(dp(16), dp(14), dp(16), dp(14))

            val logo = ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_biggoj_brand)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }

            val titleCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                }
            }

            val title = TextView(this@MainActivity).apply {
                text = "BIGGOJ NATIVE OS"
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.text_primary))
            }

            val subtitle = TextView(this@MainActivity).apply {
                text = "MCP • Web Researcher • Browser Agent • Python Reader"
                textSize = 11f
                setTextColor(color(R.color.text_secondary))
            }

            titleCol.addView(title)
            titleCol.addView(subtitle)

            val pill = TextView(this@MainActivity).apply {
                text = "BRAIN UI"
                textSize = 10f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.accent_cyan))
                background = GradientDrawable().apply {
                    setColor(color(R.color.surface_elevated))
                    cornerRadius = dp(99).toFloat()
                    setStroke(dp(1), color(R.color.accent_cyan))
                }
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }

            addView(logo)
            addView(titleCol)
            addView(pill)
        }
    }

    private fun buildBottomNav(): LinearLayout {
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(color(R.color.surface_slate))
            setPadding(dp(6), dp(8), dp(6), dp(10))
        }

        val items = listOf(
            Triple(WorkspaceTab.CHAT_ROOMS, R.drawable.ic_nav_chat, "Chats"),
            Triple(WorkspaceTab.WEB_RESEARCH, R.drawable.ic_nav_research, "Research"),
            Triple(WorkspaceTab.BROWSER_AGENT, R.drawable.ic_nav_agent, "Browser"),
            Triple(WorkspaceTab.MCP_SETTINGS, R.drawable.ic_nav_settings, "MCP & UI")
        )

        val map = mutableMapOf<WorkspaceTab, LinearLayout>()
        items.forEach { (tab, iconRes, label) ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnClickListener { renderTab(tab) }
            }
            val icon = ImageView(this).apply {
                setImageResource(iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            }
            val text = TextView(this).apply {
                text = label
                textSize = 11f
                setPadding(0, dp(3), 0, 0)
            }
            cell.addView(icon)
            cell.addView(text)
            navRow.addView(cell)
            map[tab] = cell
        }
        navButtons = map
        return navRow
    }

    private fun updateNavSelection() {
        navButtons.forEach { (tab, cell) ->
            val active = tab == currentTab
            val tint = if (active) color(R.color.accent_cyan) else color(R.color.text_secondary)
            val icon = cell.getChildAt(0) as ImageView
            val label = cell.getChildAt(1) as TextView
            icon.setColorFilter(tint)
            label.setTextColor(tint)
            label.setTypeface(label.typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun renderTab(tab: WorkspaceTab) {
        currentTab = tab
        updateNavSelection()
        contentContainer.removeAllViews()

        when (tab) {
            WorkspaceTab.CHAT_ROOMS -> renderChatRooms()
            WorkspaceTab.WEB_RESEARCH -> renderWebResearch()
            WorkspaceTab.BROWSER_AGENT -> renderBrowserAgent()
            WorkspaceTab.MCP_SETTINGS -> renderMcpAndSettings()
        }
    }

    private fun renderChatRooms() {
        contentContainer.addView(sectionHeader("Chat Rooms", "Styled chat responses from Python Brain Engine & local Llama"))

        val roomStrip = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(8), 0, dp(12))
        }
        val stripRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        rooms.forEach { room ->
            val isSelected = room.id == selectedRoomId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(10)
                }
                background = GradientDrawable().apply {
                    setColor(if (isSelected) color(R.color.surface_elevated) else color(R.color.surface_slate))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (isSelected) color(R.color.accent_cyan) else color(R.color.border_subtle))
                }
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener {
                    selectedRoomId = room.id
                    renderChatRooms()
                }
            }
            val badge = TextView(this).apply {
                text = room.badge
                textSize = 9f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.accent_emerald))
            }
            val rTitle = TextView(this).apply {
                text = room.title
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.text_primary))
                setPadding(0, dp(2), 0, dp(2))
            }
            val rSub = TextView(this).apply {
                text = room.subtitle
                textSize = 11f
                setTextColor(color(R.color.text_secondary))
            }
            chip.addView(badge)
            chip.addView(rTitle)
            chip.addView(rSub)
            stripRow.addView(chip)
        }
        roomStrip.addView(stripRow)
        contentContainer.addView(roomStrip)

        val msgs = roomMessages[selectedRoomId].orEmpty()
        msgs.forEach { msg ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card_slate)
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            val sender = TextView(this).apply {
                text = msg.sender
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (msg.isAgent) color(R.color.accent_cyan) else color(R.color.accent_emerald))
            }
            val body = TextView(this).apply {
                text = msg.body
                textSize = 13f
                setTextColor(color(R.color.text_primary))
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(sender)
            card.addView(body)
            contentContainer.addView(card)
        }

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val input = EditText(this).apply {
            hint = getString(R.string.hint_chat_input)
            setHintTextColor(color(R.color.text_secondary))
            setTextColor(color(R.color.text_primary))
            textSize = 13f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_input_box)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val sendBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_send)
            contentDescription = getString(R.string.action_send)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(R.color.accent_cyan))
            }
            setOnClickListener {
                val prompt = input.text.toString().trim()
                if (prompt.isNotEmpty()) {
                    val roomKey = selectedRoomId
                    val list = roomMessages.getOrPut(roomKey) { mutableListOf() }
                    list.add(UiMessage("You", prompt, false))
                    list.add(UiMessage("Biggoj Brain", "Thinking via $backendBaseUrl ...", true))
                    input.setText("")
                    renderChatRooms()

                    val mode = when (roomKey) {
                        "room_browser" -> "browser_agent"
                        "room_python" -> "python_reader"
                        else -> "auto"
                    }
                    sendBrainPrompt(roomKey, prompt, mode, if (mode == "python_reader") prompt else null)
                }
            }
        }
        composer.addView(input)
        composer.addView(sendBtn)
        contentContainer.addView(composer)
    }

    private fun sendBrainPrompt(
        roomId: String,
        prompt: String,
        mode: String,
        pythonModule: String?
    ) {
        uiScope.launch {
            val replyText = withContext(Dispatchers.IO) {
                try {
                    val payload = JSONObject().apply {
                        put("prompt", prompt)
                        put("mode", mode)
                        put("room_id", roomId)
                        put("use_local_llm", useLocalLlama)
                        if (!pythonModule.isNullOrBlank()) {
                            put("python_module", pythonModule)
                        }
                    }
                    val reqBody = payload.toString().toRequestBody("application/json".toMediaType())
                    val request = Request.Builder()
                        .url("$backendBaseUrl/api/brain/run")
                        .post(reqBody)
                        .build()

                    httpClient.newCall(request).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            "Backend HTTP ${resp.code}: $raw"
                        } else {
                            val json = JSONObject(raw)
                            val modelFlag = if (json.optBoolean("used_local_llm")) "Local Llama" else "Engine Memory/Tools"
                            "[$modelFlag]\n${json.optString("reply", raw)}"
                        }
                    }
                } catch (e: Exception) {
                    "Could not reach Python Brain backend at $backendBaseUrl (${e.message}). " +
                        "Start backend/brain_engine.py (e.g. in Termux or PC) and update URL in MCP & UI tab."
                }
            }

            val list = roomMessages.getOrPut(roomId) { mutableListOf() }
            if (list.isNotEmpty() && list.last().body.startsWith("Thinking via ")) {
                list.removeAt(list.lastIndex)
            }
            list.add(UiMessage("Biggoj Brain", replyText, true))
            if (currentTab == WorkspaceTab.CHAT_ROOMS && selectedRoomId == roomId) {
                renderChatRooms()
            }
        }
    }

    private fun renderWebResearch() {
        contentContainer.addView(
            sectionHeader(
                "Web Researcher & Python Code Reader",
                "Researcher gathers web info; Python reader inspects Python modules & files offline"
            )
        )

        val queryInput = EditText(this).apply {
            hint = getString(R.string.hint_search_query)
            setHintTextColor(color(R.color.text_secondary))
            setTextColor(color(R.color.text_primary))
            textSize = 13f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_input_box)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(8) }
        }
        val pyTargetInput = EditText(this).apply {
            hint = "Optional Python module or .py path (e.g. pathlib, inspect)"
            setHintTextColor(color(R.color.text_secondary))
            setTextColor(color(R.color.text_primary))
            textSize = 13f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_input_box)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        contentContainer.addView(queryInput)
        contentContainer.addView(pyTargetInput)

        val resultBox = TextView(this).apply {
            text = "Run research to fetch web knowledge and inspect Python modules via $backendBaseUrl/api/brain/run."
            textSize = 12.5f
            setTextColor(color(R.color.text_primary))
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card_slate)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val runBtn = Button(this).apply {
            text = "Run Research + Python Code Scan"
            setTextColor(color(R.color.bg_obsidian))
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(color(R.color.accent_cyan))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setOnClickListener {
                val q = queryInput.text.toString().trim().ifEmpty { "Large language model training" }
                val pyMod = pyTargetInput.text.toString().trim().ifEmpty { null }
                resultBox.text = "Running brain research for \"$q\"..."
                uiScope.launch {
                    val out = callBrainDirect(q, "research", pyMod)
                    resultBox.text = out
                }
            }
        }

        contentContainer.addView(runBtn)
        contentContainer.addView(resultBox)
    }

    private fun renderBrowserAgent() {
        contentContainer.addView(
            sectionHeader(
                "AI Browser Engine Agent",
                "Starts on search goal -> collects web context -> synthesizes code/steps"
            )
        )

        val goalInput = EditText(this).apply {
            hint = getString(R.string.hint_agent_goal)
            setHintTextColor(color(R.color.text_secondary))
            setTextColor(color(R.color.text_primary))
            textSize = 13f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_input_box)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(10) }
        }
        contentContainer.addView(goalInput)

        val engineConsole = TextView(this).apply {
            text = "Stage 1: Search Trigger -> Stage 2: Source Extraction -> Stage 3: Brain Synthesis"
            textSize = 12.5f
            setTextColor(color(R.color.accent_emerald))
            typeface = Typeface.MONOSPACE
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card_slate)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val startBtn = Button(this).apply {
            text = getString(R.string.action_run_agent)
            setTextColor(color(R.color.bg_obsidian))
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(color(R.color.accent_emerald))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setOnClickListener {
                val goal = goalInput.text.toString().trim().ifEmpty { "FastAPI architecture" }
                engineConsole.text = "[AGENT RUNNING] $goal"
                uiScope.launch {
                    engineConsole.text = callBrainDirect(goal, "browser_agent", null)
                }
            }
        }

        contentContainer.addView(startBtn)
        contentContainer.addView(engineConsole)
    }

    private fun renderMcpAndSettings() {
        contentContainer.addView(
            sectionHeader(
                "MCP Connections & Brain Settings",
                "Point to Termux/PC backend URL and toggle local Llama usage"
            )
        )

        val mcpInput = EditText(this).apply {
            hint = getString(R.string.hint_mcp_endpoint)
            setText(backendBaseUrl)
            setHintTextColor(color(R.color.text_secondary))
            setTextColor(color(R.color.text_primary))
            textSize = 13f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_input_box)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(10) }
        }
        contentContainer.addView(mcpInput)

        val statusNote = TextView(this).apply {
            text = "Backend Base URL: $backendBaseUrl\n" +
                "MCP Endpoint: $backendBaseUrl/mcp\n" +
                "Local Llama Flag: $useLocalLlama"
            textSize = 12.5f
            setTextColor(color(R.color.text_primary))
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card_slate)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val saveBtn = Button(this).apply {
            text = getString(R.string.action_save)
            setTextColor(color(R.color.bg_obsidian))
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(color(R.color.accent_amber))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setOnClickListener {
                val cleaned = mcpInput.text.toString().trim()
                    .removeSuffix("/mcp")
                    .trimEnd('/')
                if (cleaned.isNotEmpty()) {
                    backendBaseUrl = cleaned
                }
                statusNote.text = "Saved Backend URL: $backendBaseUrl\n" +
                    "MCP Endpoint: $backendBaseUrl/mcp\n" +
                    "Health URL: $backendBaseUrl/health"
            }
        }

        contentContainer.addView(saveBtn)
        contentContainer.addView(statusNote)
    }

    private suspend fun callBrainDirect(
        prompt: String,
        mode: String,
        pythonModule: String?
    ): String = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("prompt", prompt)
                put("mode", mode)
                put("room_id", selectedRoomId)
                put("use_local_llm", useLocalLlama)
                if (!pythonModule.isNullOrBlank()) {
                    put("python_module", pythonModule)
                }
            }
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("$backendBaseUrl/api/brain/run")
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) "HTTP ${resp.code}: $text"
                else JSONObject(text).optString("reply", text)
            }
        } catch (e: Exception) {
            "Backend unreachable at $backendBaseUrl (${e.message})"
        }
    }

    private fun sectionHeader(title: String, desc: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val t = TextView(this@MainActivity).apply {
                text = title
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.text_primary))
            }
            val d = TextView(this@MainActivity).apply {
                text = desc
                textSize = 12f
                setTextColor(color(R.color.text_secondary))
                setPadding(0, dp(2), 0, dp(4))
            }
            addView(t)
            addView(d)
        }
    }

    private fun buildBannerAd(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(color(R.color.bg_obsidian))
            setPadding(dp(8), dp(4), dp(8), dp(4))

            val banner = AdView(this@MainActivity).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = "ca-app-pub-3940256099942544/6300978111"
            }
            addView(banner)
            banner.loadAd(AdRequest.Builder().build())
            adView = banner
        }
    }

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onPause() {
        adView?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        adView?.resume()
    }

    override fun onDestroy() {
        uiJob.cancel()
        adView?.destroy()
        adView = null
        super.onDestroy()
    }
}
