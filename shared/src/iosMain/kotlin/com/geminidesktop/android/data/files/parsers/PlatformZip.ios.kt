@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.ZipTextEntry
import com.geminidesktop.android.domain.util.AppIdGenerator
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.openZip
import okio.use
import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.kCFStringEncodingGB_18030_2000
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.create
import platform.PDFKit.PDFDocument
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream
import platform.zlib.zlibVersion

actual fun readZipArchive(
    zipBytes: ByteArray,
    maxEntries: Int,
    maxTotalBytes: Long,
    shouldExtractContent: (entryName: String) -> Boolean
): ZipReadOutcome {
    val tmpDir = NSTemporaryDirectory().trimEnd('/').toPath()
    val tmpZip = tmpDir / "kmp_zip_${AppIdGenerator.randomUuid()}.zip"
    val fs = FileSystem.SYSTEM
    fs.write(tmpZip) { write(zipBytes) }

    try {
        val zipFs = fs.openZip(tmpZip)
        val allFilePaths = mutableListOf<Path>()
        collectZipFiles(zipFs, "/".toPath(), allFilePaths)

        val entries = mutableListOf<ZipReadEntry>()
        var totalSeen = 0
        var totalRead = 0L
        var hitEntryCap = false
        var hitSizeCap = false

        for (entryPath in allFilePaths) {
            totalSeen++
            if (totalSeen > maxEntries) {
                hitEntryCap = true
                break
            }
            val cleanName = entryPath.toString().removePrefix("/")
            val declaredSize = zipFs.metadataOrNull(entryPath)?.size ?: -1L
            if (shouldExtractContent(cleanName) && !hitSizeCap) {
                val remaining = (maxTotalBytes - totalRead).coerceAtLeast(0L)
                val data = readBoundedZipEntry(zipFs, entryPath, remaining)
                if (data == null) {
                    hitSizeCap = true
                    entries.add(
                        ZipReadEntry(
                            name = cleanName,
                            declaredSize = declaredSize,
                            bytes = null,
                            skippedDueToSizeCap = true
                        )
                    )
                } else {
                    totalRead += data.size
                    entries.add(
                        ZipReadEntry(
                            name = cleanName,
                            declaredSize = declaredSize,
                            bytes = data,
                            skippedDueToSizeCap = false
                        )
                    )
                }
            } else {
                entries.add(
                    ZipReadEntry(
                        name = cleanName,
                        declaredSize = declaredSize,
                        bytes = null,
                        skippedDueToSizeCap = false
                    )
                )
            }
        }

        return ZipReadOutcome(
            entries = entries,
            totalFilesSeen = totalSeen,
            hitEntryCap = hitEntryCap,
            hitSizeCap = hitSizeCap
        )
    } finally {
        runCatching {
            if (fs.exists(tmpZip)) fs.delete(tmpZip)
        }
    }
}

private fun collectZipFiles(zipFs: FileSystem, dir: Path, out: MutableList<Path>) {
    val children = runCatching { zipFs.list(dir) }.getOrDefault(emptyList())
    for (child in children) {
        val meta = zipFs.metadataOrNull(child) ?: continue
        if (meta.isDirectory) {
            collectZipFiles(zipFs, child, out)
        } else if (meta.isRegularFile) {
            out.add(child)
        }
    }
}

private fun readBoundedZipEntry(zipFs: FileSystem, path: Path, maxBytes: Long): ByteArray? {
    if (maxBytes <= 0L) return null
    val source = zipFs.source(path)
    return source.use { src ->
        val out = Buffer()
        val tmp = Buffer()
        var total = 0L
        while (true) {
            val read = src.read(tmp, 8192L)
            if (read == -1L) break
            total += read
            if (total > maxBytes) return null
            out.write(tmp, read)
        }
        out.readByteArray()
    }
}

actual fun inflateFlateStream(input: ByteArray, maxOutputBytes: Int): ByteArray? {
    return inflateZlib(input, windowBits = 15, maxOutputBytes = maxOutputBytes)
        ?: inflateZlib(input, windowBits = -15, maxOutputBytes = maxOutputBytes)
}

