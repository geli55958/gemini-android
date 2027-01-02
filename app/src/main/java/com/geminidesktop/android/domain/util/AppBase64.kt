@file:OptIn(ExperimentalEncodingApi::class)

package com.geminidesktop.android.domain.util

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Pure-Kotlin multiplatform Base64 codec backed by `kotlin.io.encoding.Base64`.
 */
object AppBase64 {
    fun encodeToString(bytes: ByteArray): String = Base64.encode(bytes)

    fun decode(encoded: String): ByteArray = Base64.decode(encoded)

    /**
     * Decodes standard or URL-safe Base64 with optional missing padding (`=`).
     */
    fun decodeUrlSafe(encoded: String): ByteArray {
        val normalized = encoded.replace('-', '+').replace('_', '/')
        val pad = (4 - normalized.length % 4) % 4
        val padded = if (pad == 0) normalized else normalized + "=".repeat(pad)
        return Base64.decode(padded)
    }
}
