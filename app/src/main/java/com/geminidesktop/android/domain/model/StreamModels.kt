package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class StreamPhase {
    @SerialName("idle") IDLE,
    @SerialName("connecting") CONNECTING,
    @SerialName("searching") SEARCHING,
    @SerialName("uploading") UPLOADING,
    @SerialName("thinking") THINKING,
    @SerialName("streaming") STREAMING,
    @SerialName("completed") COMPLETED,
    @SerialName("aborted") ABORTED,
    @SerialName("error") ERROR
}

sealed interface StreamChunkEvent {
    val requestId: String

    data class Start(
        override val requestId: String,
        val conversationId: String,
        val messageId: String,
        val versionId: String
    ) : StreamChunkEvent

    data class Status(
        override val requestId: String,
        val phase: StreamPhase,
        val message: String? = null
    ) : StreamChunkEvent

    data class ThinkingDelta(
        override val requestId: String,
        val delta: String
    ) : StreamChunkEvent

    data class TextDelta(
        override val requestId: String,
        val delta: String
    ) : StreamChunkEvent

    data class ThoughtSignature(
        override val requestId: String,
        val signature: String
    ) : StreamChunkEvent

    data class Usage(
        override val requestId: String,
        val usage: TokenUsage
    ) : StreamChunkEvent

    data class Done(
        override val requestId: String,
        val status: MessageStatus = MessageStatus.COMPLETED,
        val thinkingDurationMs: Long? = null,
        val responseDurationMs: Long? = null
    ) : StreamChunkEvent

    data class Error(
        override val requestId: String,
        val message: String,
        val statusCode: Int? = null
    ) : StreamChunkEvent
}
