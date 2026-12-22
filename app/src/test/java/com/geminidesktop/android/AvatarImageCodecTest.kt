package com.geminidesktop.android

import com.geminidesktop.android.data.files.AvatarImageCodec
import com.geminidesktop.android.data.storage.AppJson
import com.geminidesktop.android.domain.model.UserProfile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarImageCodecTest {

    @Test
    fun formatAndDecodeDataUrl_roundTripsJpegAndPng() {
        val jpegSample = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val jpegUrl = AvatarImageCodec.formatDataUrl("image/jpeg", jpegSample)
        assertTrue(jpegUrl.startsWith("data:image/jpeg;base64,"))
        assertArrayEquals(jpegSample, AvatarImageCodec.decodeDataUrlBytes(jpegUrl))

        val pngSample = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val pngUrl = AvatarImageCodec.formatDataUrl("image/png", pngSample)
        assertTrue(pngUrl.startsWith("data:image/png;base64,"))
        assertArrayEquals(pngSample, AvatarImageCodec.decodeDataUrlBytes(pngUrl))
    }

    @Test
    fun decodeDataUrlBytes_rejectsInvalidAndOversizedInputs() {
        assertNull(AvatarImageCodec.decodeDataUrlBytes(null))
        assertNull(AvatarImageCodec.decodeDataUrlBytes(""))
        assertNull(AvatarImageCodec.decodeDataUrlBytes("   "))
        assertNull(AvatarImageCodec.decodeDataUrlBytes("data:text/plain;base64,SGVsbG8="))
        assertNull(AvatarImageCodec.decodeDataUrlBytes("data:image/png,notbase64"))
        assertNull(AvatarImageCodec.decodeDataUrlBytes("data:image/png;base64,"))
        assertNull(AvatarImageCodec.decodeDataUrlBytes("data:image/png;base64,%%%invalid%%%"))

        val oversized = ByteArray(AvatarImageCodec.MAX_DECODED_BYTES + 1) { 0x42 }
        val oversizedUrl = AvatarImageCodec.formatDataUrl("image/png", oversized)
        assertNull(AvatarImageCodec.decodeDataUrlBytes(oversizedUrl))
    }

    @Test
    fun computeAvatarSampleSize_handlesStandardSmallPanoramaAndInvalidDimensions() {
        assertEquals(8, AvatarImageCodec.computeAvatarSampleSize(4000, 3000, 256))
        assertEquals(1, AvatarImageCodec.computeAvatarSampleSize(128, 128, 256))
        assertTrue(AvatarImageCodec.computeAvatarSampleSize(10000, 500, 256) >= 4)
        assertEquals(1, AvatarImageCodec.computeAvatarSampleSize(0, 0, 256))
        assertEquals(1, AvatarImageCodec.computeAvatarSampleSize(-10, 200, 256))
        assertEquals(1, AvatarImageCodec.computeAvatarSampleSize(500, 500, 0))
    }

    @Test
    fun userProfile_deserializesLegacyJsonWithBadgeText() {
        val legacyJson = """{"displayName":"戈理","badgeText":"loyal to your faith","avatarDataUrl":null}"""
        val decoded = AppJson.decodeFromString(UserProfile.serializer(), legacyJson)
        assertEquals("戈理", decoded.displayName)
        assertNull(decoded.avatarDataUrl)

        val legacyWithAvatarJson = """{"displayName":"戈理","badgeText":"loyal to your faith","avatarDataUrl":"data:image/png;base64,AQID"}"""
        val decodedWithAvatar = AppJson.decodeFromString(UserProfile.serializer(), legacyWithAvatarJson)
        assertEquals("戈理", decodedWithAvatar.displayName)
        assertEquals("data:image/png;base64,AQID", decodedWithAvatar.avatarDataUrl)
        assertNotNull(AvatarImageCodec.decodeDataUrlBytes(decodedWithAvatar.avatarDataUrl))
    }
}
