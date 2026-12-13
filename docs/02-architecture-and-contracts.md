# Gemini Android (Clean-Room Edition) — 架构与契约 (Architecture & Contracts)

> **文档负责人**: `@android-tech-architect`  
> **项目根目录**: `C:\Users\lenovo\.gemini\antigravity\scratch\gemini-android`  
> **包名 (Application ID / Namespace)**: `com.geminidesktop.android`  
> **配套文档**: [00-master-plan.md](./00-master-plan.md) | [01-ui-ux-spec.md](./01-ui-ux-spec.md)  
> **规则**: 所有并行 Swarm Worker 必须严格遵守本文档定义的 Kotlin 领域模型、接口契约与文件所有权边界。

---

## 1. 系统架构总览

```mermaid
flowchart TB
    subgraph UI["Jetpack Compose UI Layer (Material 3 + Edge-to-Edge)"]
        Screens["Screens & Sheets\n(Drawer / HomeHero / Chat / Notebook 3-Tab / Files / Search / Settings)"]
        VMs["ViewModels (StateFlow)\n(AppUiViewModel, ChatViewModel, NotebookViewModel, SettingsViewModel)"]
        Screens <--> VMs
    end

    subgraph DI["Manual DI (AppContainer — Zero KSP/Hilt)"]
        Container["AppContainer (Singleton Graph)"]
    end

    subgraph Domain["Pure Kotlin Domain & Protocol Layer (JVM Testable)"]
        Models["@Serializable Domain Models (schemaVersion = 1)"]
        Proto["SseParser / UrlNormalizer / BranchResolver / ThinkTagParser / ContextBuilder"]
    end

    subgraph Data["Data, Storage, File Pipeline & Network Layer (Zero .so)"]
        Repo["LocalRepository (Mutex + Atomic JSON)"]
        Blob["BlobStore (SHA-256 Content-Addressed + manifest.json)"]
        Vault["SecretVault (Android Keystore AES-256-GCM / JVM Fallback)"]
        Backup["BackupService (schemaVersion = 1 Desktop Parity)"]
        Files["7-Format File Pipeline\n(PdfRenderer+PurePDF / Zip+XmlPullParser / CSV / Text / Bitmap / Media)"]
        Stream["StreamManager (Coroutine Job Registry)"]
        Gemini["GeminiClient + GeminiFilesApi (OkHttp SSE)"]
        OpenAI["OpenAiClient (OkHttp SSE + /v1/models)"]
    end

    VMs --> Container
    Container --> Repo
    Container --> Blob
    Container --> Vault
    Container --> Backup
    Container --> Files
    Container --> Stream
    Files --> Blob
    Stream --> Gemini
    Stream --> OpenAI
    Stream --> Vault
    Stream --> Repo
    Gemini --> Proto
    OpenAI --> Proto
    Stream --> Proto
```

### 核心架构不变量
1. **零 KSP / 零 KAPT / 零 Room / 零 `.so`**：纯 Kotlin + Jetpack Compose + 手动 `AppContainer` + 原子 JSON + Android Keystore，保证 100% 兼容 `Android16_16KB` 16KB 页大小且构建极速。
2. **与 `gemini-desktop` 100% `schemaVersion: 1` 互通**：所有 `@Serializable` 模型字段名、枚举 `@SerialName`、UTC 毫秒时间戳与 `gemini-desktop` 的 `src/shared/types/*` 完全一致。
3. **API Key 零明文落盘**：密钥由 Android Keystore AES-256-GCM 加密后存入 `secrets.enc.json`，UI 层只接触 `hasApiKey: Boolean` 与脱敏 `apiKeyPreview: String`。

---

## 2. 精确项目目录树 (`com.geminidesktop.android`)

