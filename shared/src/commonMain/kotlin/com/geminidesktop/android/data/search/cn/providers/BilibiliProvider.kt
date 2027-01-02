package com.geminidesktop.android.data.search.cn.providers

import com.fleeksoft.ksoup.Ksoup
import com.geminidesktop.android.data.search.cn.BotWallDetector
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CnSearchProvider
import com.geminidesktop.android.data.search.cn.ProviderResult
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.optInt
import com.geminidesktop.android.domain.util.optJsonArray
import com.geminidesktop.android.domain.util.optJsonObject
import com.geminidesktop.android.domain.util.optLong
import com.geminidesktop.android.domain.util.optString
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Bilibili public search provider (default Top 3).
 *
 * Uses guest `buvid3` + daily cached WBI signing (`/x/web-interface/wbi/search/all/v2`),
 * gracefully falling back to `/x/web-interface/search/all/v2` if WBI nav key is unavailable.
 */
class BilibiliProvider(
    private val http: CnHttpClient,
    private val signer: BiliWbiSigner = BiliWbiSigner(),
    override val defaultLimit: Int = DEFAULT_LIMIT,
    private val clock: () -> Long = AppClock::nowEpochMillis
) : CnSearchProvider {

    override val id: CnEngineId = CnEngineId.BILIBILI

    override suspend fun search(query: String, limit: Int): ProviderResult {
        val material = signer.prepare(http)
        if (material.botWallReason != null) {
            return ProviderResult.BotWall(
                reason = material.botWallReason,
                retryAfterHeader = material.retryAfterHeader
            )
        }

        val url = if (!material.mixinKey.isNullOrBlank()) {
            val signed = BiliWbiSigner.signQuery(
                params = mapOf("keyword" to query),
                mixinKey = material.mixinKey,
                wtsSeconds = clock() / 1000L
            )
            "$WBI_SEARCH_URL?$signed"
        } else {
            "$PUBLIC_SEARCH_URL?keyword=${query.encodeURLParameter()}"
        }

        val response = try {
            http.get(
                url = url,
                extraHeaders = BiliWbiSigner.BILI_HEADERS,
                acceptJson = true
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, e.message ?: "bilibili network error")
        }

        val httpVerdict = BotWallDetector.inspectResponse(id, response)
        if (httpVerdict.blocked) {
            signer.invalidate()
            return ProviderResult.BotWall(
                reason = httpVerdict.reason ?: "bilibili HTTP bot-wall",
                retryAfterHeader = httpVerdict.retryAfterHeader
            )
        }

        if (!response.isSuccessful) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, "bilibili HTTP ${response.statusCode}")
        }

        if (response.body.isBlank()) {
            return ProviderResult.Error(EngineFailureClass.EMPTY, "bilibili empty body")
        }

        return parseJson(response.body, limit.coerceAtLeast(1))
    }

    internal fun parseJson(rawJson: String, limit: Int = defaultLimit): ProviderResult {
        val root = LenientJsonParser.parseObjectOrNull(rawJson)
            ?: return ProviderResult.Error(EngineFailureClass.PARSE_ERROR, "bilibili invalid JSON")

        val code = root.optInt("code", Int.MIN_VALUE)
        val message = root.optString("message", "")
        val riskVerdict = BotWallDetector.inspectBilibiliJson(code, message)
        if (riskVerdict.blocked) {
            signer.invalidate()
            return ProviderResult.BotWall(riskVerdict.reason ?: "bilibili risk code $code")
        }
        if (code != 0) {
            return ProviderResult.Error(
                failureClass = EngineFailureClass.TRANSIENT,
                reason = "bilibili API error code=$code ($message)"
            )
        }

        val sections = root.optJsonObject("data")?.optJsonArray("result")
            ?: return ProviderResult.Success(emptyList())

        val hits = ArrayList<CnSearchHit>(limit)
        val seenUrls = HashSet<String>()

        // Pass 1: prioritize video sections.
        collectFromSections(sections, preferredType = "video", limit = limit, out = hits, seenUrls = seenUrls)
        // Pass 2: supplement with article sections if under limit.
        if (hits.size < limit) {
            collectFromSections(sections, preferredType = "article", limit = limit, out = hits, seenUrls = seenUrls)
        }

        return ProviderResult.Success(hits)
    }

    private fun collectFromSections(
        sections: JsonArray,
        preferredType: String,
        limit: Int,
        out: MutableList<CnSearchHit>,
        seenUrls: MutableSet<String>
    ) {
        for (sectionElem in sections) {
            if (out.size >= limit) return
            val section = sectionElem as? JsonObject ?: continue
            val sectionType = section.optString("result_type")
            if (!sectionType.equals(preferredType, ignoreCase = true)) continue
            val items = section.optJsonArray("data") ?: continue

            for (itemElem in items) {
                if (out.size >= limit) return
                val item = itemElem as? JsonObject ?: continue
                val hit = parseItem(item) ?: continue
                if (seenUrls.add(hit.url)) {
                    out.add(hit)
                }
            }
        }
    }

    private fun parseItem(item: JsonObject): CnSearchHit? {
        val bvid = item.optString("bvid").trim()
        val rawUrl = item.optString("arcurl").trim()
        val standardUrl = when {
            BVID_REGEX.matches(bvid) -> "https://www.bilibili.com/video/$bvid"
            rawUrl.startsWith("http://", ignoreCase = true) -> "https://" + rawUrl.removePrefix("http://")
            rawUrl.startsWith("https://", ignoreCase = true) -> rawUrl
            rawUrl.startsWith("//") -> "https:$rawUrl"
            else -> ""
        }
        if (standardUrl.isEmpty()) return null

        val rawTitle = item.optString("title")
        val cleanTitle = stripHtml(rawTitle).ifBlank { bvid }
        if (cleanTitle.isBlank()) return null

        val rawDesc = item.optString("description").ifBlank { item.optString("desc") }
        val cleanDesc = stripHtml(rawDesc)
        val author = stripHtml(item.optString("author"))

        val pubEpoch = item.optLong("pubdate", 0L).takeIf { it > 0L }
            ?: item.optLong("senddate", 0L).takeIf { it > 0L }
            ?: 0L
        val publishedHint = if (pubEpoch > 0L) formatEpochSeconds(pubEpoch) else ""

        return CnSearchHit(
            engine = id,
            title = cleanTitle,
            url = standardUrl,
            snippet = cleanDesc,
            publishedHint = publishedHint,
            sourceName = author
        )
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return Ksoup.parseBodyFragment(raw).text().replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun formatEpochSeconds(epochSeconds: Long): String =
        AppClock.formatCnIsoDateFromEpochSeconds(epochSeconds)

    companion object {
        const val DEFAULT_LIMIT = 3
        private const val PUBLIC_SEARCH_URL = "https://api.bilibili.com/x/web-interface/search/all/v2"
        private const val WBI_SEARCH_URL = "https://api.bilibili.com/x/web-interface/wbi/search/all/v2"
        private val BVID_REGEX = Regex("^BV[0-9A-Za-z]{6,}$")
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
