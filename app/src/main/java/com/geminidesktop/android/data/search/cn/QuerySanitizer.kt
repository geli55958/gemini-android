package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchMode

data class QueryPlan(
    val shouldSearch: Boolean,
    val sanitizedQuery: String,
    val preferredEngines: List<CnEngineId>,
    val skipReason: String? = null
)

/**
 * Pure local query sanitizer and `AUTO`-mode trigger heuristic.
 *
 * Hard constraint: ZERO LLM calls. All decisions are deterministic local rules.
 */
object QuerySanitizer {

    const val MAX_QUERY_LENGTH = 48

    private val FENCED_CODE_REGEX = Regex("```[\\s\\S]*?```")
    private val INLINE_URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val CJK_REGEX = Regex("[\\u4E00-\\u9FFF]")

    private val LEADING_FILLER_REGEX = Regex(
        pattern = "^(?:请问一下|请问|麻烦帮我|麻烦|请帮我|帮我查一下|帮我查查|帮我搜一下|帮我搜搜|帮我看看|帮我找一下|帮我了解下|帮我介绍一下|帮我|你能告诉我|能不能告诉我|可以告诉我|我想知道|想知道|查一下|搜一下|搜索一下|请介绍一下|请告诉我|介绍一下|告诉我)[：:，,\\s]*"
    )

    private val TRAILING_FILLER_REGEX = Regex(
        pattern = "[，,。.！!？?~～\\s]*(?:谢谢|多谢|感谢|拜托了|呢|吗|啊|呀|吧)?[，,。.！!？?~～\\s]*$"
    )

    private val GREETING_ONLY_REGEX = Regex(
        pattern = "^(你好|你好呀|您好|嗨|哈喽|早安|午安|晚安|早上好|晚上好|下午好|再见|拜拜|在吗|测试|test|hi|hello|hello world|hey|ok|好的|收到|明白|辛苦了|没事了|哈哈+|谢谢|thanks|thank you|嗯|哦)$",
        option = RegexOption.IGNORE_CASE
    )

    private val PURE_NON_SEARCH_TASK_REGEX = Regex(
        pattern = "(翻译成|译成|翻成英文|翻成中文|把这段翻译|中译英|英译中|翻译一下|translate\\s+to|translate\\s+this|润色|改写这段|缩写这段|扩写这段|总结上面|总结一下上面|帮我写一段代码|写一个函数|重构这段|优化这段代码|解释这段代码|fix\\s+this\\s+code)",
        option = RegexOption.IGNORE_CASE
    )

    private val CN_ECOSYSTEM_REGEX = Regex(
        pattern = "(微信|公众号|b站|bilibili|哔哩哔哩|up主|头条|今日头条|小红书|知乎|微博|贴吧|抖音|豆瓣|掘金|csdn|美团|淘宝|京东|拼多多|闲鱼|携程|12306|高德|百度地图|医保|社保|公积金|高考|考研|国考|省考|a股|沪深|国产|国内|国行|国补|鸿蒙|小米|华为|比亚迪|理想|蔚来|小鹏|问界|极氪|深度求索|deepseek|豆包|通义|文心|kimi|智谱)",
        option = RegexOption.IGNORE_CASE
    )

    private val FRESHNESS_OR_LOOKUP_REGEX = Regex(
        pattern = "(最新|今天|昨天|最近|近期|今年|202[5-9]|价格|多少钱|报价|评测|测评|口碑|避坑|攻略|教程|对比|区别|推荐|靠谱吗|怎么样|好用吗|值得买|排行|榜单|政策|新规|通知|公告|发布|发布会|发售|上市|新闻|热搜|热点|资讯|动态|解读|补贴|销量|股价|行情|事件|进展|原因|比分|赛程|天气|门票|官网|下载|报错|怎么解决)",
        option = RegexOption.IGNORE_CASE
    )

    private val BILIBILI_HINT_REGEX = Regex(
        pattern = "(b站|bilibili|哔哩哔哩|up主|视频|番剧|评测|测评|教程|装机|实测)",
        option = RegexOption.IGNORE_CASE
    )

    private val WECHAT_HINT_REGEX = Regex(
        pattern = "(微信|公众号|推文|深度文章|研报|政策|通知|公告)",
        option = RegexOption.IGNORE_CASE
    )

    private val TOUTIAO_HINT_REGEX = Regex(
        pattern = "(头条|今日头条|新闻|热搜|突发|最新|进展|事件|比分|公告)",
        option = RegexOption.IGNORE_CASE
    )

    fun sanitize(rawInput: String, maxLength: Int = MAX_QUERY_LENGTH): String {
        val noCodeBlocks = FENCED_CODE_REGEX.replace(rawInput, " ")
        val noUrls = INLINE_URL_REGEX.replace(noCodeBlocks, " ")
        var cleaned = noUrls
            .replace('\u00A0', ' ')
            .replace(WHITESPACE_REGEX, " ")
            .trim()

        // Strip up to two layers of conversational prefix/suffix fillers (e.g. "请问帮我查一下...")
        repeat(2) {
            val strippedLead = LEADING_FILLER_REGEX.replace(cleaned, "").trim()
            if (strippedLead.isNotEmpty()) cleaned = strippedLead
        }
        val strippedTail = TRAILING_FILLER_REGEX.replace(cleaned, "").trim()
        if (strippedTail.isNotEmpty()) cleaned = strippedTail

        cleaned = cleaned.replace(WHITESPACE_REGEX, " ").trim()
        return truncateSafely(cleaned, maxLength.coerceAtLeast(1))
    }

