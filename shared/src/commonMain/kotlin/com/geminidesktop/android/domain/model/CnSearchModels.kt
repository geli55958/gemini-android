package com.geminidesktop.android.domain.model

import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.optInt
import com.geminidesktop.android.domain.util.optJsonArray
import com.geminidesktop.android.domain.util.optLong
import com.geminidesktop.android.domain.util.optString
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Domestic blindspot search trigger mode. Default is [OFF].
 */
@Serializable
enum class CnSearchMode(
    val wire: String,
    val label: String,
    val shortLabel: String
) {
    @SerialName("off") OFF("off", "关闭", "关"),
    @SerialName("auto") AUTO("auto", "智能", "智能"),
    @SerialName("always") ALWAYS("always", "强制", "开");

    companion object {
        val DEFAULT: CnSearchMode = OFF
        val FORCE: CnSearchMode = ALWAYS

        fun fromWire(value: String?): CnSearchMode {
            val normalized = value?.trim()?.lowercase()
            if (normalized == "force") return ALWAYS
            return entries.firstOrNull { it.wire == normalized } ?: DEFAULT
        }
    }
}

/**
 * Supported zero-cost domestic blindspot search engines.
 */
@Serializable
enum class CnEngineId(
    val wire: String,
    val label: String,
    val domainGroup: String
) {
    @SerialName("bing") BING("bing", "必应国内", "bing.com"),
    @SerialName("bilibili") BILIBILI("bilibili", "B站", "bilibili.com"),
    @SerialName("wechat") WECHAT("wechat", "微信文章", "sogou.com"),
    @SerialName("toutiao") TOUTIAO("toutiao", "今日头条", "toutiao.com");

    companion object {
        val DEFAULT_ALL: List<CnEngineId> = listOf(BING, BILIBILI, WECHAT, TOUTIAO)

        fun fromWire(value: String?): CnEngineId? =
            entries.firstOrNull { it.wire == value?.trim()?.lowercase() }

        fun parseEnabled(csv: String?): List<CnEngineId> {
            if (csv == null) return DEFAULT_ALL
            if (csv.isBlank()) return emptyList()
            val seen = LinkedHashSet<CnEngineId>()
            csv.split(',').forEach { token ->
                fromWire(token)?.let(seen::add)
            }
            return seen.toList()
        }

        fun encodeEnabled(engines: List<CnEngineId>): String =
            engines.distinct().joinToString(",") { it.wire }
    }
}

@Serializable
enum class EngineFailureClass(val wire: String) {
    @SerialName("none") NONE("none"),
    @SerialName("bot-wall") BOT_WALL("bot-wall"),
    @SerialName("transient") TRANSIENT("transient"),
    @SerialName("parse-error") PARSE_ERROR("parse-error"),
    @SerialName("cooldown") COOLDOWN("cooldown"),
    @SerialName("empty") EMPTY("empty");

    companion object {
        fun fromWire(value: String?): EngineFailureClass =
            entries.firstOrNull { it.wire == value?.trim()?.lowercase() } ?: NONE
    }
}

@Serializable
data class CnSearchHit(
    val engine: CnEngineId,
    val title: String,
    val url: String,
    val snippet: String = "",
    val publishedHint: String = "",
    val sourceName: String = ""
)

typealias CnSearchItem = CnSearchHit

@Serializable
data class EngineOutcomeSummary(
    val engine: CnEngineId,
    val count: Int,
    val failureClass: EngineFailureClass = EngineFailureClass.NONE,
    val reason: String? = null
)

/**
 * Persisted metadata for the collapsible domestic sources card on an assistant message.
 * Uses pure-Kotlin `kotlinx.serialization.json` for both primary persistence and lenient JSON helpers.
 */
