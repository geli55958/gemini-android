package com.geminidesktop.android.domain.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemVerTest {

    @Test
    fun parsesStandardAndPrefixedVersions() {
        val v1 = SemVer.parseOrNull("v1.4.1")
        assertNotNull(v1)
        assertEquals(1, v1.major)
        assertEquals(4, v1.minor)
        assertEquals(1, v1.patch)
        assertTrue(v1.preRelease.isEmpty())
        assertEquals("1.4.1", v1.normalized)
        assertEquals("v1.4.1", v1.displayTag)

        val v2 = SemVer.parseOrNull("V2.10.3-beta.2+20270102")
        assertNotNull(v2)
        assertEquals(2, v2.major)
        assertEquals(10, v2.minor)
        assertEquals(3, v2.patch)
        assertEquals(listOf("beta", "2"), v2.preRelease)
        assertEquals("20270102", v2.buildMetadata)
        assertEquals("2.10.3-beta.2", v2.normalized)
    }

    @Test
    fun parsesTwoSegmentVersionAsZeroPatch() {
        val v = SemVer.parseOrNull("v1.5")
        assertNotNull(v)
        assertEquals(SemVer(1, 5, 0), v)
    }

    @Test
    fun rejectsMalformedVersions() {
        assertNull(SemVer.parseOrNull(""))
        assertNull(SemVer.parseOrNull("   "))
        assertNull(SemVer.parseOrNull("latest"))
        assertNull(SemVer.parseOrNull("v1"))
        assertNull(SemVer.parseOrNull("1.2.3.4"))
        assertNull(SemVer.parseOrNull("v1.a.0"))
        assertNull(SemVer.parseOrNull("v-1.0.0"))
        assertNull(SemVer.parseOrNull("1.2.3-"))
        assertNull(SemVer.parseOrNull("1.2.3-alpha..1"))
        assertNull(SemVer.parseOrNull("1.2.3+"))
    }

    @Test
    fun comparesCoreSegmentsNumerically() {
        assertTrue(SemVer.parseOrNull("v1.4.2")!! > SemVer.parseOrNull("1.4.1")!!)
        assertTrue(SemVer.parseOrNull("v1.10.0")!! > SemVer.parseOrNull("v1.9.9")!!)
        assertTrue(SemVer.parseOrNull("v2.0.0")!! > SemVer.parseOrNull("v1.99.99")!!)
        assertEquals(0, SemVer.parseOrNull("v1.4.1")!!.compareTo(SemVer.parseOrNull("1.4.1")!!))
        assertFalse(SemVer.parseOrNull("v1.4.0")!!.isNewerThan(SemVer.parseOrNull("1.4.1")!!))
    }

    @Test
    fun comparesPreReleaseAccordingToSemVerSpec() {
        val ordered = listOf(
            "1.0.0-alpha",
            "1.0.0-alpha.1",
            "1.0.0-alpha.beta",
            "1.0.0-beta",
            "1.0.0-beta.2",
            "1.0.0-beta.11",
            "1.0.0-rc.1",
            "1.0.0"
        ).map { SemVer.parseOrNull(it)!! }

        for (i in 0 until ordered.lastIndex) {
            assertTrue(
                ordered[i] < ordered[i + 1],
                "Expected ${ordered[i]} < ${ordered[i + 1]}"
            )
            assertTrue(
                ordered[i + 1].isNewerThan(ordered[i]),
                "Expected ${ordered[i + 1]} newer than ${ordered[i]}"
            )
        }
    }

    @Test
    fun numericPreReleaseIdentifierHasLowerPrecedenceThanAlphanumeric() {
        val numeric = SemVer.parseOrNull("1.5.0-1")!!
        val alpha = SemVer.parseOrNull("1.5.0-alpha")!!
        assertTrue(numeric < alpha)
    }

    @Test
    fun ignoresBuildMetadataDuringComparison() {
        val a = SemVer.parseOrNull("1.5.0+build.1")!!
        val b = SemVer.parseOrNull("1.5.0+build.999")!!
        assertEquals(0, a.compareTo(b))
        assertFalse(a.isNewerThan(b))
        assertFalse(b.isNewerThan(a))
    }
}