```text
C:\Users\lenovo\.gemini\antigravity\scratch\gemini-android\
├── .gitignore
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   └── libs.versions.toml
├── docs/
│   ├── 00-master-plan.md
│   ├── 01-ui-ux-spec.md
│   ├── 02-architecture-and-contracts.md
│   └── 03-visual-audit-report.md
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/
        │   │   ├── values/
        │   │   │   ├── strings.xml
        │   │   │   └── themes.xml
        │   │   └── drawable/
        │   │       └── ic_launcher_foreground.xml
        │   └── java/com/geminidesktop/android/
        │       ├── GeminiApplication.kt
        │       ├── MainActivity.kt
        │       ├── di/
        │       │   └── AppContainer.kt
        │       ├── domain/
        │       │   ├── constants/
        │       │   │   └── Limits.kt
        │       │   ├── model/
        │       │   │   ├── Attachment.kt
        │       │   │   ├── Conversation.kt
        │       │   │   ├── Notebook.kt
        │       │   │   ├── Provider.kt
        │       │   │   ├── Settings.kt
        │       │   │   ├── Search.kt
        │       │   │   ├── StreamEvent.kt
        │       │   │   └── BackupArchive.kt
        │       │   └── protocol/
        │       │       ├── SseParser.kt
        │       │       ├── UrlNormalizer.kt
        │       │       ├── BranchResolver.kt
        │       │       ├── ThinkTagParser.kt
        │       │       └── ContextBuilder.kt
        │       ├── data/
        │       │   ├── storage/
        │       │   │   ├── AtomicFileOps.kt
        │       │   │   ├── SecretVault.kt
        │       │   │   ├── BlobStore.kt
        │       │   │   ├── LocalRepository.kt
        │       │   │   └── BackupService.kt
        │       │   ├── files/
        │       │   │   ├── MimeRegistry.kt
        │       │   │   ├── FileIngestionService.kt
        │       │   │   └── parsers/
        │       │   │       ├── PdfParser.kt
        │       │   │       ├── OfficeXmlParser.kt      # DOCX / XLSX / PPTX
        │       │   │       ├── ZipParser.kt            # Safe zip-bomb guarded
        │       │   │       ├── CsvParser.kt            # CSV / TSV -> Markdown table
        │       │   │       ├── TextParser.kt           # 40+ code/text UTF-8/UTF-16/GBK
        │       │   │       ├── ImageProcessor.kt       # EXIF + Thumbnail
        │       │   │       └── MediaInspector.kt       # Audio / Video metadata
        │       │   └── api/
        │       │       ├── GeminiFilesApi.kt
        │       │       ├── GeminiClient.kt
        │       │       ├── OpenAiClient.kt
        │       │       ├── StreamManager.kt
        │       │       └── TitleGenerator.kt
        │       └── ui/
        │           ├── GeminiAppRoot.kt
        │           ├── theme/
        │           │   ├── Color.kt
        │           │   ├── Type.kt
        │           │   └── Theme.kt
        │           ├── viewmodel/
        │           │   ├── AppUiViewModel.kt
        │           │   ├── ChatViewModel.kt
        │           │   ├── NotebookViewModel.kt
        │           │   └── SettingsViewModel.kt
        │           ├── components/
        │           │   ├── GeminiStar.kt
        │           │   ├── ConfirmDialog.kt
        │           │   └── ErrorBanner.kt
        │           ├── drawer/
        │           │   ├── AppDrawer.kt
        │           │   ├── DrawerHeader.kt
        │           │   ├── NotebookListSection.kt
        │           │   ├── ChatHistorySection.kt
        │           │   └── ChatFilterSheet.kt
        │           ├── chat/
        │           │   ├── HomeHero.kt
        │           │   ├── ComposerBar.kt
        │           │   ├── ModelSelectorSheet.kt
        │           │   ├── AttachmentChipRow.kt
        │           │   ├── ChatScreen.kt
        │           │   ├── MessageList.kt
        │           │   ├── UserBubble.kt
        │           │   ├── AssistantBubble.kt
        │           │   ├── ThinkingAccordion.kt
        │           │   └── MessageActionBar.kt
        │           ├── markdown/
        │           │   ├── MarkdownRenderer.kt
        │           │   └── CodeBlockCard.kt
        │           ├── files/
        │           │   ├── AttachBottomSheet.kt
        │           │   ├── PasteSnippetDialog.kt
        │           │   ├── FilePreviewDialog.kt
        │           │   └── FileTypeBadge.kt
        │           ├── notebook/
        │           │   ├── NotebookScreen.kt
        │           │   ├── NotebookTopBar.kt
        │           │   ├── NotebookInstructionsSheet.kt
        │           │   ├── NotebookChatTab.kt
        │           │   ├── SourcesTab.kt
        │           │   ├── AddTextSourceDialog.kt
        │           │   ├── NotesTab.kt
        │           │   ├── NoteEditorSheet.kt
        │           │   ├── SaveToNotebookSheet.kt
        │           │   └── CreateNotebookDialog.kt
        │           ├── search/
        │           │   └── SearchScreen.kt
        │           └── settings/
        │               ├── SettingsScreen.kt
        │               ├── ProvidersSection.kt
        │               ├── ProviderEditorSheet.kt
        │               ├── AppearanceSection.kt
        │               ├── GenerationSection.kt
        │               └── DataStorageSection.kt
        └── test/java/com/geminidesktop/android/
            ├── protocol/
            │   ├── SseAndThinkParserTest.kt
            │   ├── BranchResolverTest.kt
            │   └── ContextBuilderTest.kt
            ├── storage/
            │   └── StorageAndBackupTest.kt
            ├── files/
            │   └── FileParsersTest.kt
            └── api/
                ├── GeminiClientTest.kt
                └── OpenAiClientTest.kt
```

