package com.ruankezhu.app.api

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap
import com.ruankezhu.app.datastore.HttpCookie as StoredCookie

class DuifenyiCookieJar(initialCookies: List<StoredCookie> = emptyList()) : CookieJar {
    private val cookiesByHost =
        ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()

    init {
        initialCookies.forEach { stored ->
            val host = normalizeHost(stored.host)
            if (host.isNotBlank() && stored.name.isNotBlank()) {
                val cookie = Cookie.Builder()
                    .domain(host)
                    .path("/")
                    .name(stored.name)
                    .value(stored.value)
                    .build()
                cookiesByHost.computeIfAbsent(host) { ConcurrentHashMap() }[stored.name] = cookie
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val target = cookiesByHost.computeIfAbsent(url.host) { ConcurrentHashMap() }
        cookies.forEach { cookie ->
            target[cookie.name] = cookie
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        cookiesByHost.values
            .flatMap { it.values }
            .filter { it.matches(url) }

    fun snapshot(): List<StoredCookie> = cookiesByHost.entries.flatMap { (host, cookies) ->
        cookies.values.map { cookie ->
            StoredCookie.newBuilder()
                .setHost("https://$host")
                .setName(cookie.name)
                .setValue(cookie.value)
                .build()
        }
    }

    private fun normalizeHost(raw: String): String =
        raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore(':')
            .trim()
            .trimStart('.')
}
