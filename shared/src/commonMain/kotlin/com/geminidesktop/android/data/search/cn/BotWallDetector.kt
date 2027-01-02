package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId

data class BotWallVerdict(
    val blocked: Boolean,
    val reason: String? = null,
    val retryAfterHeader: String? = null
) {
    companion object {
        val CLEAR = BotWallVerdict(blocked = false)
    }
}

/**
 * Unified anti-bot / captcha / silent empty-SERP / JSON risk-code detector.
 *
 * Aligned with `dsh-free-search` v0.9.94 `BLOCK_MARKERS` and `shared.js`,
 * plus engine-specific protections for Sogou WeChat, Toutiao, Bing CN, and Bilibili.
 */
object BotWallDetector {

    private const val SCAN_PREFIX_CHARS = 20_000
    private const val BING_EMPTY_SERP_MIN_BYTES = 20_000

    private val BLOCKED_HTTP_CODES = setOf(202, 403, 412, 429)
    private val BILIBILI_RISK_CODES = setOf(-412, -352, -403, -509)

    private val URL_BLOCK_REGEX = Regex(
        pattern = "(antispider|verifycenter|wappass\\.baidu\\.com/static/captcha)",
        option = RegexOption.IGNORE_CASE
    )

    private val TITLE_TAG_REGEX = Regex(
        pattern = "<title[^>]*>([\\s\\S]{0,200}?)</title>",
        option = RegexOption.IGNORE_CASE
    )

    /** Mirrors `dsh-free-search` `lib/serp_engines.js:302-313` + `lib/engines/shared.js:328`. */
    private val UNIVERSAL_BODY_MARKERS: List<Regex> = listOf(
        Regex("\\bcaptcha\\b", RegexOption.IGNORE_CASE),
        Regex("unusual traffic", RegexOption.IGNORE_CASE),
        Regex("are you a robot", RegexOption.IGNORE_CASE),
        Regex("verify you are human", RegexOption.IGNORE_CASE),
        Regex("enable javascript", RegexOption.IGNORE_CASE),
        Regex("robot check", RegexOption.IGNORE_CASE),
        Regex("anti-bot", RegexOption.IGNORE_CASE),
        Regex("bot[- ]wall", RegexOption.IGNORE_CASE),
        Regex("访问异常"),
        Regex("安全验证"),
        Regex("验证码"),
        Regex("人机校"),
        Regex("请开启\\s*javascript", RegexOption.IGNORE_CASE)
    )

    private val WECHAT_MARKERS: List<Regex> = listOf(
        Regex("此验证码用于确认这些请求是您的正常行为"),
        Regex("weixin\\.sogou\\.com/antispider", RegexOption.IGNORE_CASE)
    )

    private val TOUTIAO_MARKERS: List<Regex> = listOf(
        Regex("ttgcaptcha", RegexOption.IGNORE_CASE),
        Regex("verifycenter", RegexOption.IGNORE_CASE),
        Regex("__ac_signature", RegexOption.IGNORE_CASE)
    )

    private val BING_MARKERS: List<Regex> = listOf(
        Regex("one last step", RegexOption.IGNORE_CASE),
        Regex("请完成验证"),
        Regex("\\banomaly\\b", RegexOption.IGNORE_CASE)
    )

    fun inspectResponse(engine: CnEngineId, response: CnHttpResponse): BotWallVerdict =
        inspectHttp(
            engine = engine,
            statusCode = response.statusCode,
            finalUrl = response.finalUrl,
            locationHeader = response.locationHeader,
            retryAfterHeader = response.retryAfterHeader,
            body = response.body
        )

