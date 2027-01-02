package com.geminidesktop.android.data.storage

import com.geminidesktop.android.domain.util.AppClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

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
 * Content-addressed SHA-256 blob storage:
 * - blobs/raw/<sha256>
 * - blobs/extracted/<sha256>.txt
 * - blobs/thumbs/<sha256>.png
 * - blobs/manifest.json
 */
class BlobStore(rootDir: File) {

    private val blobsDir = File(rootDir, "blobs")
    private val rawDir = File(blobsDir, "raw")
    private val extractedDir = File(blobsDir, "extracted")
    private val thumbsDir = File(blobsDir, "thumbs")
    private val manifestFile = File(blobsDir, "manifest.json")

    private val mutex = Mutex()

    private fun ensureDirs() {
        rawDir.mkdirs()
        extractedDir.mkdirs()
        thumbsDir.mkdirs()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX_CHARS[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_CHARS[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    fun rawFile(sha256: String): File = File(rawDir, sanitizeHash(sha256))

    fun extractedFile(sha256: String): File = File(extractedDir, "${sanitizeHash(sha256)}.txt")

    fun thumbnailFile(sha256: String): File = File(thumbsDir, "${sanitizeHash(sha256)}.png")

    fun hasBlob(sha256: String): Boolean = rawFile(sha256).isFile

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
        val raw = rawFile(hash)
        if (!raw.exists()) {
            AtomicFileStore.writeBytesAtomic(raw, bytes)
        }

        var hasExtracted = extractedFile(hash).isFile
        if (extractedText != null) {
            AtomicFileStore.writeTextAtomic(extractedFile(hash), extractedText)
            hasExtracted = true
        }

        var hasThumb = thumbnailFile(hash).isFile
        if (thumbnailBytes != null && thumbnailBytes.isNotEmpty()) {
            AtomicFileStore.writeBytesAtomic(thumbnailFile(hash), thumbnailBytes)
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
        AtomicFileStore.writeTextAtomic(extractedFile(hash), text)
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
        AtomicFileStore.writeBytesAtomic(thumbnailFile(hash), pngBytes)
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
        val file = rawFile(sha256)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    fun readExtractedText(sha256: String): String? {
        val file = extractedFile(sha256)
        return if (file.isFile) runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull() else null
    }

    fun readThumbnail(sha256: String): ByteArray? {
        val file = thumbnailFile(sha256)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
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

        rawDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in keep) {
                AtomicFileStore.deleteQuietly(file)
                removedHashes.add(file.name)
            }
        }
        extractedDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val hash = file.name.removeSuffix(".txt")
                if (hash !in keep) {
                    AtomicFileStore.deleteQuietly(file)
                    removedHashes.add(hash)
                }
            }
        }
        thumbsDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val hash = file.name.removeSuffix(".png")
                if (hash !in keep) {
                    AtomicFileStore.deleteQuietly(file)
                    removedHashes.add(hash)
                }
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
        val rawFiles = rawDir.listFiles()?.filter { it.isFile }.orEmpty()
        val extractedFiles = extractedDir.listFiles()?.filter { it.isFile }.orEmpty()
        val thumbFiles = thumbsDir.listFiles()?.filter { it.isFile }.orEmpty()

        val rawBytes = rawFiles.sumOf { it.length() }
        val extractedBytes = extractedFiles.sumOf { it.length() }
        val thumbBytes = thumbFiles.sumOf { it.length() }

        BlobStorageStats(
            blobCount = rawFiles.size,
            rawBytes = rawBytes,
            extractedBytes = extractedBytes,
            thumbnailBytes = thumbBytes,
            totalBytes = rawBytes + extractedBytes + thumbBytes
        )
    }

    suspend fun clearAll() = mutex.withLock {
        rawDir.listFiles()?.forEach { AtomicFileStore.deleteQuietly(it) }
        extractedDir.listFiles()?.forEach { AtomicFileStore.deleteQuietly(it) }
        thumbsDir.listFiles()?.forEach { AtomicFileStore.deleteQuietly(it) }
        AtomicFileStore.deleteQuietly(manifestFile)
    }

    private fun loadManifestLocked(): BlobManifest {
        return AtomicFileStore.readJsonOrNull<BlobManifest>(manifestFile) ?: BlobManifest()
    }

    private fun saveManifestLocked(manifest: BlobManifest) {
        AtomicFileStore.writeJsonAtomic(manifestFile, manifest)
    }

    private fun sanitizeHash(sha256: String): String {
        val cleaned = sha256.trim().lowercase()
        require(cleaned.isNotEmpty() && !cleaned.contains('/') && !cleaned.contains('\\') && !cleaned.contains("..")) {
            "Invalid blob sha256: $sha256"
        }
        return cleaned
    }

    companion object {
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
