package com.blazy.app.core

import java.net.URI

data class Factors(
    val sameCode: Int = 0,
    val sameBody: String? = null,
    val samePlaintext: String? = null,
    val linesNum: Int = -1,
    val linesDiff: List<String>? = null,
    val sameHeaders: List<String>? = null,
    val sameRedirect: String? = null
)

object AnomalyDetector {

    fun define(r1: BlazyResponse, r2: BlazyResponse): Factors {
        var sameCode = 0
        var sameBody: String? = null
        var samePlaintext: String? = null
        var linesNum = -1
        var linesDiff: List<String>? = null
        var sameHeaders: List<String>? = null
        var sameRedirect: String? = null

        if (r1.statusCode == r2.statusCode) {
            sameCode = r1.statusCode
        }

        val h1 = r1.headers.keys.sorted()
        val h2 = r2.headers.keys.sorted()
        if (h1 == h2) sameHeaders = h1

        val path1 = runCatching { URI(r1.finalUrl).path }.getOrElse { "" }
        val path2 = runCatching { URI(r2.finalUrl).path }.getOrElse { "" }
        sameRedirect = if (path1 == path2) path1 else ""

        when {
            r1.body == r2.body -> sameBody = r1.body
            stripTags(r1.body) == stripTags(r2.body) -> samePlaintext = stripTags(r1.body)
            r1.body.count { it == '\n' } == r2.body.count { it == '\n' } ->
                linesNum = r1.body.count { it == '\n' }
            else -> linesDiff = diffLines(r1.body, r2.body)
        }

        return Factors(
            sameCode = sameCode,
            sameBody = sameBody,
            samePlaintext = samePlaintext,
            linesNum = linesNum,
            linesDiff = linesDiff,
            sameHeaders = sameHeaders,
            sameRedirect = sameRedirect
        )
    }

    fun compare(response: BlazyResponse, factors: Factors): String {
        val respHeaders = response.headers.keys.sorted()

        if (factors.sameCode != 0 && response.statusCode != factors.sameCode)
            return "http code"
        if (factors.sameHeaders != null && respHeaders != factors.sameHeaders)
            return "http headers"
        if (!factors.sameRedirect.isNullOrEmpty()) {
            val location = response.headers["Location"] ?: ""
            val locPath = runCatching { URI(location).path }.getOrElse { "" }
            if (locPath != factors.sameRedirect) return "redirection"
        }
        if (factors.sameBody != null && response.body != factors.sameBody)
            return "body"
        if (factors.linesNum >= 0 && response.body.count { it == '\n' } != factors.linesNum)
            return "number of lines"
        if (factors.samePlaintext != null && stripTags(response.body) != factors.samePlaintext)
            return "text length"
        if (factors.linesDiff != null) {
            for (line in factors.linesDiff) {
                if (line !in response.body) return "lines"
            }
        }
        return ""
    }

    private fun stripTags(html: String): String =
        html.replace(Regex("<[^>]+>"), "").trim()

    private fun diffLines(body1: String, body2: String): List<String> {
        val lines1 = body1.lines().toSet()
        val lines2 = body2.lines().toSet()
        return lines1.intersect(lines2).filter { it.isNotBlank() }
    }
}
