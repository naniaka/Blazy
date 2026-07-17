package com.blazy.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.blazy.app.core.BruteForcer
import com.blazy.app.core.FoundCredentials
import com.blazy.app.databinding.ActivityBruteForceBinding
import com.blazy.app.ui.LogAdapter
import kotlinx.coroutines.launch

class BruteForceActivity : AppCompatActivity() {

    private lateinit var b: ActivityBruteForceBinding
    private lateinit var adapter: LogAdapter
    private var bruteForcer: BruteForcer? = null
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityBruteForceBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.apply { title = "Blazy Attack"; setDisplayHomeAsUpEnabled(true) }

        adapter = LogAdapter()
        b.rvLogs.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        b.rvLogs.adapter = adapter

        val url = intent.getStringExtra("url") ?: ""
        b.tvTarget.text = "Target: $url"

        b.btnStart.setOnClickListener { if (!running) startAttack(url) }
        b.btnStop.setOnClickListener { stop() }
    }

    private fun startAttack(url: String) {
        running = true
        b.btnStart.isEnabled = false
        b.btnStop.isEnabled = true
        b.progressBar.show()

        val usernames = readAsset("db/usernames.txt")
        val passwords = readAsset("db/passwords.txt")

        log("Loaded ${usernames.size} usernames, ${passwords.size} passwords")

        bruteForcer = BruteForcer(
            usernames = usernames,
            passwords = passwords,
            onLog = { msg -> runOnUiThread { log(msg); scrollToBottom() } },
            onFound = { creds -> runOnUiThread { onFound(creds) } }
        )

        lifecycleScope.launch {
            bruteForcer!!.processUrl(url)
            runOnUiThread { done() }
        }
    }

    private fun stop() {
        bruteForcer?.cancel()
        done()
    }

    private fun done() {
        running = false
        b.btnStart.isEnabled = true
        b.btnStop.isEnabled = false
        b.progressBar.hide()
    }

    private fun onFound(c: FoundCredentials) {
        log("━━━━━━━━━━━━━━━━━━━━━━")
        log("🎯  CREDENTIALS FOUND")
        log("  URL:      ${c.url}")
        log("  Username: ${c.username}")
        log("  Password: ${c.password}")
        log("━━━━━━━━━━━━━━━━━━━━━━")
        b.tvResult.text = "✅ Found! ${c.username} / ${c.password}"
        done()
    }

    private fun log(msg: String) { adapter.append(msg) }
    private fun scrollToBottom() { b.rvLogs.smoothScrollToPosition(adapter.itemCount - 1) }

    private fun readAsset(path: String): List<String> =
        runCatching {
            assets.open(path).bufferedReader().readLines().filter { it.isNotBlank() }
        }.getOrElse { emptyList() }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onDestroy() { super.onDestroy(); bruteForcer?.cancel() }
}
