package com.geminidesktop.android

import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.AppIdGenerator
import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.domain.util.optBoolean
import com.geminidesktop.android.domain.util.optInt
import com.geminidesktop.android.domain.util.optLong
import com.geminidesktop.android.domain.util.optString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainUtilTest {

    @Test
    fun appIdGeneratorProducesValidUuidsAndShortIds() {
        val u1 = AppIdGenerator.randomUuid()
        val u2 = AppIdGenerator.randomUuid()
        assertNotEquals(u1, u2)
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(u1))

        val shortId = AppIdGenerator.shortId("prov")
        assertTrue(Regex("^prov_[0-9a-f]{12}$").matches(shortId))
    }

    @Test
    fun appBase64RoundTripsStandardAndUrlSafePayloads() {
        val raw = "https://example.com/path?a=1&b=中文".encodeToByteArray()
        val encoded = AppBase64.encodeToString(raw)
        assertArrayEquals(raw, AppBase64.decode(encoded))

        val urlSafeUnpadded = encoded.replace('+', '-').replace('/', '_').trimEnd('=')
        assertArrayEquals(raw, AppBase64.decodeUrlSafe(urlSafeUnpadded))
    }

    @Test
    fun numberFormattingMatchesExpectedPrecisionAndUnits() {
        assertEquals("0.70", NumberFormatting.formatDecimal(0.7f, 2))
        assertEquals("2.5", NumberFormatting.formatDecimal(2.5, 1))
        assertEquals("0.00", NumberFormatting.formatDecimal(-0.001, 2))
        assertEquals("-1.25", NumberFormatting.formatDecimal(-1.25, 2))
        assertEquals("2.00", NumberFormatting.formatDecimal(1.996, 2))

        assertEquals("512 B", NumberFormatting.formatFileSize(512L))
        assertEquals("1.5 KB", NumberFormatting.formatFileSize(1536L))
        assertEquals("2.0 MB", NumberFormatting.formatFileSize(2L * 1024L * 1024L))
        assertEquals("1.50 GB", NumberFormatting.formatFileSize((1.5 * 1024 * 1024 * 1024).toLong()))

        assertEquals("00:00", NumberFormatting.formatDurationMmSs(-500))
        assertEquals("03:05", NumberFormatting.formatDurationMmSs(185_000))

        assertEquals("999", NumberFormatting.formatCompactZh(999))
        assertEquals("1.2k", NumberFormatting.formatCompactZh(1_230))
        assertEquals("1.5万", NumberFormatting.formatCompactZh(15_000))

        assertEquals("00ff0a", NumberFormatting.toHexLower(byteArrayOf(0x00, 0xFF.toByte(), 0x0A)))
    }

    @Test
    fun lenientJsonParserHandlesMissingNullAndCoercedTypes() {
        val obj = LenientJsonParser.parseObjectOrNull(
            """{"s":"hi","n":42,"d":3.9,"b":true,"nullVal":null}"""
        )
        assertNotNull(obj)
        assertEquals("hi", obj!!.optString("s"))
        assertEquals("", obj.optString("nullVal"))
        assertEquals("fallback", obj.optString("missing", "fallback"))
        assertEquals(42, obj.optInt("n"))
        assertEquals(3, obj.optInt("d"))
        assertEquals(42L, obj.optLong("n"))
        assertTrue(obj.optBoolean("b"))
        assertFalse(obj.optBoolean("nullVal"))
        assertNull(LenientJsonParser.parseObjectOrNull("not-json"))
        assertNull(LenientJsonParser.parseObjectOrNull("   "))
    }

    @Test
    fun appClockFormatsCnDateAndParsesRfc1123() {
        // 2026-10-21T07:28:00Z -> 2026-10-21 in Asia/Shanghai (15:28 CST)
        val epochMs = AppClock.parseRfc1123EpochMillis("Wed, 21 Oct 2026 07:28:00 GMT")
        assertNotNull(epochMs)
        assertEquals("2026-10-21", AppClock.formatCnIsoDateFromEpochMillis(epochMs!!))
        assertEquals("2026-10-21", AppClock.formatCnIsoDateFromEpochSeconds(epochMs / 1000L))
        assertNull(AppClock.parseRfc1123EpochMillis("invalid-date"))
    }
}
