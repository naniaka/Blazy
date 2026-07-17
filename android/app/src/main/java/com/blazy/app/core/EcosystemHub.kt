package com.blazy.app.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

// ── Events broadcast across the entire ecosystem ────────────────────────────

sealed class EcosystemEvent {
    data class CredentialFound(
        val engine: String,       // "Blazy" | "GmailSMTP" | "Hydra" | "HTK"
        val target: String,
        val username: String,
        val password: String,
        val extra: Map<String, String> = emptyMap()
    ) : EcosystemEvent()

    data class AttackStarted(val engine: String, val target: String) : EcosystemEvent()
    data class AttackStopped(val engine: String, val target: String, val found: Boolean) : EcosystemEvent()
    data class ProxyVerified(val proxy: String, val type: String) : EcosystemEvent()
    data class ProxyFailed(val proxy: String) : EcosystemEvent()
    data class Log(val source: String, val message: String, val level: LogLevel = LogLevel.INFO) : EcosystemEvent()
    data class StatsUpdate(val engine: String, val stats: EngineStats) : EcosystemEvent()
    data class WordlistLoaded(val name: String, val count: Int) : EcosystemEvent()
}

enum class LogLevel { DEBUG, INFO, WARN, ERROR, SUCCESS }

data class EngineStats(
    val attempts: Int = 0,
    val failed: Int = 0,
    val found: Int = 0,
    val attemptsPerMin: Double = 0.0,
    val etaMinutes: Double = 0.0,
    val activeThreads: Int = 0,
    val remaining: Int = 0,
    val elapsedSec: Double = 0.0
)

data class FoundCredential(
    val engine: String,
    val target: String,
    val username: String,
    val password: String,
    val timestamp: Long = System.currentTimeMillis(),
    val extra: Map<String, String> = emptyMap()
)

// ── EcosystemHub — singleton central bus ────────────────────────────────────

object EcosystemHub {

    // Event bus — all components emit and listen here
    private val _events = MutableSharedFlow<EcosystemEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<EcosystemEvent> = _events.asSharedFlow()

    // ── Shared credential store ───────────────────────────────────────────────
    private val _credentials = MutableStateFlow<List<FoundCredential>>(emptyList())
    val credentials: StateFlow<List<FoundCredential>> = _credentials.asStateFlow()

    fun addCredential(cred: FoundCredential) {
        _credentials.value = _credentials.value + cred
        emit(EcosystemEvent.CredentialFound(cred.engine, cred.target, cred.username, cred.password, cred.extra))
        log("EcosystemHub", "🎯 CRED FOUND [${cred.engine}] ${cred.target} → ${cred.username}:${cred.password}", LogLevel.SUCCESS)
    }

    // ── Shared proxy pool ─────────────────────────────────────────────────────
    val proxyPool = ProxyPool()

    // ── Shared wordlist manager ───────────────────────────────────────────────
    val wordlists = WordlistStore()

    // ── Engine stats ──────────────────────────────────────────────────────────
    private val _engineStats = MutableStateFlow<Map<String, EngineStats>>(emptyMap())
    val engineStats: StateFlow<Map<String, EngineStats>> = _engineStats.asStateFlow()

    fun updateStats(engine: String, stats: EngineStats) {
        _engineStats.value = _engineStats.value + (engine to stats)
        emit(EcosystemEvent.StatsUpdate(engine, stats))
    }

    // ── Ecosystem-wide log stream ─────────────────────────────────────────────
    private val _logHistory = CopyOnWriteArrayList<EcosystemEvent.Log>()
    val logHistory: List<EcosystemEvent.Log> get() = _logHistory.toList()

    fun log(source: String, message: String, level: LogLevel = LogLevel.INFO) {
        val event = EcosystemEvent.Log(source, message, level)
        _logHistory.add(event)
        if (_logHistory.size > 2000) _logHistory.removeAt(0)
        emit(event)
    }

    // ── Emit any event ────────────────────────────────────────────────────────
    fun emit(event: EcosystemEvent) {
        _events.tryEmit(event)
    }
}

// ── Shared Proxy Pool ─────────────────────────────────────────────────────────

class ProxyPool {
    private val _verified = CopyOnWriteArrayList<String>()
    private val _failed = CopyOnWriteArrayList<String>()
    private val _pending = CopyOnWriteArrayList<String>()

    val verified: List<String> get() = _verified.toList()
    val failed: List<String> get() = _failed.toList()
    val pending: List<String> get() = _pending.toList()

    fun addPending(proxies: List<String>) {
        _pending.addAllAbsent(proxies)
        EcosystemHub.log("ProxyPool", "Added ${proxies.size} proxies to test queue")
    }

    fun markVerified(proxy: String, type: String = "HTTP") {
        _pending.remove(proxy)
        _verified.addIfAbsent(proxy)
        EcosystemHub.emit(EcosystemEvent.ProxyVerified(proxy, type))
    }

    fun markFailed(proxy: String) {
        _pending.remove(proxy)
        _failed.addIfAbsent(proxy)
    }

    fun getRandom(): String? = if (_verified.isNotEmpty()) _verified.random() else null

    fun getNext(): String? {
        if (_verified.isEmpty()) return null
        val proxy = _verified.first()
        _verified.remove(proxy)
        _verified.add(proxy) // rotate to back
        return proxy
    }

    fun clear() { _verified.clear(); _failed.clear(); _pending.clear() }

    val verifiedCount get() = _verified.size
    val isReady get() = _verified.isNotEmpty()
}

// ── Shared Wordlist Store ─────────────────────────────────────────────────────

class WordlistStore {
    private val _usernames = CopyOnWriteArrayList<String>()
    private val _passwords = CopyOnWriteArrayList<String>()
    private val _custom = mutableMapOf<String, List<String>>()

    val usernames: List<String> get() = _usernames.toList()
    val passwords: List<String> get() = _passwords.toList()

    fun setUsernames(list: List<String>) {
        _usernames.clear(); _usernames.addAll(list)
        EcosystemHub.emit(EcosystemEvent.WordlistLoaded("usernames", list.size))
    }

    fun setPasswords(list: List<String>) {
        _passwords.clear(); _passwords.addAll(list)
        EcosystemHub.emit(EcosystemEvent.WordlistLoaded("passwords", list.size))
    }

    fun setCustom(name: String, list: List<String>) {
        _custom[name] = list
        EcosystemHub.emit(EcosystemEvent.WordlistLoaded(name, list.size))
    }

    fun getCustom(name: String): List<String> = _custom[name] ?: emptyList()

    val passwordCount get() = _passwords.size
    val usernameCount get() = _usernames.size
}