    fun inspectHttp(
        engine: CnEngineId,
        statusCode: Int,
        finalUrl: String = "",
        locationHeader: String? = null,
        retryAfterHeader: String? = null,
        body: String = ""
    ): BotWallVerdict {
        if (statusCode in BLOCKED_HTTP_CODES) {
            return BotWallVerdict(
                blocked = true,
                reason = "${engine.wire}: HTTP $statusCode rate-limited / bot-wall",
                retryAfterHeader = retryAfterHeader
            )
        }

        if (finalUrl.isNotBlank() && URL_BLOCK_REGEX.containsMatchIn(finalUrl)) {
            return BotWallVerdict(
                blocked = true,
                reason = "${engine.wire}: redirected to anti-bot URL",
                retryAfterHeader = retryAfterHeader
            )
        }

        if (!locationHeader.isNullOrBlank() && URL_BLOCK_REGEX.containsMatchIn(locationHeader)) {
            return BotWallVerdict(
                blocked = true,
                reason = "${engine.wire}: redirect Location points to anti-bot challenge",
                retryAfterHeader = retryAfterHeader
            )
        }

        if (body.isEmpty()) return BotWallVerdict.CLEAR

        val scanned = if (body.length > SCAN_PREFIX_CHARS) body.substring(0, SCAN_PREFIX_CHARS) else body
        val hasResults = hasGenuineResultMarkers(engine, body)

        // Bing silent ~91KB empty SERP shell (proxy/suspicious egress IP).
        if (engine == CnEngineId.BING && body.length >= BING_EMPTY_SERP_MIN_BYTES && !hasResults) {
            return BotWallVerdict(
                blocked = true,
                reason = "bing: silent empty SERP shell (${body.length} chars, 0 b_algo)",
                retryAfterHeader = retryAfterHeader
            )
        }

        // If the page already contains genuine structured search results for this engine,
        // do not false-positive on user queries about "验证码" / "captcha" (including <title>).
        if (hasResults) {
            return BotWallVerdict.CLEAR
        }

        val title = TITLE_TAG_REGEX.find(scanned)?.groupValues?.getOrNull(1).orEmpty()
        if (title.isNotBlank()) {
            matchAny(title, UNIVERSAL_BODY_MARKERS)?.let { hit ->
                return BotWallVerdict(
                    blocked = true,
                    reason = "${engine.wire}: anti-bot title ($hit)",
                    retryAfterHeader = retryAfterHeader
                )
            }
        }

        val engineMarkers = when (engine) {
            CnEngineId.WECHAT -> WECHAT_MARKERS
            CnEngineId.TOUTIAO -> TOUTIAO_MARKERS
            CnEngineId.BING -> BING_MARKERS
            CnEngineId.BILIBILI -> emptyList()
        }

        matchAny(scanned, engineMarkers)?.let { hit ->
            return BotWallVerdict(
                blocked = true,
                reason = "${engine.wire}: anti-bot marker ($hit)",
                retryAfterHeader = retryAfterHeader
            )
        }

        matchAny(scanned, UNIVERSAL_BODY_MARKERS)?.let { hit ->
            return BotWallVerdict(
                blocked = true,
                reason = "${engine.wire}: anti-bot challenge ($hit)",
                retryAfterHeader = retryAfterHeader
            )
        }

        return BotWallVerdict.CLEAR
    }

    fun inspectBilibiliJson(code: Int, message: String = ""): BotWallVerdict {
        if (code in BILIBILI_RISK_CODES) {
            val detail = message.trim().ifBlank { "risk control" }
            return BotWallVerdict(
                blocked = true,
                reason = "bilibili: API risk code $code ($detail)"
            )
        }
        return BotWallVerdict.CLEAR
    }

    private fun hasGenuineResultMarkers(engine: CnEngineId, body: String): Boolean = when (engine) {
        CnEngineId.BING -> body.contains("b_algo", ignoreCase = true)
        CnEngineId.WECHAT -> body.contains("sogou_vr_11002601_box", ignoreCase = true) ||
            body.contains("mp.weixin.qq.com/", ignoreCase = true)
        CnEngineId.TOUTIAO -> body.contains("\"article_url\":\"http", ignoreCase = true)
        CnEngineId.BILIBILI -> body.contains("\"result_type\"", ignoreCase = true)
    }

    private fun matchAny(text: String, markers: List<Regex>): String? {
        for (marker in markers) {
            val match = marker.find(text)
            if (match != null) return match.value
        }
        return null
    }
}
