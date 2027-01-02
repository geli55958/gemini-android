package com.geminidesktop.android.data.api

import com.geminidesktop.android.domain.model.GeminiRemoteFileRef
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import com.geminidesktop.android.domain.util.AppClock
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.SYSTEM

class GeminiApiException(
    val errorCode: String,
    val statusCode: Int? = null,
    override val message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/**
 * KMP Gemini Resumable Files API client backed by Ktor [HttpClient]:
 * 1. POST /upload/v1beta/files (X-Goog-Upload-Protocol: resumable, X-Goog-Upload-Command: start)
 * 2. POST <upload_url> (X-Goog-Upload-Command: upload, finalize)
 * 3. Poll GET /v1beta/{file.name} with exponential backoff (500ms..2s, up to 60s) until state == "ACTIVE"
 */
class GeminiFilesApi(
    private val httpClient: HttpClient,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
) {
    companion object {
        private const val INITIAL_POLL_DELAY_MS = 500L
        private const val MAX_POLL_DELAY_MS = 2_000L
        private const val POLL_TIMEOUT_MS = 60_000L
        private const val EXPIRY_SAFETY_MARGIN_MS = 60_000L

        fun isRefValid(ref: GeminiRemoteFileRef, nowMs: Long = AppClock.nowEpochMillis()): Boolean {
            return ref.expiresAt > nowMs + EXPIRY_SAFETY_MARGIN_MS
        }

        fun buildFileStatusUrl(baseUrl: String, fileName: String): String {
            val base = UrlNormalizer.normalizeGeminiBaseUrl(baseUrl)
            val cleanName = fileName.trim().removePrefix("/")
            return if (cleanName.startsWith("v1beta/", ignoreCase = true)) {
                "$base/$cleanName"
            } else {
                "$base/v1beta/$cleanName"
            }
        }
    }

    suspend fun uploadBytes(
        providerId: String,
        baseUrl: String,
        apiKey: String,
        bytes: ByteArray,
        mimeType: String,
        displayName: String,
        customHeaders: Map<String, String>? = null
    ): GeminiRemoteFileRef = withContext(Dispatchers.IO) {
        val uploadUrl = startResumableUpload(
            baseUrl = baseUrl,
            apiKey = apiKey,
            contentLength = bytes.size.toLong(),
            mimeType = mimeType,
            displayName = displayName,
            customHeaders = customHeaders
        )
        val uploaded = finalizeUpload(uploadUrl, mimeType, bytes)
        val activeFile = pollUntilActive(
            baseUrl = baseUrl,
            apiKey = apiKey,
            initial = uploaded,
            customHeaders = customHeaders
        )
        val now = AppClock.nowEpochMillis()
        GeminiRemoteFileRef(
            providerId = providerId,
            fileName = activeFile.name,
            fileUri = activeFile.uri,
            mimeType = activeFile.mimeType ?: mimeType,
            uploadedAt = now,
            expiresAt = now + Limits.GEMINI_FILE_TTL_MS
        )
    }

    suspend fun uploadPath(
        providerId: String,
        baseUrl: String,
        apiKey: String,
        path: Path,
        mimeType: String,
        displayName: String = path.name,
        customHeaders: Map<String, String>? = null,
        fileSystem: FileSystem = FileSystem.SYSTEM
    ): GeminiRemoteFileRef = withContext(Dispatchers.IO) {
        val bytes = fileSystem.read(path) { readByteArray() }
        uploadBytes(
            providerId = providerId,
            baseUrl = baseUrl,
            apiKey = apiKey,
            bytes = bytes,
            mimeType = mimeType,
            displayName = displayName,
            customHeaders = customHeaders
        )
    }

    private suspend fun startResumableUpload(
        baseUrl: String,
        apiKey: String,
        contentLength: Long,
        mimeType: String,
        displayName: String,
        customHeaders: Map<String, String>?
    ): String {
        val startUrl = UrlNormalizer.geminiUploadUrl(baseUrl)
        val metadataJson = buildJsonObject {
            putJsonObject("file") {
                put("display_name", displayName)
            }
        }.toString()

        val response = httpClient.post(startUrl) {
            contentType(ContentType.Application.Json)
            header("x-goog-api-key", apiKey)
            header("X-Goog-Upload-Protocol", "resumable")
            header("X-Goog-Upload-Command", "start")
            header("X-Goog-Upload-Header-Content-Length", contentLength.toString())
            header("X-Goog-Upload-Header-Content-Type", mimeType)
            customHeaders?.forEach { (k, v) ->
                if (k.isNotBlank()) header(k.trim(), v)
            }
            setBody(metadataJson)
        }

        if (!response.status.isSuccess()) {
            val errBody = response.bodyAsText()
            throw GeminiApiException(
                errorCode = mapStatusToErrorCode(response.status.value),
                statusCode = response.status.value,
                message = "Gemini Files API start failed (${response.status.value}): ${errBody.take(300)}"
            )
        }
        return response.headers["X-Goog-Upload-URL"]
            ?: response.headers["x-goog-upload-url"]
            ?: throw GeminiApiException(
                errorCode = "PROVIDER_HTTP_ERROR",
                statusCode = response.status.value,
                message = "Gemini Files API did not return X-Goog-Upload-URL header"
            )
    }

    private suspend fun finalizeUpload(
        uploadUrl: String,
        mimeType: String,
        bytes: ByteArray
    ): UploadedFileInfo {
        val parsedContentType = runCatching { ContentType.parse(mimeType) }
            .getOrDefault(ContentType.Application.OctetStream)
        val response = httpClient.post(uploadUrl) {
            header("X-Goog-Upload-Offset", "0")
            header("X-Goog-Upload-Command", "upload, finalize")
            header(HttpHeaders.ContentType, mimeType)
            setBody(ByteArrayContent(bytes = bytes, contentType = parsedContentType))
        }
        val respText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw GeminiApiException(
                errorCode = mapStatusToErrorCode(response.status.value),
                statusCode = response.status.value,
                message = "Gemini Files API upload failed (${response.status.value}): ${respText.take(300)}"
            )
        }
        return parseFileInfo(respText)
    }

    private suspend fun pollUntilActive(
        baseUrl: String,
        apiKey: String,
        initial: UploadedFileInfo,
        customHeaders: Map<String, String>?
    ): UploadedFileInfo {
        if (initial.state == null || initial.state.equals("ACTIVE", ignoreCase = true)) {
            return initial
        }
        if (initial.state.equals("FAILED", ignoreCase = true)) {
            throw GeminiApiException(
                errorCode = "PROVIDER_HTTP_ERROR",
                message = "Gemini remote file processing failed for ${initial.name}"
            )
        }

        val statusUrl = buildFileStatusUrl(baseUrl, initial.name)
        val deadline = AppClock.nowEpochMillis() + POLL_TIMEOUT_MS
        var delayMs = INITIAL_POLL_DELAY_MS
        var latest = initial

        while (AppClock.nowEpochMillis() < deadline) {
            delay(delayMs)
            delayMs = (delayMs * 2).coerceAtMost(MAX_POLL_DELAY_MS)

            val response = httpClient.get(statusUrl) {
                header("x-goog-api-key", apiKey)
                customHeaders?.forEach { (k, v) ->
                    if (k.isNotBlank()) header(k.trim(), v)
                }
            }
            val respText = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw GeminiApiException(
                    errorCode = mapStatusToErrorCode(response.status.value),
                    statusCode = response.status.value,
                    message = "Gemini Files API status poll failed (${response.status.value}): ${respText.take(300)}"
                )
            }
            latest = parseFileInfo(respText)

            when {
                latest.state == null || latest.state.equals("ACTIVE", ignoreCase = true) -> return latest
                latest.state.equals("FAILED", ignoreCase = true) -> throw GeminiApiException(
                    errorCode = "PROVIDER_HTTP_ERROR",
                    message = "Gemini remote file processing failed for ${latest.name}"
                )
            }
        }

        throw GeminiApiException(
            errorCode = "PROVIDER_TIMEOUT",
            message = "Timed out waiting for Gemini remote file ${latest.name} to become ACTIVE (last state: ${latest.state})"
        )
    }

    private fun parseFileInfo(rawJson: String): UploadedFileInfo {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val fileObj: JsonObject = root["file"]?.jsonObject ?: root
        val name = fileObj["name"]?.jsonPrimitive?.contentOrNull
            ?: throw GeminiApiException("PROVIDER_HTTP_ERROR", message = "Missing file.name in Gemini Files API response")
        val uri = fileObj["uri"]?.jsonPrimitive?.contentOrNull
            ?: throw GeminiApiException("PROVIDER_HTTP_ERROR", message = "Missing file.uri in Gemini Files API response")
        val mimeType = fileObj["mimeType"]?.jsonPrimitive?.contentOrNull
        val state = fileObj["state"]?.jsonPrimitive?.contentOrNull
        return UploadedFileInfo(name = name, uri = uri, mimeType = mimeType, state = state)
    }

    private fun mapStatusToErrorCode(code: Int): String = when (code) {
        401, 403 -> "PROVIDER_AUTH_ERROR"
        404 -> "MODEL_NOT_FOUND"
        429 -> "PROVIDER_RATE_LIMIT"
        else -> "PROVIDER_HTTP_ERROR"
    }

    private data class UploadedFileInfo(
        val name: String,
        val uri: String,
        val mimeType: String?,
        val state: String?
    )
}
