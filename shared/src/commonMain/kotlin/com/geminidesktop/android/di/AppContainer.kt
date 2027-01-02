package com.geminidesktop.android.di

import com.geminidesktop.android.data.api.GeminiChatRequest
import com.geminidesktop.android.data.api.GeminiChatTurn
import com.geminidesktop.android.data.api.GeminiClient
import com.geminidesktop.android.data.api.GeminiFilesApi
import com.geminidesktop.android.data.api.GeminiStreamAdapter
import com.geminidesktop.android.data.api.GeminiTitleAdapter
import com.geminidesktop.android.data.api.OpenAIClient
import com.geminidesktop.android.data.api.StreamDataGateway
import com.geminidesktop.android.data.api.StreamManager
import com.geminidesktop.android.data.api.TitleGenerator
import com.geminidesktop.android.data.files.FileBlobStore
import com.geminidesktop.android.data.files.FileIngestionService
import com.geminidesktop.android.data.memory.GeminiMemoryAdapter
import com.geminidesktop.android.data.memory.MemoryExtractor
import com.geminidesktop.android.data.search.cn.CnBlindspotSearchCoordinator
import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.CooldownStore
import com.geminidesktop.android.data.search.cn.providers.BiliWbiSigner
import com.geminidesktop.android.data.search.cn.providers.BilibiliProvider
import com.geminidesktop.android.data.search.cn.providers.BingCnFallbackProvider
import com.geminidesktop.android.data.search.cn.providers.SogouWechatProvider
import com.geminidesktop.android.data.search.cn.providers.ToutiaoProvider
import com.geminidesktop.android.data.storage.BackupService
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.InMemorySecretVault
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.data.storage.SecretVault
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.MemoryEntry
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.StreamChunkEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okio.Path

/**
 * Cross-platform manual dependency injection container wiring Okio storage, SecretVault,
 * file ingestion, search, backup, Ktor API clients, title/memory generators, and stream manager.
 */
