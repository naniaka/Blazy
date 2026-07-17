package com.blazy.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.blazy.app.core.*
import com.blazy.app.databinding.ActivityOrchestratorBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class OrchestratorActivity : AppCompatActivity() {

    private lateinit var b: ActivityOrchestratorBinding
    private lateinit var logAdapter: StreamLogAdapter
    private lateinit var credAdapter: CredentialAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOrchestratorBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.title = "⚡ Ecosystem — Command Center"

        setupLog()
        setupCredentials()
        setupControls()
        observeEverything()
    }

    // ── Log stream ────────────────────────────────────────────────────────────

    private fun setupLog() {
        logAdapter = StreamLogAdapter()
        b.rvLog.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        b.rvLog.adapter = logAdapter
        // Replay history
        EcosystemHub.logHistory.takeLast(200).forEach { logAdapter.push(it) }
    }

    // ── Found credentials ─────────────────────────────────────────────────────

    private fun setupCredentials() {
        credAdapter = CredentialAdapter { cred ->
            // Tap a credential → open WebKiosk and auto-fill
            startActivity(Intent(this, WebKioskActivity::class.java).apply {
                putExtra("url", cred.target)
                putExtra("autofill_user", cred.username)
                putExtra("autofill_pass", cred.password)
            })
        }
        b.rvCredentials.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        b.rvCredentials.adapter = credAdapter
    }

    // ── Controls ──────────────────────────────────────────────────────────────

    private fun setupControls() {
        b.btnAttack.setOnClickListener {
            val target = b.etTarget.text.toString().trim()
            if (target.isEmpty()) { showError("Enter a target (email or URL)"); return@setOnClickListener }
            EcosystemOrchestrator.attack(target, this)
            b.btnAttack.isEnabled = false
            b.btnStop.isEnabled = true
        }

        b.btnStop.setOnClickListener {
            EcosystemOrchestrator.stop()
            b.btnAttack.isEnabled = true
            b.btnStop.isEnabled = false
        }

        b.btnKiosk.setOnClickListener {
            val target = b.etTarget.text.toString().trim().ifEmpty { "https://accounts.google.com/signin" }
            startActivity(Intent(this, WebKioskActivity::class.java).apply { putExtra("url", target) })
        }

        b.btnHtk.setOnClickListener {
            startActivity(Intent(this, HtkActivity::class.java))
        }

        b.btnProxies.setOnClickListener {
            lifecycleScope.launch {
                b.btnProxies.isEnabled = false
                b.btnProxies.text = "Fetching…"
                val n = ProxyManager.fetchFreeProxies { msg -> runOnUiThread { b.tvProxyStatus.text = msg } }
                val ok = ProxyManager.testPendingPool { _, result -> runOnUiThread { b.tvProxyStatus.text = "Verified: ${EcosystemHub.proxyPool.verifiedCount}" } }
                b.btnProxies.isEnabled = true
                b.btnProxies.text = "🔌 Proxies ($ok)"
            }
        }
    }

    // ── Observe everything ────────────────────────────────────────────────────

    private fun observeEverything() {
        // Orchestrator phase/status
        lifecycleScope.launch {
            EcosystemOrchestrator.status.collectLatest { s ->
                updatePhaseUi(s)
            }
        }

        // Live log stream
        lifecycleScope.launch {
            EcosystemHub.events.collect { event ->
                when (event) {
                    is EcosystemEvent.Log -> {
                        runOnUiThread { logAdapter.push(event); b.rvLog.smoothScrollToPosition(logAdapter.itemCount - 1) }
                    }
                    is EcosystemEvent.CredentialFound -> {
                        runOnUiThread { flashSuccess(event) }
                    }
                    is EcosystemEvent.StatsUpdate -> {
                        runOnUiThread { updateEngineCard(event.engine, event.stats) }
                    }
                    else -> {}
                }
            }
        }

        // Credentials list
        lifecycleScope.launch {
            EcosystemHub.credentials.collectLatest { list ->
                runOnUiThread { credAdapter.submitList(list) }
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updatePhaseUi(s: OrchestratorStatus) {
        val phaseEmoji = when (s.phase) {
            OrchestratorPhase.IDLE       -> "💤"
            OrchestratorPhase.PROXY_PRIME -> "🔌"
            OrchestratorPhase.WAVE_ATTACK -> "🌊"
            OrchestratorPhase.PIVOT       -> "🔁"
            OrchestratorPhase.ESCALATING  -> "⬆"
            OrchestratorPhase.SUCCESS     -> "✅"
            OrchestratorPhase.STOPPED     -> "⛔"
        }
        b.tvPhase.text = "$phaseEmoji ${s.phase.name.replace('_', ' ')}  •  Wave ${s.wave}"
        b.tvTotalAttempts.text = "Total attempts: ${s.totalAttempts}"
        b.tvProxyStatus.text = "Proxies: ${s.proxiesReady} ready"
        b.tvCredsCount.text = "${s.credentialsFound} found"

        val pulse = s.phase == OrchestratorPhase.WAVE_ATTACK || s.phase == OrchestratorPhase.PIVOT
        b.pulseIndicator.visibility = if (pulse) View.VISIBLE else View.INVISIBLE

        if (s.phase == OrchestratorPhase.SUCCESS || s.phase == OrchestratorPhase.STOPPED) {
            b.btnAttack.isEnabled = true
            b.btnStop.isEnabled = false
        }
    }

    private fun updateEngineCard(engine: String, stats: EngineStats) {
        val card = when (engine) {
            "Blazy"     -> b.cardBlazy
            "GmailSMTP" -> b.cardGmail
            else        -> return
        }
        card.tvAttempts.text  = "${stats.attempts}"
        card.tvPerMin.text    = "${String.format("%.0f", stats.attemptsPerMin)}/min"
        card.tvEta.text       = "ETA ${String.format("%.1f", stats.etaMinutes)}m"
        card.tvRemaining.text = "${stats.remaining} left"
    }

    private fun flashSuccess(event: EcosystemEvent.CredentialFound) {
        b.tvSuccessBanner.text = "🎯 ${event.engine}: ${event.username} / ${event.password}"
        b.tvSuccessBanner.visibility = View.VISIBLE
        b.successPanel.visibility = View.VISIBLE
    }

    private fun showError(msg: String) {
        EcosystemHub.log("UI", msg, LogLevel.ERROR)
    }
}

// ── Stream log adapter ────────────────────────────────────────────────────────

class StreamLogAdapter : RecyclerView.Adapter<StreamLogAdapter.VH>() {
    private val items = mutableListOf<EcosystemEvent.Log>()

    fun push(event: EcosystemEvent.Log) {
        items.add(event)
        if (items.size > 500) items.removeAt(0)
        notifyItemInserted(items.size - 1)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_stream_log, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val prefix = when (e.level) {
            LogLevel.SUCCESS -> "✅"
            LogLevel.ERROR   -> "❌"
            LogLevel.WARN    -> "⚠ "
            LogLevel.DEBUG   -> "·  "
            else             -> "   "
        }
        holder.tvSource.text = "[${e.source}]"
        holder.tvMsg.text = "$prefix ${e.message}"
        holder.tvMsg.setTextColor(when (e.level) {
            LogLevel.SUCCESS -> 0xFF3FB950.toInt()
            LogLevel.ERROR   -> 0xFFFF7B72.toInt()
            LogLevel.WARN    -> 0xFFD29922.toInt()
            else             -> 0xFFC9D1D9.toInt()
        })
        holder.tvSource.setTextColor(when (e.source) {
            "Blazy"       -> 0xFF58A6FF.toInt()
            "GmailSMTP"   -> 0xFFBC8CFF.toInt()
            "Orchestrator"-> 0xFFF78166.toInt()
            "ProxyManager"-> 0xFF39C5CF.toInt()
            "HTK"         -> 0xFFD29922.toInt()
            else          -> 0xFF8B949E.toInt()
        })
    }

    override fun getItemCount() = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvSource: TextView = v.findViewById(R.id.tv_log_source)
        val tvMsg: TextView    = v.findViewById(R.id.tv_log_msg)
    }
}

// ── Credentials adapter ───────────────────────────────────────────────────────

class CredentialAdapter(
    private val onClick: (FoundCredential) -> Unit
) : RecyclerView.Adapter<CredentialAdapter.VH>() {

    private var items = listOf<FoundCredential>()

    fun submitList(list: List<FoundCredential>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_credential_card, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val c = items[position]
        holder.tvEngine.text   = c.engine
        holder.tvTarget.text   = c.target
        holder.tvUsername.text = c.username
        holder.tvPassword.text = c.password
        holder.itemView.setOnClickListener { onClick(c) }
    }

    override fun getItemCount() = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvEngine: TextView   = v.findViewById(R.id.tv_cred_engine)
        val tvTarget: TextView   = v.findViewById(R.id.tv_cred_target)
        val tvUsername: TextView = v.findViewById(R.id.tv_cred_user)
        val tvPassword: TextView = v.findViewById(R.id.tv_cred_pass)
    }
}
