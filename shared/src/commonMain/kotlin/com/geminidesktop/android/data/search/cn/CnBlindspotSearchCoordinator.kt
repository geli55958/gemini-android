package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.data.search.cn.providers.BiliWbiSigner
import com.geminidesktop.android.data.search.cn.providers.BilibiliProvider
import com.geminidesktop.android.data.search.cn.providers.BingCnFallbackProvider
import com.geminidesktop.android.data.search.cn.providers.SogouWechatProvider
import com.geminidesktop.android.data.search.cn.providers.ToutiaoProvider
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.ConcurrentMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Concurrent Fail-Open coordinator for the domestic blindspot search pipeline.
 *
 * Execution flow:
 * 1. Sanitize input via [QuerySanitizer]; blank query short-circuits to empty [CnSearchBundle].
 * 2. Skip disabled engines and engines currently cooling down in [cooldownStore].
 * 3. Concurrently query main trio (WeChat, Bilibili, Toutiao) with per-source timeout (default 2,000ms).
 * 4. Record any [ProviderResult.BotWall] immediately into [cooldownStore]; single-source failures/timeouts
 *    never affect sibling providers (Fail-Open).
 * 5. Trigger [BingCnFallbackProvider] ONLY when deduped main hits < 3 and remaining global budget allows.
 * 6. Enforce an outer hard timeout (default 2,500ms); upon timeout, immediately harvest already-finished
 *    provider outcomes without blocking longer.
 * 7. Format merged hits with [SearchContextFormatter] (<= 1,500 chars, whole-item truncation).
 */
