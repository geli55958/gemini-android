@file:OptIn(ExperimentalUuidApi::class)

package com.geminidesktop.android.domain.util

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Pure-Kotlin multiplatform UUID generator backed by `kotlin.uuid.Uuid`.
 */
object AppIdGenerator {
    fun randomUuid(): String = Uuid.random().toString()

    fun shortId(prefix: String, length: Int = 12): String =
        "${prefix}_${randomUuid().replace("-", "").take(length)}"
}
