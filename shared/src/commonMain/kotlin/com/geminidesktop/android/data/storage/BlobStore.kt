package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.util.AppClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.SYSTEM

@Serializable
data class BlobEntry(
    val sha256: String,
    val sizeBytes: Long,
    val mimeType: String,
    val originalName: String,
    val hasExtractedText: Boolean = false,
    val hasThumbnail: Boolean = false,
    val createdAt: Long
)

@Serializable
data class BlobManifest(
    val schemaVersion: Int = 1,
    val entries: Map<String, BlobEntry> = emptyMap()
)

@Serializable
data class BlobStorageStats(
    val blobCount: Int,
    val rawBytes: Long,
    val extractedBytes: Long,
    val thumbnailBytes: Long,
    val totalBytes: Long
)

/**
 * Cross-platform content-addressed SHA-256 blob storage backed by Okio [FileSystem]:
 * - blobs/raw/<sha256>
 * - blobs/extracted/<sha256>.txt
 * - blobs/thumbs/<sha256>.png
 * - blobs/manifest.json
 */
class BlobStore(
    rootDir: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM
) {
    private val blobsDir: Path = rootDir / "blobs"
    private val rawDir: Path = blobsDir / "raw"
    private val extractedDir: Path = blobsDir / "extracted"
    private val thumbsDir: Path = blobsDir / "thumbs"
    private val manifestPath: Path = blobsDir / "manifest.json"

    private val mutex = Mutex()

    private fun ensureDirs() {
        fileSystem.createDirectories(rawDir)
        fileSystem.createDirectories(extractedDir)
        fileSystem.createDirectories(thumbsDir)
    }

    fun sha256Hex(bytes: ByteArray): String = bytes.toByteString().sha256().hex()

    fun rawPath(sha256: String): Path = rawDir / sanitizeHash(sha256)

    fun extractedPath(sha256: String): Path = extractedDir / "${sanitizeHash(sha256)}.txt"

    fun thumbnailPath(sha256: String): Path = thumbsDir / "${sanitizeHash(sha256)}.png"

    fun hasBlob(sha256: String): Boolean = isRegularFile(rawPath(sha256))

    fun hasExtractedText(sha256: String): Boolean = isRegularFile(extractedPath(sha256))

    suspend fun putBlob(
        bytes: ByteArray,
        mimeType: String,
        originalName: String,
        extractedText: String? = null,
        thumbnailBytes: ByteArray? = null,
        nowMs: Long = AppClock.nowEpochMillis()
    ): BlobEntry = mutex.withLock {
        ensureDirs()
        val hash = sha256Hex(bytes)
        val raw = rawPath(hash)
        if (!fileSystem.exists(raw)) {
            AtomicFileStore.writeBytesAtomic(raw, bytes, fileSystem)
        }

        var hasExtracted = isRegularFile(extractedPath(hash))
        if (extractedText != null) {
            AtomicFileStore.writeTextAtomic(extractedPath(hash), extractedText, fileSystem)
            hasExtracted = true
        }

        var hasThumb = isRegularFile(thumbnailPath(hash))
        if (thumbnailBytes != null && thumbnailBytes.isNotEmpty()) {
            AtomicFileStore.writeBytesAtomic(thumbnailPath(hash), thumbnailBytes, fileSystem)
            hasThumb = true
        }

        val manifest = loadManifestLocked()
        val existing = manifest.entries[hash]
        val entry = BlobEntry(
            sha256 = hash,
            sizeBytes = bytes.size.toLong(),
            mimeType = mimeType.ifBlank { existing?.mimeType ?: "application/octet-stream" },
            originalName = originalName.ifBlank { existing?.originalName ?: hash },
            hasExtractedText = hasExtracted || (existing?.hasExtractedText == true),
            hasThumbnail = hasThumb || (existing?.hasThumbnail == true),
            createdAt = existing?.createdAt ?: nowMs
        )

        val updated = manifest.copy(entries = manifest.entries + (hash to entry))
        saveManifestLocked(updated)
        entry
    }

    suspend fun putExtractedText(sha256: String, text: String) = mutex.withLock {
        ensureDirs()
        val hash = sanitizeHash(sha256)
        AtomicFileStore.writeTextAtomic(extractedPath(hash), text, fileSystem)
        val manifest = loadManifestLocked()
        val existing = manifest.entries[hash]
        if (existing != null && !existing.hasExtractedText) {
            val updated = manifest.copy(
                entries = manifest.entries + (hash to existing.copy(hasExtractedText = true))
            )
            saveManifestLocked(updated)
        }
    }

    suspend fun putThumbnail(sha256: String, pngBytes: ByteArray) = mutex.withLock {
        ensureDirs()
        val hash = sanitizeHash(sha256)
        AtomicFileStore.writeBytesAtomic(thumbnailPath(hash), pngBytes, fileSystem)
        val manifest = loadManifestLocked()
        val existing = manifest.entries[hash]
        if (existing != null && !existing.hasThumbnail) {
            val updated = manifest.copy(
                entries = manifest.entries + (hash to existing.copy(hasThumbnail = true))
            )
            saveManifestLocked(updated)
        }
    }

    fun readBytes(sha256: String): ByteArray? {
        val path = rawPath(sha256)
        return if (isRegularFile(path)) {
            runCatching { fileSystem.read(path) { readByteArray() } }.getOrNull()
        } else {
            null
        }
    }

    fun readExtractedText(sha256: String): String? {
        val path = extractedPath(sha256)
        return if (isRegularFile(path)) {
            runCatching { fileSystem.read(path) { readUtf8() } }.getOrNull()
        } else {
            null
        }
    }

    fun readThumbnail(sha256: String): ByteArray? {
        val path = thumbnailPath(sha256)
        return if (isRegularFile(path)) {
            runCatching { fileSystem.read(path) { readByteArray() } }.getOrNull()
        } else {
            null
        }
    }

    suspend fun getEntry(sha256: String): BlobEntry? = mutex.withLock {
        loadManifestLocked().entries[sanitizeHash(sha256)]
    }

    /**
     * Deletes any blob not present in [referencedSha256s] across raw, extracted, thumbs, and manifest.
     * Returns the number of distinct unreferenced hashes removed.
     */
    suspend fun gcUnreferenced(referencedSha256s: Set<String>): Int = mutex.withLock {
        ensureDirs()
        val keep = referencedSha256s.map { sanitizeHash(it) }.toSet()
        val manifest = loadManifestLocked()
        val removedHashes = mutableSetOf<String>()

        listRegularFiles(rawDir).forEach { path ->
            if (path.name !in keep) {
                AtomicFileStore.deleteQuietly(path, fileSystem)
                removedHashes.add(path.name)
            }
        }
        listRegularFiles(extractedDir).forEach { path ->
            val hash = path.name.removeSuffix(".txt")
            if (hash !in keep) {
                AtomicFileStore.deleteQuietly(path, fileSystem)
                removedHashes.add(hash)
            }
        }
        listRegularFiles(thumbsDir).forEach { path ->
            val hash = path.name.removeSuffix(".png")
            if (hash !in keep) {
                AtomicFileStore.deleteQuietly(path, fileSystem)
                removedHashes.add(hash)
            }
        }

        val prunedEntries = manifest.entries.filterKeys { it in keep }
        manifest.entries.keys.filter { it !in keep }.forEach { removedHashes.add(it) }
        if (prunedEntries.size != manifest.entries.size) {
            saveManifestLocked(manifest.copy(entries = prunedEntries))
        }
        removedHashes.size
    }

    suspend fun computeStats(): BlobStorageStats = mutex.withLock {
        val rawFiles = listRegularFiles(rawDir)
        val extractedFiles = listRegularFiles(extractedDir)
        val thumbFiles = listRegularFiles(thumbsDir)

        val rawBytes = rawFiles.sumOf { fileSize(it) }
        val extractedBytes = extractedFiles.sumOf { fileSize(it) }
        val thumbBytes = thumbFiles.sumOf { fileSize(it) }

        BlobStorageStats(
            blobCount = rawFiles.size,
            rawBytes = rawBytes,
            extractedBytes = extractedBytes,
            thumbnailBytes = thumbBytes,
            totalBytes = rawBytes + extractedBytes + thumbBytes
        )
    }

    suspend fun clearAll() = mutex.withLock {
        listRegularFiles(rawDir).forEach { AtomicFileStore.deleteQuietly(it, fileSystem) }
        listRegularFiles(extractedDir).forEach { AtomicFileStore.deleteQuietly(it, fileSystem) }
        listRegularFiles(thumbsDir).forEach { AtomicFileStore.deleteQuietly(it, fileSystem) }
        AtomicFileStore.deleteQuietly(manifestPath, fileSystem)
    }

    private fun isRegularFile(path: Path): Boolean =
        fileSystem.metadataOrNull(path)?.isRegularFile == true

    private fun fileSize(path: Path): Long =
        fileSystem.metadataOrNull(path)?.size ?: 0L

    private fun listRegularFiles(dir: Path): List<Path> =
        if (fileSystem.exists(dir)) {
            runCatching { fileSystem.list(dir).filter { isRegularFile(it) } }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

    private fun loadManifestLocked(): BlobManifest {
        return AtomicFileStore.readJsonOrNull<BlobManifest>(manifestPath, fileSystem = fileSystem)
            ?: BlobManifest()
    }

    private fun saveManifestLocked(manifest: BlobManifest) {
        AtomicFileStore.writeJsonAtomic(manifestPath, manifest, fileSystem = fileSystem)
    }

    private fun sanitizeHash(sha256: String): String {
        val cleaned = sha256.trim().lowercase()
        require(cleaned.isNotEmpty() && !cleaned.contains('/') && !cleaned.contains('\\') && !cleaned.contains("..")) {
            "Invalid blob sha256: $sha256"
        }
        return cleaned
    }
}