class CnBlindspotSearchCoordinator(
    private val mainProviders: List<CnSearchProvider>,
    private val fallbackProvider: CnSearchProvider?,
    val cooldownStore: CooldownStore = CooldownStore(),
    private val enabledEnginesProvider: () -> Set<CnEngineId> = { CnEngineId.DEFAULT_ALL.toSet() },
    private val perSourceTimeoutMs: Long = DEFAULT_PER_SOURCE_TIMEOUT_MS,
    private val totalTimeoutMs: Long = DEFAULT_TOTAL_TIMEOUT_MS,
    private val minFallbackRemainingMs: Long = DEFAULT_MIN_FALLBACK_REMAINING_MS,
    private val maxContextChars: Int = SearchContextFormatter.MAX_CONTEXT_CHARS,
    private val clock: () -> Long = AppClock::nowEpochMillis,
    private val onResetHook: (() -> Unit)? = null
) {
    constructor(
        http: CnHttpClient = CnHttpClient(),
        biliWbiSigner: BiliWbiSigner = BiliWbiSigner(),
        cooldownStore: CooldownStore = CooldownStore(),
        enabledEnginesProvider: () -> Set<CnEngineId> = { CnEngineId.DEFAULT_ALL.toSet() },
        perSourceTimeoutMs: Long = DEFAULT_PER_SOURCE_TIMEOUT_MS,
        totalTimeoutMs: Long = DEFAULT_TOTAL_TIMEOUT_MS
    ) : this(
        mainProviders = listOf(
            SogouWechatProvider(http),
            BilibiliProvider(http, biliWbiSigner),
            ToutiaoProvider(http)
        ),
        fallbackProvider = BingCnFallbackProvider(http),
        cooldownStore = cooldownStore,
        enabledEnginesProvider = enabledEnginesProvider,
        perSourceTimeoutMs = perSourceTimeoutMs,
        totalTimeoutMs = totalTimeoutMs,
        onResetHook = {
            http.clearCookies()
            biliWbiSigner.invalidate()
        }
    )

    fun resetRuntimeState() {
        cooldownStore.resetAll()
        onResetHook?.invoke()
    }

    suspend fun search(
        rawUserInput: String,
        enabledEngines: Set<CnEngineId>? = null,
        totalTimeoutMsOverride: Long? = null
    ): CnSearchBundle {
        val sanitizedQuery = QuerySanitizer.sanitize(rawUserInput)
        if (sanitizedQuery.isBlank()) {
            return CnSearchBundle(
                query = "",
                hits = emptyList(),
                outcomes = emptyList(),
                totalDurationMs = 0L,
                contextBlock = null
            )
        }

        val effectiveTotalTimeout = (totalTimeoutMsOverride ?: totalTimeoutMs)
            .coerceIn(CnSearchSettings.MIN_TIMEOUT_MS, CnSearchSettings.MAX_TIMEOUT_MS)
        val startMs = clock()
        val deadlineMs = startMs + effectiveTotalTimeout
        val enabled = enabledEngines ?: enabledEnginesProvider()
        val outcomesByEngine = ConcurrentMap<CnEngineId, EngineOutcome>()

        val activeMain = ArrayList<CnSearchProvider>(mainProviders.size)
        for (provider in mainProviders) {
            if (provider.id !in enabled) continue
            val remainingCooldown = cooldownStore.remainingCooldownMs(provider.id)
            if (remainingCooldown > 0L) {
                outcomesByEngine[provider.id] = EngineOutcome(
                    engine = provider.id,
                    failureClass = EngineFailureClass.COOLDOWN,
                    reason = "cooling down (${remainingCooldown}ms remaining)"
                )
            } else {
                activeMain.add(provider)
            }
        }

        var fallbackAttempted = false

        withTimeoutOrNull(effectiveTotalTimeout) {
            // Phase 1: Concurrent main trio (WeChat / Bilibili / Toutiao)
            if (activeMain.isNotEmpty()) {
                supervisorScope {
                    activeMain.map { provider ->
                        async {
                            val outcome = runSingleProvider(provider, sanitizedQuery, perSourceTimeoutMs)
                            outcomesByEngine[provider.id] = outcome
                        }
                    }.awaitAll()
                }
            }

            // Evaluate deduped main hits before deciding on Bing fallback
            val mainHits = CnResultMerger.merge(
                activeMain.flatMap { outcomesByEngine[it.id]?.hits.orEmpty() }
            )

            // Phase 2: On-demand Bing CN fallback ONLY if main hits < 3 and budget remains
            val fb = fallbackProvider
            if (mainHits.size < MIN_MAIN_HITS_THRESHOLD && fb != null && fb.id in enabled) {
                val remainingCooldown = cooldownStore.remainingCooldownMs(fb.id)
                if (remainingCooldown > 0L) {
                    outcomesByEngine[fb.id] = EngineOutcome(
                        engine = fb.id,
                        failureClass = EngineFailureClass.COOLDOWN,
                        reason = "cooling down (${remainingCooldown}ms remaining)"
                    )
                } else {
                    val remainingBudget = deadlineMs - clock()
                    if (remainingBudget >= minFallbackRemainingMs) {
                        fallbackAttempted = true
                        val fbTimeout = minOf(perSourceTimeoutMs, remainingBudget)
                        val fbOutcome = runSingleProvider(fb, sanitizedQuery, fbTimeout)
                        outcomesByEngine[fb.id] = fbOutcome
                    }
                }
            }
        }

        // Propagate external caller cancellation (e.g., user tapped Stop), while allowing
        // internal `withTimeoutOrNull(effectiveTotalTimeout)` to harvest partial completed outcomes.
        currentCoroutineContext().ensureActive()

        // Mark any launched provider that didn't finish before the outer hard deadline as timed out.
        val elapsedMs = (clock() - startMs).coerceAtLeast(0L)
        for (provider in activeMain) {
            outcomesByEngine.putIfAbsent(
                provider.id,
                EngineOutcome(
                    engine = provider.id,
                    durationMs = elapsedMs,
                    failureClass = EngineFailureClass.TRANSIENT,
                    reason = "global timeout (${effectiveTotalTimeout}ms)"
                )
            )
        }
        val fb = fallbackProvider
        if (fallbackAttempted && fb != null) {
            outcomesByEngine.putIfAbsent(
                fb.id,
                EngineOutcome(
                    engine = fb.id,
                    durationMs = elapsedMs,
                    failureClass = EngineFailureClass.TRANSIENT,
                    reason = "global timeout (${effectiveTotalTimeout}ms)"
                )
            )
        }

        val orderedIds = buildList {
            mainProviders.forEach { add(it.id) }
            if (fb != null) add(fb.id)
        }
        val orderedOutcomes = orderedIds.mapNotNull { outcomesByEngine[it] }

        val mergedHits = CnResultMerger.merge(
            orderedOutcomes.flatMap { it.hits }
        )
        val formatted = SearchContextFormatter.format(mergedHits, maxChars = maxContextChars)

        return CnSearchBundle(
            query = sanitizedQuery,
            hits = mergedHits,
            outcomes = orderedOutcomes,
            totalDurationMs = (clock() - startMs).coerceAtLeast(0L),
            contextBlock = formatted.contextBlock.ifEmpty { null }
        )
    }

    private suspend fun runSingleProvider(
        provider: CnSearchProvider,
        query: String,
        timeoutMs: Long
    ): EngineOutcome {
        val started = clock()
        val result: ProviderResult? = try {
            withTimeoutOrNull(timeoutMs) {
                provider.search(query, provider.defaultLimit)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ProviderResult.Error(
                failureClass = EngineFailureClass.TRANSIENT,
                reason = t.message ?: t::class.simpleName.orEmpty()
            )
        }

        val duration = (clock() - started).coerceAtLeast(0L)
        return when (result) {
            null -> EngineOutcome(
                engine = provider.id,
                durationMs = duration,
                failureClass = EngineFailureClass.TRANSIENT,
                reason = "timeout (${timeoutMs}ms)"
            )
            is ProviderResult.Success -> {
                if (result.items.isNotEmpty()) {
                    cooldownStore.recordSuccess(provider.id)
                    EngineOutcome(
                        engine = provider.id,
                        hits = result.items,
                        durationMs = duration,
                        failureClass = EngineFailureClass.NONE
                    )
                } else {
                    EngineOutcome(
                        engine = provider.id,
                        durationMs = duration,
                        failureClass = EngineFailureClass.EMPTY,
                        reason = "0 results"
                    )
                }
            }
            is ProviderResult.BotWall -> {
                cooldownStore.recordFailure(
                    engine = provider.id,
                    failureClass = EngineFailureClass.BOT_WALL,
                    reason = result.reason,
                    retryAfterHeader = result.retryAfterHeader
                )
                EngineOutcome(
                    engine = provider.id,
                    durationMs = duration,
                    failureClass = EngineFailureClass.BOT_WALL,
                    reason = result.reason
                )
            }
            is ProviderResult.Error -> {
                cooldownStore.recordFailure(
                    engine = provider.id,
                    failureClass = result.failureClass,
                    reason = result.reason
                )
                EngineOutcome(
                    engine = provider.id,
                    durationMs = duration,
                    failureClass = result.failureClass,
                    reason = result.reason
                )
            }
        }
    }

    companion object {
        const val DEFAULT_PER_SOURCE_TIMEOUT_MS = 2_000L
        const val DEFAULT_TOTAL_TIMEOUT_MS = CnSearchSettings.DEFAULT_TIMEOUT_MS
        const val DEFAULT_MIN_FALLBACK_REMAINING_MS = 150L
        const val MIN_MAIN_HITS_THRESHOLD = 3
    }
}
