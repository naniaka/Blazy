package com.blazy.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.blazy.app.core.EcosystemHub
import com.blazy.app.core.EcosystemOrchestrator
import com.blazy.app.databinding.ActivityWebKioskBinding
import kotlinx.coroutines.launch

class WebKioskActivity : AppCompatActivity() {

    private lateinit var b: ActivityWebKioskBinding
    private lateinit var terminal: TerminalSession
    private var terminalExpanded = false
    private var bruteForcer: BruteForcer? = null

    // ── JavaScript interface bridges Android ↔ xterm.js ──────────────────────
    inner class TerminalBridge {
        @JavascriptInterface
        fun writeInput(data: String) = terminal.write(data)

        @JavascriptInterface
        fun copilotSuggest(question: String) = terminal.copilotSuggest(question)

        @JavascriptInterface
        fun copilotExplain(command: String) = terminal.copilotExplain(command)

        @JavascriptInterface
        fun onResize(cols: Int, rows: Int) = terminal.resize(cols, rows)
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityWebKioskBinding.inflate(layoutInflater)
        setContentView(b.root)

        val startUrl = intent.getStringExtra("url") ?: "https://gmail.com"

        setupBrowser(startUrl)
        setupTerminal()
        setupControls(startUrl)
    }

    // ── Browser Setup ─────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupBrowser(startUrl: String) {
        b.webview.apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                // Chromium user agent — presents as Chrome on Android
                userAgentString = "Mozilla/5.0 (Linux; Android 13; Pixel 7) " +
                    "AppleWebKit/537.36 (KHTML, like Gecko) " +
                    "Chrome/120.0.0.0 Mobile Safari/537.36"
                setSupportZoom(true)
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    b.progressBrowser.progress = newProgress
                    b.progressBrowser.visibility = if (newProgress == 100)
                        android.view.View.GONE else android.view.View.VISIBLE
                }
                override fun onReceivedTitle(view: WebView, title: String) {
                    b.tvPageTitle.text = title
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    b.etUrl.setText(url)
                    // Auto-detect login page → notify ecosystem
                    view.evaluateJavascript("""
                        (function(){
                          var hasPass = document.querySelector('input[type=password]') != null;
                          var isGmail = location.href.indexOf('accounts.google.com') > -1 || location.href.indexOf('gmail') > -1;
                          return JSON.stringify({url: location.href, hasPassword: hasPass, isGmail: isGmail});
                        })()
                    """.trimIndent()) { result ->
                        if (result?.contains("\"hasPassword\":true") == true) {
                            val pageUrl = view.url ?: return@evaluateJavascript
                            EcosystemHub.log("WebKiosk", "🔑 Login form detected at $pageUrl")
                            if (result.contains("\"isGmail\":true")) {
                                EcosystemHub.log("WebKiosk", "📧 Gmail login page — orchestrator can target this")
                            }
                        }
                    }
                    // Auto-fill if credentials were passed via Intent
                    val user = intent.getStringExtra("autofill_user")
                    val pass = intent.getStringExtra("autofill_pass")
                    if (!user.isNullOrEmpty() && !pass.isNullOrEmpty()) {
                        view.evaluateJavascript("""
                            (function(){
                              var fields = document.querySelectorAll('input');
                              for(var f of fields){
                                if(f.type==='email'||f.type==='text') f.value='$user';
                                if(f.type==='password') f.value='$pass';
                              }
                            })()
                        """.trimIndent(), null)
                        EcosystemHub.log("WebKiosk", "✍ Auto-filled credentials from ecosystem")
                    }
                }
            }
            loadUrl(startUrl)
        }
    }

    // ── Terminal Setup ────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun setupTerminal() {
        terminal = TerminalSession(
            context = this,
            onOutput = { text ->
                // Push output from shell → xterm.js display
                val escaped = text
                    .replace("\\", "\\\\")
                    .replace("'", "\\'")
                    .replace("\r\n", "\n")
                b.webviewTerminal.post {
                    b.webviewTerminal.evaluateJavascript("writeOutput('${escaped}')", null)
                }
            },
            onExit = { code ->
                b.webviewTerminal.post {
                    b.webviewTerminal.evaluateJavascript(
                        "writeOutput('\\r\\n[Process exited with code $code]\\r\\n')", null
                    )
                }
            }
        )

        b.webviewTerminal.apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = true
            }
            addJavascriptInterface(TerminalBridge(), "Android")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    // Start shell only after xterm.js is ready
                    terminal.start()
                }
            }
            loadUrl("file:///android_asset/terminal/terminal.html")
        }
    }

    // ── Controls ──────────────────────────────────────────────────────────────

    private fun setupControls(startUrl: String) {
        b.etUrl.setText(startUrl)
        b.etUrl.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {
                navigateTo(b.etUrl.text.toString().trim())
                true
            } else false
        }

        b.btnBack.setOnClickListener    { if (b.webview.canGoBack()) b.webview.goBack() }
        b.btnForward.setOnClickListener { if (b.webview.canGoForward()) b.webview.goForward() }
        b.btnRefresh.setOnClickListener { b.webview.reload() }

        b.btnGmail.setOnClickListener {
            navigateTo("https://accounts.google.com/signin/v2/identifier?service=mail")
        }

        // Run Blazy against the currently open page
        b.btnBlazy.setOnClickListener { runBlazyOnCurrentPage() }

        // Toggle the terminal panel
        b.btnTerminal.setOnClickListener { toggleTerminal() }

        // Quick Copilot suggest button (always visible in terminal bar)
        b.btnCopilot.setOnClickListener {
            if (!terminalExpanded) toggleTerminal()
            // Trigger the Copilot suggest panel inside xterm.js
            b.webviewTerminal.evaluateJavascript("toggleSuggest()", null)
        }
    }

    private fun navigateTo(input: String) {
        val url = if (input.startsWith("http")) input else "https://$input"
        b.webview.loadUrl(url)
    }

    // ── Terminal Panel Toggle ────────────────────────────────────────────────

    private fun toggleTerminal() {
        terminalExpanded = !terminalExpanded
        val termContainer = b.terminalContainer
        if (terminalExpanded) {
            termContainer.visibility = android.view.View.VISIBLE
            b.btnTerminal.text = "▼ Terminal"
            // Resize terminal WebView after layout
            termContainer.post {
                b.webviewTerminal.evaluateJavascript("notifySize()", null)
            }
        } else {
            termContainer.visibility = android.view.View.GONE
            b.btnTerminal.text = "▲ Terminal"
        }
    }

    // ── Blazy on Current Page ────────────────────────────────────────────────

    private fun runBlazyOnCurrentPage() {
        val url = b.webview.url ?: run {
            Toast.makeText(this, "No page loaded", Toast.LENGTH_SHORT).show()
            return
        }
        // Route through orchestrator so all engines fire simultaneously
        if (EcosystemOrchestrator.isRunning) {
            EcosystemHub.log("WebKiosk", "⚡ Feeding $url to running orchestrator")
        } else {
            EcosystemOrchestrator.attack(url, this)
        }
        startActivity(Intent(this, OrchestratorActivity::class.java))
    }

    // ── Back button handling ─────────────────────────────────────────────────

    override fun onBackPressed() {
        when {
            terminalExpanded -> toggleTerminal()
            b.webview.canGoBack() -> b.webview.goBack()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        terminal.destroy()
        bruteForcer?.cancel()
    }
}
