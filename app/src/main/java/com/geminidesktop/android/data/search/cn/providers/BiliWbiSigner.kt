package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.BotWallDetector
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.domain.model.CnEngineId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class BiliSessionMaterial(
    val mixinKey: String?,
    val botWallReason: String? = null,
    val retryAfterHeader: String? = null
)

/**
 * Lightweight guest `buvid3`/`buvid4` initializer and WBI signer for Bilibili public APIs.
 *
 * Caches guest cookies and derived 32-char `mixin_key` in memory per natural calendar day
 * (`Asia/Shanghai`) so normal searches pay zero extra roundtrips after the first daily warmup.
 */
class BiliWbiSigner(
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()

    @Volatile
    private var cachedDay: LocalDate? = null

    @Volatile
    private var buvidSeeded: Boolean = false

    @Volatile
    private var cachedMixinKey: String? = null

    suspend fun prepare(http: CnHttpClient): BiliSessionMaterial {
        val today = currentCnDate()
        if (cachedDay == today && buvidSeeded && cachedMixinKey != null) {
            return BiliSessionMaterial(mixinKey = cachedMixinKey)
        }

        return mutex.withLock {
            val lockedToday = currentCnDate()
            if (cachedDay != lockedToday) {
                cachedDay = lockedToday
                buvidSeeded = false
                cachedMixinKey = null
            }

            if (!buvidSeeded) {
                val spiBlocked = fetchGuestBuvid(http)
                if (spiBlocked != null) return@withLock spiBlocked
            }

            if (cachedMixinKey == null) {
                val navResult = fetchMixinKey(http)
                if (navResult.botWallReason != null) return@withLock navResult
                cachedMixinKey = navResult.mixinKey
            }

            BiliSessionMaterial(mixinKey = cachedMixinKey)
        }
    }

    fun invalidate() {
        cachedDay = null
        buvidSeeded = false
        cachedMixinKey = null
    }

    private suspend fun fetchGuestBuvid(http: CnHttpClient): BiliSessionMaterial? {
        val response = try {
            http.get(
                url = SPI_URL,
                extraHeaders = BILI_HEADERS,
                acceptJson = true
            )
        } catch (_: IOException) {
            // Transient network failure: allow caller to fall back cleanly without poisoning cache.
            return null
        }

        val verdict = BotWallDetector.inspectResponse(CnEngineId.BILIBILI, response)
        if (verdict.blocked) {
            return BiliSessionMaterial(
                mixinKey = null,
                botWallReason = verdict.reason ?: "bilibili spi bot-wall",
                retryAfterHeader = verdict.retryAfterHeader
            )
        }

        if (!response.isSuccessful) return null
        val json = runCatching { JSONObject(response.body) }.getOrNull() ?: return null
        val code = json.optInt("code", -1)
        val riskVerdict = BotWallDetector.inspectBilibiliJson(code, json.optString("message"))
        if (riskVerdict.blocked) {
            return BiliSessionMaterial(mixinKey = null, botWallReason = riskVerdict.reason)
        }
        if (code != 0) return null

        val data = json.optJSONObject("data") ?: return null
        val b3 = data.optString("b_3").trim()
        val b4 = data.optString("b_4").trim()
        val expiresAt = clock() + 24 * 60 * 60 * 1000L
        val cookies = ArrayList<Cookie>(2)
        if (b3.isNotEmpty()) {
            cookies.add(
                Cookie.Builder()
                    .name("buvid3")
                    .value(b3)
                    .domain("bilibili.com")
                    .path("/")
                    .expiresAt(expiresAt)
                    .build()
            )
        }
        if (b4.isNotEmpty()) {
            cookies.add(
                Cookie.Builder()
                    .name("buvid4")
                    .value(b4)
                    .domain("bilibili.com")
                    .path("/")
                    .expiresAt(expiresAt)
                    .build()
            )
        }
        if (cookies.isNotEmpty()) {
            http.cookieJar.seedCookies(API_ORIGIN_URL, cookies)
            buvidSeeded = true
        }
        return null
    }

    private suspend fun fetchMixinKey(http: CnHttpClient): BiliSessionMaterial {
        val response = try {
            http.get(
                url = NAV_URL,
                extraHeaders = BILI_HEADERS,
                acceptJson = true
            )
        } catch (_: IOException) {
            return BiliSessionMaterial(mixinKey = null)
        }

        val verdict = BotWallDetector.inspectResponse(CnEngineId.BILIBILI, response)
        if (verdict.blocked) {
            return BiliSessionMaterial(
                mixinKey = null,
                botWallReason = verdict.reason ?: "bilibili nav bot-wall",
                retryAfterHeader = verdict.retryAfterHeader
            )
        }

        if (!response.isSuccessful) return BiliSessionMaterial(mixinKey = null)
        val json = runCatching { JSONObject(response.body) }.getOrNull() ?: return BiliSessionMaterial(null)
        val code = json.optInt("code", -1)
        // Note: guest `/nav` normally returns code = -101 ("账号未登录") while still providing `data.wbi_img`.
        val riskVerdict = BotWallDetector.inspectBilibiliJson(code, json.optString("message"))
        if (riskVerdict.blocked) {
            return BiliSessionMaterial(mixinKey = null, botWallReason = riskVerdict.reason)
        }

        val wbiImg = json.optJSONObject("data")?.optJSONObject("wbi_img")
            ?: return BiliSessionMaterial(mixinKey = null)
        val imgUrl = wbiImg.optString("img_url")
        val subUrl = wbiImg.optString("sub_url")
        val derived = deriveMixinKey(imgUrl, subUrl)
        return BiliSessionMaterial(mixinKey = derived)
    }

    private fun currentCnDate(): LocalDate =
        Instant.ofEpochMilli(clock()).atZone(CN_ZONE).toLocalDate()

    companion object {
        private const val SPI_URL = "https://api.bilibili.com/x/frontend/finger/spi"
        private const val NAV_URL = "https://api.bilibili.com/x/web-interface/nav"
        private val API_ORIGIN_URL = "https://api.bilibili.com/".toHttpUrl()
        private val CN_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

        val BILI_HEADERS: Map<String, String> = mapOf(
            "Referer" to "https://www.bilibili.com",
            "Origin" to "https://www.bilibili.com"
        )

        private val MIXIN_KEY_ENC_TAB = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
        )

        private val FILTER_CHARS_REGEX = Regex("[!'()*]")

        fun deriveMixinKey(imgUrl: String, subUrl: String): String? {
            val imgKey = extractStem(imgUrl)
            val subKey = extractStem(subUrl)
            val raw = imgKey + subKey
            if (raw.length < 64) return null
            val out = StringBuilder(32)
            for (i in 0 until 32) {
                out.append(raw[MIXIN_KEY_ENC_TAB[i]])
            }
            return out.toString()
        }

        fun signQuery(
            params: Map<String, String>,
            mixinKey: String,
            wtsSeconds: Long = System.currentTimeMillis() / 1000L
        ): String {
            val sorted = sortedMapOf<String, String>()
            params.forEach { (k, v) ->
                sorted[k] = FILTER_CHARS_REGEX.replace(v, "")
            }
            sorted["wts"] = wtsSeconds.toString()

            val encodedQuery = sorted.entries.joinToString("&") { (k, v) ->
                "${encodeRfc3986(k)}=${encodeRfc3986(v)}"
            }
            val wRid = md5Hex(encodedQuery + mixinKey)
            return "$encodedQuery&w_rid=$wRid"
        }

        private fun extractStem(url: String): String {
            val afterSlash = url.substringAfterLast('/').substringBefore('?')
            return afterSlash.substringBeforeLast('.', afterSlash)
        }

        private fun encodeRfc3986(value: String): String =
            URLEncoder.encode(value, "UTF-8")
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~")

        private fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(String.format("%02x", b.toInt() and 0xFF))
            }
            return sb.toString()
        }
    }
}
