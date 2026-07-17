package com.blazy.app.core

import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Proxy Manager — Kotlin port of proxy_manager.py
 *
 * Tests HTTP/SOCKS proxies for liveness and fetches free proxy lists from online sources.
 * All verified proxies are pushed into EcosystemHub.proxyPool so the Gmail brute forcer
 * and Blazy web engine can both draw from the same pool.
 */
object ProxyManager {

    private const val SOURCE = "ProxyManager"
    private val TEST_URL = "https://httpbin.org/ip"
    private val TIMEOUT_SEC = 10L

    // Free proxy sources (matching proxy_manager.py)
    private val PROXY_SOURCES = listOf(
        "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/http.txt",
        "https://raw.githubusercontent.com/ShiftyTR/Proxy-List/master/http.txt",
        "https://raw.githubusercontent.com/clarketm/proxy-list/master/proxy-list-raw.txt",
        "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/http.txt"
    )

    // ── Fetch free proxies from online sources ────────────────────────────────

    suspend fun fetchFreeProxies(onProgress: (String) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        EcosystemHub.log(SOURCE, "🌐 Fetching free proxies from ${PROXY_SOURCES.size} sources…")
        val all = mutableSetOf<String>()
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        for (url in PROXY_SOURCES) {
            runCatching {
                val req = Request.Builder().url(url).build()
                val body = client.newCall(req).execute().use { it.body?.string() ?: "" }
                val proxies = body.lines().map { it.trim() }.filter { it.matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+:\\d+")) }
                all.addAll(proxies)
                val msg = "Fetched ${proxies.size} from $url"
                EcosystemHub.log(SOURCE, msg)
                onProgress(msg)
            }.onFailure {
                EcosystemHub.log(SOURCE, "⚠ Failed $url: ${it.message}", LogLevel.WARN)
            }
        }

        EcosystemHub.proxyPool.addPending(all.toList())
        EcosystemHub.log(SOURCE, "✔ ${all.size} unique proxies fetched, queued for testing")
        onProgress("${all.size} proxies queued")
        all.size
    }

    // ── Test a batch of proxies in parallel ───────────────────────────────────

    suspend fun testAll(
        proxies: List<String>,
        onResult: (proxy: String, ok: Boolean) -> Unit = { _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        EcosystemHub.log(SOURCE, "🔍 Testing ${proxies.size} proxies…")
        var working = 0

        proxies.chunked(20).forEach { chunk ->
            chunk.map { proxy ->
                async { testProxy(proxy, onResult) }
            }.awaitAll().forEach { ok -> if (ok) working++ }
        }

        EcosystemHub.log(SOURCE, "✅ $working/${proxies.size} proxies working")
        working
    }

    // ── Test pending pool proxies ─────────────────────────────────────────────

    suspend fun testPendingPool(onResult: (String, Boolean) -> Unit = { _, _ -> }): Int =
        testAll(EcosystemHub.proxyPool.pending.toList(), onResult)

    // ── Test a single proxy ───────────────────────────────────────────────────

    suspend fun testProxy(proxyString: String, onResult: (String, Boolean) -> Unit = { _, _ -> }): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val parts = proxyString.split(":")
                val host = parts[0]; val port = parts[1].toInt()
                val javaProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))

                val client = OkHttpClient.Builder()
                    .proxy(javaProxy)
                    .connectTimeout(TIMEOUT_SEC, TimeUnit.SECONDS)
                    .readTimeout(TIMEOUT_SEC, TimeUnit.SECONDS)
                    .build()

                val resp = client.newCall(Request.Builder().url(TEST_URL).build()).execute()
                val ok = resp.isSuccessful
                resp.close()
                ok
            }.getOrElse { false }.also { ok ->
                if (ok) {
                    EcosystemHub.proxyPool.markVerified(proxyString, "HTTP")
                    EcosystemHub.log(SOURCE, "✔ $proxyString", LogLevel.SUCCESS)
                } else {
                    EcosystemHub.proxyPool.markFailed(proxyString)
                    EcosystemHub.log(SOURCE, "✗ $proxyString", LogLevel.DEBUG)
                }
                onResult(proxyString, ok)
            }
        }

    // ── Load proxies from raw text (one per line) ─────────────────────────────

    fun loadFromText(raw: String): Int {
        val proxies = raw.lines()
            .map { it.trim() }
            .filter { it.matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+:\\d+")) }
        EcosystemHub.proxyPool.addPending(proxies)
        EcosystemHub.log(SOURCE, "Loaded ${proxies.size} proxies from text")
        return proxies.size
    }
}
