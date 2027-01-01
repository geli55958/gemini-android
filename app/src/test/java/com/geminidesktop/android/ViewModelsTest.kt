package com.geminidesktop.android

import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.api.StreamDataGateway
import com.geminidesktop.android.data.api.StreamManager
import com.geminidesktop.android.data.api.TitleGenerator
import com.geminidesktop.android.data.storage.AppJson
import com.geminidesktop.android.data.storage.BackupImportMode
import com.geminidesktop.android.data.storage.BackupService
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.InMemorySecretVault
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.domain.model.AppFontPreset
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.AttachmentKind
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.FontSizeScale
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookInstructionPreset
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.SearchHitKind
import com.geminidesktop.android.domain.model.SearchScope
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.ThinkingPolicy
import com.geminidesktop.android.domain.model.UserProfile
import com.geminidesktop.android.domain.model.snapBodyFontSizeSp
import com.geminidesktop.android.ui.drawer.DrawerChatFilter
import com.geminidesktop.android.viewmodel.ChatViewModel
import com.geminidesktop.android.viewmodel.NotebookViewModel
import com.geminidesktop.android.viewmodel.SaveProviderInput
import com.geminidesktop.android.viewmodel.SearchViewModel
import com.geminidesktop.android.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var vault: InMemorySecretVault
    private lateinit var blobStore: BlobStore
    private lateinit var repository: LocalRepository
    private lateinit var backupService: BackupService
    private lateinit var searchEngine: SearchEngine
    private lateinit var streamManager: StreamManager
    private lateinit var titleGenerator: TitleGenerator

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val root = tempFolder.newFolder("vm_repo")
        vault = InMemorySecretVault()
        blobStore = BlobStore(root)
        repository = LocalRepository(root, vault, blobStore)
        backupService = BackupService(repository)
        searchEngine = SearchEngine(repository)

        val openAiClient = OpenAIClient()
        val gateway = object : StreamDataGateway {
            override suspend fun getProvider(providerId: String): ProviderConfig? =
                repository.getProvider(providerId)

            override suspend fun getApiKey(apiKeyRef: String): String? =
                vault.getSecret(apiKeyRef)

            override suspend fun getConversation(conversationId: String): Conversation? =
                repository.getConversation(conversationId)

            override suspend fun getNotebook(notebookId: String): Notebook? =
                repository.getNotebook(notebookId)

            override suspend fun getAppSettings(): AppSettings =
                repository.getSettings()

            override suspend fun readAttachmentBytes(blobSha256: String): ByteArray? =
                blobStore.readBytes(blobSha256)

            override suspend fun readAttachmentExtractedText(blobSha256: String): String? =
                blobStore.readExtractedText(blobSha256)
        }
        streamManager = StreamManager(openAiClient = openAiClient, dataGateway = gateway)
        titleGenerator = TitleGenerator(openAiClient = openAiClient)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(15L)
            }
        }
    }

    // -------------------------------------------------------------------------
    // ChatViewModel
    // -------------------------------------------------------------------------

    @Test
    fun chatViewModel_draftsAttachmentsModelThinkingAndDrawerFilter() = runBlocking {
        repository.saveProvider(
            ProviderConfig(
                id = "prov_gemini",
                name = "Gemini",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                enabled = true,
                apiKeyRef = "ref_gemini",
                models = listOf(
                    ModelConfig(
                        id = "gemini-2.5-pro",
                        providerId = "prov_gemini",
                        displayName = "Gemini 2.5 Pro",
                        enabled = true
                    ),
                    ModelConfig(
                        id = "gemini-2.5-flash",
                        providerId = "prov_gemini",
                        displayName = "Gemini 2.5 Flash",
                        enabled = true
                    )
                ),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaSyTestKey1234567890"
        )

        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.providers.size == 1 }

        assertFalse(vm.uiState.value.canSend)
        vm.updateDraftText("Hello Gemini")
        assertEquals("Hello Gemini", vm.uiState.value.draftText)
        assertTrue(vm.uiState.value.canSend)

        val att = Attachment(
            id = "att_1",
            kind = AttachmentKind.TEXT,
            name = "notes.txt",
            extension = "txt",
            mimeType = "text/plain",
            sizeBytes = 128L,
            blobSha256 = "sha_1",
            extractionStatus = AttachmentExtractionStatus.READY,
            createdAt = 1L
        )
        vm.addPendingAttachments(listOf(att))
        vm.addPendingAttachments(listOf(att))
        assertEquals(1, vm.uiState.value.pendingAttachments.size)

        vm.removePendingAttachment("att_1")
        assertTrue(vm.uiState.value.pendingAttachments.isEmpty())

        vm.selectModelAndThinking(
            providerId = "prov_gemini",
            modelId = "gemini-2.5-flash",
            thinkingMode = ThinkingMode.HIGH
        )
        assertEquals("gemini-2.5-flash", vm.uiState.value.activeModelId)
        assertEquals("Gemini 2.5 Flash", vm.uiState.value.activeModelDisplayName)
        assertEquals(ThinkingMode.HIGH, vm.uiState.value.thinkingMode)

        vm.setDrawerOpen(true)
        assertTrue(vm.uiState.value.drawerOpen)
        vm.setDrawerFilter(DrawerChatFilter.PINNED)
        assertEquals(DrawerChatFilter.PINNED, vm.uiState.value.drawerFilter)
    }

    @Test
    fun chatViewModel_conversationCrudBranchingAndShareFormatting() = runBlocking {
        val conv = repository.createConversation(title = "初始对话")
        val uMsg = Message(
            id = "m_user",
            conversationId = conv.id,
            role = MessageRole.USER,
            versions = listOf(
                MessageVersion(
                    id = "v_u1",
                    content = "问题版本一",
                    status = MessageStatus.COMPLETED,
                    createdAt = 10L,
                    updatedAt = 10L
                ),
                MessageVersion(
                    id = "v_u2",
                    content = "问题版本二",
                    status = MessageStatus.COMPLETED,
                    createdAt = 20L,
                    updatedAt = 20L
                )
            ),
            activeVersionIndex = 0,
            createdAt = 10L
        )
        val aMsg1 = Message(
            id = "m_a1",
            conversationId = conv.id,
            parentMessageId = "m_user",
            parentVersionId = "v_u1",
            role = MessageRole.ASSISTANT,
            versions = listOf(
                MessageVersion(
                    id = "v_a1",
                    content = "回答一",
                    status = MessageStatus.COMPLETED,
                    createdAt = 15L,
                    updatedAt = 15L
                )
            ),
            activeVersionIndex = 0,
            createdAt = 15L
        )
        val aMsg2 = Message(
            id = "m_a2",
            conversationId = conv.id,
            parentMessageId = "m_user",
            parentVersionId = "v_u2",
            role = MessageRole.ASSISTANT,
            versions = listOf(
                MessageVersion(
                    id = "v_a2",
                    content = "回答二",
                    status = MessageStatus.COMPLETED,
                    createdAt = 25L,
                    updatedAt = 25L
                )
            ),
            activeVersionIndex = 0,
            createdAt = 25L
        )
        repository.appendMessage(conv.id, uMsg)
        repository.appendMessage(conv.id, aMsg1)
        repository.appendMessage(conv.id, aMsg2)

        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.conversations.size == 1 }

        vm.selectConversation(conv.id)
        awaitCondition { vm.uiState.value.activeConversation?.id == conv.id }
        assertEquals(2, vm.uiState.value.activeBranch.size)
        assertEquals("回答一", vm.uiState.value.activeBranch.last().activeVersion.content)

        // Switch user message version -> branch switches to v_u2 + aMsg2
        vm.switchVersion("m_user", 1)
        awaitCondition { vm.uiState.value.activeBranch.lastOrNull()?.activeVersion?.content == "回答二" }

        // Rename & Pin
        vm.renameConversation(conv.id, "重命名对话")
        awaitCondition { vm.uiState.value.activeConversation?.title == "重命名对话" }

        vm.togglePinConversation(conv.id)
        awaitCondition { vm.uiState.value.activeConversation?.pinned == true }

        // Share formatting reflects active branch
        val shared = vm.formatConversationForShare(conv.id)
        assertTrue(shared.contains("# 重命名对话"))
        assertTrue(shared.contains("### 用户"))
        assertTrue(shared.contains("问题版本二"))
        assertTrue(shared.contains("### Gemini"))
        assertTrue(shared.contains("回答二"))

        // Delete conversation clears active selection
        vm.deleteConversation(conv.id)
        awaitCondition { vm.uiState.value.conversations.isEmpty() && vm.uiState.value.activeConversation == null }
    }

    // -------------------------------------------------------------------------
    // NotebookViewModel
    // -------------------------------------------------------------------------

    @Test
    fun notebookViewModel_createOpenToggleSourceNotesPromoteAndCitations() = runBlocking {
        val vm = NotebookViewModel(repository, streamManager)

        var createdId: String? = null
        vm.createNotebook(
            title = "量子力学研究",
            preset = NotebookInstructionPreset.TUTOR,
            strictGrounding = true,
            description = "核心文献整理"
        ) { nb -> createdId = nb.id }

        awaitCondition { createdId != null && vm.uiState.value.activeNotebook?.id == createdId }
        val nbId = createdId!!
        assertEquals("量子力学研究", vm.uiState.value.activeNotebook?.title)
        assertTrue(vm.uiState.value.activeNotebook?.strictGrounding == true)

        // Add two text sources
        vm.addTextSource("文献A", "量子纠缠基础理论")
        awaitCondition { vm.uiState.value.activeNotebook?.sources?.size == 1 }
        vm.addTextSource("文献B", "贝尔不等式实验验证")
        awaitCondition { vm.uiState.value.activeNotebook?.sources?.size == 2 }

        // Citations [1] -> 文献A, [2] -> 文献B
        assertEquals("文献A", vm.resolveCitationSource(1)?.title)
        assertEquals("文献B", vm.resolveCitationSource(2)?.title)
        assertNull(vm.resolveCitationSource(0))
        assertNull(vm.resolveCitationSource(3))

        // Disable first source -> [1] now resolves to 文献B
        val firstSourceId = vm.uiState.value.activeNotebook!!.sources.first().id
        vm.toggleSource(firstSourceId, enabled = false)
        awaitCondition { vm.uiState.value.activeNotebook?.sources?.first()?.enabled == false }
        assertEquals("文献B", vm.resolveCitationSource(1)?.title)
        assertNull(vm.resolveCitationSource(2))

        // Create note & promote to source
        vm.createNote(title = "实验总结", content = "贝尔实验证实了非定域性。")
        awaitCondition { vm.uiState.value.activeNotebook?.notes?.size == 1 }
        val noteId = vm.uiState.value.activeNotebook!!.notes.first().id

        vm.promoteOrSyncNoteToSource(noteId)
        awaitCondition {
            val nb = vm.uiState.value.activeNotebook
            nb != null && nb.sources.size == 3 && nb.notes.first().promotedSourceId != null
        }

        // Close and reopen notebook
        vm.closeNotebook()
        assertNull(vm.uiState.value.activeNotebook)

        vm.openNotebook(nbId)
        awaitCondition { vm.uiState.value.activeNotebook?.id == nbId }
        assertEquals(3, vm.uiState.value.activeNotebook?.sources?.size)
        assertEquals(1, vm.uiState.value.activeNotebook?.notes?.size)
    }

    // -------------------------------------------------------------------------
    // SettingsViewModel
    // -------------------------------------------------------------------------

    @Test
    fun settingsViewModel_zeroRawKeyExposureProviderCrudAppearanceAndBackupRoundTrip() = runBlocking {
        val vm = SettingsViewModel(repository, blobStore, backupService)
        awaitCondition { vm.uiState.value.storageStats != null }

        val rawSecret = "sk-ant-super-secret-value-987654321"
        vm.saveProvider(
            SaveProviderInput(
                name = "OpenAI Gateway",
                protocol = ProviderProtocol.OPENAI_COMPATIBLE,
                baseUrl = "https://api.openai.com/v1",
                enabled = true,
                rawApiKey = rawSecret,
                models = listOf(
                    ModelConfig(
                        id = "gpt-4o",
                        providerId = "",
                        displayName = "GPT-4o",
                        enabled = true
                    )
                )
            )
        )
        awaitCondition { vm.uiState.value.providers.size == 1 }

        val savedProvider = vm.uiState.value.providers.first()
        assertTrue(savedProvider.hasApiKey)
        // Zero raw key exposure in UI state
        assertFalse(savedProvider.apiKeyPreview.contains(rawSecret))
        assertFalse(vm.uiState.value.toString().contains(rawSecret))
        assertTrue(savedProvider.apiKeyPreview.contains("••••"))

        // Update theme, font, profile, generation
        val sampleAvatarDataUrl = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2m8AAAAASUVORK5CYII="
        vm.updateTheme(ThemeMode.DARK)
        vm.updateFontSize(FontSizeScale.LG)
        vm.updateProfile(UserProfile(displayName = "Alice", avatarDataUrl = sampleAvatarDataUrl))
        vm.updateGeneration(
            GenerationDefaults(
                temperature = 0.35,
                topP = 0.85,
                thinkingMode = ThinkingMode.HIGH,
                globalSystemPrompt = "Be concise"
            )
        )
        awaitCondition {
            val s = vm.uiState.value.settings
            s.theme == ThemeMode.DARK &&
                s.fontSize == FontSizeScale.LG &&
                s.profile.displayName == "Alice" &&
                s.profile.avatarDataUrl == sampleAvatarDataUrl &&
                s.generation.temperature == 0.35
        }

        // Atomic display name / avatar updates preserve the sibling field
        vm.updateDisplayName("  Bob  ")
        awaitCondition {
            val p = vm.uiState.value.settings.profile
            p.displayName == "Bob" && p.avatarDataUrl == sampleAvatarDataUrl
        }

        val updatedAvatarDataUrl = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAA=="
        vm.updateAvatar(updatedAvatarDataUrl)
        awaitCondition {
            val p = vm.uiState.value.settings.profile
            p.displayName == "Bob" && p.avatarDataUrl == updatedAvatarDataUrl
        }

        // Export backup JSON (must NOT contain raw secret, preserves avatarDataUrl)
        val exportedJson = vm.exportBackupJson()
        assertFalse(exportedJson.contains(rawSecret))
        assertTrue(exportedJson.contains("OpenAI Gateway"))
        assertTrue(exportedJson.contains(updatedAvatarDataUrl))

        // Clear avatar -> resets to null without affecting display name
        vm.updateAvatar(null)
        awaitCondition {
            val p = vm.uiState.value.settings.profile
            p.displayName == "Bob" && p.avatarDataUrl == null
        }

        // Delete provider
        vm.deleteProvider(savedProvider.id)
        awaitCondition { vm.uiState.value.providers.isEmpty() }

        // Import backup JSON (REPLACE) -> restores provider & settings including avatar
        vm.importBackupJson(exportedJson, BackupImportMode.REPLACE)
        awaitCondition { vm.uiState.value.providers.size == 1 }
        assertEquals("OpenAI Gateway", vm.uiState.value.providers.first().name)
        assertEquals(ThemeMode.DARK, vm.uiState.value.settings.theme)
        assertEquals("Bob", vm.uiState.value.settings.profile.displayName)
        assertEquals(updatedAvatarDataUrl, vm.uiState.value.settings.profile.avatarDataUrl)
    }

    // -------------------------------------------------------------------------
    // SearchViewModel
    // -------------------------------------------------------------------------

    @Test
    fun searchViewModel_fiveScopeSearchQueryAndResults() = runBlocking {
        // Seed conversation + message
        val conv = repository.createConversation(title = "星际探索计划")
        repository.appendMessage(
            conv.id,
            Message(
                id = "msg_search_1",
                conversationId = conv.id,
                role = MessageRole.USER,
                versions = listOf(
                    MessageVersion(
                        id = "v_s1",
                        content = "星际飞船推进系统分析",
                        status = MessageStatus.COMPLETED,
                        createdAt = 100L,
                        updatedAt = 100L
                    )
                ),
                activeVersionIndex = 0,
                createdAt = 100L
            )
        )

        // Seed notebook + source + note
        val nb = repository.createNotebook(title = "星际资料库")
        repository.addSource(
            nb.id,
            com.geminidesktop.android.domain.model.NotebookSource(
                id = "src_s1",
                notebookId = nb.id,
                origin = com.geminidesktop.android.domain.model.NotebookSourceOrigin.TEXT,
                title = "星际导航手册",
                inlineText = "星际航行坐标计算方法",
                createdAt = 100L,
                updatedAt = 100L
            )
        )
        repository.createNote(
            notebookId = nb.id,
            title = "星际观察笔记",
            content = "记录星际尘埃密度"
        )

        val vm = SearchViewModel(searchEngine)

        // 1. ALL scope
        vm.setQuery("星际")
        awaitCondition { !vm.uiState.value.isSearching && vm.uiState.value.results.size >= 4 }
        val allKinds = vm.uiState.value.results.map { it.kind }.toSet()
        assertTrue(SearchHitKind.CONVERSATION in allKinds || SearchHitKind.MESSAGE in allKinds)
        assertTrue(SearchHitKind.NOTEBOOK in allKinds)
        assertTrue(SearchHitKind.SOURCE in allKinds)
        assertTrue(SearchHitKind.NOTE in allKinds)

        // 2. CONVERSATIONS scope
        vm.setScope(SearchScope.CONVERSATIONS)
        awaitCondition {
            !vm.uiState.value.isSearching &&
                vm.uiState.value.results.isNotEmpty() &&
                vm.uiState.value.results.all { it.kind == SearchHitKind.CONVERSATION }
        }

        // 3. MESSAGES scope
        vm.setScope(SearchScope.MESSAGES)
        awaitCondition {
            !vm.uiState.value.isSearching &&
                vm.uiState.value.results.isNotEmpty() &&
                vm.uiState.value.results.all { it.kind == SearchHitKind.MESSAGE }
        }

        // 4. NOTEBOOKS scope
        vm.setScope(SearchScope.NOTEBOOKS)
        awaitCondition {
            !vm.uiState.value.isSearching &&
                vm.uiState.value.results.isNotEmpty() &&
                vm.uiState.value.results.all { it.kind == SearchHitKind.NOTEBOOK }
        }

        // 5. SOURCES_NOTES scope
        vm.setScope(SearchScope.SOURCES_NOTES)
        awaitCondition {
            !vm.uiState.value.isSearching &&
                vm.uiState.value.results.size >= 2 &&
                vm.uiState.value.results.all { it.kind == SearchHitKind.SOURCE || it.kind == SearchHitKind.NOTE }
        }

        // Clear resets query & results
        vm.clear()
        assertEquals("", vm.uiState.value.query)
        assertTrue(vm.uiState.value.results.isEmpty())
    }

    @Test
    fun chatViewModel_alignsXHighSupportBetweenNeonHydrogenAndCarbonArgon() = runBlocking {
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gemini-4-neon")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gemini-4-hydrogen")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-4-carbon")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-4-argon")
        )

        repository.saveProvider(
            ProviderConfig(
                id = "prov_g4",
                name = "Google Gemini",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                enabled = true,
                apiKeyRef = "ref_g4",
                models = listOf(
                    ModelConfig(id = "gemini-4-neon", providerId = "prov_g4", displayName = "Gemini 4 Neon", enabled = true),
                    ModelConfig(id = "gemini-4-hydrogen", providerId = "prov_g4", displayName = "Gemini 4 Hydrogen", enabled = true),
                    ModelConfig(id = "gemini-4-carbon", providerId = "prov_g4", displayName = "Gemini 4 Carbon", enabled = true),
                    ModelConfig(id = "gemini-4-argon", providerId = "prov_g4", displayName = "Gemini 4 Argon", enabled = true)
                ),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaSyTestKey1234567890"
        )

        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.providers.size == 1 }

        // Select Neon + XHIGH -> kept as XHIGH
        vm.selectModelAndThinking(
            providerId = "prov_g4",
            modelId = "gemini-4-neon",
            thinkingMode = ThinkingMode.XHIGH
        )
        assertEquals(ThinkingMode.XHIGH, vm.uiState.value.thinkingMode)
        assertEquals(ThinkingMode.XHIGH, vm.uiState.value.effectiveThinkingMode)

        // Switch to Carbon -> automatically coerces XHIGH to HIGH and persists
        vm.selectModelAndThinking(
            providerId = "prov_g4",
            modelId = "gemini-4-carbon"
        )
        assertEquals(ThinkingMode.HIGH, vm.uiState.value.thinkingMode)
        awaitCondition { runBlocking { repository.getSettings().generation.thinkingMode == ThinkingMode.HIGH } }

        // Switch to Hydrogen + XHIGH -> allowed and kept as XHIGH
        vm.selectModelAndThinking(
            providerId = "prov_g4",
            modelId = "gemini-4-hydrogen",
            thinkingMode = ThinkingMode.XHIGH
        )
        assertEquals(ThinkingMode.XHIGH, vm.uiState.value.thinkingMode)
    }

    @Test
    fun thinkingPolicy_coversMainstreamModelsAndViewModelCoercionTransitions() = runBlocking {
        // Gemini 4
        assertEquals(
            listOf(ThinkingMode.MINIMAL, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("helium")
        )
        assertEquals(
            listOf(ThinkingMode.MINIMAL, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gemini-4-helium")
        )
        assertEquals(
            listOf(ThinkingMode.MINIMAL, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gemini-helium")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("neon")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("hydrogen")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("carbon")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("argon")
        )

        // Gemini 3 / 3.1 / 2.5 / 2.0
        assertEquals(
            listOf(ThinkingMode.MINIMAL, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-3-flash")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-3.1-pro")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-3-pro")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-2.5-flash")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gemini-2.5-pro")
        )
        assertEquals(
            listOf(ThinkingMode.NONE),
            ThinkingPolicy.supportedModesFor("gemini-2.0-flash")
        )

        // MiniMax
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("MiniMax-M4")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("minimax/minimax-m4")
        )

        // DeepSeek
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("deepseek-v4-pro")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("deepseek-flash")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("deepseek-reasoner")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("deepseek-r1")
        )

        // Anthropic Claude
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("claude-opus-4-6")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("claude-sonnet-4-6")
        )
        assertEquals(
            listOf(
                ThinkingMode.NONE,
                ThinkingMode.LOW,
                ThinkingMode.MEDIUM,
                ThinkingMode.HIGH,
                ThinkingMode.XHIGH,
                ThinkingMode.MAX
            ),
            ThinkingPolicy.supportedModesFor("claude-opus-4-7")
        )
        assertEquals(
            listOf(
                ThinkingMode.NONE,
                ThinkingMode.LOW,
                ThinkingMode.MEDIUM,
                ThinkingMode.HIGH,
                ThinkingMode.XHIGH,
                ThinkingMode.MAX
            ),
            ThinkingPolicy.supportedModesFor("claude-opus-4-8")
        )

        // OpenAI
        assertEquals(
            listOf(ThinkingMode.MINIMAL, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gpt-5")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("gpt-5.1")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gpt-5.2")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gpt-5.4")
        )
        assertEquals(
            listOf(ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("gpt-5.4-pro")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("o3")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("o4-mini")
        )
        assertEquals(
            listOf(ThinkingMode.NONE),
            ThinkingPolicy.supportedModesFor("gpt-4o")
        )

        // GLM / Kimi / Qwen / Grok / Doubao
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("GLM-5.3")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.HIGH, ThinkingMode.MAX),
            ThinkingPolicy.supportedModesFor("kimi-k3.1-pro")
        )
        assertEquals(
            listOf(ThinkingMode.NONE, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("qwen3.8-27b")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH, ThinkingMode.XHIGH),
            ThinkingPolicy.supportedModesFor("grok-4.7")
        )
        assertEquals(
            listOf(ThinkingMode.LOW, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("grok-3-mini")
        )
        assertEquals(
            listOf(ThinkingMode.MINIMAL, ThinkingMode.LOW, ThinkingMode.MEDIUM, ThinkingMode.HIGH),
            ThinkingPolicy.supportedModesFor("doubao-seed-2.1")
        )

        // Smart coercion rules
        assertEquals(ThinkingMode.LOW, ThinkingPolicy.coerceForModel(ThinkingMode.MINIMAL, "deepseek-v4-pro"))
        assertEquals(ThinkingMode.HIGH, ThinkingPolicy.coerceForModel(ThinkingMode.MEDIUM, "deepseek-v4-pro"))

        // ViewModel switching transitions
        repository.saveProvider(
            ProviderConfig(
                id = "prov_mix",
                name = "Multi Provider",
                protocol = ProviderProtocol.OPENAI_COMPATIBLE,
                baseUrl = "https://api.example.com/v1",
                enabled = true,
                apiKeyRef = "ref_mix",
                models = listOf(
                    ModelConfig(id = "minimax-m4", providerId = "prov_mix", displayName = "MiniMax M4", enabled = true),
                    ModelConfig(id = "deepseek-v4-pro", providerId = "prov_mix", displayName = "DeepSeek V4 Pro", enabled = true),
                    ModelConfig(id = "gemini-4-neon", providerId = "prov_mix", displayName = "Gemini 4 Neon", enabled = true),
                    ModelConfig(id = "gemini-4-carbon", providerId = "prov_mix", displayName = "Gemini 4 Carbon", enabled = true),
                    ModelConfig(id = "gemini-4-helium", providerId = "prov_mix", displayName = "Gemini 4 Helium", enabled = true)
                ),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "sk-test-mix-123456"
        )

        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.providers.size == 1 }

        // MiniMax-M4 MAX -> DeepSeek V4 Pro stays MAX -> Neon coerces XHIGH -> Carbon coerces HIGH
        vm.selectModelAndThinking("prov_mix", "minimax-m4", ThinkingMode.MAX)
        assertEquals(ThinkingMode.MAX, vm.uiState.value.thinkingMode)

        vm.selectModelAndThinking("prov_mix", "deepseek-v4-pro")
        assertEquals(ThinkingMode.MAX, vm.uiState.value.thinkingMode)

        vm.selectModelAndThinking("prov_mix", "gemini-4-neon")
        assertEquals(ThinkingMode.XHIGH, vm.uiState.value.thinkingMode)

        vm.selectModelAndThinking("prov_mix", "gemini-4-carbon")
        assertEquals(ThinkingMode.HIGH, vm.uiState.value.thinkingMode)

        // Helium MINIMAL -> DeepSeek V4 Pro coerces LOW
        vm.selectModelAndThinking("prov_mix", "gemini-4-helium", ThinkingMode.MINIMAL)
        assertEquals(ThinkingMode.MINIMAL, vm.uiState.value.thinkingMode)

        vm.selectModelAndThinking("prov_mix", "deepseek-v4-pro")
        assertEquals(ThinkingMode.LOW, vm.uiState.value.thinkingMode)

        // Neon MEDIUM -> DeepSeek V4 Pro coerces HIGH
        vm.selectModelAndThinking("prov_mix", "gemini-4-neon", ThinkingMode.MEDIUM)
        assertEquals(ThinkingMode.MEDIUM, vm.uiState.value.thinkingMode)

        vm.selectModelAndThinking("prov_mix", "deepseek-v4-pro")
        assertEquals(ThinkingMode.HIGH, vm.uiState.value.thinkingMode)
    }

    @Test
    fun customModelDisplayName_effectiveNameAndRenameModelPersistence() = runBlocking {
        val baseModel = ModelConfig(
            id = "gemini-4-neon",
            providerId = "prov_custom",
            displayName = "Gemini 4 Neon",
            enabled = true
        )
        assertEquals("Gemini 4 Neon", baseModel.effectiveDisplayName)
        assertEquals("我的主力", baseModel.copy(customDisplayName = "  我的主力  ").effectiveDisplayName)
        assertEquals("Gemini 4 Neon", baseModel.copy(customDisplayName = "   ").effectiveDisplayName)
        assertEquals(
            "raw-id",
            ModelConfig(id = "raw-id", providerId = "prov_custom", displayName = "  ").effectiveDisplayName
        )

        repository.saveProvider(
            ProviderConfig(
                id = "prov_custom",
                name = "Custom Provider",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                enabled = true,
                apiKeyRef = "ref_custom",
                models = listOf(baseModel),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaSyCustomKey123456"
        )

        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.providers.size == 1 }
        vm.selectModelAndThinking("prov_custom", "gemini-4-neon")
        assertEquals("Gemini 4 Neon", vm.uiState.value.activeModelDisplayName)
        assertEquals("gemini-4-neon", vm.uiState.value.activeModelId)

        vm.renameModel("prov_custom", "gemini-4-neon", "小助手 Pro")
        assertEquals("小助手 Pro", vm.uiState.value.activeModelDisplayName)
        assertEquals("gemini-4-neon", vm.uiState.value.activeModelId)
        withTimeout(5_000L) {
            while (
                repository.getProvider("prov_custom")
                    ?.models
                    ?.firstOrNull { it.id == "gemini-4-neon" }
                    ?.customDisplayName != "小助手 Pro"
            ) {
                delay(15L)
            }
        }

        vm.renameModel("prov_custom", "gemini-4-neon", "   ")
        assertEquals("Gemini 4 Neon", vm.uiState.value.activeModelDisplayName)
        assertEquals("gemini-4-neon", vm.uiState.value.activeModelId)
        withTimeout(5_000L) {
            while (
                repository.getProvider("prov_custom")
                    ?.models
                    ?.firstOrNull { it.id == "gemini-4-neon" }
                    ?.customDisplayName != null
            ) {
                delay(15L)
            }
        }
    }

    @Test
    fun bodyFontSizeSlider_snappingLegacyMigrationAndPersistence() = runBlocking {
        // Boundary and 0.5-step snapping
        assertEquals(14.5f, snapBodyFontSizeSp(12.0f), 0.001f)
        assertEquals(14.5f, snapBodyFontSizeSp(14.5f), 0.001f)
        assertEquals(17.0f, snapBodyFontSizeSp(19.0f), 0.001f)
        assertEquals(15.5f, snapBodyFontSizeSp(15.3f), 0.001f)
        assertEquals(15.5f, snapBodyFontSizeSp(15.74f), 0.001f)
        assertEquals(16.0f, snapBodyFontSizeSp(15.75f), 0.001f)
        assertEquals(16.5f, snapBodyFontSizeSp(16.5f), 0.001f)

        // Legacy migration when bodyFontSizeSp == null
        assertEquals(14.5f, AppSettings(fontSize = FontSizeScale.SM, bodyFontSizeSp = null).effectiveBodyFontSizeSp(), 0.001f)
        assertEquals(15.5f, AppSettings(fontSize = FontSizeScale.MD, bodyFontSizeSp = null).effectiveBodyFontSizeSp(), 0.001f)
        assertEquals(17.0f, AppSettings(fontSize = FontSizeScale.LG, bodyFontSizeSp = null).effectiveBodyFontSizeSp(), 0.001f)
        // Explicit bodyFontSizeSp takes precedence and snaps
        assertEquals(16.0f, AppSettings(fontSize = FontSizeScale.SM, bodyFontSizeSp = 15.8f).effectiveBodyFontSizeSp(), 0.001f)

        // SettingsViewModel persistence
        val settingsVm = SettingsViewModel(repository, blobStore, backupService)
        settingsVm.updateBodyFontSizeSp(16.5f)
        withTimeout(5_000L) {
            while (repository.getSettings().bodyFontSizeSp != 16.5f) {
                delay(15L)
            }
        }
        val persisted = repository.getSettings()
        assertEquals(16.5f, persisted.bodyFontSizeSp!!, 0.001f)
        assertEquals(FontSizeScale.LG, persisted.fontSize)
        assertEquals(16.5f, settingsVm.uiState.value.settings.effectiveBodyFontSizeSp(), 0.001f)

        // Font preset persistence round-trip
        assertEquals(AppFontPreset.GOOGLE_SANS, persisted.fontPreset)
        settingsVm.updateFontPreset(AppFontPreset.IBM_PLEX)
        withTimeout(5_000L) {
            while (repository.getSettings().fontPreset != AppFontPreset.IBM_PLEX) {
                delay(15L)
            }
        }
        assertEquals(AppFontPreset.IBM_PLEX, repository.getSettings().fontPreset)
        assertEquals(AppFontPreset.IBM_PLEX, settingsVm.uiState.value.settings.fontPreset)
    }

    @Test
    fun legacySettingsJson_withRemovedGlowIntensityField_deserializesCleanly() {
        val legacyJson = """
            {
              "schemaVersion": 1,
              "theme": "light",
              "fontSize": "md",
              "glowIntensity": "standard",
              "bodyFontSizeSp": 16.0
            }
        """.trimIndent()
        val decoded = AppJson.decodeFromString(AppSettings.serializer(), legacyJson)
        assertEquals(ThemeMode.LIGHT, decoded.theme)
        assertEquals(FontSizeScale.MD, decoded.fontSize)
        assertEquals(16.0f, decoded.effectiveBodyFontSizeSp(), 0.001f)
    }

    @Test
    fun chatViewModel_coldStartAtomicallyHydratesConfiguredApiAndCustomModelName() = runBlocking {
        repository.saveProvider(
            ProviderConfig(
                id = "prov_configured",
                name = "My Provider",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                enabled = true,
                apiKeyRef = "ref_configured",
                models = listOf(
                    ModelConfig(
                        id = "gemini-4-neon",
                        providerId = "prov_configured",
                        displayName = "Gemini 4 Neon",
                        customDisplayName = "我的专属模型",
                        enabled = true
                    )
                ),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaSyConfiguredKey123456"
        )
        repository.updateSettings {
            it.copy(
                theme = ThemeMode.DARK,
                activeProviderId = "prov_configured",
                activeModelId = "gemini-4-neon",
                profile = UserProfile(displayName = "林同学"),
                generation = GenerationDefaults(thinkingMode = ThinkingMode.MEDIUM)
            )
        }

        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.isWorkspaceLoaded }

        val loaded = vm.uiState.value
        assertTrue(loaded.isWorkspaceLoaded)
        assertTrue(loaded.hasConfiguredProvider)
        assertEquals("我的专属模型", loaded.activeModelDisplayName)
        assertEquals("林同学", loaded.settings.profile.displayName)
        assertEquals(ThemeMode.DARK, loaded.settings.theme)
        assertEquals(ThinkingMode.MEDIUM, loaded.effectiveThinkingMode)

        // Subsequent refresh keeps isWorkspaceLoaded true (no blank/default flicker)
        vm.refreshWorkspace()
        assertTrue(vm.uiState.value.isWorkspaceLoaded)
        assertTrue(vm.uiState.value.hasConfiguredProvider)
        assertEquals("我的专属模型", vm.uiState.value.activeModelDisplayName)
    }

    @Test
    fun chatViewModel_coldStartWithEmptyWorkspaceStillMarksLoaded() = runBlocking {
        val vm = ChatViewModel(repository, streamManager, titleGenerator)
        awaitCondition { vm.uiState.value.isWorkspaceLoaded }

        val loaded = vm.uiState.value
        assertTrue(loaded.isWorkspaceLoaded)
        assertFalse(loaded.hasConfiguredProvider)
        assertEquals("Gemini", loaded.activeModelDisplayName)
    }
}
