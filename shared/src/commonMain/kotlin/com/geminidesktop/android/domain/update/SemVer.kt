package com.geminidesktop.android.domain.update

/**
 * Pure-Kotlin SemVer 2.0.0 parser and comparator.
 *
 * Supports optional leading `v`/`V`, 2- or 3-segment core numbers, dot-separated
 * pre-release identifiers (numeric vs. alphanumeric precedence), and `+build`
 * metadata (ignored during precedence comparison per SemVer 2.0.0 §10).
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: List<String> = emptyList(),
    val buildMetadata: String? = null
) : Comparable<SemVer> {

    init {
        require(major >= 0) { "major must be >= 0" }
        require(minor >= 0) { "minor must be >= 0" }
        require(patch >= 0) { "patch must be >= 0" }
    }

    val normalized: String
        get() = buildString {
            append(major).append('.').append(minor).append('.').append(patch)
            if (preRelease.isNotEmpty()) {
                append('-').append(preRelease.joinToString("."))
            }
        }

    val displayTag: String
        get() = "v$normalized"

    fun isNewerThan(other: SemVer): Boolean = compareTo(other) > 0

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val thisHasPre = preRelease.isNotEmpty()
        val otherHasPre = other.preRelease.isNotEmpty()
        if (!thisHasPre && !otherHasPre) return 0
        if (!thisHasPre && otherHasPre) return 1
        if (thisHasPre && !otherHasPre) return -1

        val count = minOf(preRelease.size, other.preRelease.size)
        for (i in 0 until count) {
            val cmp = comparePreReleaseIdentifier(preRelease[i], other.preRelease[i])
            if (cmp != 0) return cmp
        }
        return preRelease.size.compareTo(other.preRelease.size)
    }

    override fun toString(): String = buildString {
        append(normalized)
        if (!buildMetadata.isNullOrEmpty()) {
            append('+').append(buildMetadata)
        }
    }

    companion object {
        fun parseOrNull(raw: String): SemVer? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val withoutPrefix = if (trimmed.startsWith('v') || trimmed.startsWith('V')) {
                trimmed.substring(1)
            } else {
                trimmed
            }
            if (withoutPrefix.isEmpty()) return null

            val plusIndex = withoutPrefix.indexOf('+')
            val buildMetadata: String?
            val withoutBuild: String
            if (plusIndex >= 0) {
                buildMetadata = withoutPrefix.substring(plusIndex + 1)
                if (buildMetadata.isEmpty() || !isValidMetadataOrPreRelease(buildMetadata)) {
                    return null
                }
                withoutBuild = withoutPrefix.substring(0, plusIndex)
            } else {
                buildMetadata = null
                withoutBuild = withoutPrefix
            }

            val dashIndex = withoutBuild.indexOf('-')
            val corePart: String
            val preReleaseList: List<String>
            if (dashIndex >= 0) {
                corePart = withoutBuild.substring(0, dashIndex)
                val rawPre = withoutBuild.substring(dashIndex + 1)
                if (rawPre.isEmpty()) return null
                val parts = rawPre.split('.')
                if (parts.any { it.isEmpty() || !isValidIdentifier(it) }) return null
                preReleaseList = parts
            } else {
                corePart = withoutBuild
                preReleaseList = emptyList()
            }

            val coreSegments = corePart.split('.')
            if (coreSegments.size !in 2..3) return null
            if (coreSegments.any { it.isEmpty() || !isAsciiDigits(it) }) return null

            val major = coreSegments[0].toIntOrNull() ?: return null
            val minor = coreSegments[1].toIntOrNull() ?: return null
            val patch = if (coreSegments.size == 3) {
                coreSegments[2].toIntOrNull() ?: return null
            } else {
                0
            }

            return SemVer(
                major = major,
                minor = minor,
                patch = patch,
                preRelease = preReleaseList,
                buildMetadata = buildMetadata
            )
        }

        private fun isAsciiDigits(value: String): Boolean =
            value.isNotEmpty() && value.all { it in '0'..'9' }

        private fun isValidIdentifier(value: String): Boolean =
            value.isNotEmpty() && value.all {
                it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '-'
            }

        private fun isValidMetadataOrPreRelease(value: String): Boolean =
            value.split('.').all { isValidIdentifier(it) }

        private fun comparePreReleaseIdentifier(a: String, b: String): Int {
            val aNumeric = isAsciiDigits(a)
            val bNumeric = isAsciiDigits(b)
            return when {
                aNumeric && bNumeric -> compareUnsignedDecimalStrings(a, b)
                aNumeric && !bNumeric -> -1
                !aNumeric && bNumeric -> 1
                else -> a.compareTo(b)
            }
        }

        private fun compareUnsignedDecimalStrings(a: String, b: String): Int {
            val na = a.trimStart('0').ifEmpty { "0" }
            val nb = b.trimStart('0').ifEmpty { "0" }
            if (na.length != nb.length) return na.length.compareTo(nb.length)
            return na.compareTo(nb)
        }
    }
}
