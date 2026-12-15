package com.biggoj.app

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val statusView = TextView(this).apply {
            text = "Biggoj Native Android Client\nPython Orchestrator Ready"
            textSize = 18f
            setPadding(48, 96, 48, 48)
        }
        setContentView(statusView)
    }
}
