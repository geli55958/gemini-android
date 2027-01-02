package com.geminidesktop.android.data.files.parsers

import com.geminidesktop.android.data.files.ZipTextEntry

data class ZipReadEntry(
    val name: String,
    val declaredSize: Long,
    val bytes: ByteArray?,
    val skippedDueToSizeCap: Boolean = false
)

data class ZipReadOutcome(
    val entries: List<ZipReadEntry>,
    val totalFilesSeen: Int,
    val hitEntryCap: Boolean = false,
    val hitSizeCap: Boolean = false
)

/**
 * Reads non-directory entries from a ZIP byte array with zip-bomb entry & uncompressed byte guards.
 * Only entries for which [shouldExtractContent] returns true have their uncompressed bytes read.
 */
expect fun readZipArchive(
    zipBytes: ByteArray,
    maxEntries: Int = Int.MAX_VALUE,
    maxTotalBytes: Long = Long.MAX_VALUE,
    shouldExtractContent: (entryName: String) -> Boolean = { true }
): ZipReadOutcome

/**
 * Inflates a zlib or raw-deflate byte stream (used by PDF FlateDecode streams).
 */
expect fun inflateFlateStream(input: ByteArray, maxOutputBytes: Int = 8 * 1024 * 1024): ByteArray?

/**
 * Creates a valid ZIP archive byte array containing the given UTF-8 text entries.
 */
expect fun buildZipArchiveBytes(entries: List<ZipTextEntry>): ByteArray

/**
 * Optional platform-native PDF text extractor (returns `(text, pageCount)` on iOS via PDFKit,
 * or `null` to fall back to the pure-Kotlin PDF stream extractor).
 */
expect fun extractPdfTextNative(bytes: ByteArray): Pair<String, Int>?

/**
 * Decodes non-UTF-8 Chinese legacy byte sequences (GBK / GB18030) to UTF-16 Kotlin [String].
 */
expect fun decodeGbkFallback(bytes: ByteArray): String?
