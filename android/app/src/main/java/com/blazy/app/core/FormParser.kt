package com.blazy.app.core

import org.jsoup.Jsoup

data class FormInput(
    val name: String,
    val value: String,
    val type: String
)

data class LoginForm(
    val action: String,
    val method: String,
    val inputs: List<FormInput>
)

object FormParser {

    fun getLoginForm(html: String, baseUrl: String = ""): LoginForm? {
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return null

        for (form in doc.select("form")) {
            val inputs = mutableListOf<FormInput>()
            var hasPassword = false

            for (el in form.select("input, select, textarea")) {
                val type = el.attr("type").lowercase().ifEmpty { "text" }
                if (type == "submit" || type == "button" || type == "image") continue
                val name = el.attr("name").ifEmpty { continue }
                val value = el.`val`() ?: ""
                if (type == "password") hasPassword = true
                inputs.add(FormInput(name = name, value = value, type = type))
            }

            if (!hasPassword) continue

            val rawAction = form.attr("action").ifEmpty { baseUrl }
            val action = if (rawAction.startsWith("http")) rawAction
                         else resolveUrl(baseUrl, rawAction)
            val method = form.attr("method").lowercase().ifEmpty { "post" }

            return LoginForm(action = action, method = method, inputs = inputs)
        }
        return null
    }

    private fun resolveUrl(base: String, path: String): String {
        return runCatching {
            val baseUri = java.net.URI(base)
            baseUri.resolve(path).toString()
        }.getOrElse { base }
    }
}
