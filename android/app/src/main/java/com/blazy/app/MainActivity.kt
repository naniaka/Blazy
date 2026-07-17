package com.blazy.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.blazy.app.core.Config
import com.blazy.app.core.EcosystemOrchestrator
import com.blazy.app.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.title = "⚡ Blazy"

        b.btnOpenKiosk.setOnClickListener {
            val url = b.etUrl.text.toString().trim().ifEmpty { "https://gmail.com" }
            startActivity(Intent(this, WebKioskActivity::class.java).apply {
                putExtra("url", url)
            })
        }

        b.btnRunBlazy.setOnClickListener {
            val target = b.etUrl.text.toString().trim()
            if (target.isEmpty()) {
                Toast.makeText(this, "Enter a target URL or email", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Config.timeout = (b.etTimeout.text.toString().toLongOrNull() ?: 10L) * 1000L
            // Route through ecosystem orchestrator — all engines fire simultaneously
            startActivity(Intent(this, OrchestratorActivity::class.java))
            EcosystemOrchestrator.attack(target, this)
        }

        b.btnGmail.setOnClickListener {
            startActivity(Intent(this, WebKioskActivity::class.java).apply {
                putExtra("url", "https://accounts.google.com/signin")
            })
        }
    }
}
