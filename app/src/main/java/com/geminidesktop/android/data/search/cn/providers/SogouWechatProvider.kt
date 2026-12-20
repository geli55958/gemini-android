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
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Sogou WeChat article search provider (`weixin.sogou.com`, default Top 3).
 *
 * Strictly preserves original `/link?url=...&token=...` URLs without resolving 302 redirects,
 * avoiding burning single-use Sogou tokens and triggering `antispider`.
 */
class SogouWechatProvider(
    private val http: CnHttpClient,
    override val defaultLimit: Int = DEFAULT_LIMIT
) : CnSearchProvider {

    override val id: CnEngineId = CnEngineId.WECHAT

    override suspend fun search(query: String, limit: Int): ProviderResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$SEARCH_BASE_URL?type=2&query=$encoded"
        val response = try {
            http.get(
                url = url,
                extraHeaders = mapOf("Referer" to "https://weixin.sogou.com/"),
                acceptJson = false
            )
        } catch (e: IOException) {
            return ProviderResult.Error(EngineFailureClass.TRANSIENT, e.message ?: "wechat network error")
        }

        val verdict = BotWallDetector.inspectResponse(id, response)
        if (verdict.blocked) {
            return ProviderResult.BotWall(
                reason = verdict.reason ?: "wechat bot-wall",
                retryAfterHeader = verdict.retryAfterHeader
            )
        }

        if (!response.isSuccessful) {
            return ProviderResult.Error(
                failureClass = EngineFailureClass.TRANSIENT,
                reason = "wechat HTTP ${response.statusCode}"
            )
        }

        if (response.body.isBlank()) {
            return ProviderResult.BotWall("wechat: abnormal blank response")
        }

        val parsed = parseHtml(response.body, limit.coerceAtLeast(1))
        if (parsed.isEmpty()) {
            if (isGenuineNoResultPage(response.body)) {
                return ProviderResult.Success(emptyList())
            }
            return ProviderResult.BotWall("wechat: abnormal empty page (${response.body.length} chars)")
        }

        return ProviderResult.Success(parsed)
    }

    internal fun parseHtml(html: String, limit: Int = defaultLimit): List<CnSearchHit> {
        val doc = Jsoup.parse(html, ORIGIN)
        val result = ArrayList<CnSearchHit>(limit)
        val seenUrls = HashSet<String>()

        var blocks = doc.select("li[id^=sogou_vr_11002601_box_]")
        if (blocks.isEmpty()) {
            blocks = doc.select("ul.news-list > li")
        }

        for (block in blocks) {
            if (result.size >= limit) break
            val hit = parseBlock(block) ?: continue
            if (seenUrls.add(hit.url)) {
                result.add(hit)
            }
        }

        if (result.isNotEmpty()) return result

        // Fallback for older/alternate Sogou layouts exposing direct mp.weixin.qq.com anchors.
        val directLinks = doc.select("a[href^=https://mp.weixin.qq.com/], a[href^=http://mp.weixin.qq.com/]")
        for (anchor in directLinks) {
            if (result.size >= limit) break
            val title = anchor.text().trim()
            val href = normalizeWechatUrl(anchor.attr("href"))
            if (title.length < 2 || href.isEmpty()) continue
            if (seenUrls.add(href)) {
                result.add(
                    CnSearchHit(
                        engine = id,
                        title = title,
                        url = href
                    )
                )
            }
        }
        return result
    }

    private fun parseBlock(block: Element): CnSearchHit? {
        val anchor = block.selectFirst("h3 a[href]") ?: return null
        val title = anchor.text().trim()
        val href = normalizeWechatUrl(anchor.attr("href"))
        if (title.length < 2 || href.isEmpty()) return null

        val snippet = block.selectFirst("p.txt-info")?.text()?.trim().orEmpty()
        val account = extractAccountName(block)
        val published = extractPublishedHint(block)

        return CnSearchHit(
            engine = id,
            title = title,
            url = href,
            snippet = snippet,
            publishedHint = published,
            sourceName = account
        )
    }

    private fun extractAccountName(block: Element): String {
        val candidates = listOf(
            "div.s-p a.account",
            "div.s-p span.all-time-y2",
            "span.all-time-y2",
            "a.account",
            "div.s-p > a"
        )
        for (selector in candidates) {
            val text = block.selectFirst(selector)?.text()?.trim().orEmpty()
            if (text.isNotEmpty()) return text
        }
        return ""
    }

    private fun extractPublishedHint(block: Element): String {
        val s2 = block.selectFirst("div.s-p span.s2")
        if (s2 != null) {
            val scriptEpoch = TIME_CONVERT_REGEX.find(s2.html())?.groupValues?.getOrNull(1)?.toLongOrNull()
            if (scriptEpoch != null && scriptEpoch > 0L) {
                return formatEpochSeconds(scriptEpoch)
            }
            val visible = s2.text().trim()
            if (visible.isNotEmpty()) return visible
        }

        val spEpoch = block.selectFirst("div.s-p[t]")?.attr("t")?.toLongOrNull()
        if (spEpoch != null && spEpoch > 0L) {
            return formatEpochSeconds(spEpoch)
        }
        return ""
    }

    private fun normalizeWechatUrl(rawHref: String): String {
        val trimmed = rawHref.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "$ORIGIN$trimmed"
            else -> ""
        }
    }

    private fun isGenuineNoResultPage(html: String): Boolean =
        NO_RESULT_MARKERS.any { html.contains(it, ignoreCase = true) }

    private fun formatEpochSeconds(epochSeconds: Long): String =
        Instant.ofEpochSecond(epochSeconds).atZone(CN_ZONE).format(DATE_FMT)

    companion object {
        const val DEFAULT_LIMIT = 3
        private const val ORIGIN = "https://weixin.sogou.com"
        private const val SEARCH_BASE_URL = "$ORIGIN/weixin"
        private val CN_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val TIME_CONVERT_REGEX = Regex("timeConvert\\(['\"]?(\\d{10})['\"]?\\)")
        private val NO_RESULT_MARKERS = listOf(
            "没有找到相关",
            "暂无相关",
            "找不到相关的微信",
            "noresult_part1_container",
            "换个关键词"
        )
    }
}
