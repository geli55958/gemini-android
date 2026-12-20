package com.geminidesktop.android

import com.geminidesktop.android.data.api.GeminiStreamAdapter
import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.api.StreamDataGateway
import com.geminidesktop.android.data.api.StreamManager
import com.geminidesktop.android.data.api.StreamStartParams
import com.geminidesktop.android.data.api.TitleGenerator
import com.geminidesktop.android.data.api.UnifiedStreamRequest
import com.geminidesktop.android.data.search.cn.CnBlindspotSearchCoordinator
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CnSearchProvider
import com.geminidesktop.android.data.search.cn.CooldownStore
import com.geminidesktop.android.data.search.cn.ProviderResult
import com.geminidesktop.android.data.search.cn.providers.BiliWbiSigner
import com.geminidesktop.android.data.storage.BackupService
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.InMemorySecretVault
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.di.AppContainer
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.SearchScope
import com.geminidesktop.android.domain.model.StreamChunkEvent
import com.geminidesktop.android.domain.model.StreamPhase
import com.geminidesktop.android.domain.protocol.ContextBuilder
import com.geminidesktop.android.viewmodel.ChatViewModel
import com.geminidesktop.android.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
class CnBlindspotIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var vault: InMemorySecretVault
    private lateinit var blobStore: BlobStore
    private lateinit var repository: LocalRepository
    private lateinit var backupService: BackupService
    private lateinit var searchEngine: SearchEngine

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val root = tempFolder.newFolder("cn_integration")
        vault = InMemorySecretVault()
        blobStore = BlobStore(root)
        repository = LocalRepository(root, vault, blobStore)
        backupService = BackupService(repository)
        searchEngine = SearchEngine(repository, blobStore)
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

    private fun makeGateway(): StreamDataGateway = object : StreamDataGateway {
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

    @Test
    fun streamManager_keepsSystemInstructionByteIdenticalAcrossCnModes() = runBlocking {
        repository.saveProvider(
            ProviderConfig(
                id = "p_gem",
                name = "Gemini",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                apiKeyRef = "k_gem",
                models = listOf(ModelConfig(id = "gemini-4-neon", providerId = "p_gem", displayName = "Neon")),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaTestKey"
        )
        val conv = repository.createConversation(title = "Cache Test", providerId = "p_gem", modelId = "gemini-4-neon")
        val captured = mutableListOf<String?>()
        val manager = StreamManager(
            openAiClient = OpenAIClient(),
            dataGateway = makeGateway(),
            geminiAdapter = GeminiStreamAdapter { req ->
                captured.add(req.systemInstruction)
                flowOf(StreamChunkEvent.Done(req.requestId))
            }
        )

        for (mode in listOf(CnSearchMode.OFF, CnSearchMode.AUTO, CnSearchMode.ALWAYS)) {
            repository.updateSettings { it.copy(cnSearch = it.cnSearch.copy(mode = mode)) }
            manager.startStream(
                StreamStartParams(
                    requestId = "req-${mode.wire}",
                    conversationId = conv.id,
                    messageId = "m1",
                    versionId = "v1",
                    providerId = "p_gem",
                    modelId = "gemini-4-neon"
                )
            ) {}.join()
        }

        assertEquals(3, captured.size)
        assertEquals(ContextBuilder.CN_BLINDSPOT_GEMINI_INSTRUCTION, captured[0])
        assertEquals(captured[0], captured[1])
        assertEquals(captured[1], captured[2])
    }

    @Test
    fun openAiClient_sendsEffectiveApiContentAndStaticSystemInstruction() = runBlocking {
        val capturedBody = AtomicReference("")
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val buf = okio.Buffer()
                chain.request().body?.writeTo(buf)
                capturedBody.set(buf.readUtf8())
                val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n"
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(sse.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            })
            .build()

        repository.saveProvider(
            ProviderConfig(
                id = "p_oa",
                name = "OpenAI",
                protocol = ProviderProtocol.OPENAI_COMPATIBLE,
                baseUrl = "https://mock.openai.local/v1",
                apiKeyRef = "k_oa",
                models = listOf(ModelConfig(id = "gpt-4o", providerId = "p_oa", displayName = "GPT-4o")),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "sk-test"
        )
        val conv = repository.createConversation(title = "OA Cache Test", providerId = "p_oa", modelId = "gpt-4o")
        val now = System.currentTimeMillis()
        repository.appendMessage(
            conv.id,
            com.geminidesktop.android.domain.model.Message(
                id = "u1",
                conversationId = conv.id,
                role = MessageRole.USER,
                versions = listOf(
                    com.geminidesktop.android.domain.model.MessageVersion(
                        id = "v1",
                        content = "小米SU7最新评测",
                        apiContent = "小米SU7最新评测\n\n<cn_search_context>\n[CN-1] [B站] 实测 | https://www.bilibili.com/video/BV1test\n</cn_search_context>",
                        createdAt = now,
                        updatedAt = now
                    )
                ),
                createdAt = now
            )
        )

        val manager = StreamManager(
            openAiClient = OpenAIClient(baseClient = mockHttp),
            dataGateway = makeGateway()
        )
        manager.startStream(
            StreamStartParams(
                requestId = "req-oa",
                conversationId = conv.id,
                messageId = "a1",
                versionId = "av1",
                providerId = "p_oa",
                modelId = "gpt-4o"
            )
        ) {}.join()

        val body = capturedBody.get()
        assertTrue(body.contains("<cn_search_context>"))
        assertTrue(body.contains(ContextBuilder.CN_BLINDSPOT_OPENAI_INSTRUCTION))
        // Local search & user display content remain completely clean
        assertTrue(searchEngine.search("cn_search_context", SearchScope.MESSAGES).isEmpty())
    }

    @Test
    fun chatViewModel_attachesApiContentAndMeta_keepsUiClean_andSkipsResearchOnRegenerate() = runBlocking {
        repository.saveProvider(
            ProviderConfig(
                id = "p_gem",
                name = "Gemini",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                apiKeyRef = "k_gem",
                models = listOf(ModelConfig(id = "gemini-4-neon", providerId = "p_gem", displayName = "Neon")),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaTestKey"
        )
        repository.updateSettings {
            it.copy(cnSearch = CnSearchSettings(mode = CnSearchMode.AUTO))
        }

        val searchCalls = AtomicInteger(0)
        val capturedRequests = mutableListOf<UnifiedStreamRequest>()
        val fakeProvider = object : CnSearchProvider {
            override val id: CnEngineId = CnEngineId.BILIBILI
            override val defaultLimit: Int = 3
            override suspend fun search(query: String, limit: Int): ProviderResult {
                searchCalls.incrementAndGet()
                return ProviderResult.Success(
                    listOf(
                        CnSearchHit(
                            engine = CnEngineId.BILIBILI,
                            title = "小米SU7长测",
                            url = "https://www.bilibili.com/video/BV1test",
                            snippet = "续航扎实",
                            sourceName = "极客湾"
                        )
                    )
                )
            }
        }
        val coordinator = CnBlindspotSearchCoordinator(
            mainProviders = listOf(fakeProvider),
            fallbackProvider = null
        )
        val streamManager = StreamManager(
            openAiClient = OpenAIClient(),
            dataGateway = makeGateway(),
            geminiAdapter = GeminiStreamAdapter { req ->
                capturedRequests.add(req)
                flowOf(
                    StreamChunkEvent.TextDelta(req.requestId, "根据B站实测回答"),
                    StreamChunkEvent.Done(req.requestId)
                )
            }
        )

        val vm = ChatViewModel(repository, streamManager, TitleGenerator(OpenAIClient()), coordinator)
        awaitCondition { vm.uiState.value.providers.size == 1 }

        vm.updateDraftText("小米SU7最新评测")
        vm.sendMessage()
        awaitCondition {
            !vm.uiState.value.isStreaming &&
                vm.uiState.value.activeBranchMessages.size == 2 &&
                vm.uiState.value.activeBranchMessages.last().activeVersion().status == MessageStatus.COMPLETED
        }

        assertEquals(1, searchCalls.get())
        val userVer = vm.uiState.value.activeBranchMessages[0].activeVersion()
        val assistantMsg = vm.uiState.value.activeBranchMessages[1]
        val assistantVer = assistantMsg.activeVersion()

        // UI text clean, API snapshot populated, meta persisted on assistant message
        assertEquals("小米SU7最新评测", userVer.content)
        assertFalse(userVer.content.contains("<cn_search_context>"))
        assertTrue(userVer.apiContent.orEmpty().contains("<cn_search_context>"))
        assertEquals(1, assistantVer.cnSearchMeta?.hits?.size)
        assertTrue(capturedRequests.first().branchItems.first().activeVersion.effectiveApiContent.contains("<cn_search_context>"))

        // Share formatting never exposes <cn_search_context>
        val shared = vm.formatConversationForShare(vm.uiState.value.activeConversation!!.id)
        assertFalse(shared.contains("<cn_search_context>"))

        // Regenerate reuses existing apiContent & copies cnSearchMeta without re-searching
        vm.regenerate(assistantMsg.id)
        awaitCondition {
            !vm.uiState.value.isStreaming &&
                vm.uiState.value.activeBranchMessages.last().versions.size == 2 &&
                vm.uiState.value.activeBranchMessages.last().activeVersion().status == MessageStatus.COMPLETED
        }
        assertEquals(1, searchCalls.get())
        assertEquals(1, vm.uiState.value.activeBranchMessages.last().activeVersion().cnSearchMeta?.hits?.size)
    }

    @Test
    fun chatViewModel_stopGenerationDuringSearchingAbortsCleanlyWithoutCallingLlm() = runBlocking {
        repository.saveProvider(
            ProviderConfig(
                id = "p_gem",
                name = "Gemini",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                apiKeyRef = "k_gem",
                models = listOf(ModelConfig(id = "gemini-4-neon", providerId = "p_gem", displayName = "Neon")),
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaTestKey"
        )
        repository.updateSettings {
            it.copy(cnSearch = CnSearchSettings(mode = CnSearchMode.ALWAYS))
        }

        val llmCalls = AtomicInteger(0)
        val slowProvider = object : CnSearchProvider {
            override val id: CnEngineId = CnEngineId.WECHAT
            override val defaultLimit: Int = 3
            override suspend fun search(query: String, limit: Int): ProviderResult {
                delay(5_000L)
                return ProviderResult.Success(emptyList())
            }
        }
        val coordinator = CnBlindspotSearchCoordinator(
            mainProviders = listOf(slowProvider),
            fallbackProvider = null
        )
        val streamManager = StreamManager(
            openAiClient = OpenAIClient(),
            dataGateway = makeGateway(),
            geminiAdapter = GeminiStreamAdapter { req ->
                llmCalls.incrementAndGet()
                flow { emit(StreamChunkEvent.Done(req.requestId)) }
            }
        )

        val vm = ChatViewModel(repository, streamManager, TitleGenerator(OpenAIClient()), coordinator)
        awaitCondition { vm.uiState.value.providers.size == 1 }

        vm.updateDraftText("测试停止检索")
        vm.sendMessage()
        awaitCondition { vm.uiState.value.streamPhase == StreamPhase.SEARCHING }

        vm.stopGeneration()
        awaitCondition { vm.uiState.value.streamPhase == StreamPhase.IDLE }

        assertEquals(0, llmCalls.get())
        assertNull(vm.uiState.value.cnSearchNotice)
        val assistantStatus = vm.uiState.value.activeBranchMessages.last().activeVersion().status
        assertEquals(MessageStatus.ABORTED, assistantStatus)
    }

    @Test
    fun settingsViewModel_persistsCnSettingsAndResetsSharedSingletonRuntime() = runBlocking {
        val dir = tempFolder.newFolder("container_reset")
        val container = AppContainer(dataRootDir = dir, secretVault = vault)
        container.cnCooldownStore.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "antispider")
        container.cnHttpClient.cookieJar.seedCookies(
            "https://weixin.sogou.com/".toHttpUrl(),
            listOf(
                Cookie.Builder()
                    .name("SNUID")
                    .value("VAL")
                    .domain("sogou.com")
                    .path("/")
                    .expiresAt(System.currentTimeMillis() + 60_000L)
                    .build()
            )
        )

        var resetHookCalled = false
        val vm = SettingsViewModel(
            repository = container.repository,
            blobStore = container.blobStore,
            backupService = container.backupService,
            geminiClient = container.geminiClient,
            openAIClient = container.openAIClient,
            cnCooldownStore = container.cnCooldownStore,
            cnHttpClient = container.cnHttpClient,
            onResetCnRuntime = {
                resetHookCalled = true
                container.cnSearchCoordinator.resetRuntimeState()
            }
        )
        awaitCondition { vm.uiState.value.cnEngineStatuses.size == 4 }

        assertTrue(vm.uiState.value.cnEngineStatuses.first { it.engine == CnEngineId.WECHAT }.isCoolingDown)

        vm.updateCnSearchMode(CnSearchMode.AUTO)
        vm.setCnEngineEnabled(CnEngineId.TOUTIAO, false)
        vm.updateCnSearchTimeout(5_000L)
        awaitCondition {
            val cn = vm.uiState.value.settings.cnSearch
            cn.mode == CnSearchMode.AUTO &&
                !cn.isEngineEnabled(CnEngineId.TOUTIAO) &&
                cn.timeoutMs == 5_000L
        }

        vm.resetCnSearchState()
        assertTrue(resetHookCalled)
        assertTrue(vm.uiState.value.cnResetConfirmed)
        assertFalse(container.cnCooldownStore.isCoolingDown(CnEngineId.WECHAT))
        assertTrue(container.cnHttpClient.cookieJar.snapshot("weixin.sogou.com").isEmpty())
        assertTrue(vm.uiState.value.cnEngineStatuses.all { !it.isCoolingDown })
    }
}
