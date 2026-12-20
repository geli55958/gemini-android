package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.BotWallDetector
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CnSearchProvider
import com.geminidesktop.android.data.search.cn.ProviderResult
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.EngineFailureClass
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    private val clock: () -> Long = System::currentTimeMillis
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
            "$PUBLIC_SEARCH_URL?keyword=${URLEncoder.encode(query, "UTF-8")}"
        }

        val response = try {
            http.get(
                url = url,
                extraHeaders = BiliWbiSigner.BILI_HEADERS,
                acceptJson = true
            )
        } catch (e: IOException) {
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
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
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

        val sections = root.optJSONObject("data")?.optJSONArray("result")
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
        sections: JSONArray,
        preferredType: String,
        limit: Int,
        out: MutableList<CnSearchHit>,
        seenUrls: MutableSet<String>
    ) {
        for (i in 0 until sections.length()) {
            if (out.size >= limit) return
            val section = sections.optJSONObject(i) ?: continue
            val sectionType = section.optString("result_type")
            if (!sectionType.equals(preferredType, ignoreCase = true)) continue
            val items = section.optJSONArray("data") ?: continue

            for (j in 0 until items.length()) {
                if (out.size >= limit) return
                val item = items.optJSONObject(j) ?: continue
                val hit = parseItem(item) ?: continue
                if (seenUrls.add(hit.url)) {
                    out.add(hit)
                }
            }
        }
    }

    private fun parseItem(item: JSONObject): CnSearchHit? {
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
        return Jsoup.parseBodyFragment(raw).text().replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun formatEpochSeconds(epochSeconds: Long): String =
        Instant.ofEpochSecond(epochSeconds).atZone(CN_ZONE).format(DATE_FMT)

    companion object {
        const val DEFAULT_LIMIT = 3
        private const val PUBLIC_SEARCH_URL = "https://api.bilibili.com/x/web-interface/search/all/v2"
        private const val WBI_SEARCH_URL = "https://api.bilibili.com/x/web-interface/wbi/search/all/v2"
        private val BVID_REGEX = Regex("^BV[0-9A-Za-z]{6,}$")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val CN_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    }
}
