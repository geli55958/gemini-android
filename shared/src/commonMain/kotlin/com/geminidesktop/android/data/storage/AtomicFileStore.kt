package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.SYSTEM

/**
 * Shared JSON configuration compatible with gemini-desktop (schemaVersion = 1).
 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = false
    explicitNulls = false
}

/**
 * Cross-platform atomic file I/O helpers backed by Okio [FileSystem]:
 * write to sibling `.tmp` -> atomic replace (with copy fallback if cross-device/unsupported).
 */
object AtomicFileStore {

    fun writeBytesAtomic(
        target: Path,
        bytes: ByteArray,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ) {
        val parent = target.parent
        if (parent != null && !fileSystem.exists(parent)) {
            fileSystem.createDirectories(parent)
        }
        val tmpName = "${target.name}.${AppIdGenerator.randomUuid()}.tmp"
        val tmp = if (parent != null) parent / tmpName else target
        try {
            fileSystem.write(tmp) {
                write(bytes)
            }
            moveAtomically(tmp, target, fileSystem)
        } catch (t: Throwable) {
            runCatching {
                if (tmp != target && fileSystem.exists(tmp)) {
                    fileSystem.delete(tmp)
                }
            }
            throw t
        }
    }

    fun writeTextAtomic(
        target: Path,
        text: String,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ) {
        writeBytesAtomic(target, text.encodeToByteArray(), fileSystem)
    }

    fun <T> writeJsonAtomic(
        target: Path,
        serializer: KSerializer<T>,
        value: T,
        json: Json = AppJson,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ) {
        val encoded = json.encodeToString(serializer, value)
        writeTextAtomic(target, encoded, fileSystem)
    }

    inline fun <reified T> writeJsonAtomic(
        target: Path,
        value: T,
        json: Json = AppJson,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ) {
        writeJsonAtomic(target, json.serializersModule.serializer<T>(), value, json, fileSystem)
    }

    fun <T> readJsonOrNull(
        target: Path,
        serializer: KSerializer<T>,
        json: Json = AppJson,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ): T? {
        val meta = fileSystem.metadataOrNull(target) ?: return null
        if (!meta.isRegularFile) return null
        return runCatching {
            val content = fileSystem.read(target) { readUtf8() }
            if (content.isBlank()) null else json.decodeFromString(serializer, content)
        }.getOrNull()
    }

    inline fun <reified T> readJsonOrNull(
        target: Path,
        json: Json = AppJson,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ): T? {
        return readJsonOrNull(target, json.serializersModule.serializer<T>(), json, fileSystem)
    }

    fun deleteQuietly(
        target: Path,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ): Boolean {
        return runCatching {
            if (fileSystem.exists(target)) {
                fileSystem.delete(target)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun moveAtomically(source: Path, target: Path, fileSystem: FileSystem) {
        if (source == target) return
        try {
            fileSystem.atomicMove(source, target)
        } catch (_: IOException) {
            if (fileSystem.exists(target)) {
                runCatching { fileSystem.delete(target) }
            }
            fileSystem.copy(source, target)
            runCatching { fileSystem.delete(source) }
        }
    }
}
