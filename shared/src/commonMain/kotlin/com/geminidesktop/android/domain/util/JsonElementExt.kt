package com.geminidesktop.android.domain.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Pure-Kotlin `kotlinx.serialization.json` lenient parsing helpers replacing `org.json.JSONObject`.
 */
object LenientJsonParser {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseObjectOrNull(raw: String): JsonObject? {
        if (raw.isBlank()) return null
        return runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    }
}

fun JsonObject.optJsonObject(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.optJsonArray(key: String): JsonArray? = this[key] as? JsonArray

fun JsonObject.optString(key: String, default: String = ""): String {
    val elem = this[key] ?: return default
    if (elem is JsonNull) return default
    val primitive = elem as? JsonPrimitive ?: return default
    return primitive.content
}

fun JsonObject.optInt(key: String, default: Int = 0): Int {
    val elem = this[key] ?: return default
    if (elem is JsonNull) return default
    val primitive = elem as? JsonPrimitive ?: return default
    return primitive.intOrNull ?: primitive.doubleOrNull?.toInt() ?: default
}

fun JsonObject.optLong(key: String, default: Long = 0L): Long {
    val elem = this[key] ?: return default
    if (elem is JsonNull) return default
    val primitive = elem as? JsonPrimitive ?: return default
    return primitive.longOrNull ?: primitive.doubleOrNull?.toLong() ?: default
}

fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean {
    val elem = this[key] ?: return default
    if (elem is JsonNull) return default
    val primitive = elem as? JsonPrimitive ?: return default
    return primitive.booleanOrNull ?: default
}
