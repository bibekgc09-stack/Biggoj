package com.biggoj.app

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = TextView(this).apply {
            text = "Biggoj Native Android App\nPython Backend Ready"
            textSize = 18f
            setPadding(48, 96, 48, 48)
        }
        setContentView(view)
    }
}