private fun inflateZlib(input: ByteArray, windowBits: Int, maxOutputBytes: Int): ByteArray? {
    if (input.isEmpty()) return null
    return memScoped {
        val stream = alloc<z_stream>()
        val initResult = inflateInit2_(
            stream.ptr,
            windowBits,
            zlibVersion()?.toKString() ?: "1.2.12",
            kotlinx.cinterop.sizeOf<z_stream>().toInt()
        )
        if (initResult != Z_OK) return@memScoped null

        val out = Buffer()
        val chunk = ByteArray(8192)
        try {
            input.usePinned { inPinned ->
                stream.next_in = inPinned.addressOf(0).reinterpret()
                stream.avail_in = input.size.convert()

                var total = 0
                while (true) {
                    val produced = chunk.usePinned { outPinned ->
                        stream.next_out = outPinned.addressOf(0).reinterpret()
                        stream.avail_out = chunk.size.convert()
                        val ret = inflate(stream.ptr, Z_NO_FLUSH)
                        val written = chunk.size - stream.avail_out.toInt()
                        if (written > 0) {
                            val allowed = minOf(written, maxOutputBytes - total)
                            if (allowed > 0) {
                                out.write(chunk, 0, allowed)
                                total += allowed
                            }
                        }
                        when (ret) {
                            Z_STREAM_END -> -1
                            Z_OK -> if (total >= maxOutputBytes) -1 else written
                            Z_BUF_ERROR -> -1
                            else -> -2
                        }
                    }
                    if (produced == -2) return@memScoped null
                    if (produced == -1) break
                }
            }
            val bytes = out.readByteArray()
            if (bytes.isEmpty()) null else bytes
        } finally {
            inflateEnd(stream.ptr)
        }
    }
}

/**
 * Pure-Kotlin standard ZIP (STORE method, CRC-32) archive builder for iOS Notebook export.
 */
actual fun buildZipArchiveBytes(entries: List<ZipTextEntry>): ByteArray {
    val out = Buffer()
    val centralDir = Buffer()
    var localOffset = 0L

    for (entry in entries) {
        val nameBytes = entry.path.encodeToByteArray()
        val dataBytes = entry.content.encodeToByteArray()
        val crc = crc32(dataBytes)

        // Local file header
        out.writeIntLe(0x04034b50)
        out.writeShortLe(20) // version needed
        out.writeShortLe(0x0800) // UTF-8 filename flag
        out.writeShortLe(0) // compression method = STORE
        out.writeShortLe(0) // mod time
        out.writeShortLe(0) // mod date
        out.writeIntLe(crc)
        out.writeIntLe(dataBytes.size)
        out.writeIntLe(dataBytes.size)
        out.writeShortLe(nameBytes.size)
        out.writeShortLe(0) // extra length
        out.write(nameBytes)
        out.write(dataBytes)

        // Central directory header
        centralDir.writeIntLe(0x02014b50)
        centralDir.writeShortLe(20) // version made by
        centralDir.writeShortLe(20) // version needed
        centralDir.writeShortLe(0x0800) // UTF-8 flag
        centralDir.writeShortLe(0) // STORE
        centralDir.writeShortLe(0)
        centralDir.writeShortLe(0)
        centralDir.writeIntLe(crc)
        centralDir.writeIntLe(dataBytes.size)
        centralDir.writeIntLe(dataBytes.size)
        centralDir.writeShortLe(nameBytes.size)
        centralDir.writeShortLe(0) // extra length
        centralDir.writeShortLe(0) // comment length
        centralDir.writeShortLe(0) // disk number
        centralDir.writeShortLe(0) // internal attrs
        centralDir.writeIntLe(0) // external attrs
        centralDir.writeIntLe(localOffset.toInt())
        centralDir.write(nameBytes)

        localOffset += 30L + nameBytes.size + dataBytes.size
    }

    val cdOffset = out.size
    val cdSize = centralDir.size
    out.writeAll(centralDir)

    // End of central directory record
    out.writeIntLe(0x06054b50)
    out.writeShortLe(0)
    out.writeShortLe(0)
    out.writeShortLe(entries.size)
    out.writeShortLe(entries.size)
    out.writeIntLe(cdSize.toInt())
    out.writeIntLe(cdOffset.toInt())
    out.writeShortLe(0)

    return out.readByteArray()
}

private val CRC32_TABLE: IntArray = IntArray(256) { n ->
    var c = n
    repeat(8) {
        c = if ((c and 1) != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1
    }
    c
}

private fun crc32(bytes: ByteArray): Int {
    var crc = -1
    for (b in bytes) {
        crc = (crc ushr 8) xor CRC32_TABLE[(crc xor b.toInt()) and 0xFF]
    }
    return crc xor -1
}

actual fun extractPdfTextNative(bytes: ByteArray): Pair<String, Int>? {
    if (bytes.isEmpty()) return null
    val data = bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    val doc = runCatching { PDFDocument(data = data) }.getOrNull() ?: return null
    val pageCount = doc.pageCount.toInt()
    val text = doc.string?.trim().orEmpty()
    return if (text.isNotEmpty()) text to pageCount else null
}

actual fun decodeGbkFallback(bytes: ByteArray): String? {
    if (bytes.isEmpty()) return ""
    val data = bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    val encoding = CFStringConvertEncodingToNSStringEncoding(kCFStringEncodingGB_18030_2000.convert())
    return NSString.create(data = data, encoding = encoding) as String?
}
