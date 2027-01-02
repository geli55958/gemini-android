package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.PlatformLock
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.http.Cookie
import io.ktor.http.Url
import io.ktor.http.renderCookieHeader

/**
 * Pure-Kotlin Ktor [CookiesStorage] isolated by registrable domain group (eTLD+1).
 *
 * Isolation guarantees:
 * - Cookies from `bilibili.com` never leak into `sogou.com`, `toutiao.com`, or `bing.com`.
 * - Expired cookies are pruned lazily on read and write.
 * - Individual domain buckets can be wiped on anti-bot resets without disturbing other engines.
 */
class DomainCookieJar(
    private val clock: () -> Long = AppClock::nowEpochMillis
) : CookiesStorage {

    private val lock = PlatformLock()
    private val buckets = LinkedHashMap<String, LinkedHashMap<String, StoredCookie>>()

    private data class StoredCookie(
        val cookie: Cookie,
        val domain: String,
        val hostOnly: Boolean,
        val path: String,
        val expiresAtMs: Long?
    )

    override suspend fun get(requestUrl: Url): List<Cookie> {
        val host = requestUrl.host.lowercase()
        val reqPath = requestUrl.encodedPath.ifEmpty { "/" }
        val isSecure = requestUrl.protocol.name.equals("https", ignoreCase = true)
        val bucketKey = domainBucketOf(host)
        val now = clock()
        return lock.withLock {
            val bucket = buckets[bucketKey] ?: return@withLock emptyList()
            pruneExpiredLocked(bucket, now)
            bucket.values
                .filter { matchesRequest(it, host, reqPath, isSecure) }
                .map { it.cookie }
        }
    }

    override suspend fun addCookie(requestUrl: Url, cookie: Cookie) {
        saveCookiesSync(requestUrl.host, listOf(cookie))
    }

    override fun close() {
        clearAll()
    }

    /** Seeds guest cookies (e.g., Bilibili `buvid3`/`buvid4`) directly into their domain bucket. */
    fun seedCookies(url: Url, cookies: List<Cookie>) {
        saveCookiesSync(url.host, cookies)
    }

    fun seedCookies(host: String, cookies: List<Cookie>) {
        saveCookiesSync(host, cookies)
    }

    fun clearDomain(host: String) {
        val bucketKey = domainBucketOf(host)
        lock.withLock { buckets.remove(bucketKey) }
    }

    fun clearAll() {
        lock.withLock { buckets.clear() }
    }

    fun snapshot(host: String): List<Cookie> {
        val bucketKey = domainBucketOf(host)
        val now = clock()
        return lock.withLock {
            val bucket = buckets[bucketKey] ?: return@withLock emptyList()
            pruneExpiredLocked(bucket, now)
            bucket.values.map { it.cookie }
        }
    }

    fun renderCookieHeaderFor(requestUrl: Url): String? {
        val host = requestUrl.host.lowercase()
        val reqPath = requestUrl.encodedPath.ifEmpty { "/" }
        val isSecure = requestUrl.protocol.name.equals("https", ignoreCase = true)
        val bucketKey = domainBucketOf(host)
        val now = clock()
        val matched = lock.withLock {
            val bucket = buckets[bucketKey] ?: return@withLock emptyList()
            pruneExpiredLocked(bucket, now)
            bucket.values
                .filter { matchesRequest(it, host, reqPath, isSecure) }
                .map { it.cookie }
        }
        if (matched.isEmpty()) return null
        return matched.joinToString("; ") { renderCookieHeader(it) }
    }

    private fun saveCookiesSync(requestHost: String, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val bucketKey = domainBucketOf(requestHost)
        val now = clock()
        lock.withLock {
            val bucket = buckets.getOrPut(bucketKey) { LinkedHashMap() }
            pruneExpiredLocked(bucket, now)
            for (cookie in cookies) {
                val rawDomain = cookie.domain?.trim()?.trimStart('.')?.lowercase()
                    ?.takeIf { it.isNotEmpty() }
                val hostOnly = rawDomain == null
                val effectiveDomain = rawDomain ?: requestHost.lowercase()
                if (domainBucketOf(effectiveDomain) != bucketKey) continue
                val effectivePath = cookie.path?.takeIf { it.isNotEmpty() } ?: "/"
                val expiresAtMs = resolveExpiryMs(cookie, now)
                val key = "${effectiveDomain}|${effectivePath}|${cookie.name}"
                if (expiresAtMs != null && expiresAtMs <= now) {
                    bucket.remove(key)
                } else {
                    bucket[key] = StoredCookie(
                        cookie = cookie.copy(domain = effectiveDomain, path = effectivePath),
                        domain = effectiveDomain,
                        hostOnly = hostOnly,
                        path = effectivePath,
                        expiresAtMs = expiresAtMs
                    )
                }
            }
        }
    }

    private fun resolveExpiryMs(cookie: Cookie, nowMs: Long): Long? {
        val maxAge = cookie.maxAge
        if (maxAge != null) {
            return if (maxAge <= 0) nowMs - 1L else nowMs + maxAge * 1000L
        }
        return cookie.expires?.timestamp
    }

    private fun pruneExpiredLocked(bucket: MutableMap<String, StoredCookie>, now: Long) {
        val iterator = bucket.entries.iterator()
        while (iterator.hasNext()) {
            val exp = iterator.next().value.expiresAtMs
            if (exp != null && exp <= now) {
                iterator.remove()
            }
        }
    }

    private fun matchesRequest(
        stored: StoredCookie,
        requestHost: String,
        requestPath: String,
        isSecure: Boolean
    ): Boolean {
        if (stored.cookie.secure && !isSecure) return false
        val domainMatches = if (stored.hostOnly) {
            requestHost == stored.domain
        } else {
            requestHost == stored.domain || requestHost.endsWith(".${stored.domain}")
        }
        if (!domainMatches) return false
        val path = stored.path
        if (path == "/" || requestPath == path) return true
        return requestPath.startsWith(if (path.endsWith("/")) path else "$path/")
    }

    companion object {
        private val MULTI_PART_SUFFIXES = setOf(
            "com.cn",
            "net.cn",
            "org.cn",
            "gov.cn",
            "edu.cn",
            "ac.cn",
            "co.uk",
            "co.jp",
            "com.hk",
            "com.tw"
        )

        /**
         * Derives the isolated domain bucket key (registrable eTLD+1) for a host.
         * Example: `wx.sogou.com` -> `sogou.com`, `api.bilibili.com` -> `bilibili.com`.
         */
        fun domainBucketOf(rawHost: String): String {
            val host = rawHost.trim().trimStart('.').lowercase()
            if (host.isEmpty()) return ""
            if (host == "localhost" || isIpLiteral(host)) return host
            val labels = host.split('.').filter { it.isNotEmpty() }
            if (labels.size <= 2) return labels.joinToString(".")
            val lastTwo = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
            return if (lastTwo in MULTI_PART_SUFFIXES && labels.size >= 3) {
                "${labels[labels.size - 3]}.$lastTwo"
            } else {
                lastTwo
            }
        }

        private fun isIpLiteral(host: String): Boolean {
            if (host.contains(':')) return true
            return host.all { it.isDigit() || it == '.' }
        }
    }
}
