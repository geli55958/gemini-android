package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.BotWallDetector
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CnSearchProvider
import com.geminidesktop.android.data.search.cn.ProviderResult
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.EngineFailureClass
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

/**
 * Bing China fallback search provider (`cn.bing.com/search`, default Top 4).
 *
 * - Sends Chinese `Accept-Language` without forcing `mkt=zh-CN` (avoids empty SERP under overseas egress).
 * - Strips ads (`li.b_ad`, `.b_adSlug`), right-hand sidebar (`#b_context`), and instant answer widgets.
 * - Unwraps Bing `/ck/a?...&u=a1<base64url>` redirect URLs for both `cn.bing.com` and `www.bing.com`.
 * - Applies `dsh-free-search` `looksRelevant` vocabulary gate to discard cached junk pages.
 */
class BingCnFallbackProvider(
    private val http: CnHttpClient,
    override val defaultLimit: Int = DEFAULT_LIMIT
) : CnSearchProvider {

    override val id: CnEngineId = CnEngineId.BING

    override suspend fun search(query: String, limit: Int): ProviderResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$SEARCH_URL?q=$encoded&adlt=off"
        val response = try {
            http.get(
                url = url,
                extraHeaders = mapOf(
                    "Accept-Language" to CnHttpClient.ACCEPT_LANGUAGE_ZH,
                    "Referer" to "https://cn.bing.com/"
                ),
                acceptJson = false
            )
        } catch (e: IOException) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, e.message ?: "bing network error")
        }

        val verdict = BotWallDetector.inspectResponse(id, response)
        if (verdict.blocked) {
            http.cookieJar.clearDomain("cn.bing.com")
            return ProviderResult.BotWall(
                reason = verdict.reason ?: "bing bot-wall",
                retryAfterHeader = verdict.retryAfterHeader
            )
        }

        if (!response.isSuccessful) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, "bing HTTP ${response.statusCode}")
        }

        if (response.body.isBlank()) {
            return ProviderResult.BotWall("bing: abnormal blank response")
        }

        val items = parseHtml(query, response.body, limit.coerceAtLeast(1))
        return ProviderResult.Success(items)
    }

    internal fun parseHtml(query: String, html: String, limit: Int = defaultLimit): List<CnSearchHit> {
        val doc = Jsoup.parse(html, "https://cn.bing.com/")
        // Exclude right-hand sidebar and ad containers before parsing.
        doc.select("#b_context, aside, li.b_ad, li.b_adTop, li.b_adBottom, li.b_ans, li.b_pag").remove()

        val root: Element = doc.selectFirst("ol#b_results") ?: doc.body()
        val blocks = root.select("li.b_algo")
        if (blocks.isEmpty()) return emptyList()

        val candidates = ArrayList<CnSearchHit>(blocks.size)
        val seenUrls = HashSet<String>()

        for (block in blocks) {
            if (isAdBlock(block)) continue
            val anchor = block.selectFirst("h2 a[href]") ?: block.selectFirst("a[href^=http]") ?: continue
            val title = anchor.text().trim()
            val resolvedUrl = extractBingUrl(anchor.attr("href"))
            if (title.length < 2 || !resolvedUrl.startsWith("http", ignoreCase = true)) continue
            if (!seenUrls.add(resolvedUrl)) continue

            val (snippet, published) = extractSnippetAndDate(block)
            val sourceName = extractSourceName(block, resolvedUrl)

            candidates.add(
                CnSearchHit(
                    engine = id,
                    title = title,
                    url = resolvedUrl,
                    snippet = snippet,
                    publishedHint = published,
                    sourceName = sourceName
                )
            )
        }

        if (candidates.isEmpty()) return emptyList()
        if (!looksRelevant(query, candidates)) return emptyList()

        return candidates.take(limit)
    }

    private fun isAdBlock(block: Element): Boolean {
        if (block.hasClass("b_ad") || block.selectFirst(".b_adSlug, .b_adlabel, [data-bm=ad]") != null) {
            return true
        }
        val adBadge = block.selectFirst("span.b_adSlug, span.ad_label")?.text().orEmpty()
        return adBadge.contains("广告") || adBadge.contains("Ad", ignoreCase = true)
    }

    private fun extractSnippetAndDate(block: Element): Pair<String, String> {
        val p = block.selectFirst("div.b_caption p") ?: block.selectFirst("p") ?: return "" to ""
        val clone = p.clone()
        val dateEl = clone.selectFirst("span.news_dt")
        val dateText = dateEl?.text()?.trim().orEmpty()
        dateEl?.remove()
        val snippet = clone.text()
            .replaceFirst(LEADING_BULLET_REGEX, "")
            .trim()
        return snippet to dateText
    }

    private fun extractSourceName(block: Element, resolvedUrl: String): String {
        val explicit = block.selectFirst("div.b_tpcn div.tptt")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: block.selectFirst("div.b_tpcn a.tilk")?.attr("aria-label")?.trim()
                ?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        return runCatching {
            URI(resolvedUrl).host?.removePrefix("www.").orEmpty()
        }.getOrDefault("")
    }

    companion object {
        const val DEFAULT_LIMIT = 4
        private const val SEARCH_URL = "https://cn.bing.com/search"
        private val BING_CK_REGEX = Regex("^https?://(?:www\\.|cn\\.)?bing\\.com/ck/a", RegexOption.IGNORE_CASE)
        private val LEADING_BULLET_REGEX = Regex("^[·•\\-–—\\s]+")
        private val CJK_RUN_REGEX = Regex("[\\u4E00-\\u9FFF]+")
        private val NON_ASCII_WORD_REGEX = Regex("[^a-z0-9]+")
        private val DIGITS_ONLY_REGEX = Regex("^\\d+$")

        /**
         * Unwraps Bing's `/ck/a?...&u=a1<base64url>` redirect URL into the real target URL.
         */
        fun extractBingUrl(rawHref: String): String {
            val url = rawHref.trim()
            if (url.isEmpty() || !BING_CK_REGEX.containsMatchIn(url)) return url
            return runCatching {
                val query = URI(url).rawQuery ?: return url
                val uParam = query.split('&')
                    .firstOrNull { it.startsWith("u=") }
                    ?.substringAfter("u=")
                    ?.let { URLDecoder.decode(it, "UTF-8") }
                    ?: return url
                val b64 = if (uParam.startsWith("a1")) uParam.substring(2) else uParam
                val standard = b64.replace('-', '+').replace('_', '/')
                val pad = (4 - standard.length % 4) % 4
                val padded = standard + "=".repeat(pad)
                val decoded = String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
                if (decoded.startsWith("http://", ignoreCase = true) ||
                    decoded.startsWith("https://", ignoreCase = true)
                ) {
                    decoded
                } else {
                    url
                }
            }.getOrDefault(url)
        }

        /**
         * Vocabulary overlap gate ported from `dsh-free-search/lib/engines/shared.js:243-271`.
         */
        fun looksRelevant(query: String, items: List<CnSearchHit>): Boolean {
            if (items.isEmpty()) return false
            val tokens = queryOverlapTokens(query)
            if (tokens.isEmpty()) return true
            val strong = tokens.filterNot { DIGITS_ONLY_REGEX.matches(it) }
            val usable = strong.ifEmpty { tokens }
            val titleStrong = strong.filter { t -> CJK_RUN_REGEX.containsMatchIn(t) || t.length >= 4 }
            val titleTokens = titleStrong.ifEmpty { usable }

            val matched = HashSet<String>()
            val titleMatched = HashSet<String>()
            var relevantCount = 0

            for (item in items) {
                val title = item.title.lowercase()
                val hay = "$title ${item.snippet} ${item.url}".lowercase()
                val hits = usable.filter { hay.contains(it.lowercase()) }
                if (hits.isNotEmpty()) {
                    relevantCount += 1
                    matched.addAll(hits)
                    titleTokens.forEach { t ->
                        if (title.contains(t.lowercase())) titleMatched.add(t)
                    }
                }
            }

            val enoughSources = relevantCount >= maxOf(1, (items.size + 2) / 3)
            val enoughTokens = matched.size >= minOf(2, usable.size) ||
                matched.size.toDouble() / usable.size >= 0.5
            return enoughSources && enoughTokens && titleMatched.isNotEmpty()
        }

        internal fun queryOverlapTokens(query: String): List<String> {
            val tokens = LinkedHashSet<String>()
            CJK_RUN_REGEX.findAll(query).forEach { match ->
                val run = match.value
                if (run.length == 2) tokens.add(run)
                for (i in 0 until run.length - 1) {
                    tokens.add(run.substring(i, i + 2))
                }
            }
            query.lowercase().split(NON_ASCII_WORD_REGEX).forEach { word ->
                if (word.length >= 2) tokens.add(word)
            }
            return tokens.toList()
        }
    }
}
