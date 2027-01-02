package com.geminidesktop.android

import com.geminidesktop.android.data.storage.AppJson
import com.geminidesktop.android.data.storage.AtomicFileStore
import com.geminidesktop.android.data.storage.BackupImportMode
import com.geminidesktop.android.data.storage.BackupService
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.InMemorySecretVault
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.data.storage.SecretVault
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.GenerationDefaults
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.NotebookNoteOrigin
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.NotebookSourceOrigin
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.SearchHitKind
import com.geminidesktop.android.domain.model.SearchScope
import com.geminidesktop.android.domain.model.ThinkingMode
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageAndVaultTest {

    private lateinit var tempRoot: Path

    @BeforeTest
    fun setUp() {
        tempRoot = KmpTestSupport.createTempDir("storage_vault")
    }

    @AfterTest
    fun tearDown() {
        KmpTestSupport.deleteTempDir(tempRoot)
    }

    private fun subDir(name: String): Path {
        val dir = tempRoot / name
        FileSystem.SYSTEM.createDirectories(dir)
        return dir
    }

    @Test
    fun atomicFileStore_writesReadsAndRecoversCleanly() {
        val dir = subDir("atomic")
        val target = dir / "sample.json"
        val settings = AppSettings(
            generation = GenerationDefaults(globalSystemPrompt = "Be helpful", temperature = 0.42)
        )

        AtomicFileStore.writeJsonAtomic(target, settings)
        assertTrue(FileSystem.SYSTEM.exists(target))

        val loaded = AtomicFileStore.readJsonOrNull<AppSettings>(target)
        assertEquals(settings, loaded)

        // Corrupt file should return null rather than crashing
        FileSystem.SYSTEM.write(target) { writeUtf8("{corrupt json") }
        assertNull(AtomicFileStore.readJsonOrNull<AppSettings>(target))
    }

    @Test
    fun thinkingModeSerializer_migratesLegacyOffAndAutoValues() {
        val offJson = """{"schemaVersion":1,"generation":{"thinkingMode":"off","globalSystemPrompt":"KeepMe"}}"""
        val noneJson = """{"schemaVersion":1,"generation":{"thinkingMode":"none"}}"""
        val autoJson = """{"schemaVersion":1,"generation":{"thinkingMode":"auto","globalSystemPrompt":"KeepMe2"}}"""
        val minimalJson = """{"schemaVersion":1,"generation":{"thinkingMode":"minimal"}}"""
        val xhighJson = """{"schemaVersion":1,"generation":{"thinkingMode":"xhigh"}}"""
        val maxJson = """{"schemaVersion":1,"generation":{"thinkingMode":"max"}}"""
        val ultraJson = """{"schemaVersion":1,"generation":{"thinkingMode":"ultra"}}"""

        val fromOff = AppJson.decodeFromString(AppSettings.serializer(), offJson)
        assertEquals(ThinkingMode.NONE, fromOff.generation.thinkingMode)
        assertEquals("KeepMe", fromOff.generation.globalSystemPrompt)

        val fromNone = AppJson.decodeFromString(AppSettings.serializer(), noneJson)
        assertEquals(ThinkingMode.NONE, fromNone.generation.thinkingMode)

        val fromAuto = AppJson.decodeFromString(AppSettings.serializer(), autoJson)
        assertEquals(ThinkingMode.HIGH, fromAuto.generation.thinkingMode)
        assertEquals("KeepMe2", fromAuto.generation.globalSystemPrompt)

        val fromMinimal = AppJson.decodeFromString(AppSettings.serializer(), minimalJson)
        assertEquals(ThinkingMode.MINIMAL, fromMinimal.generation.thinkingMode)

        val fromXHigh = AppJson.decodeFromString(AppSettings.serializer(), xhighJson)
        assertEquals(ThinkingMode.XHIGH, fromXHigh.generation.thinkingMode)

        val fromMax = AppJson.decodeFromString(AppSettings.serializer(), maxJson)
        assertEquals(ThinkingMode.MAX, fromMax.generation.thinkingMode)

        val fromUltra = AppJson.decodeFromString(AppSettings.serializer(), ultraJson)
        assertEquals(ThinkingMode.MAX, fromUltra.generation.thinkingMode)
    }

    @Test
    fun blobStore_deduplicatesAndGarbageCollects() = runTest {
        val dir = subDir("blobs")
        val store = BlobStore(dir)

        val data1 = "Hello Gemini Blob".encodeToByteArray()
        val data2 = "Orphan Blob".encodeToByteArray()

        val e1 = store.putBlob(data1, "text/plain", "a.txt", extractedText = "Hello Gemini Blob")
        val e1Dup = store.putBlob(data1, "text/plain", "a-copy.txt")
        val e2 = store.putBlob(data2, "text/plain", "orphan.txt", extractedText = "Orphan Blob")

        assertEquals(e1.sha256, e1Dup.sha256)
        assertContentEquals(data1, store.readBytes(e1.sha256))
        assertEquals("Hello Gemini Blob", store.readExtractedText(e1.sha256))

        val removed = store.gcUnreferenced(setOf(e1.sha256))
        assertEquals(1, removed)
        assertTrue(store.hasBlob(e1.sha256))
        assertFalse(store.hasBlob(e2.sha256))
        assertNull(store.readExtractedText(e2.sha256))
    }

    @Test
    fun secretVault_storesRetrievesAndMasksKeys() = runTest {
        val vault = InMemorySecretVault()
        assertFalse(vault.hasSecret("k1"))

        vault.setSecret("k1", "AIzaSyD-1234567890-ABCD")
        assertTrue(vault.hasSecret("k1"))
        assertEquals("AIzaSyD-1234567890-ABCD", vault.getSecret("k1"))

        assertEquals("AIza••••ABCD", SecretVault.maskApiKey("AIzaSyD-1234567890-ABCD"))
        assertEquals("••••", SecretVault.maskApiKey("short"))
        assertEquals("", SecretVault.maskApiKey("   "))

        vault.deleteSecret("k1")
        assertFalse(vault.hasSecret("k1"))
        assertNull(vault.getSecret("k1"))
    }

    @Test
    fun localRepository_crudAndCrashRecoveryIndexRebuild() = runTest {
        val root = subDir("repo")
        val vault = InMemorySecretVault()
        val blobs = BlobStore(root)
        val repo = LocalRepository(root, vault, blobs)

        val provider = repo.saveProvider(
            ProviderConfig(
                id = "p1",
                name = "My Gemini",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                apiKeyRef = "ref_p1",
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "AIzaSyTestSecretKey9999"
        )
        assertTrue(provider.hasApiKey)
        assertEquals("AIza••••9999", provider.apiKeyPreview)
        assertEquals("AIzaSyTestSecretKey9999", vault.getSecret("ref_p1"))

        val conv = repo.createConversation(title = "Architecture Chat")
        val msg = Message(
            id = "m1",
            conversationId = conv.id,
            role = MessageRole.USER,
            versions = listOf(MessageVersion(id = "v1", content = "Explain atomic storage", createdAt = 10L, updatedAt = 10L)),
            createdAt = 10L
        )
        repo.saveConversation(conv.copy(messages = listOf(msg)))
        assertEquals(1, repo.listConversations().size)

        // Simulate crash corruption of conversations_index.json
        FileSystem.SYSTEM.write(root / "conversations_index.json") { writeUtf8("CORRUPT!!!") }
        val rebuilt = repo.listConversations()
        assertEquals(1, rebuilt.size)
        assertEquals("Architecture Chat", rebuilt.first().title)
    }

    @Test
    fun backupService_desktopSchemaV1RoundTripWithoutRawKeys() = runTest {
        val root1 = subDir("backup_src")
        val vault1 = InMemorySecretVault()
        val repo1 = LocalRepository(root1, vault1, BlobStore(root1))
        val backup1 = BackupService(repo1)

        repo1.saveSettings(
            AppSettings(generation = GenerationDefaults(globalSystemPrompt = "Desktop Sync Prompt"))
        )
        repo1.saveProvider(
            ProviderConfig(
                id = "p_sync",
                name = "OpenAI",
                protocol = ProviderProtocol.OPENAI_COMPATIBLE,
                baseUrl = "https://api.openai.com/v1",
                apiKeyRef = "ref_openai",
                createdAt = 1L,
                updatedAt = 1L
            ),
            rawApiKey = "sk-SUPER-SECRET-KEY-DO-NOT-EXPORT"
        )
        repo1.createConversation(title = "Synced Chat")
        repo1.createNotebook(title = "Synced Notebook")

        val json = backup1.exportJson()
        assertTrue(json.contains("\"schemaVersion\":1"))
        assertFalse(json.contains("sk-SUPER-SECRET-KEY-DO-NOT-EXPORT"))

        val root2 = subDir("backup_dst")
        val repo2 = LocalRepository(root2, InMemorySecretVault(), BlobStore(root2))
        val backup2 = BackupService(repo2)

        val result = backup2.importJson(json, BackupImportMode.REPLACE)
        assertEquals(1, result.providersImported)
        assertEquals(1, result.conversationsImported)
        assertEquals(1, result.notebooksImported)
        assertTrue(result.settingsRestored)
        assertEquals("Desktop Sync Prompt", repo2.getSettings().generation.globalSystemPrompt)
        assertFalse(repo2.getProvider("p_sync")!!.hasApiKey)
    }

    @Test
    fun searchEngine_coversAllFiveScopes() = runTest {
        val root = subDir("search")
        val blobs = BlobStore(root)
        val repo = LocalRepository(root, InMemorySecretVault(), blobs)
        val engine = SearchEngine(repo, blobs)

        val conv = repo.createConversation(title = "Nebula Discussion")
        repo.saveConversation(
            conv.copy(
                messages = listOf(
                    Message(
                        id = "m1",
                        conversationId = conv.id,
                        role = MessageRole.USER,
                        versions = listOf(
                            MessageVersion(
                                id = "v1",
                                content = "Tell me about Nebula physics",
                                createdAt = 1L,
                                updatedAt = 1L
                            )
                        ),
                        createdAt = 1L
                    )
                )
            )
        )

        val nb = repo.createNotebook(title = "Nebula Notebook")
        repo.addSource(
            notebookId = nb.id,
            source = NotebookSource(
                id = "src1",
                notebookId = nb.id,
                title = "Nebula Source",
                origin = NotebookSourceOrigin.TEXT,
                inlineText = "Nebula star formation details",
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        repo.createNote(
            notebookId = nb.id,
            title = "Nebula Note",
            content = "Key Nebula takeaway",
            origin = NotebookNoteOrigin.MANUAL
        )

        assertTrue(engine.search("Nebula", SearchScope.CONVERSATIONS).any { it.kind == SearchHitKind.CONVERSATION })
        assertTrue(engine.search("Nebula", SearchScope.MESSAGES).any { it.kind == SearchHitKind.MESSAGE })
        assertTrue(engine.search("Nebula", SearchScope.NOTEBOOKS).any { it.kind == SearchHitKind.NOTEBOOK })
        val snHits = engine.search("Nebula", SearchScope.SOURCES_NOTES)
        assertTrue(snHits.any { it.kind == SearchHitKind.SOURCE })
        assertTrue(snHits.any { it.kind == SearchHitKind.NOTE })

        val allHits = engine.search("Nebula", SearchScope.ALL)
        assertTrue(allHits.size >= 5)
    }
}
