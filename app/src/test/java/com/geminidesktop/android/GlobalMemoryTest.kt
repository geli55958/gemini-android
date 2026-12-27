package com.geminidesktop.android

import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.memory.CrossChatRecallPipeline
import com.geminidesktop.android.data.memory.MemoryExtractor
import com.geminidesktop.android.data.memory.MemoryOperation
import com.geminidesktop.android.data.storage.BackupImportMode
import com.geminidesktop.android.data.storage.BackupService
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.InMemorySecretVault
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.domain.model.GlobalMemorySettings
import com.geminidesktop.android.domain.model.MemoryCategory
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.protocol.ContextBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GlobalMemoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var repository: LocalRepository
    private lateinit var backupService: BackupService
    private lateinit var searchEngine: SearchEngine
    private lateinit var recallPipeline: CrossChatRecallPipeline
    private lateinit var extractor: MemoryExtractor

    @Before
    fun setUp() {
        val root = tempFolder.newFolder("mem_test_repo")
        val vault = InMemorySecretVault()
        val blobStore = BlobStore(root)
        repository = LocalRepository(root, vault, blobStore)
        backupService = BackupService(repository)
        searchEngine = SearchEngine(repository, blobStore)
        recallPipeline = CrossChatRecallPipeline(searchEngine)
        extractor = MemoryExtractor(OpenAIClient())
    }

    @Test
    fun repositoryMemoryCrudAndBackupRoundTrip() = runBlocking {
        val added = repository.addMemory(
            content = "用户主力机是 iQOO 15，常用 Kotlin 开发 Android 应用",
            category = MemoryCategory.PROFILE,
            nowMs = 1000L
        )
        val pref = repository.addMemory(
            content = "回答技术问题时直接给出结论和代码示例",
            category = MemoryCategory.PREFERENCE,
            nowMs = 2000L
        )

        val all = repository.listMemories()
        assertEquals(2, all.size)
        assertEquals(pref.id, all.first().id)

        repository.toggleMemory(added.id, enabled = false)
        val enabled = repository.listEnabledMemories()
        assertEquals(1, enabled.size)
        assertEquals(pref.id, enabled.first().id)

        // Export and re-import into clean state
        val json = backupService.exportJson(nowMs = 3000L)
        repository.clearAllData()
        assertTrue(repository.listMemories().isEmpty())

        val importRes = backupService.importJson(json, BackupImportMode.REPLACE)
        assertEquals(2, importRes.memoriesImported)
        assertEquals(2, repository.listMemories().size)
    }

    @Test
    fun contextBuilderInjectsOnlyEnabledMemoriesAndGuardrail() {
        val memories = listOf(
            MemoryEntry(
                id = "m1",
                category = MemoryCategory.PROFILE,
                content = "用户正在学习高等代数和微积分",
                enabled = true,
                createdAt = 100L,
                updatedAt = 200L
            ),
            MemoryEntry(
                id = "m2",
                category = MemoryCategory.FACT,
                content = "停用的旧记忆不应该出现",
                enabled = false,
                createdAt = 100L,
                updatedAt = 300L
            )
        )

        val built = ContextBuilder.buildSystemInstruction(
            globalSystemPrompt = "Be helpful.",
            memories = memories
        )
        assertEquals(1, built.injectedMemoryCount)
        val sys = built.systemInstruction.orEmpty()
        assertTrue(sys.contains("# Long-Term User Memory"))
        assertTrue(sys.contains("高等代数"))
        assertFalse(sys.contains("停用的旧记忆"))

        val withGuardrails = ContextBuilder.appendCnBlindspotInstruction(sys, isGeminiNative = true)
        assertTrue(withGuardrails.contains(ContextBuilder.CN_BLINDSPOT_GEMINI_INSTRUCTION))
    }

    @Test
    fun memoryExtractorParsesThinkTagsAndAppliesOperations() {
        val raw = """
            <think>The user mentioned their new project and asked to forget old preference.</think>
            ```json
            [
              {"action":"ADD","category":"project","content":"正在给 gemini-android 添加跨对话全局记忆"},
              {"action":"UPDATE","id":"m_old","category":"preference","content":"偏好简洁直白的中文技术解答"},
              {"action":"DELETE","id":"m_del"}
            ]
            ```
        """.trimIndent()

        val ops = extractor.parseOperations(raw)
        assertEquals(3, ops.size)

        val existing = listOf(
            MemoryEntry("m_old", MemoryCategory.PREFERENCE, "偏好长篇大论", true, null, 10L, 10L),
            MemoryEntry("m_del", MemoryCategory.FACT, "需要删除的旧事实", true, null, 10L, 10L)
        )

        val applied = extractor.applyOperations(
            existing = existing,
            operations = ops,
            conversationId = "conv_1",
            nowMs = 5000L
        )
        assertEquals(1, applied.added)
        assertEquals(1, applied.updated)
        assertEquals(1, applied.deleted)
        assertEquals(2, applied.updatedMemories.size)
        assertTrue(applied.updatedMemories.any { it.content.contains("跨对话全局记忆") })
        assertTrue(applied.updatedMemories.any { it.id == "m_old" && it.content.contains("简洁直白") })
        assertFalse(applied.updatedMemories.any { it.id == "m_del" })
    }

    @Test
    fun crossChatRecallFindsRelevantPastConversationAndExcludesCurrent() = runBlocking {
        val pastConv = repository.createConversation(
            id = "conv_past",
            title = "Android 沙盒打包与 Gradle 调优",
            nowMs = 1_700_000_000_000L
        )
        repository.appendMessage(
            pastConv.id,
            Message(
                id = "msg_u1",
                conversationId = pastConv.id,
                role = MessageRole.USER,
                versions = listOf(
                    MessageVersion(
                        id = "v_u1",
                        content = "我在配置 Kotlin Android 项目的 Gradle compileSdk 36 编译打包流程",
                        status = MessageStatus.COMPLETED,
                        createdAt = 1_700_000_000_100L,
                        updatedAt = 1_700_000_000_100L
                    )
                ),
                createdAt = 1_700_000_000_100L
            )
        )
        repository.appendMessage(
            pastConv.id,
            Message(
                id = "msg_a1",
                conversationId = pastConv.id,
                role = MessageRole.ASSISTANT,
                versions = listOf(
                    MessageVersion(
                        id = "v_a1",
                        content = "使用 OpenJDK 17 配合 assembleDebug 即可打出安装包。",
                        status = MessageStatus.COMPLETED,
                        createdAt = 1_700_000_000_200L,
                        updatedAt = 1_700_000_000_200L
                    )
                ),
                createdAt = 1_700_000_000_200L
            )
        )

        val currentConv = repository.createConversation(
            id = "conv_current",
            title = "当前对话",
            nowMs = 1_700_000_010_000L
        )

        val result = recallPipeline.execute(
            rawUserText = "上次说的 Gradle compileSdk 打包怎么配来着",
            excludeConversationId = currentConv.id,
            memorySettings = GlobalMemorySettings(crossChatRecallEnabled = true, maxRecallSnippets = 4)
        )
        assertTrue(result.didRecall)
        assertEquals(1, result.snippets.size)
        assertEquals(pastConv.id, result.snippets.first().conversationId)
        assertTrue(result.contextBlock.orEmpty().contains("<past_conversations_context"))
        assertTrue(result.contextBlock.orEmpty().contains("Android 沙盒打包与 Gradle 调优"))

        // Excluding the past conversation itself should yield 0 snippets
        val excluded = recallPipeline.execute(
            rawUserText = "上次说的 Gradle compileSdk 打包怎么配来着",
            excludeConversationId = pastConv.id,
            memorySettings = GlobalMemorySettings(crossChatRecallEnabled = true, maxRecallSnippets = 4)
        )
        assertFalse(excluded.didRecall)
    }
}
