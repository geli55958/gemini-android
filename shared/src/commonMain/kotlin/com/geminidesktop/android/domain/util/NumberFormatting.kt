package com.geminidesktop.android.domain.util

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Pure-Kotlin, locale-invariant numeric and byte-size formatting utilities (KMP-ready).
 */
object NumberFormatting {

    fun formatDecimal(value: Double, decimals: Int): String {
        require(decimals >= 0) { "decimals must be >= 0" }
        if (!value.isFinite()) return value.toString()
        if (decimals == 0) return value.roundToLong().toString()

        val factor = 10.0.pow(decimals)
        val scaled = (abs(value) * factor).roundToLong()
        val sign = if (value < 0.0 && scaled != 0L) "-" else ""
        val divisor = factor.roundToLong()
        val intPart = scaled / divisor
        val fracPart = (scaled % divisor).toString().padStart(decimals, '0')
        return "$sign$intPart.$fracPart"
    }

    fun formatDecimal(value: Float, decimals: Int): String =
        formatDecimal(value.toDouble(), decimals)

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "${formatDecimal(kb, 1)} KB"
        val mb = kb / 1024.0
        if (mb < 1024.0) return "${formatDecimal(mb, 1)} MB"
        val gb = mb / 1024.0
        return "${formatDecimal(gb, 2)} GB"
    }

    fun formatDurationMmSs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val min = totalSec / 60
        val sec = totalSec % 60
        return "${min.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}"
    }

    fun formatCompactZh(value: Int): String = when {
        value >= 10_000 -> "${formatDecimal(value / 10_000.0, 1)}万"
        value >= 1_000 -> "${formatDecimal(value / 1_000.0, 1)}k"
        else -> value.toString()
    }

    fun toHexLower(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
