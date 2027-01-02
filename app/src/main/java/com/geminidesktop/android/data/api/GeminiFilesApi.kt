package com.geminidesktop.android.data.api

import com.geminidesktop.android.domain.model.GeminiRemoteFileRef
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import kotlinx.coroutines.Dispatchers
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import com.geminidesktop.android.domain.util.AppClock
import java.io.File
import java.io.IOException

class GeminiApiException(
    val errorCode: String,
    val statusCode: Int? = null,
    override val message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/**
 * Gemini Resumable Files API client:
 * 1. POST /upload/v1beta/files (X-Goog-Upload-Protocol: resumable, X-Goog-Upload-Command: start)
 * 2. POST <upload_url> (X-Goog-Upload-Command: upload, finalize)
 * 3. Poll GET /v1beta/{file.name} with exponential backoff (500ms..2s, up to 60s) until state == "ACTIVE"
 */
class GeminiFilesApi(
    private val httpClient: OkHttpClient,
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
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()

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
        val mediaType = mimeType.toMediaType()
        val body = bytes.toRequestBody(mediaType)
        val uploaded = finalizeUpload(uploadUrl, mimeType, body)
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

    suspend fun uploadFile(
        providerId: String,
        baseUrl: String,
        apiKey: String,
        file: File,
        mimeType: String,
        displayName: String = file.name,
        customHeaders: Map<String, String>? = null
    ): GeminiRemoteFileRef = withContext(Dispatchers.IO) {
        val uploadUrl = startResumableUpload(
            baseUrl = baseUrl,
            apiKey = apiKey,
            contentLength = file.length(),
            mimeType = mimeType,
            displayName = displayName,
            customHeaders = customHeaders
        )
        val mediaType = mimeType.toMediaType()
        val body = file.asRequestBody(mediaType)
        val uploaded = finalizeUpload(uploadUrl, mimeType, body)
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

    private fun startResumableUpload(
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

        val requestBuilder = Request.Builder()
            .url(startUrl)
            .post(metadataJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("x-goog-api-key", apiKey)
            .header("X-Goog-Upload-Protocol", "resumable")
            .header("X-Goog-Upload-Command", "start")
            .header("X-Goog-Upload-Header-Content-Length", contentLength.toString())
            .header("X-Goog-Upload-Header-Content-Type", mimeType)

        customHeaders?.forEach { (k, v) ->
            if (k.isNotBlank()) requestBuilder.header(k.trim(), v)
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw GeminiApiException(
                    errorCode = mapStatusToErrorCode(response.code),
                    statusCode = response.code,
                    message = "Gemini Files API start failed (${response.code}): ${errBody.take(300)}"
                )
            }
            return response.header("X-Goog-Upload-URL")
                ?: response.header("x-goog-upload-url")
                ?: throw GeminiApiException(
                    errorCode = "PROVIDER_HTTP_ERROR",
                    statusCode = response.code,
                    message = "Gemini Files API did not return X-Goog-Upload-URL header"
                )
        }
    }

    private fun finalizeUpload(
        uploadUrl: String,
        mimeType: String,
        body: okhttp3.RequestBody
    ): UploadedFileInfo {
        val request = Request.Builder()
            .url(uploadUrl)
            .post(body)
            .header("X-Goog-Upload-Offset", "0")
            .header("X-Goog-Upload-Command", "upload, finalize")
            .header("Content-Type", mimeType)
            .build()

        httpClient.newCall(request).execute().use { response ->
            val respText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw GeminiApiException(
                    errorCode = mapStatusToErrorCode(response.code),
                    statusCode = response.code,
                    message = "Gemini Files API upload failed (${response.code}): ${respText.take(300)}"
                )
            }
            return parseFileInfo(respText)
        }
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

            val requestBuilder = Request.Builder()
                .url(statusUrl)
                .get()
                .header("x-goog-api-key", apiKey)

            customHeaders?.forEach { (k, v) ->
                if (k.isNotBlank()) requestBuilder.header(k.trim(), v)
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val respText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw GeminiApiException(
                        errorCode = mapStatusToErrorCode(response.code),
                        statusCode = response.code,
                        message = "Gemini Files API status poll failed (${response.code}): ${respText.take(300)}"
                    )
                }
                latest = parseFileInfo(respText)
            }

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