open class AppContainer(
    protected val dataRootDir: Path,
    val secretVault: SecretVault = InMemorySecretVault(),
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {

    val blobStore: BlobStore = BlobStore(dataRootDir)

    val repository: LocalRepository = LocalRepository(
        rootDir = dataRootDir,
        secretVault = secretVault,
        blobStore = blobStore
    )

    val backupService: BackupService = BackupService(repository)

    val searchEngine: SearchEngine = SearchEngine(
        repository = repository,
        blobStore = blobStore
    )

    private val fileBlobStoreBridge: FileBlobStore = object : FileBlobStore {
        override suspend fun putRaw(sha256: String, bytes: ByteArray, extension: String) {
            blobStore.putBlob(
                bytes = bytes,
                mimeType = "application/octet-stream",
                originalName = if (extension.isNotBlank()) "$sha256.$extension" else sha256
            )
        }

        override suspend fun putExtractedText(sha256: String, text: String) {
            blobStore.putExtractedText(sha256, text)
        }

        override suspend fun putThumbnail(sha256: String, pngBytes: ByteArray) {
            blobStore.putThumbnail(sha256, pngBytes)
        }

        override suspend fun hasExtractedText(sha256: String): Boolean {
            return blobStore.hasExtractedText(sha256)
        }

        override suspend fun readExtractedText(sha256: String): String? {
            return blobStore.readExtractedText(sha256)
        }
    }

    val fileIngestionService: FileIngestionService = FileIngestionService(fileBlobStoreBridge)

    private val sharedHttpClient = GeminiClient.defaultHttpClient()

    private val openAiStandardClient = OpenAIClient.defaultStandardClient()

    val cnHttpClient: CnHttpClient = CnHttpClient()

    val cnCooldownStore: CooldownStore = CooldownStore()

    val biliWbiSigner: BiliWbiSigner = BiliWbiSigner()

    val cnSearchCoordinator: CnBlindspotSearchCoordinator = CnBlindspotSearchCoordinator(
        mainProviders = listOf(
            SogouWechatProvider(cnHttpClient),
            BilibiliProvider(cnHttpClient, biliWbiSigner),
            ToutiaoProvider(cnHttpClient)
        ),
        fallbackProvider = BingCnFallbackProvider(cnHttpClient),
        cooldownStore = cnCooldownStore,
        onResetHook = {
            cnHttpClient.clearCookies()
            biliWbiSigner.invalidate()
        }
    )

    val geminiFilesApi: GeminiFilesApi = GeminiFilesApi(sharedHttpClient)

    val geminiClient: GeminiClient = GeminiClient(
        httpClient = sharedHttpClient,
        filesApi = geminiFilesApi
    )

    val openAIClient: OpenAIClient = OpenAIClient(
        streamingClient = sharedHttpClient,
        standardClient = openAiStandardClient
    )

    private val geminiTitleAdapter: GeminiTitleAdapter = GeminiTitleAdapter { baseUrl, apiKey, modelId, systemInstruction, userPrompt, customHeaders ->
        runCatching {
            geminiClient.generateNonStreaming(
                baseUrl = baseUrl,
                apiKey = apiKey,
                modelId = modelId,
                prompt = userPrompt,
                systemInstruction = systemInstruction,
                temperature = 0.2,
                maxOutputTokens = 48,
                customHeaders = customHeaders
            )
        }
    }

    val titleGenerator: TitleGenerator = TitleGenerator(
        openAiClient = openAIClient,
        geminiAdapter = geminiTitleAdapter
    )

    private val geminiMemoryAdapter: GeminiMemoryAdapter = GeminiMemoryAdapter { baseUrl, apiKey, modelId, systemInstruction, userPrompt, customHeaders ->
        runCatching {
            geminiClient.generateNonStreaming(
                baseUrl = baseUrl,
                apiKey = apiKey,
                modelId = modelId,
                prompt = userPrompt,
                systemInstruction = systemInstruction,
                temperature = 0.1,
                maxOutputTokens = 512,
                customHeaders = customHeaders
            )
        }
    }

    val memoryExtractor: MemoryExtractor = MemoryExtractor(
        openAiClient = openAIClient,
        geminiAdapter = geminiMemoryAdapter
    )

    private val streamDataGateway: StreamDataGateway = object : StreamDataGateway {
        override suspend fun getProvider(providerId: String): ProviderConfig? =
            repository.getProvider(providerId)

        override suspend fun getApiKey(apiKeyRef: String): String? =
            secretVault.getSecret(apiKeyRef)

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

        override suspend fun listEnabledMemories(): List<MemoryEntry> =
            repository.listEnabledMemories()
    }

    private val geminiStreamAdapter: GeminiStreamAdapter = GeminiStreamAdapter { req ->
        val apiKey = req.apiKey?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            flowOf(
                StreamChunkEvent.Error(
                    requestId = req.requestId,
                    message = "Gemini API key is missing.",
                    statusCode = 401
                )
            )
        } else {
            val turns = req.branchItems.map { item ->
                GeminiChatTurn(
                    role = item.message.role,
                    text = item.activeVersion.effectiveApiContent,
                    attachments = item.activeVersion.attachments,
                    thoughtSignature = item.activeVersion.thoughtSignature
                )
            }
            val geminiReq = GeminiChatRequest(
                requestId = req.requestId,
                providerId = req.provider.id,
                baseUrl = req.provider.baseUrl,
                apiKey = apiKey,
                modelId = req.model.id,
                turns = turns,
                systemInstruction = req.systemInstruction,
                temperature = req.temperature,
                topP = req.topP,
                maxOutputTokens = req.maxOutputTokens,
                thinkingMode = req.thinkingMode,
                customHeaders = req.provider.customHeaders
            )
            geminiClient.streamChat(
                request = geminiReq,
                readRawBytes = { attachment ->
                    req.attachmentResolver(attachment)?.bytes
                        ?: blobStore.readBytes(attachment.blobSha256)
                },
                readExtractedText = { attachment ->
                    req.attachmentResolver(attachment)?.extractedText
                        ?: blobStore.readExtractedText(attachment.blobSha256)
                        ?: attachment.extractedTextPreview
                }
            )
        }
    }

    val streamManager: StreamManager = StreamManager(
        openAiClient = openAIClient,
        dataGateway = streamDataGateway,
        geminiAdapter = geminiStreamAdapter,
        scope = appScope
    )
}
