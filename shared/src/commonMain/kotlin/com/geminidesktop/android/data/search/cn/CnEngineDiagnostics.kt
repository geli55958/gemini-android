package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchSettings

data class CnEngineStatus(
    val engine: CnEngineId,
    val enabled: Boolean,
    val remainingCooldownMs: Long
) {
    val isCoolingDown: Boolean get() = remainingCooldownMs > 0L

    fun statusLabel(): String {
        if (remainingCooldownMs <= 0L) return "正常"
        val minutes = ((remainingCooldownMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        return "冷却中 · 剩 $minutes 分钟"
    }
}

object CnEngineDiagnostics {

    val DISPLAY_ORDER: List<CnEngineId> = listOf(
        CnEngineId.WECHAT,
        CnEngineId.BILIBILI,
        CnEngineId.TOUTIAO,
        CnEngineId.BING
    )

    fun snapshot(
        settings: CnSearchSettings,
        cooldownStore: CooldownStore
    ): List<CnEngineStatus> = DISPLAY_ORDER.map { engine ->
        CnEngineStatus(
            engine = engine,
            enabled = settings.isEngineEnabled(engine),
            remainingCooldownMs = cooldownStore.remainingCooldownMs(engine)
        )
    }

    fun displayName(engine: CnEngineId): String = when (engine) {
        CnEngineId.WECHAT -> "微信"
        CnEngineId.BILIBILI -> "B站"
        CnEngineId.TOUTIAO -> "头条"
        CnEngineId.BING -> "必应国内"
    }

    fun shortTag(engine: CnEngineId): String = when (engine) {
        CnEngineId.WECHAT -> "[微信]"
        CnEngineId.BILIBILI -> "[B站]"
        CnEngineId.TOUTIAO -> "[头条]"
        CnEngineId.BING -> "[必应]"
    }
}
