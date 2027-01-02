package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.ZipTextEntry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

actual fun readZipArchive(
    zipBytes: ByteArray,
    maxEntries: Int,
    maxTotalBytes: Long,
    shouldExtractContent: (entryName: String) -> Boolean
): ZipReadOutcome {
    val entries = mutableListOf<ZipReadEntry>()
    var totalSeen = 0
    var totalRead = 0L
    var hitEntryCap = false
    var hitSizeCap = false

    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) {
                totalSeen++
                if (totalSeen > maxEntries) {
                    hitEntryCap = true
                    break
                }
                val name = entry.name
                val declaredSize = entry.size
                if (shouldExtractContent(name) && !hitSizeCap) {
                    val remaining = (maxTotalBytes - totalRead).coerceAtLeast(0L)
                    val data = readBoundedStream(zis, remaining)
                    if (data == null) {
                        hitSizeCap = true
                        entries.add(
                            ZipReadEntry(
                                name = name,
                                declaredSize = declaredSize,
                                bytes = null,
                                skippedDueToSizeCap = true
                            )
                        )
                    } else {
                        totalRead += data.size
                        entries.add(
                            ZipReadEntry(
                                name = name,
                                declaredSize = declaredSize,
                                bytes = data,
                                skippedDueToSizeCap = false
                            )
                        )
                    }
                } else {
                    entries.add(
                        ZipReadEntry(
                            name = name,
                            declaredSize = declaredSize,
                            bytes = null,
                            skippedDueToSizeCap = false
                        )
                    )
                }
            }
            entry = zis.nextEntry
        }
    }

    return ZipReadOutcome(
        entries = entries,
        totalFilesSeen = totalSeen,
        hitEntryCap = hitEntryCap,
        hitSizeCap = hitSizeCap
    )
}

private fun readBoundedStream(zis: ZipInputStream, maxBytes: Long): ByteArray? {
    if (maxBytes <= 0L) return null
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0L
    while (true) {
        val read = zis.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buf, 0, read)
    }
    return out.toByteArray()
}

actual fun inflateFlateStream(input: ByteArray, maxOutputBytes: Int): ByteArray? {
    return inflateWithMode(input, nowrap = false, maxOutputBytes = maxOutputBytes)
        ?: inflateWithMode(input, nowrap = true, maxOutputBytes = maxOutputBytes)
}

private fun inflateWithMode(input: ByteArray, nowrap: Boolean, maxOutputBytes: Int): ByteArray? {
    val inflater = Inflater(nowrap)
    return try {
        inflater.setInput(input)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (!inflater.finished()) {
            val count = inflater.inflate(buf)
            if (count == 0) {
                if (inflater.needsInput() || inflater.needsDictionary()) break
            } else {
                total += count
                if (total > maxOutputBytes) {
                    out.write(buf, 0, count - (total - maxOutputBytes))
                    break
                }
                out.write(buf, 0, count)
            }
        }
        val result = out.toByteArray()
        if (result.isEmpty()) null else result
    } catch (_: Throwable) {
        null
    } finally {
        inflater.end()
    }
}

actual fun buildZipArchiveBytes(entries: List<ZipTextEntry>): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
        for (entry in entries) {
            zos.putNextEntry(ZipEntry(entry.path))
            zos.write(entry.content.encodeToByteArray())
            zos.closeEntry()
        }
    }
    return baos.toByteArray()
}

actual fun extractPdfTextNative(bytes: ByteArray): Pair<String, Int>? = null

actual fun decodeGbkFallback(bytes: ByteArray): String? = runCatching {
    String(bytes, Charset.forName("GBK"))
}.getOrNull()