    fun plan(
        mode: CnSearchMode,
        rawInput: String,
        hasAttachments: Boolean = false,
        enabledEngines: List<CnEngineId> = CnEngineId.DEFAULT_ALL
    ): QueryPlan {
        if (mode == CnSearchMode.OFF) {
            return QueryPlan(
                shouldSearch = false,
                sanitizedQuery = "",
                preferredEngines = emptyList(),
                skipReason = "mode_off"
            )
        }
        if (enabledEngines.isEmpty()) {
            return QueryPlan(
                shouldSearch = false,
                sanitizedQuery = "",
                preferredEngines = emptyList(),
                skipReason = "no_enabled_engines"
            )
        }

        val sanitized = sanitize(rawInput)
        if (sanitized.isBlank()) {
            return QueryPlan(
                shouldSearch = false,
                sanitizedQuery = "",
                preferredEngines = emptyList(),
                skipReason = "empty_query"
            )
        }

        val ordered = orderEngines(sanitized, enabledEngines)

        if (mode == CnSearchMode.ALWAYS) {
            return QueryPlan(
                shouldSearch = true,
                sanitizedQuery = sanitized,
                preferredEngines = ordered
            )
        }

        // AUTO mode: pure local lightweight rules.
        if (GREETING_ONLY_REGEX.matches(sanitized)) {
            return QueryPlan(false, sanitized, emptyList(), "greeting")
        }
        if (isCodeDominated(rawInput)) {
            return QueryPlan(false, sanitized, emptyList(), "code_dominated")
        }
        if (PURE_NON_SEARCH_TASK_REGEX.containsMatchIn(rawInput) && !CN_ECOSYSTEM_REGEX.containsMatchIn(sanitized)) {
            return QueryPlan(false, sanitized, emptyList(), "non_search_task")
        }
        if (hasAttachments && sanitized.length < 6 && !CN_ECOSYSTEM_REGEX.containsMatchIn(sanitized)) {
            return QueryPlan(false, sanitized, emptyList(), "attachment_short_caption")
        }

        val hasCjk = CJK_REGEX.containsMatchIn(sanitized)
        val hasCnEcosystem = CN_ECOSYSTEM_REGEX.containsMatchIn(sanitized)
        val hasFreshnessOrLookup = FRESHNESS_OR_LOOKUP_REGEX.containsMatchIn(sanitized)

        val shouldTrigger = when {
            hasCnEcosystem -> true
            hasCjk && hasFreshnessOrLookup -> true
            hasCjk && sanitized.length >= 6 && looksLikeQuestion(rawInput) -> true
            else -> false
        }

        return if (shouldTrigger) {
            QueryPlan(
                shouldSearch = true,
                sanitizedQuery = sanitized,
                preferredEngines = ordered
            )
        } else {
            QueryPlan(
                shouldSearch = false,
                sanitizedQuery = sanitized,
                preferredEngines = emptyList(),
                skipReason = "no_cn_signal"
            )
        }
    }

    private fun orderEngines(query: String, enabled: List<CnEngineId>): List<CnEngineId> {
        val result = ArrayList<CnEngineId>(enabled.size)
        fun prioritize(engine: CnEngineId) {
            if (engine in enabled && engine !in result) result.add(engine)
        }
        if (BILIBILI_HINT_REGEX.containsMatchIn(query)) prioritize(CnEngineId.BILIBILI)
        if (WECHAT_HINT_REGEX.containsMatchIn(query)) prioritize(CnEngineId.WECHAT)
        if (TOUTIAO_HINT_REGEX.containsMatchIn(query)) prioritize(CnEngineId.TOUTIAO)
        enabled.forEach { prioritize(it) }
        return result
    }

    private val CODE_LINE_PREFIX_REGEX = Regex(
        pattern = "^(?:package\\s+|import\\s+|fun\\s+|val\\s+|var\\s+|class\\s+|interface\\s+|object\\s+|data\\s+class\\s+|def\\s+|async\\s+def\\s+|function\\s+|const\\s+|let\\s+|public\\s+|private\\s+|protected\\s+|return\\b|if\\s*\\(|for\\s*\\(|while\\s*\\(|when\\s*\\(|switch\\s*\\(|try\\s*\\{|catch\\s*\\(|@\\w+|//|/\\*|\\}|\\{|SELECT\\s+|INSERT\\s+|UPDATE\\s+|DELETE\\s+)"
    )

    private fun isCodeDominated(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val codeChars = FENCED_CODE_REGEX.findAll(trimmed).sumOf { it.value.length }
        if (codeChars > 0 && codeChars * 2 >= trimmed.length) return true

        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return false
        val codeLikeLines = lines.count { line ->
            CODE_LINE_PREFIX_REGEX.containsMatchIn(line) ||
                line.endsWith(";") ||
                line.endsWith("{") ||
                line == "}" ||
                line.contains("=>") ||
                line.contains("->")
        }
        return codeLikeLines >= 2 && codeLikeLines * 2 >= lines.size
    }

    private fun looksLikeQuestion(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.endsWith("?") ||
            trimmed.endsWith("？") ||
            Regex("(什么|怎么|如何|为什么|哪个|哪些|是谁|在哪|多少|是否|能否)").containsMatchIn(trimmed)
    }

    private fun truncateSafely(text: String, maxLength: Int): String {
        if (text.length <= maxLength) return text
        var end = maxLength
        // Never split a UTF-16 surrogate pair.
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) {
            end -= 1
        }
        // Avoid slicing an ASCII word in half when a space exists nearby.
        if (end < text.length && text[end].isAsciiWordChar() && end > 1 && text[end - 1].isAsciiWordChar()) {
            val lastSpace = text.lastIndexOf(' ', end - 1)
            if (lastSpace >= maxLength / 2) {
                end = lastSpace
            }
        }
        return text.substring(0, end).trimEnd()
    }

    private fun Char.isAsciiWordChar(): Boolean =
        this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
}
