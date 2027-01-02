package com.geminidesktop.android.data.storage

import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath
import java.io.File

/**
 * Android/JVM `java.io.File` convenience bridges for Okio-backed [BlobStore], [LocalRepository],
 * and [AtomicFileStore] so existing Android UI & JVM tests keep working without signature churn.
 */
fun BlobStore(rootDir: File): BlobStore = BlobStore(rootDir.absolutePath.toPath())

fun BlobStore.rawFile(sha256: String): File = File(rawPath(sha256).toString())

fun BlobStore.extractedFile(sha256: String): File = File(extractedPath(sha256).toString())

fun BlobStore.thumbnailFile(sha256: String): File = File(thumbnailPath(sha256).toString())

fun LocalRepository(
    rootDir: File,
    secretVault: SecretVault,
    blobStore: BlobStore
): LocalRepository = LocalRepository(
    rootDir = rootDir.absolutePath.toPath(),
    secretVault = secretVault,
    blobStore = blobStore
)

fun AtomicFileStore.writeBytesAtomic(target: File, bytes: ByteArray) =
    writeBytesAtomic(target.absolutePath.toPath(), bytes)

fun AtomicFileStore.writeTextAtomic(target: File, text: String) =
    writeTextAtomic(target.absolutePath.toPath(), text)

inline fun <reified T> AtomicFileStore.writeJsonAtomic(target: File, value: T, json: Json = AppJson) =
    writeJsonAtomic(target.absolutePath.toPath(), value, json)

inline fun <reified T> AtomicFileStore.readJsonOrNull(target: File, json: Json = AppJson): T? =
    readJsonOrNull(target.absolutePath.toPath(), json)

fun AtomicFileStore.deleteQuietly(target: File): Boolean =
    deleteQuietly(target.absolutePath.toPath())
