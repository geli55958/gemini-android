package com.geminidesktop.android.domain.protocol

import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageVersion

data class ResolvedBranchItem(
    val message: Message,
    val activeVersion: MessageVersion,
    val versionIndex: Int,
    val versionCount: Int
)

/**
 * Resolves the active linear branch of a conversation tree where edits and
 * regenerations create new versions on a [Message] and child messages reference
 * `(parentMessageId, parentVersionId)`.
 */
object BranchResolver {

    fun resolveActiveBranch(messages: List<Message>): List<ResolvedBranchItem> {
        if (messages.isEmpty()) return emptyList()

        // If no messages use parentMessageId, treat as a flat chronological list.
        val hasTreeLinks = messages.any { it.parentMessageId != null }
        if (!hasTreeLinks) {
            return messages.mapNotNull { msg ->
                if (msg.versions.isEmpty()) null
                else {
                    val idx = msg.activeVersionIndex.coerceIn(0, msg.versions.lastIndex)
                    ResolvedBranchItem(
                        message = msg,
                        activeVersion = msg.versions[idx],
                        versionIndex = idx,
                        versionCount = msg.versions.size
                    )
                }
            }
        }

        val result = mutableListOf<ResolvedBranchItem>()
        val visited = mutableSetOf<String>()

        var current = messages.firstOrNull { it.parentMessageId == null } ?: messages.first()
        while (visited.add(current.id)) {
            if (current.versions.isEmpty()) break
            val idx = current.activeVersionIndex.coerceIn(0, current.versions.lastIndex)
            val activeVer = current.versions[idx]
            result.add(
                ResolvedBranchItem(
                    message = current,
                    activeVersion = activeVer,
                    versionIndex = idx,
                    versionCount = current.versions.size
                )
            )

            val next = messages.firstOrNull { child ->
                child.parentMessageId == current.id &&
                    (child.parentVersionId == null || child.parentVersionId == activeVer.id)
            } ?: break
            current = next
        }

        return result
    }

    fun switchVersion(
        messages: List<Message>,
        messageId: String,
        targetVersionIndex: Int
    ): List<Message> {
        return messages.map { msg ->
            if (msg.id == messageId && msg.versions.isNotEmpty()) {
                msg.copy(activeVersionIndex = targetVersionIndex.coerceIn(0, msg.versions.lastIndex))
            } else {
                msg
            }
        }
    }
}
