package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AttachmentKind {
    @SerialName("image") IMAGE,
    @SerialName("pdf") PDF,
    @SerialName("docx") DOCX,
    @SerialName("spreadsheet") SPREADSHEET,
    @SerialName("presentation") PRESENTATION,
    @SerialName("audio") AUDIO,
    @SerialName("video") VIDEO,
    @SerialName("code") CODE,
    @SerialName("text") TEXT,
    @SerialName("archive") ARCHIVE,
    @SerialName("unknown") UNKNOWN
}

@Serializable
enum class AttachmentExtractionStatus {
    @SerialName("pending") PENDING,
    @SerialName("ready") READY,
    @SerialName("truncated") TRUNCATED,
    @SerialName("binary-only") BINARY_ONLY,
    @SerialName("error") ERROR
}

@Serializable
data class GeminiRemoteFileRef(
    val providerId: String,
    val fileName: String,
    val fileUri: String,
    val mimeType: String,
    val uploadedAt: Long,
    val expiresAt: Long
)

@Serializable
data class AttachmentMetadata(
    val width: Int? = null,
    val height: Int? = null,
    val pageCount: Int? = null,
    val sheetNames: List<String>? = null,
    val totalRows: Int? = null,
    val durationSec: Double? = null,
    val language: String? = null,
    val archiveFileCount: Int? = null,
    val truncated: Boolean? = null,
    val originalCharCount: Int? = null
)

@Serializable
data class Attachment(
    val id: String,
    val blobSha256: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
    val extractionStatus: AttachmentExtractionStatus,
    val extractedTextPreview: String? = null,
    val extractedCharCount: Int = 0,
    val estimatedTokens: Int = 0,
    val hasThumbnail: Boolean = false,
    val errorMessage: String? = null,
    val metadata: AttachmentMetadata? = null,
    val geminiRemoteRefs: List<GeminiRemoteFileRef>? = null,
    val createdAt: Long
)
