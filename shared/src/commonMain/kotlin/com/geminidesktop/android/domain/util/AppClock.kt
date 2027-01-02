@file:OptIn(ExperimentalTime::class)

package com.geminidesktop.android.domain.util

import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Pure-Kotlin multiplatform clock and date-time formatting facade powered by
 * `kotlin.time.Clock` and `kotlinx-datetime`.
 */
object AppClock {
    private val CN_ZONE: TimeZone = FixedOffsetTimeZone(UtcOffset(hours = 8))

    private val RFC1123_MONTHS: Map<String, Int> = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4,
        "may" to 5, "jun" to 6, "jul" to 7, "aug" to 8,
        "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )

    private val RFC1123_REGEX = Regex(
        """^(?:[A-Za-z]{3},\s*)?(\d{1,2})\s+([A-Za-z]{3})\s+(\d{4})\s+(\d{2}):(\d{2}):(\d{2})\s+(?:GMT|UTC|[+-]\d{4})$"""
    )

    fun nowEpochMillis(): Long = Clock.System.now().toEpochMilliseconds()

    fun nowEpochSeconds(): Long = nowEpochMillis() / 1000L

    fun formatIsoDateLocal(epochMillis: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(TimeZone.currentSystemDefault())
        return "${dt.year.toString().padStart(4, '0')}-${pad2(dt.month.number)}-${pad2(dt.day)}"
    }

    fun formatZhDateTimeLocal(epochMillis: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(TimeZone.currentSystemDefault())
        return "${dt.year}年${dt.month.number}月${dt.day}日 ${pad2(dt.hour)}:${pad2(dt.minute)}"
    }

    fun formatMonthDayLocal(epochMillis: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(TimeZone.currentSystemDefault())
        return "${pad2(dt.month.number)}/${pad2(dt.day)}"
    }

    fun formatBackupStampLocal(epochMillis: Long = nowEpochMillis()): String {
        val dt = Instant.fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(TimeZone.currentSystemDefault())
        return "${dt.year.toString().padStart(4, '0')}${pad2(dt.month.number)}${pad2(dt.day)}_${pad2(dt.hour)}${pad2(dt.minute)}"
    }

    fun formatCnIsoDateFromEpochSeconds(epochSeconds: Long): String =
        formatCnIsoDateFromEpochMillis(epochSeconds * 1000L)

    fun formatCnIsoDateFromEpochMillis(epochMillis: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(CN_ZONE)
        return "${dt.year.toString().padStart(4, '0')}-${pad2(dt.month.number)}-${pad2(dt.day)}"
    }

    /**
     * Parses RFC 1123 HTTP-date headers (e.g. `Wed, 21 Oct 2026 07:28:00 GMT`) into UTC epoch millis.
     */
    fun parseRfc1123EpochMillis(rawHeader: String): Long? {
        val match = RFC1123_REGEX.matchEntire(rawHeader.trim()) ?: return null
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val month = RFC1123_MONTHS[match.groupValues[2].lowercase()] ?: return null
        val year = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        return runCatching {
            LocalDateTime(year, month, day, hour, minute, second)
                .toInstant(TimeZone.UTC)
                .toEpochMilliseconds()
        }.getOrNull()
    }

    private fun pad2(value: Int): String = value.toString().padStart(2, '0')
}