---

## 3. `gradle/libs.versions.toml` 精确锁定规范

```toml
[versions]
agp = "8.13.2"
kotlin = "2.4.21"
composeBom = "2026.12.00"
coreKtx = "1.19.1"
activityCompose = "1.13.0"
lifecycle = "2.10.0"
materialIconsExtended = "1.7.8"
coroutines = "1.9.0"
okhttp = "4.12.0"
kotlinxSerializationJson = "1.8.1"
junit = "4.13.2"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }

androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-compose-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended", version.ref = "materialIconsExtended" }

kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "coroutines" }
kotlinx-serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "kotlinxSerializationJson" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
junit = { group = "junit", name = "junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

---

## 4. 完整 Kotlin `@Serializable` 领域模型（100% 兼容 Desktop `schemaVersion: 1`）

> 所有 JSON 编解码统一使用 `Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }`，确保向前/向后及跨平台兼容。

### 4.1 `Attachment.kt`
```kotlin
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
```

### 4.2 `Conversation.kt`
```kotlin
package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MessageRole {
    @SerialName("user") USER,
    @SerialName("assistant") ASSISTANT,
    @SerialName("system") SYSTEM
}

@Serializable
enum class MessageStatus {
    @SerialName("streaming") STREAMING,
    @SerialName("completed") COMPLETED,
    @SerialName("aborted") ABORTED,
    @SerialName("error") ERROR
}

@Serializable
data class TokenUsage(
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val thinkingTokens: Int? = null,
    val totalTokens: Int? = null
)