@Serializable
data class CnSearchMeta(
    val query: String,
    val durationMs: Long,
    val hits: List<CnSearchHit>,
    val outcomes: List<EngineOutcomeSummary> = emptyList()
) {
    fun toJson(): String {
        val root = buildJsonObject {
            put("query", query)
            put("durationMs", durationMs)
            put(
                "hits",
                buildJsonArray {
                    hits.forEach { hit ->
                        add(
                            buildJsonObject {
                                put("engine", hit.engine.wire)
                                put("title", hit.title)
                                put("url", hit.url)
                                put("snippet", hit.snippet)
                                put("publishedHint", hit.publishedHint)
                                if (hit.sourceName.isNotBlank()) {
                                    put("sourceName", hit.sourceName)
                                }
                            }
                        )
                    }
                }
            )
            put(
                "outcomes",
                buildJsonArray {
                    outcomes.forEach { item ->
                        add(
                            buildJsonObject {
                                put("engine", item.engine.wire)
                                put("count", item.count)
                                put("failureClass", item.failureClass.wire)
                                if (!item.reason.isNullOrBlank()) {
                                    put("reason", item.reason)
                                }
                            }
                        )
                    }
                }
            )
        }
        return root.toString()
    }

    companion object {
        fun fromJson(raw: String): CnSearchMeta? {
            if (raw.isBlank()) return null
            return runCatching {
                val root = LenientJsonParser.parseObjectOrNull(raw) ?: return null
                val query = root.optString("query")
                val durationMs = root.optLong("durationMs", 0L)
                val hitsArray = root.optJsonArray("hits")
                val hits = ArrayList<CnSearchHit>()
                if (hitsArray != null) {
                    for (element in hitsArray) {
                        val obj = element as? JsonObject ?: continue
                        val engine = CnEngineId.fromWire(obj.optString("engine")) ?: continue
                        val url = obj.optString("url")
                        val title = obj.optString("title")
                        if (url.isBlank() || title.isBlank()) continue
                        hits.add(
                            CnSearchHit(
                                engine = engine,
                                title = title,
                                url = url,
                                snippet = obj.optString("snippet", ""),
                                publishedHint = obj.optString("publishedHint", ""),
                                sourceName = obj.optString("sourceName", "")
                            )
                        )
                    }
                }
                val outcomesArray = root.optJsonArray("outcomes")
                val outcomes = ArrayList<EngineOutcomeSummary>()
                if (outcomesArray != null) {
                    for (element in outcomesArray) {
                        val obj = element as? JsonObject ?: continue
                        val engine = CnEngineId.fromWire(obj.optString("engine")) ?: continue
                        outcomes.add(
                            EngineOutcomeSummary(
                                engine = engine,
                                count = obj.optInt("count", 0),
                                failureClass = EngineFailureClass.fromWire(obj.optString("failureClass")),
                                reason = obj.optString("reason").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                CnSearchMeta(
                    query = query,
                    durationMs = durationMs,
                    hits = hits,
                    outcomes = outcomes
                )
            }.getOrNull()
        }
    }
}

/**
 * Persisted settings for the domestic blindspot search pipeline inside [AppSettings].
 */
@Serializable
data class CnSearchSettings(
    val mode: CnSearchMode = CnSearchMode.OFF,
    val enabledEngines: List<CnEngineId> = CnEngineId.DEFAULT_ALL,
    val timeoutMs: Long = DEFAULT_TIMEOUT_MS
) {
    val enabledEngineSet: Set<CnEngineId>
        get() = enabledEngines.toSet()

    val normalizedTimeoutMs: Long
        get() = timeoutMs.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)

    fun isEngineEnabled(engine: CnEngineId): Boolean = engine in enabledEngines

    fun withEngineEnabled(engine: CnEngineId, enabled: Boolean): CnSearchSettings {
        val next = enabledEngines.toMutableSet()
        if (enabled) next.add(engine) else next.remove(engine)
        val ordered = CnEngineId.DEFAULT_ALL.filter { it in next }
        return copy(enabledEngines = ordered)
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 2_500L
        const val MIN_TIMEOUT_MS = 1_000L
        const val MAX_TIMEOUT_MS = 8_000L
    }
}
