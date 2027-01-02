package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.BotWallDetector
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.optInt
import com.geminidesktop.android.domain.util.optJsonObject
import com.geminidesktop.android.domain.util.optString
import io.ktor.http.Cookie
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.ByteString.Companion.toByteString
import kotlin.concurrent.Volatile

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
    private val clock: () -> Long = AppClock::nowEpochMillis
) {
    private val mutex = Mutex()

    @Volatile
    private var cachedDay: String? = null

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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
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
        val json = LenientJsonParser.parseObjectOrNull(response.body) ?: return null
        val code = json.optInt("code", -1)
        val riskVerdict = BotWallDetector.inspectBilibiliJson(code, json.optString("message"))
        if (riskVerdict.blocked) {
            return BiliSessionMaterial(mixinKey = null, botWallReason = riskVerdict.reason)
        }
        if (code != 0) return null

        val data = json.optJsonObject("data") ?: return null
        val b3 = data.optString("b_3").trim()
        val b4 = data.optString("b_4").trim()
        val expiresAt = GMTDate(clock() + 24 * 60 * 60 * 1000L)
        val cookies = ArrayList<Cookie>(2)
        if (b3.isNotEmpty()) {
            cookies.add(
                Cookie(
                    name = "buvid3",
                    value = b3,
                    domain = "bilibili.com",
                    path = "/",
                    expires = expiresAt
                )
            )
        }
        if (b4.isNotEmpty()) {
            cookies.add(
                Cookie(
                    name = "buvid4",
                    value = b4,
                    domain = "bilibili.com",
                    path = "/",
                    expires = expiresAt
                )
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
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
        val json = LenientJsonParser.parseObjectOrNull(response.body) ?: return BiliSessionMaterial(null)
        val code = json.optInt("code", -1)
        // Note: guest `/nav` normally returns code = -101 ("账号未登录") while still providing `data.wbi_img`.
        val riskVerdict = BotWallDetector.inspectBilibiliJson(code, json.optString("message"))
        if (riskVerdict.blocked) {
            return BiliSessionMaterial(mixinKey = null, botWallReason = riskVerdict.reason)
        }

        val wbiImg = json.optJsonObject("data")?.optJsonObject("wbi_img")
            ?: return BiliSessionMaterial(mixinKey = null)
        val imgUrl = wbiImg.optString("img_url")
        val subUrl = wbiImg.optString("sub_url")
        val derived = deriveMixinKey(imgUrl, subUrl)
        return BiliSessionMaterial(mixinKey = derived)
    }

    private fun currentCnDate(): String =
        AppClock.formatCnIsoDateFromEpochMillis(clock())

    companion object {
        private const val SPI_URL = "https://api.bilibili.com/x/frontend/finger/spi"
        private const val NAV_URL = "https://api.bilibili.com/x/web-interface/nav"
        private val API_ORIGIN_URL = Url("https://api.bilibili.com/")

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
            wtsSeconds: Long = AppClock.nowEpochSeconds()
        ): String {
            val sorted = linkedMapOf<String, String>()
            params.forEach { (k, v) ->
                sorted[k] = FILTER_CHARS_REGEX.replace(v, "")
            }
            sorted["wts"] = wtsSeconds.toString()

            val encodedQuery = sorted.entries
                .sortedBy { it.key }
                .joinToString("&") { (k, v) ->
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
            value.encodeURLParameter(spaceToPlus = false)
                .replace("*", "%2A")
                .replace("%7E", "~")

        private fun md5Hex(input: String): String =
            input.encodeToByteArray().toByteString().md5().hex()
    }
}
