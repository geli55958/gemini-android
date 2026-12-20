package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.EngineFailureClass
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

data class CooldownEntry(
    val engine: CnEngineId,
    val untilMs: Long,
    val consecutiveFailures: Int,
    val failureClass: EngineFailureClass,
    val reason: String
)

/**
 * Per-engine cooldown store with exponential backoff ladder (60s -> 5m -> 15m).
 *
 * Mirrors `dsh-free-search` `lib/cooldown.js` semantics in a lightweight thread-safe in-memory form.
 */
class CooldownStore(
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val entries = ConcurrentHashMap<CnEngineId, CooldownEntry>()

    fun isCoolingDown(engine: CnEngineId): Boolean = remainingCooldownMs(engine) > 0L

    fun remainingCooldownMs(engine: CnEngineId): Long {
        val entry = entries[engine] ?: return 0L
        return (entry.untilMs - clock()).coerceAtLeast(0L)
    }

    fun entryOf(engine: CnEngineId): CooldownEntry? = entries[engine]

    /**
     * Records an engine failure and applies cooldown when appropriate.
     *
     * @return applied cooldown duration in milliseconds, or `0L` if no cooldown was activated.
     */
    fun recordFailure(
        engine: CnEngineId,
        failureClass: EngineFailureClass,
        reason: String,
        retryAfterHeader: String? = null
    ): Long {
        val explicitDelay = parseRetryAfterMs(retryAfterHeader, clock())
        if (failureClass != EngineFailureClass.BOT_WALL && explicitDelay == null) {
            return 0L
        }

        val now = clock()
        var applied = 0L
        entries.compute(engine) { _, previous ->
            val streak = (previous?.consecutiveFailures ?: 0) + 1
            val ladderDelay = BACKOFF_LADDER_MS[(streak - 1).coerceAtMost(BACKOFF_LADDER_MS.lastIndex)]
            val delay = if (explicitDelay != null) maxOf(explicitDelay, ladderDelay) else ladderDelay
            applied = delay.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
            CooldownEntry(
                engine = engine,
                untilMs = now + applied,
                consecutiveFailures = streak,
                failureClass = failureClass,
                reason = reason
            )
        }
        return applied
    }

    fun recordSuccess(engine: CnEngineId) {
        entries.remove(engine)
    }

    fun clear(engine: CnEngineId) {
        entries.remove(engine)
    }

    fun clearAll() {
        entries.clear()
    }

    fun resetAll() = clearAll()

    companion object {
        const val MIN_COOLDOWN_MS = 5_000L
        const val FIRST_COOLDOWN_MS = 60_000L
        const val SECOND_COOLDOWN_MS = 5 * 60_000L
        const val MAX_COOLDOWN_MS = 15 * 60_000L

        private val BACKOFF_LADDER_MS = longArrayOf(
            FIRST_COOLDOWN_MS,
            SECOND_COOLDOWN_MS,
            MAX_COOLDOWN_MS
        )

        private val DURATION_REGEX = Regex(
            pattern = "^\\s*(?:retry[- ]?after[:\\s]+)?(\\d{1,7})\\s*(ms|milliseconds?|s|secs?|seconds?|m|mins?|minutes?|h|hours?)?\\s*$",
            option = RegexOption.IGNORE_CASE
        )

        fun parseRetryAfterMs(rawHeader: String?, nowMs: Long = System.currentTimeMillis()): Long? {
            val raw = rawHeader?.trim().orEmpty()
            if (raw.isEmpty()) return null

            DURATION_REGEX.matchEntire(raw)?.let { match ->
                val amount = match.groupValues[1].toLongOrNull() ?: return null
                val unit = match.groupValues[2].lowercase()
                val scale = when {
                    unit.startsWith("ms") -> 1L
                    unit.startsWith("h") -> 3_600_000L
                    unit.startsWith("m") -> 60_000L
                    else -> 1_000L
                }
                val rawMs = amount.saturatingMultiply(scale)
                return rawMs.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
            }

            // RFC 1123 HTTP-date fallback (e.g. "Wed, 21 Oct 2026 07:28:00 GMT")
            return runCatching {
                val targetMs = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
                val delta = targetMs - nowMs
                if (delta <= 0L) null else delta.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)
            }.getOrNull()
        }

        private fun Long.saturatingMultiply(other: Long): Long {
            if (this == 0L || other == 0L) return 0L
            return if (this > Long.MAX_VALUE / other) Long.MAX_VALUE else this * other
        }
    }
}
