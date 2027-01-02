package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnSearchMeta
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import kotlinx.coroutines.CancellationException

/**
 * Result of running the client-side domestic blindspot pre-search before issuing
 * the single LLM streaming request.
 */
data class CnPreSearchResult(
    val apiContent: String? = null,
    val cnSearchMeta: CnSearchMeta? = null,
    val transientNotice: String? = null,
    val didAttachContext: Boolean = false
)

/**
 * Pure-Kotlin orchestrator for the domestic blindspot pre-search step:
 * local rule check -> concurrent domestic search -> Fail-Open result packaging.
 */
class CnPreSearchPipeline(
    private val searchRunner: suspend (rawQuery: String, cnConfig: CnSearchSettings) -> CnSearchBundle
) {

    suspend fun execute(
        rawUserText: String,
        hasAttachments: Boolean,
        cnConfig: CnSearchSettings,
        onNotice: (String?) -> Unit
    ): CnPreSearchResult {
        val plan = QuerySanitizer.plan(
            mode = cnConfig.mode,
            rawInput = rawUserText,
            hasAttachments = hasAttachments,
            enabledEngines = cnConfig.enabledEngines
        )

        // OFF mode or AUTO mode not triggered: 100% original path, zero overhead.
        if (cnConfig.mode == CnSearchMode.OFF || (cnConfig.mode == CnSearchMode.AUTO && !plan.shouldSearch)) {
            return CnPreSearchResult()
        }

        // FORCE/ALWAYS mode but query was skipped (blank after sanitization or all engines disabled).
        if (!plan.shouldSearch) {
            val skipNotice = if (plan.skipReason == "no_enabled_engines") {
                NOTICE_SKIPPED_DISABLED
            } else {
                NOTICE_SKIPPED_EMPTY
            }
            onNotice(skipNotice)
            return CnPreSearchResult(transientNotice = skipNotice)
        }

        onNotice(NOTICE_SEARCHING)

        val bundle = try {
            searchRunner(rawUserText, cnConfig)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }

        val contextBlock = bundle?.contextBlock?.takeIf { it.isNotBlank() }
        if (bundle != null && contextBlock != null) {
            val apiContent = if (rawUserText.isBlank()) {
                contextBlock
            } else {
                "$rawUserText\n\n$contextBlock"
            }
            onNotice(null)
            return CnPreSearchResult(
                apiContent = apiContent,
                cnSearchMeta = bundle.toMeta(),
                didAttachContext = true
            )
        }

        // Fail-Open: search failed, timed out with 0 results, or produced empty context -> send raw message.
        onNotice(NOTICE_FAILED_OR_EMPTY)
        return CnPreSearchResult(transientNotice = NOTICE_FAILED_OR_EMPTY)
    }

    companion object {
        const val NOTICE_SEARCHING = "正在检索国内来源 (微信/B站/头条)..."
        const val NOTICE_SKIPPED_EMPTY = "未提取到有效中文检索词，已直接发送"
        const val NOTICE_SKIPPED_DISABLED = "国内补盲引擎均已关闭，已直接发送"
        const val NOTICE_FAILED_OR_EMPTY = "国内补盲未获取到有效结果，已直接发送"
    }
}
