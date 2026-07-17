package com.blazy.app.core

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class BlazyResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String>,
    val finalUrl: String
)

object Requester {

    private val client: OkHttpClient by lazy {
        // Trust all certificates (like Python's verify=False)
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val sslContext = SSLContext.getInstance("SSL").apply {
            init(null, arrayOf<TrustManager>(trustAll), java.security.SecureRandom())
        }
        OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .followRedirects(true)
            .connectTimeout(Config.timeout, TimeUnit.MILLISECONDS)
            .readTimeout(Config.timeout, TimeUnit.MILLISECONDS)
            .build()
    }

    fun get(url: String): BlazyResponse? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .build()
        client.newCall(request).execute().use { resp ->
            BlazyResponse(
                statusCode = resp.code,
                body = resp.body?.string() ?: "",
                headers = resp.headers.toMap(),
                finalUrl = resp.request.url.toString()
            )
        }
    }.getOrNull()

    fun post(url: String, payload: Map<String, String>): BlazyResponse? = runCatching {
        val formBody = FormBody.Builder().apply {
            payload.forEach { (k, v) -> add(k, v) }
        }.build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .post(formBody)
            .build()
        client.newCall(request).execute().use { resp ->
            BlazyResponse(
                statusCode = resp.code,
                body = resp.body?.string() ?: "",
                headers = resp.headers.toMap(),
                finalUrl = resp.request.url.toString()
            )
        }
    }.getOrNull()

    private fun okhttp3.Headers.toMap(): Map<String, String> =
        (0 until size).associate { name(it) to value(it) }
}
