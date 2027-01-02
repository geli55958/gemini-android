package com.geminidesktop.android.data.search.cn.providers

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.geminidesktop.android.data.search.cn.BotWallDetector
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CnSearchProvider
import com.geminidesktop.android.data.search.cn.ProviderResult
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.optBoolean
import com.geminidesktop.android.domain.util.optInt
import com.geminidesktop.android.domain.util.optLong
import com.geminidesktop.android.domain.util.optString
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/**
 * Toutiao search provider (`so.toutiao.com`, default Top 3).
 *
 * Extracts structured article results from Toutiao's embedded JSON island (with Jsoup DOM fallback),
 * strictly filtering out promotional/ad cards, `profile.zjurl.cn` author redirects, and empty-snippet hits.
 */
class ToutiaoProvider(
    private val http: CnHttpClient,
    override val defaultLimit: Int = DEFAULT_LIMIT
) : CnSearchProvider {

    override val id: CnEngineId = CnEngineId.TOUTIAO

    override suspend fun search(query: String, limit: Int): ProviderResult {
        val encoded = query.encodeURLParameter()
        val url = "$SEARCH_URL?keyword=$encoded&pd=synthesis&dvpf=pc"
        val response = try {
            http.get(
                url = url,
                extraHeaders = mapOf("Referer" to "https://so.toutiao.com/"),
                acceptJson = false
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, e.message ?: "toutiao network error")
        }

        val verdict = BotWallDetector.inspectResponse(id, response)
        if (verdict.blocked) {
            return ProviderResult.BotWall(
                reason = verdict.reason ?: "toutiao bot-wall",
                retryAfterHeader = verdict.retryAfterHeader
            )
        }

        if (!response.isSuccessful) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, "toutiao HTTP ${response.statusCode}")
        }

        if (response.body.isBlank()) {
            return ProviderResult.BotWall("toutiao: abnormal blank response")
        }

        val parsed = parseHtml(response.body, limit.coerceAtLeast(1))
        if (parsed.isEmpty()) {
            if (isGenuineNoResultPage(response.body)) {
                return ProviderResult.Success(emptyList())
            }
            // If page contains neither genuine search shell nor article data, treat as abnormal empty shell.
            if (!hasSearchShell(response.body)) {
                return ProviderResult.BotWall("toutiao: abnormal empty shell (${response.body.length} chars)")
            }
            return ProviderResult.Success(emptyList())
        }

        return ProviderResult.Success(parsed)
    }

    internal fun parseHtml(html: String, limit: Int = defaultLimit): List<CnSearchHit> {
        val fromJson = parseEmbeddedJsonObjects(html, limit)
        if (fromJson.isNotEmpty()) return fromJson
        return parseDomCards(html, limit)
    }

    private fun parseEmbeddedJsonObjects(html: String, limit: Int): List<CnSearchHit> {
        val results = ArrayList<CnSearchHit>(limit)
        val seenUrls = HashSet<String>()

        // Unescape JS string-encoded script payloads if `"article_url"` only appears escaped.
        val source = if (html.contains("\"article_url\"")) {
            html
        } else if (html.contains("\\\"article_url\\\"")) {
            html.replace("\\\"", "\"")
        } else {
            return emptyList()
        }

        var cursor = 0
        while (results.size < limit) {
            val anchorPos = source.indexOf("\"article_url\"", cursor)
            if (anchorPos < 0) break
            val objSlice = sliceEnclosingJsonObject(source, anchorPos)
            if (objSlice == null) {
                cursor = anchorPos + 13
                continue
            }
            cursor = objSlice.endExclusive
            val obj = LenientJsonParser.parseObjectOrNull(objSlice.json) ?: continue
            val hit = parseJsonArticle(obj) ?: continue
            if (seenUrls.add(hit.url)) {
                results.add(hit)
            }
        }
        return results
    }

    private fun parseJsonArticle(obj: JsonObject): CnSearchHit? {
        if (isPromotionalJson(obj)) return null

        val rawUrl = obj.optString("article_url").ifBlank { obj.optString("url") }.trim()
        val normalizedUrl = normalizeToutiaoUrl(rawUrl)
        if (normalizedUrl.isEmpty() || isBlockedHost(normalizedUrl)) return null

        val title = cleanToutiaoText(obj.optString("title"))
        if (title.length < 2) return null

        val snippet = cleanToutiaoText(
            obj.optString("abstract")
                .ifBlank { obj.optString("summary") }
                .ifBlank { obj.optString("description") }
        )
        // Strict requirement: filter out items with empty snippets.
        if (snippet.isEmpty()) return null

        val sourceName = cleanToutiaoText(
            obj.optString("source")
                .ifBlank { obj.optString("media_name") }
                .ifBlank { obj.optString("author") }
        )

        val published = extractJsonPublished(obj)

        return CnSearchHit(
            engine = id,
            title = title,
            url = normalizedUrl,
            snippet = snippet,
            publishedHint = published,
            sourceName = sourceName
        )
    }

    private fun isPromotionalJson(obj: JsonObject): Boolean {
        if (obj.optBoolean("is_ad", false) || obj.optBoolean("isAd", false)) return true
        val adId = obj.optString("ad_id").trim()
        if (adId.isNotEmpty() && adId != "0" && adId != "null") return true
        if (obj.optInt("cell_type", -1) == 60) return true
        val label = obj.optString("label") + " " + obj.optString("tag") + " " + obj.optString("ad_label")
        if (AD_TEXT_REGEX.containsMatchIn(label)) return true
        return false
    }

    private fun extractJsonPublished(obj: JsonObject): String {
        val datetime = obj.optString("datetime").trim()
        if (datetime.isNotEmpty()) return datetime.take(16)

        val epoch = obj.optLong("publish_time", 0L).takeIf { it > 0L }
            ?: obj.optLong("behot_time", 0L).takeIf { it > 0L }
            ?: obj.optLong("create_time", 0L).takeIf { it > 0L }
            ?: 0L
        return if (epoch > 0L) formatEpochSeconds(epoch) else ""
    }

    private fun parseDomCards(html: String, limit: Int): List<CnSearchHit> {
        val doc = Ksoup.parse(html, "https://so.toutiao.com/")
        val cards = doc.select("div.result-content, div.cs-view-block, div.search-result-card")
        if (cards.isEmpty()) return emptyList()

        val results = ArrayList<CnSearchHit>(limit)
        val seenUrls = HashSet<String>()

        for (card in cards) {
            if (results.size >= limit) break
            if (isPromotionalDom(card)) continue
            val anchor = card.selectFirst("h2 a[href], h3 a[href], a.title[href], a[href]") ?: continue
            val href = normalizeToutiaoUrl(anchor.attr("href"))
            if (href.isEmpty() || isBlockedHost(href)) continue

            val title = anchor.text().trim()
            if (title.length < 2) continue

            val snippet = card.selectFirst("p.abstract, p.summary, .text-darker, p")?.text()?.trim().orEmpty()
            if (snippet.isEmpty()) continue

            val sourceName = card.selectFirst(".source, .media-name, .cs-source-content")?.text()?.trim().orEmpty()
            val published = card.selectFirst(".time, .publish-time, span.date")?.text()?.trim().orEmpty()

            if (seenUrls.add(href)) {
                results.add(
                    CnSearchHit(
                        engine = id,
                        title = title,
                        url = href,
                        snippet = snippet,
                        publishedHint = published,
                        sourceName = sourceName
                    )
                )
            }
        }
        return results
    }

    private fun isPromotionalDom(card: Element): Boolean {
        if (card.hasAttr("data-ad") || card.selectFirst("[data-ad], .ad-tag, .ad-label, .promo-tag") != null) {
            return true
        }
        val badges = card.select("span, em, i").joinToString(" ") { it.text() }
        return AD_BADGE_EXACT_REGEX.containsMatchIn(badges)
    }

    private fun normalizeToutiaoUrl(rawUrl: String): String {
        val unescaped = rawUrl.replace("\\u002f", "/", ignoreCase = true)
            .replace("\\/", "/")
            .trim()
        if (unescaped.isEmpty()) return ""
        val groupMatch = TOUTIAO_GROUP_REGEX.find(unescaped)
        if (groupMatch != null) {
            return "https://www.toutiao.com/group/${groupMatch.groupValues[1]}/"
        }
        return when {
            unescaped.startsWith("https://", ignoreCase = true) ||
                unescaped.startsWith("http://", ignoreCase = true) -> unescaped
            unescaped.startsWith("//") -> "https:$unescaped"
            else -> ""
        }
    }

    private fun isBlockedHost(url: String): Boolean {
        val lower = url.lowercase()
        return BLOCKED_URL_FRAGMENTS.any { lower.contains(it) }
    }

    private fun cleanToutiaoText(raw: String): String {
        if (raw.isBlank()) return ""
        val decoded = raw
            .replace("\\u003c", "<", ignoreCase = true)
            .replace("\\u003e", ">", ignoreCase = true)
            .replace("\\u002f", "/", ignoreCase = true)
            .replace("\\\"", "\"")
        return Ksoup.parseBodyFragment(decoded).text().replace(WHITESPACE_REGEX, " ").trim()
    }

    private data class JsonSlice(val json: String, val endExclusive: Int)

    private fun sliceEnclosingJsonObject(text: String, pos: Int): JsonSlice? {
        // Walk backward from `pos - 1` (just before the opening quote of `"article_url"`)
        // to the nearest enclosing `{` at depth 0 (bounded to 8KB).
        val minStart = (pos - 8_192).coerceAtLeast(0)
        var start = -1
        var depth = 0
        var inString = false
        for (i in (pos - 1) downTo minStart) {
            val ch = text[i]
            if (ch == '"' && !isEscaped(text, i)) {
                inString = !inString
                continue
            }
            if (inString) continue
            if (ch == '}') depth++
            else if (ch == '{') {
                if (depth == 0) {
                    start = i
                    break
                } else {
                    depth--
                }
            }
        }
        if (start < 0) return null

        val maxEnd = (start + 16_384).coerceAtMost(text.length)
        var forwardDepth = 0
        var forwardInString = false
        for (i in start until maxEnd) {
            val ch = text[i]
            if (ch == '"' && !isEscaped(text, i)) {
                forwardInString = !forwardInString
                continue
            }
            if (forwardInString) continue
            if (ch == '{') forwardDepth++
            else if (ch == '}') {
                forwardDepth--
                if (forwardDepth == 0) {
                    return JsonSlice(text.substring(start, i + 1), i + 1)
                }
            }
        }
        return null
    }

    private fun isEscaped(text: String, index: Int): Boolean {
        var backslashes = 0
        var i = index - 1
        while (i >= 0 && text[i] == '\\') {
            backslashes++
            i--
        }
        return backslashes % 2 == 1
    }

    private fun isGenuineNoResultPage(html: String): Boolean =
        NO_RESULT_MARKERS.any { html.contains(it, ignoreCase = true) }

    private fun hasSearchShell(html: String): Boolean =
        html.contains("result-content", ignoreCase = true) ||
            html.contains("article_url", ignoreCase = true) ||
            html.contains("so.toutiao.com", ignoreCase = true)

    private fun formatEpochSeconds(epochSeconds: Long): String =
        AppClock.formatCnIsoDateFromEpochSeconds(epochSeconds)

    companion object {
        const val DEFAULT_LIMIT = 3
        private const val SEARCH_URL = "https://so.toutiao.com/search"
        private val TOUTIAO_GROUP_REGEX = Regex("https?://(?:www\\.|m\\.)?toutiao\\.com/(?:group|article|a)/?(\\d+)", RegexOption.IGNORE_CASE)
        private val AD_TEXT_REGEX = Regex("(广告|推广|赞助|sponsored|\\bad\\b)", RegexOption.IGNORE_CASE)
        private val AD_BADGE_EXACT_REGEX = Regex("(?:^|\\s)(广告|推广|精选推广|赞助)(?:$|\\s)")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val BLOCKED_URL_FRAGMENTS = listOf(
            "profile.zjurl.cn",
            "ad.toutiao.com",
            "e.toutiao.com",
            "pangolin-sdk",
            "snssdk.com/ad"
        )
        private val NO_RESULT_MARKERS = listOf("未找到相关", "没有找到相关", "暂无相关结果", "换个词试试")
    }
}
