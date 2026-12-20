package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.EngineFailureClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CooldownStoreTest {

    @Test
    fun escalatesBackoffLadderAndResetsOnSuccess() {
        var now = 10_000L
        val store = CooldownStore(clock = { now })

        val first = store.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "antispider")
        assertEquals(CooldownStore.FIRST_COOLDOWN_MS, first)
        assertTrue(store.isCoolingDown(CnEngineId.WECHAT))
        assertEquals(60_000L, store.remainingCooldownMs(CnEngineId.WECHAT))

        now += 60_001L
        assertFalse(store.isCoolingDown(CnEngineId.WECHAT))

        val second = store.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "antispider again")
        assertEquals(CooldownStore.SECOND_COOLDOWN_MS, second)

        now += 300_001L
        val third = store.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "still blocked")
        assertEquals(CooldownStore.MAX_COOLDOWN_MS, third)

        val fourth = store.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "still blocked")
        assertEquals(CooldownStore.MAX_COOLDOWN_MS, fourth)

        store.recordSuccess(CnEngineId.WECHAT)
        assertFalse(store.isCoolingDown(CnEngineId.WECHAT))
        assertNull(store.entryOf(CnEngineId.WECHAT))

        val afterReset = store.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "fresh hit")
        assertEquals(CooldownStore.FIRST_COOLDOWN_MS, afterReset)
    }

    @Test
    fun parsesRetryAfterHeadersAndClampsBounds() {
        val now = 1_700_000_000_000L
        assertEquals(120_000L, CooldownStore.parseRetryAfterMs("120", now))
        assertEquals(180_000L, CooldownStore.parseRetryAfterMs("3m", now))
        assertEquals(90_000L, CooldownStore.parseRetryAfterMs("Retry-After: 90s", now))
        assertEquals(CooldownStore.MIN_COOLDOWN_MS, CooldownStore.parseRetryAfterMs("1", now))
        assertEquals(CooldownStore.MAX_COOLDOWN_MS, CooldownStore.parseRetryAfterMs("3600", now))
        assertNull(CooldownStore.parseRetryAfterMs("not-a-date", now))
    }

    @Test
    fun ignoresNonBotWallFailuresWithoutRetryAfter() {
        val store = CooldownStore(clock = { 10_000L })

        assertEquals(0L, store.recordFailure(CnEngineId.BING, EngineFailureClass.EMPTY, "0 results"))
        assertEquals(0L, store.recordFailure(CnEngineId.BING, EngineFailureClass.PARSE_ERROR, "bad dom"))
        assertEquals(0L, store.recordFailure(CnEngineId.BING, EngineFailureClass.TRANSIENT, "timeout"))
        assertFalse(store.isCoolingDown(CnEngineId.BING))

        val applied = store.recordFailure(CnEngineId.BING, EngineFailureClass.TRANSIENT, "429", retryAfterHeader = "120")
        assertEquals(120_000L, applied)
        assertTrue(store.isCoolingDown(CnEngineId.BING))
    }
}
