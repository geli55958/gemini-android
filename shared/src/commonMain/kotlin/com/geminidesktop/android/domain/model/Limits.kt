package com.geminidesktop.android.domain.model

object Limits {
    const val SCHEMA_VERSION: Int = 1

    const val MAX_ATTACHMENT_SIZE_BYTES: Long = 100L * 1024L * 1024L // 100 MB
    const val GEMINI_INLINE_MAX_BYTES: Long = 15L * 1024L * 1024L // 15 MB
    const val GEMINI_FILE_TTL_MS: Long = 47L * 60L * 60L * 1000L // 47 hours

    const val MAX_EXTRACTED_TEXT_CHARS: Int = 120_000
    const val MAX_PREVIEW_TEXT_CHARS: Int = 1_200
    const val MAX_CSV_PREVIEW_ROWS: Int = 500

    const val MAX_ZIP_UNCOMPRESSED_BYTES: Long = 20L * 1024L * 1024L // 20 MB
    const val MAX_ZIP_ENTRIES: Int = 500

    const val MAX_NOTEBOOK_SOURCES_TOTAL_CHARS: Int = 180_000
    const val MAX_SINGLE_SOURCE_CHARS: Int = 40_000

    const val THUMBNAIL_MAX_DIMENSION_PX: Int = 320
    const val THUMBNAIL_JPEG_QUALITY: Int = 82

    const val APPROX_CHARS_PER_TOKEN: Int = 4

    fun estimateTokens(charCount: Int): Int =
        if (charCount <= 0) 0 else (charCount + APPROX_CHARS_PER_TOKEN - 1) / APPROX_CHARS_PER_TOKEN
}