@Serializable
data class MessageVersion(
    val id: String,
    val content: String,
    val thinkingContent: String? = null,
    val thinkingDurationMs: Long? = null,
    val responseDurationMs: Long? = null,
    val thoughtSignature: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val providerId: String? = null,
    val modelId: String? = null,
    val status: MessageStatus = MessageStatus.COMPLETED,
    val errorMessage: String? = null,
    val usage: TokenUsage? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class Message(
    val id: String,
    val conversationId: String,
    val parentMessageId: String? = null,
    val parentVersionId: String? = null,
    val role: MessageRole,
    val versions: List<MessageVersion>,
    val activeVersionIndex: Int = 0,
    val createdAt: Long
)

@Serializable
data class ConversationSummary(
    val id: String,
    val title: String,
    val pinned: Boolean = false,
    val notebookId: String? = null,
    val providerId: String? = null,
    val modelId: String? = null,
    val messageCount: Int = 0,
    val hasAttachments: Boolean = false,
    val lastMessagePreview: String = "",
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class Conversation(
    val schemaVersion: Int = 1,
    val id: String,
    val title: String,
    val pinned: Boolean = false,
    val notebookId: String? = null,
    val providerId: String? = null,
    val modelId: String? = null,
    val messageCount: Int = 0,
    val hasAttachments: Boolean = false,
    val lastMessagePreview: String = "",
    val systemPromptOverride: String? = null,
    val messages: List<Message> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
)
```

### 4.3 `Notebook.kt`
```kotlin
package com.geminidesktop.android.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class NotebookSourceOrigin {
    @SerialName("file") FILE,
    @SerialName("text") TEXT,
    @SerialName("note") NOTE
}

@Serializable
enum class NotebookInstructionPreset {
    @SerialName("default") DEFAULT,
    @SerialName("tutor") TUTOR,
    @SerialName("reviewer") REVIEWER,
    @SerialName("custom") CUSTOM
}

@Serializable
enum class NotebookNoteOrigin {
    @SerialName("manual") MANUAL,
    @SerialName("ai-reply") AI_REPLY
}

@Serializable
data class SourceMessageRef(
    val conversationId: String,
    val messageId: String,
    val versionId: String
)

@Serializable
data class NotebookSource(
    val id: String,
    val notebookId: String,
    val origin: NotebookSourceOrigin,
    val title: String,
    val enabled: Boolean = true,
    val parseStatus: AttachmentExtractionStatus = AttachmentExtractionStatus.READY,
    val attachment: Attachment? = null,
    val inlineText: String? = null,
    val promotedFromNoteId: String? = null,
    val charCount: Int = 0,
    val estimatedTokens: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class NotebookNote(
    val id: String,
    val notebookId: String,
    val title: String,
    val content: String,
    val origin: NotebookNoteOrigin = NotebookNoteOrigin.MANUAL,
    val sourceMessageRef: SourceMessageRef? = null,
    val promotedSourceId: String? = null,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class NotebookSummary(
    val id: String,
    val title: String,
    val icon: String = "book-open",
    val color: String? = null,
    val sourceCount: Int = 0,
    val enabledSourceCount: Int = 0,
    val noteCount: Int = 0,
    val conversationCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)

@Serializable
data class Notebook(
    val schemaVersion: Int = 1,
    val id: String,
    val title: String,
    val icon: String = "book-open",
    val color: String? = null,
    val description: String = "",
    val instructionPreset: NotebookInstructionPreset = NotebookInstructionPreset.DEFAULT,
    val instructions: String = "",
    val strictGrounding: Boolean = false,
    val defaultProviderId: String? = null,
    val defaultModelId: String? = null,
    val sources: List<NotebookSource> = emptyList(),
    val notes: List<NotebookNote> = emptyList(),
    val conversationIds: List<String> = emptyList(),
    val sourceCount: Int = 0,
    val enabledSourceCount: Int = 0,
    val noteCount: Int = 0,
    val conversationCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)
```

### 4.4 `Provider.kt`, `Settings.kt`, `Search.kt`, `StreamEvent.kt` & `BackupArchive.kt`
```kotlin
// Provider.kt
@Serializable
enum class ProviderProtocol {
    @SerialName("gemini-native") GEMINI_NATIVE,
    @SerialName("openai-compatible") OPENAI_COMPATIBLE
}

@Serializable
enum class ThinkingMode {
    @SerialName("off") OFF,
    @SerialName("auto") AUTO,
    @SerialName("low") LOW,
    @SerialName("medium") MEDIUM,
    @SerialName("high") HIGH
}

@Serializable
data class ModelCapabilities(
    val vision: Boolean = false,
    val pdfNative: Boolean = false,
    val audioNative: Boolean = false,
    val videoNative: Boolean = false,
    val thinking: Boolean = false,
    val maxContextTokens: Int? = null,
    val maxOutputTokens: Int? = null
)

@Serializable
data class ModelConfig(
    val id: String,
    val displayName: String,
    val providerId: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
    val capabilities: ModelCapabilities = ModelCapabilities(),
    val defaultThinkingMode: ThinkingMode? = null
)

@Serializable
data class ProviderConfig(
    val id: String,
    val name: String,
    val protocol: ProviderProtocol,
    val baseUrl: String,
    val enabled: Boolean = true,
    val apiKeyRef: String,
    val hasApiKey: Boolean = false,
    val apiKeyPreview: String = "",
    val customHeaders: Map<String, String>? = null,
    val models: List<ModelConfig> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
)

// Settings.kt
@Serializable enum class ThemeMode { @SerialName("light") LIGHT, @SerialName("dark") DARK, @SerialName("system") SYSTEM }
@Serializable enum class FontSizeScale { @SerialName("sm") SM, @SerialName("md") MD, @SerialName("lg") LG }
@Serializable enum class GlowIntensity { @SerialName("standard") STANDARD, @SerialName("soft") SOFT, @SerialName("off") OFF }
@Serializable enum class SidebarFilterScope { @SerialName("all") ALL, @SerialName("pinned") PINNED, @SerialName("with-files") WITH_FILES, @SerialName("standalone") STANDALONE }

@Serializable
data class UserProfile(
    val displayName: String = "Gemini 用户",
    val badgeText: String = "Gemini API",
    val avatarDataUrl: String? = null
)

@Serializable
data class GenerationDefaults(
    val temperature: Double = 0.7,
    val topP: Double = 0.95,
    val maxOutputTokens: Int? = 8192,
    val thinkingMode: ThinkingMode = ThinkingMode.AUTO,
    val globalSystemPrompt: String = "",
    val autoGenerateTitle: Boolean = true,
    val sendOnEnter: Boolean = true
)

@Serializable
data class AppSettings(
    val schemaVersion: Int = 1,
    val theme: ThemeMode = ThemeMode.LIGHT,
    val fontSize: FontSizeScale = FontSizeScale.MD,
    val glowIntensity: GlowIntensity = GlowIntensity.STANDARD,
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val profile: UserProfile = UserProfile(),
    val generation: GenerationDefaults = GenerationDefaults()
)

// BackupArchive.kt (100% Desktop Parity)
@Serializable
data class WorkspaceBackupArchive(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val settings: AppSettings,
    val providers: List<ProviderConfig>, // apiKeyRef 保留，不含明文 Key
    val conversations: List<Conversation>,
    val notebooks: List<Notebook>
)
```

---

## 5. 核心子系统契约

### 5.1 `SecretVault`（Android Keystore AES-256-GCM + JVM 测试回退）
- **接口**:
  ```kotlin
  interface SecretVault {
      suspend fun setSecret(keyRef: String, plaintext: String)
      suspend fun getSecret(keyRef: String): String?
      suspend fun deleteSecret(keyRef: String)
      suspend fun hasSecret(keyRef: String): Boolean
      fun maskPreview(plaintext: String): String // e.g. "AIza••••9xQp"
  }
  ```
- **Android 实现 (`AndroidKeystoreSecretVault`)**：使用 `KeyStore.getInstance("AndroidKeyStore")`，别名 `gemini_android_vault_master_v1`，算法 `AES/GCM/NoPadding`（256-bit，12 字节随机 IV + 128-bit 认证标签），密文以 Base64 存入 `filesDir/secrets.enc.json`（原子写入）。
- **JVM 测试实现 (`InMemorySecretVault`)**：供单元测试使用，零 Android 框架依赖。

### 5.2 原子 JSON `LocalRepository` 与 SHA-256 `BlobStore`
- **磁盘布局 (`context.filesDir/gemini_data/`)**：
  - `settings.json`、`providers.json`、`index.json`（轻量摘要索引，冷启动 < 15ms）
  - `conversations/<id>.json`、`notebooks/<id>.json`
  - `blobs/raw/<sha256>`、`blobs/text/<sha256>.txt`、`blobs/thumb/<sha256>.jpg`、`blobs/manifest.json`
- **并发与崩溃安全**：`LocalRepository` 使用 `Mutex` 串行化写入，`AtomicFileOps.writeTextAtomic(file, content)` 执行 `write to .tmp` -> `fd.sync()` -> `renameTo`。
- **笔记本-对话原子联动**：创建/删除/移动笔记本对话时，在同一 `Mutex` 临界区内同步更新 `Notebook.conversationIds` 与 `Conversation.notebookId`。

### 5.3 纯 Kotlin 7 格式文件解析管线 (`data/files/`)
| 格式分类 | 扩展名 | 纯 Kotlin / Android 原生实现 |
| :--- | :--- | :--- |
| **1. PDF** | `pdf` | Android 原生 `android.graphics.pdf.PdfRenderer` 渲染首页缩略图 + 页数；纯 Kotlin PDF 流解析器（`Inflater` 解压 `FlateDecode` 流，提取 `BT..ET` 内 `Tj/TJ` 文本）；Gemini Native 优先直传二进制/Files API |
| **2. Office / ZIP** | `docx`, `xlsx`, `pptx`, `zip` | `java.util.zip.ZipInputStream` + `org.xmlpull.v1.XmlPullParser`：`docx` 解析 `word/document.xml`；`xlsx` 解析 `xl/sharedStrings.xml` + `xl/worksheets/sheet*.xml` 转为 Markdown 表格；`pptx` 解析 `ppt/slides/slide*.xml` + 备注；`zip` 设防炸弹上限（20MB / 500 条目） |
| **3. CSV / TSV** | `csv`, `tsv` | 纯 Kotlin RFC 4180 解析器，转 Markdown 表格（上限 500 行预览 + 完整提取截断保护） |
| **4. 40+ 代码与文本** | `kt`, `java`, `ts`, `tsx`, `js`, `py`, `go`, `rs`, `c`, `cpp`, `h`, `cs`, `json`, `yaml`, `toml`, `xml`, `html`, `css`, `md`, `sql`, `sh`, `gradle`, `txt` 等 | BOM 检测 + UTF-8 严格校验 + UTF-16/GBK (`Charset.forName("GBK")`) 回退 + 空字节二进制嗅探 |
| **5. 图片** | `png`, `jpg`, `jpeg`, `webp`, `gif`, `bmp` | `BitmapFactory` `inJustDecodeBounds` + `inSampleSize` 降采样生成 `320px` JPEG 缩略图 + 宽高元数据 |
| **6. 音频** | `mp3`, `wav`, `ogg`, `m4a`, `flac`, `aac` | `MediaMetadataRetriever` 提取时长；支持 Gemini Native 内联（<=15MB）或 Resumable Files API |
| **7. 视频** | `mp4`, `webm`, `mov`, `mkv` | `MediaMetadataRetriever` 提取时长/分辨率/首帧缩略图；支持 Gemini Native Files API 上传 |

### 5.4 双协议 OkHttp SSE 客户端与 `StreamManager`
- **`GeminiClient`**：
  - `POST {baseUrl}/v1beta/models/{model}:streamGenerateContent?alt=sse`（Header `x-goog-api-key`）
  - 支持 `thinkingConfig`（`includeThoughts = true` + 预算映射）、`thoughtSignature` 透传、内联 `inlineData` 与 `GeminiFilesApi`（47 小时 TTL 缓存 `fileData`）。
- **`OpenAiClient`**：
  - `POST {baseUrl}/v1/chat/completions`（Header `Authorization: Bearer {key}`，`stream = true`）
  - `GET {baseUrl}/v1/models` 模型发现与连通性测试
  - 双轨思考解析：原生 `delta.reasoning_content` + 流式 `ThinkTagParser` 状态机（跨 chunk 精确拆分 `<think>...</think>` 与 `<thinking>...</thinking>`）。
- **`StreamManager`**：
  - 维护 `ConcurrentHashMap<String, Job>`，通过 `Flow<StreamChunkEvent>` 向 `ChatViewModel` 推送 `Start` / `Status` / `ThinkingDelta` / `TextDelta` / `Usage` / `Done` / `Error`，支持随时 `cancel(requestId)` 立即中断 OkHttp Call 并落盘已生成内容（状态标为 `ABORTED`）。

### 5.5 ViewModel `StateFlow` 契约
| ViewModel | 核心 `StateFlow` 状态 | 主要动作 |
| :--- | :--- | :--- |
| **`AppUiViewModel`** | `activeRoute` (`Chat` / `Notebook(id)` / `Settings` / `Search`), `drawerOpen`, `themeMode`, `fontSize`, `glowIntensity`, `conversations`, `notebooks`, `chatFilter` | 切换对话/笔记本、新建/置顶/重命名/删除、筛选 |
| **`ChatViewModel`** | `activeConversation`, `activeBranchMessages`, `composerText`, `pendingAttachments`, `streamingState` (`isStreaming`, `thinkingBuffer`, `textBuffer`, `phase`), `activeProviderId`, `activeModelId` | 发送消息、停止生成、编辑重发（分支）、重新生成（分支）、切换版本 `< i / n >`、添加/移除附件、保存 AI 回复到笔记 |
| **`NotebookViewModel`** | `notebook`, `selectedTab` (`SOURCES`/`CHAT`/`NOTES`), `activeConversationId`, `editingNote` | 勾选/全选来源、添加文件/文本来源、编辑指令与 `strictGrounding`、新建/编辑笔记、**`promoteNoteToSource`** |
| **`SettingsViewModel`** | `settings`, `providers`, `storageStats`, `connectionTestState` | 增删改 Provider（Key 写入 `SecretVault`）、测试连接、拉取模型、修改主题与生成参数、导出/导入 `schemaVersion: 1` JSON 备份 |

---

## 6. Phases 1–6 文件所有权锁定表 (Per-File Ownership Lock)

> **并发红线**：同一阶段内的并行 Worker 绝不修改彼此拥有的文件；跨阶段集成由指定的 `integrator` 或 `phase-verifier` 统一收敛。

| 阶段 | 角色 | 独占文件所有权 |
| :--- | :--- | :--- |
| **P1.1** | `android-infra` | `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/*` |
| **P1.2** | `domain-contracts` | `domain/constants/*`, `domain/model/*`, `domain/protocol/*` |
| **P1.3** | `ui-foundation` | `ui/theme/*`, `ui/components/GeminiStar.kt`, `di/AppContainer.kt`, `GeminiApplication.kt`, `MainActivity.kt` |
| **P2.1** | `storage-engineer` | `data/storage/*`, `test/.../storage/*` |
| **P2.2** | `file-pipeline-engineer` | `data/files/*`, `test/.../files/*` |
| **P2.3** | `gemini-api-engineer` | `data/api/GeminiFilesApi.kt`, `data/api/GeminiClient.kt`, `test/.../api/GeminiClientTest.kt` |
| **P2.4** | `openai-api-engineer` | `data/api/OpenAiClient.kt`, `data/api/StreamManager.kt`, `data/api/TitleGenerator.kt`, `test/.../api/OpenAiClientTest.kt` |
| **P3.1** | `drawer-engineer` | `ui/drawer/*` |
| **P3.2** | `composer-engineer` | `ui/chat/HomeHero.kt`, `ComposerBar.kt`, `ModelSelectorSheet.kt`, `AttachmentChipRow.kt` |
| **P3.3** | `chat-ui-engineer` | `ui/chat/ChatScreen.kt`, `MessageList.kt`, `UserBubble.kt`, `AssistantBubble.kt`, `ThinkingAccordion.kt`, `MessageActionBar.kt`, `ui/markdown/*` |
| **P3.4** | `chat-integrator` | `ui/viewmodel/AppUiViewModel.kt`, `ChatViewModel.kt`, `ui/GeminiAppRoot.kt` |
| **P4.1** | `notebook-core-engineer` | `ui/viewmodel/NotebookViewModel.kt`, `ui/notebook/NotebookScreen.kt`, `NotebookTopBar.kt`, `NotebookInstructionsSheet.kt`, `NotebookChatTab.kt`, `CreateNotebookDialog.kt` |
| **P4.2** | `notebook-panels-engineer` | `ui/notebook/SourcesTab.kt`, `AddTextSourceDialog.kt`, `NotesTab.kt`, `NoteEditorSheet.kt`, `SaveToNotebookSheet.kt` |
| **P4.3** | `file-ux-engineer` | `ui/files/*` |
| **P5.1** | `search-resilience-engineer` | `ui/search/*`, `ui/components/ConfirmDialog.kt`, `ErrorBanner.kt` |
| **P5.2** | `settings-engineer` | `ui/viewmodel/SettingsViewModel.kt`, `ui/settings/*` |
| **P5.3** | `polish-engineer` | `ui/GeminiAppRoot.kt`（最终收敛）, `ui/theme/*`（微调） |
| **P6.1–6.3** | `qa-unit-engineer` / `visual-auditor` / `release-engineer` | `test/**/*`, `docs/03-visual-audit-report.md`, 签名 Release APK 构建与校验 |
