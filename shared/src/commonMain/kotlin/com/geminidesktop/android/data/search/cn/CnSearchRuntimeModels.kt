package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.CnSearchMeta
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.model.EngineOutcomeSummary

/**
 * Result returned by each domestic search provider.
 */
sealed interface ProviderResult {
    data class Success(val items: List<CnSearchHit>) : ProviderResult
    data class BotWall(val reason: String, val retryAfterHeader: String? = null) : ProviderResult
    data class Error(
        val failureClass: EngineFailureClass = EngineFailureClass.TRANSIENT,
        val reason: String
    ) : ProviderResult
}

interface CnSearchProvider {
    val id: CnEngineId
    val defaultLimit: Int

    suspend fun search(query: String, limit: Int = defaultLimit): ProviderResult
}

data class EngineOutcome(
    val engine: CnEngineId,
    val hits: List<CnSearchHit> = emptyList(),
    val durationMs: Long = 0L,
    val failureClass: EngineFailureClass = EngineFailureClass.NONE,
    val reason: String? = null
) {
    val isSuccess: Boolean get() = failureClass == EngineFailureClass.NONE && hits.isNotEmpty()

    fun toSummary(): EngineOutcomeSummary = EngineOutcomeSummary(
        engine = engine,
        count = hits.size,
        failureClass = failureClass,
        reason = reason
    )
}

data class CnSearchBundle(
    val query: String,
    val hits: List<CnSearchHit>,
    val outcomes: List<EngineOutcome>,
    val totalDurationMs: Long,
    val contextBlock: String? = null
) {
    val items: List<CnSearchHit> get() = hits
    val isEmpty: Boolean get() = hits.isEmpty()

    fun toMeta(): CnSearchMeta = CnSearchMeta(
        query = query,
        durationMs = totalDurationMs,
        hits = hits,
        outcomes = outcomes.map { it.toSummary() }
    )
}

interface CnSearchEngine {
    val id: CnEngineId

    suspend fun search(query: String, limit: Int = DEFAULT_PER_ENGINE_LIMIT): List<CnSearchHit>

    companion object {
        const val DEFAULT_PER_ENGINE_LIMIT = 6
    }
}
