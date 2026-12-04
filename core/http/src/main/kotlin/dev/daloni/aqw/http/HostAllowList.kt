package dev.daloni.aqw.http

import java.io.IOException
import okhttp3.HttpUrl

class HostAllowList(hosts: Set<String>, private val allowCleartext: Boolean = false) {
    private val allowedHosts = hosts.map(String::lowercase).toSet()

    internal fun check(url: HttpUrl) {
        if (url.host !in allowedHosts || (!url.isHttps && !allowCleartext) ||
            url.username.isNotEmpty() || url.password.isNotEmpty()
        ) {
            throw IOException("Request origin is not allowed")
        }
    }

    companion object {
        val PROVIDERS = setOf("api.anthropic.com", "platform.claude.com", "chatgpt.com", "auth.openai.com")
    }
}
