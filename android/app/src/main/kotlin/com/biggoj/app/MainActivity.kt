package com.biggoj.app

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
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

    private val rooms = listOf(
        ChatRoom("room_core", "Core AI Studio", "General chat + Python runner context", "LIVE"),
        ChatRoom("room_browser", "Browser Engine Lab", "Search -> DOM inspect -> live code synthesis", "ENGINE"),
        ChatRoom("room_python", "Python Code Reader", "Reads & indexes Python repos/modules", "PY-READ")
    )

    private val roomMessages = mutableMapOf(
        "room_core" to mutableListOf(
            UiMessage("Biggoj UI", "Native UI & UX shell ready. Switch rooms or launch Web Research / Browser Agent.", true),
            UiMessage("MCP Bridge", "Connected mode: local/remote MCP tools, researcher pipeline, and Python code reader mapped.", true)
        ),
        "room_browser" to mutableListOf(
            UiMessage("Browser Agent", "Trigger web search -> browser engine opens target context -> extracts signals -> drafts code.", true)
        ),
        "room_python" to mutableListOf(
            UiMessage("Python Code Reader", "Researcher gathers web facts; Python code reader inspects local/repo Python files & symbols.", true)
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
                text = "NATIVE UX"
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
        contentContainer.addView(sectionHeader("Chat Rooms", "Multi-room native workspace with live agent & Python context"))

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
                    val list = roomMessages.getOrPut(selectedRoomId) { mutableListOf() }
                    list.add(UiMessage("You", prompt, false))
                    list.add(
                        UiMessage(
                            "Biggoj Router",
                            "Queued \"$prompt\" across MCP tools, Web Researcher, and Python Code Reader.",
                            true
                        )
                    )
                    input.setText("")
                    renderChatRooms()
                }
            }
        }
        composer.addView(input)
        composer.addView(sendBtn)
        contentContainer.addView(composer)
    }

    private fun renderWebResearch() {
        contentContainer.addView(
            sectionHeader(
                "Web Researcher & Python Code Reader",
                "Researcher finds & verifies sources; Python code reader reads & indexes Python code directly"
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
            ).apply { topMargin = dp(10); bottomMargin = dp(10) }
        }
        contentContainer.addView(queryInput)

        val resultBox = TextView(this).apply {
            text = "• Researcher Role: Searches web sources, extracts facts, and avoids guessing from random snippets.\n" +
                "• Python Reader Role: Scans Python modules/functions directly so code is read from Python files, not scraped blindly.\n" +
                "• Pipeline Status: Ready to connect to Python backend / MCP search endpoints."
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
                val q = queryInput.text.toString().trim().ifEmpty { "Android + Python agent architecture" }
                resultBox.text = "Query: $q\n\n" +
                    "1. [Web Researcher] Aggregating authoritative web & docs sources for \"$q\".\n" +
                    "2. [Python Code Reader] Reading local/repo .py modules, classes, and entrypoints.\n" +
                    "3. [Synthesis] Separating external web facts from verified Python source code."
            }
        }

        contentContainer.addView(runBtn)
        contentContainer.addView(resultBox)
    }

    private fun renderBrowserAgent() {
        contentContainer.addView(
            sectionHeader(
                "AI Browser Engine Agent",
                "Starts inside the browser engine on web search: navigates, reads DOM/page context, and drives coding"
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
            text = "Browser Engine Stage 1: Web Search Trigger\n" +
                "Browser Engine Stage 2: In-Engine Navigation & Page Inspection\n" +
                "Browser Engine Stage 3: Code Generation & Python Reader Verification"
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
                val goal = goalInput.text.toString().trim().ifEmpty { "Search docs & build native module" }
                engineConsole.text = "[ENGINE ACTIVE] Goal: $goal\n" +
                    "→ Step 1: Web search executed -> browser engine session opened\n" +
                    "→ Step 2: Inspecting page sections & extracting technical specs\n" +
                    "→ Step 3: Handing off code tasks to Python reader & generator"
            }
        }

        contentContainer.addView(startBtn)
        contentContainer.addView(engineConsole)
    }

    private fun renderMcpAndSettings() {
        contentContainer.addView(
            sectionHeader(
                "MCP Connections & App Settings",
                "Configure MCP server endpoints, Python reader path, UI density, and AdMob status"
            )
        )

        val mcpInput = EditText(this).apply {
            hint = getString(R.string.hint_mcp_endpoint)
            setText("http://10.0.2.2:8000/mcp")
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
            text = "Active UX Modules:\n" +
                "• Theme: Obsidian Dark + Cyan/Emerald accents (No WebView)\n" +
                "• Vector Icons: Brand, Chat Rooms, Web Research, Browser Agent, Settings\n" +
                "• Monetization: AdMob Banner active (Test IDs configured)"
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
                statusNote.text = "Saved MCP Endpoint: ${mcpInput.text.toString().trim()}\n" +
                    "• Chat Rooms: 3 rooms initialized\n" +
                    "• Web Researcher + Browser Agent + Python Reader: Wired in UI"
            }
        }

        contentContainer.addView(saveBtn)
        contentContainer.addView(statusNote)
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

            // Google Test Banner Ad Unit ID — replace with your Ad Unit ID before production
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
        adView?.destroy()
        adView = null
        super.onDestroy()
    }
}
