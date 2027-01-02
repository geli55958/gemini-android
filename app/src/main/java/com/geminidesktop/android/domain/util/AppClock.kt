package com.geminidesktop.android.domain.util

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Centralized clock & date-time formatting facade.
 *
 * Isolates all JVM `System.currentTimeMillis()`, `SimpleDateFormat`, and `java.time.*` calls
 * into a single file so every caller across domain/data/ui/viewmodel stays KMP-clean and
 * Phase 1 only needs to replace this file with `kotlinx-datetime` / `expect-actual`.
 */
object AppClock {
    private val CN_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    fun nowEpochMillis(): Long = System.currentTimeMillis()

    fun nowEpochSeconds(): Long = nowEpochMillis() / 1000L

    fun formatIsoDateLocal(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))

    fun formatZhDateTimeLocal(epochMillis: Long): String =
        SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(epochMillis))

    fun formatMonthDayLocal(epochMillis: Long): String =
        SimpleDateFormat("MM/dd", Locale.getDefault()).format(Date(epochMillis))

    fun formatBackupStampLocal(epochMillis: Long = nowEpochMillis()): String =
        SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(epochMillis))

    fun formatCnIsoDateFromEpochSeconds(epochSeconds: Long): String =
        Instant.ofEpochSecond(epochSeconds).atZone(CN_ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun formatCnIsoDateFromEpochMillis(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(CN_ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun parseRfc1123EpochMillis(rawHeader: String): Long? =
        runCatching {
            ZonedDateTime.parse(rawHeader, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
}
