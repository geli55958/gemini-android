package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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
 * Atomic file I/O helpers: write to sibling `.tmp` -> fsync -> atomic replace.
 */
object AtomicFileStore {

    fun writeBytesAtomic(target: File, bytes: ByteArray) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(parent, "${target.name}.${AppIdGenerator.randomUuid()}.tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            moveAtomically(tmp, target)
        } catch (t: Throwable) {
            runCatching { if (tmp.exists()) tmp.delete() }
            throw t
        }
    }

    fun writeTextAtomic(target: File, text: String) {
        writeBytesAtomic(target, text.toByteArray(StandardCharsets.UTF_8))
    }

    fun <T> writeJsonAtomic(
        target: File,
        serializer: KSerializer<T>,
        value: T,
        json: Json = AppJson
    ) {
        val encoded = json.encodeToString(serializer, value)
        writeTextAtomic(target, encoded)
    }

    inline fun <reified T> writeJsonAtomic(
        target: File,
        value: T,
        json: Json = AppJson
    ) {
        writeJsonAtomic(target, json.serializersModule.serializer<T>(), value, json)
    }

    fun <T> readJsonOrNull(
        target: File,
        serializer: KSerializer<T>,
        json: Json = AppJson
    ): T? {
        if (!target.exists() || !target.isFile) return null
        return runCatching {
            val content = target.readText(StandardCharsets.UTF_8)
            if (content.isBlank()) null else json.decodeFromString(serializer, content)
        }.getOrNull()
    }

    inline fun <reified T> readJsonOrNull(
        target: File,
        json: Json = AppJson
    ): T? {
        return readJsonOrNull(target, json.serializersModule.serializer<T>(), json)
    }

    fun deleteQuietly(target: File): Boolean {
        return runCatching {
            if (target.exists()) target.delete() else false
        }.getOrDefault(false)
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: UnsupportedOperationException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
