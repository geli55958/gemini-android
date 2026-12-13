# Gemini Android (Clean-Room Edition) — 主项目规划 (Master Project Plan)

> **文档负责人**: `@android-tech-architect`  
> **项目根目录**: `C:\Users\lenovo\.gemini\antigravity\scratch\gemini-android`  
> **目标平台**: Android 8.0+ (`minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`, 100% 兼容 16KB 页大小 `Android16_16KB`)  
> **桌面端数据互通**: 100% 兼容 `gemini-desktop` 的 `schemaVersion: 1` JSON 备份导入/导出格式  
> **UI/UX 规范基准**: [docs/01-ui-ux-spec.md](./01-ui-ux-spec.md)  
> **架构与契约基准**: [docs/02-architecture-and-contracts.md](./02-architecture-and-contracts.md)

---

## 1. 项目愿景与洁净室工程原则

### 1.1 项目愿景
构建一款**原生流畅、视觉忠实、本地优先的 Android AI 对话与知识笔记本应用**，复刻 2026 Gemini 应用的极简美学与交互体验，直连用户自主配置的 **Gemini Native API（支持自定义 Base URL）** 与 **OpenAI-Compatible API**，并与 Windows 桌面端 `gemini-desktop` 实现 `schemaVersion: 1` 工作区数据的无损互通。

### 1.2 洁净室工程铁律 (Clean-Room & Architecture Invariants)
1. **100% 原创洁净室实现**：严禁反编译、提取或复制任何 Google 官方 APK 资源、图标、字体或代码。所有 4 角渐变星标（Compose `Canvas`）、Material 3 色彩令牌、组件与协议客户端均从零手写。
2. **本地优先与零账号锁定**：无 Google OAuth、无遥测、无强制云同步。所有对话、笔记本、附件与加密 API Key 均存储在应用私有目录（`context.filesDir`）与 Android Keystore 中。
3. **零 KSP / 零 KAPT / 零 Room / 零原生 `.so` 库**：
   - 采用 **Pure Kotlin + Jetpack Compose + 手动依赖注入 (`AppContainer`) + 原子 JSON (`LocalRepository`) + SHA-256 内容寻址 (`BlobStore`) + Android Keystore AES-256-GCM (`SecretVault`)**。
   - 彻底消除注解处理器编译耗时，保证极速增量构建，并从根源确保 **100% 16KB Page Size 安全**（在 `Android16_16KB` 模拟器与 Android 15/16 真机上零 `.so` 对齐风险）。
4. **桌面端 `schemaVersion: 1` 零损互通**：Kotlin `@Serializable` 领域模型字段名、枚举序列化值、时间戳（UTC Unix ms）及备份结构与 `gemini-desktop` 保持 100% 对齐。

---

## 2. 已验证的本地 Android 工具链与锁定版本

> **硬性规则**：所有 Gradle 配置与 `gradle/libs.versions.toml` 必须严格锁定以下本地已缓存版本，严禁随意升级或引入未缓存的重型依赖。

### 2.1 本地环境清单
| 组件 | 已验证路径 / 配置 | 架构约束 |
| :--- | :--- | :--- |
| **JDK** | `JAVA_HOME = C:\Java\jdk21` (OpenJDK 21.0.13.1 LTS) | `compileOptions` & `kotlinOptions` 统一设为 Java 17 / 21 兼容字节码 |
| **Android SDK** | `ANDROID_HOME = C:\Android\Sdk` | `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26`, `build-tools/36.1.0` |
| **Android 模拟器** | AVD `Android16_16KB` | 16KB 页大小镜像；用于 Phase 6 8 截图视觉审计与端到端冒烟验证 |
| **Gradle** | `GRADLE_HOME = C:\Gradle\gradle-8.14.8` | 已配置阿里云 Maven 镜像（`~/.gradle/init.d/mirrors.init.gradle`） |

### 2.2 锁定依赖版本 (`libs.versions.toml`)
| 类别 | 依赖 / 插件 | 锁定版本 | 用途 |
| :--- | :--- | :--- | :--- |
| **构建插件** | Android Gradle Plugin (`agp`) | `8.13.2` | Android 应用构建与签名打包 |
| **语言与序列化** | Kotlin (`kotlin`) + `kotlin-compose` + `kotlin-serialization` | `2.4.21` | Pure Kotlin + Compose Compiler + 编译期 JSON 序列化 |
| **UI 框架** | Jetpack Compose BOM (`composeBom`) | `2026.12.00` | Material 3, Foundation, UI, Graphics, Tooling |
| **图标** | `material-icons-extended` | `1.7.8` | 完整 Material Rounded/Outlined 矢量图标集 |
| **AndroidX 核心** | `core-ktx` / `activity-compose` / `lifecycle` | `1.19.1` / `1.13.0` / `2.10.0` | Edge-to-Edge、SAF 文件选择、ViewModel + `StateFlow` |
| **异步与网络** | `kotlinx-coroutines-android` / `okhttp` | `1.9.0` / `4.12.0` | 结构化并发、SSE 流式读取、Resumable Files API |
| **JSON** | `kotlinx-serialization-json` | `1.8.1` | 零反射、高性能 `schemaVersion: 1` 持久化与协议编解码 |
| **单元测试** | `junit` | `4.13.2` | JVM 本地单元测试（存储、7 格式解析、SSE、分支解析、上下文构建） |

---

## 3. 严格范围矩阵 (Scope Matrix)

### 3.1 四大核心支柱（必须完整交付）
| 支柱 | 核心能力明细 |
| :--- | :--- |
| **1. 对话 (Chat)** | • **侧滑抽屉 (`ModalNavigationDrawer`)**：顶部 `Gemini` 4 色星标 + 搜索图标、`发起新对话` 胶囊、`笔记本` 列表、`全部` 历史对话列表 + 筛选器（`全部`/`已置顶`/`含附件`/`独立对话`）、底部本地个人资料与设置入口<br>• **首页空态 (Home Hero)**：居中柔和天蓝径向环境光晕（浅色 `#C5E3FB` -> `#F7F8FA`；深色午夜蓝 -> `#131314`）、`需要我为你做些什么？`、悬浮圆角输入框（`问问 Gemini`、`+` 附件、模型选择胶囊、发送/停止按钮）<br>• **实时流式对话**：用户气泡、带旋转/脉动 4 角星标的 AI 回复、可折叠 `思考过程` 面板、Markdown 富文本（标题/列表/引用/表格/粗斜体/行内代码/代码块一键复制/基础 LaTeX 公式友好渲染）、消息操作栏（复制、重新生成、编辑并产生非破坏性分支 `< 1 / N >`、保存到笔记）、智能自动滚动与回到底部悬浮胶囊<br>• **主题系统**：浅色（默认）、深色、跟随系统，支持字号缩放（小/中/大）与光晕强度调节 |
| **2. 7 类多格式文件输入 (Multi-Format File Input)** | • 通过 Android SAF (`ActivityResultContracts.OpenMultipleDocuments` / `PickVisualMedia`) 与剪贴板长文本粘贴接入<br>• **纯 Kotlin 7 格式解析管线（零原生 `.so`）**：<br>  1) **PDF**：Android 原生 `PdfRenderer` 渲染首页缩略图 + 纯 Kotlin PDF 流/文本提取器（支持 Gemini 原生二进制直传或 Files API）<br>  2) **Office / ZIP**：`ZipInputStream` + `XmlPullParser` 解析 `DOCX` / `XLSX`（转为 Markdown 表格）/ `PPTX`（幻灯片+备注）/ 安全防炸弹 `ZIP`<br>  3) **CSV / TSV**：RFC 4180 纯 Kotlin 解析转 Markdown 表格<br>  4) **40+ 代码与文本**：UTF-8 / UTF-16 / GBK 自动编码探测与二进制嗅探<br>  5) **图片**：`BitmapFactory` + `ExifInterface` 旋转校正与缩略图生成<br>  6) **音频** & 7) **视频**：元信息提取 + Gemini Native 内联/Files API 上传<br>• 输入框上方附件预览条（缩略图、分类徽章、解析状态、移除按钮）+ 点击全屏/弹窗预览器（缩放图片、文档提取文本阅读与复制） |
| **3. 笔记本 (Notebooks)** | • 抽屉内 `笔记本` 分区 + 新建/重命名/删除笔记本<br>• **移动端 3-Tab 笔记本工作区**（顶部返回、图标/标题、指令配置模态框含 4 预设与 `strictGrounding` 开关、底部/顶部 `来源` / `对话` / `笔记` 三标签切换）：<br>  - **来源 (Sources)**：添加文件或粘贴文本来源、全选与单选复选框、实时生效来源计数与 Token 估算条、点击预览<br>  - **对话 (Scoped Chat)**：支持同一笔记本下多条独立对话切换、生效来源上下文提示条、可点击 `[来源N]` 引用、AI 回复一键`保存到笔记`<br>  - **笔记 (Notes)**：笔记列表（`AI 保存` / `手动笔记` / `已转为来源` 徽章）、Markdown 编辑器自动保存、**`↗ 转为来源`**（及同步更新到来源） |
| **4. 直连 API 与设置 (Direct API & Settings)** | • **双协议直连引擎**：Gemini Native REST API（自定义 Base URL、`streamGenerateContent` SSE、`thinkingConfig`、Resumable Files API）+ 1..N 个 OpenAI-Compatible API（自定义 Base URL、`/v1/chat/completions` SSE、`reasoning_content` + `<think>` 双轨解析、`/v1/models` 模型发现）<br>• **Android Keystore AES-256-GCM 加密库**：API Key 永不明文落盘，UI 仅展示脱敏预览（如 `AIza••••9xQp`）<br>• **完整设置页面**：API 与模型管理（测试连接、拉取模型、能力配置）、外观与主题、个人资料与常规、生成参数（Temperature / Top-P / MaxTokens / ThinkingMode / 全局系统提示词）、数据与存储（空间统计、清理缓存、**与 `gemini-desktop` 互通的 `schemaVersion: 1` JSON 导入/导出**） |

### 3.2 严格排除项（零容忍范围红线）
以下功能**严禁**出现在 UI、路由、资源或代码中：
| 排除项 | 强制红线规则 |
| :--- | :--- |
| **任务模式 (`对话 \| 任务`)** | 禁止任何模式切换胶囊或 Agent 任务调度运行时 |
| **库 (`Library`)** | 禁止侧边栏 `库` 入口、图标或媒体画廊页面 |
| **已安排 (`Scheduled`)** | 禁止侧边栏 `已安排` 入口或定时任务/WorkManager 调度器 |
| **学生 (`Student`)** | 禁止侧边栏 `学生` 入口或教育模式 |
| **更多 (`More`)** | 禁止侧边栏 `更多` 折叠入口 |
| **共享屏幕 (`Share Screen`)** | 禁止输入框工具栏共享屏幕按钮及 `MediaProjection` API |
| **Google Workspace / OAuth** | 禁止 Google Drive / Docs / Gmail / Calendar / OAuth 登录 |
| **KSP / KAPT / Room / 原生 `.so`** | 禁止引入任何注解处理器、SQLite C++ 绑定或第三方 `.so` 库 |

---

## 4. 分阶段实施路线图 (Phases 0–6) 与并发分工

```mermaid
flowchart LR
    P0["Phase 0\n规范与架构"] --> P1["Phase 1\n工程骨架与领域模型"]
    P1 --> P2["Phase 2\n存储/7格式解析/双API"]
    P1 --> P3["Phase 3\n主题/抽屉/核心对话UI"]
    P2 --> P3
    P2 --> P4["Phase 4\n笔记本工作区与文件UX"]
    P3 --> P4
    P4 --> P5["Phase 5\n全局搜索/设置/备份互通"]
    P5 --> P6["Phase 6\nJVM单测/16KB视觉审计/签名APK"]
```

### Phase 0: 规范与架构冻结
| 任务 ID | 任务内容 | 角色 | 交付物 |
| :--- | :--- | :--- | :--- |
| **P0.1** | Android 端 UI/UX 视觉与交互规范 | `android-ui-researcher` | `docs/01-ui-ux-spec.md` |
| **P0.2** | 主项目规划与架构契约（本套文档） | `android-tech-architect` | `docs/00-master-plan.md`, `docs/02-architecture-and-contracts.md` |
| **P0.3** | 跨文档一致性与范围红线审计 | `plan-verifier` | 只读审计通过，签发 Phase 1 启动许可 |

### Phase 1: Gradle 骨架、纯净领域模型与核心协议原语
| 任务 ID | 任务内容 | 角色 | 交付物 | 依赖 |
| :--- | :--- | :--- | :--- | :--- |
| **P1.1** | Gradle 工程骨架、`libs.versions.toml`、`AndroidManifest.xml`、应用图标与资源 | `android-infra` | `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `res/*` | P0.3 |
| **P1.2** | `@Serializable` 领域模型（`schemaVersion: 1`）、常量与纯 Kotlin 协议原语 | `domain-contracts` | `domain/model/*`, `domain/constants/Limits.kt`, `domain/protocol/SseParser.kt`, `UrlNormalizer.kt`, `BranchResolver.kt`, `ThinkTagParser.kt`, `ContextBuilder.kt` | P1.1 |
| **P1.3** | Compose 主题令牌、4 色星标、`AppContainer` 骨架与 `MainActivity` | `ui-foundation` | `ui/theme/*`, `ui/components/GeminiStar.kt`, `di/AppContainer.kt`, `GeminiApplication.kt`, `MainActivity.kt` | P1.2 |
| **P1.4** | Phase 1 构建冒烟门禁 | `phase-verifier` | 验证 `:app:assembleDebug` 与 `:app:testDebugUnitTest` 退出码 0 | P1.3 |

### Phase 2: 持久化、加密库、7 格式文件管线与双协议 SSE 引擎（4 路并行）
| 任务 ID | 任务内容 | 角色 | 交付物 | 依赖 |
| :--- | :--- | :--- | :--- | :--- |
| **P2.1** | 原子 JSON 仓库、SHA-256 `BlobStore`、Keystore `SecretVault` 与 `BackupService` | `storage-engineer` | `data/storage/AtomicFileOps.kt`, `SecretVault.kt`, `BlobStore.kt`, `LocalRepository.kt`, `BackupService.kt`, `test/.../StorageTest.kt` | P1.4 |
| **P2.2** | 纯 Kotlin 7 格式文件解析管线 | `file-pipeline-engineer` | `data/files/MimeRegistry.kt`, `FileIngestionService.kt`, `parsers/*` (PDF/DOCX/XLSX/PPTX/ZIP/CSV/Text/Image/Media), `test/.../FileParsersTest.kt` | P1.4 |
| **P2.3** | Gemini Native OkHttp SSE 客户端 + Resumable Files API | `gemini-api-engineer` | `data/api/GeminiFilesApi.kt`, `GeminiClient.kt`, `test/.../GeminiClientTest.kt` | P1.4 |
| **P2.4** | OpenAI-Compatible OkHttp SSE 客户端 + 模型发现 + `StreamManager` + `TitleGenerator` | `openai-api-engineer` | `data/api/OpenAiClient.kt`, `StreamManager.kt`, `TitleGenerator.kt`, `test/.../OpenAiClientTest.kt` | P1.4 |
| **P2.5** | `AppContainer` 真实装配与 Phase 2 JVM 单测门禁 | `phase-verifier` | 装配 `AppContainer.kt`，运行全套 Phase 2 JVM 单测（含本地 Mock SSE Server） | P2.1–P2.4 |

### Phase 3: 核心对话 UI、抽屉导航、流式 Markdown 与 ViewModel 联调（并行）
| 任务 ID | 任务内容 | 角色 | 交付物 | 依赖 |
| :--- | :--- | :--- | :--- | :--- |
| **P3.1** | 导航抽屉、历史列表、筛选弹窗与上下文菜单 | `drawer-engineer` | `ui/drawer/*` (`AppDrawer.kt`, `DrawerHeader.kt`, `NotebookListSection.kt`, `ChatHistorySection.kt`, `ChatFilterSheet.kt`) | P1.4 |
| **P3.2** | 首页环境光晕、悬浮输入框、模型选择弹窗与附件芯片条 | `composer-engineer` | `ui/chat/HomeHero.kt`, `ComposerBar.kt`, `ModelSelectorSheet.kt`, `AttachmentChipRow.kt` | P1.4 |
| **P3.3** | 活跃对话列表、用户/AI 气泡、思考面板、分支切换与 Markdown 渲染器 | `chat-ui-engineer` | `ui/chat/ChatScreen.kt`, `MessageList.kt`, `UserBubble.kt`, `AssistantBubble.kt`, `ThinkingAccordion.kt`, `MessageActionBar.kt`, `ui/markdown/MarkdownRenderer.kt`, `CodeBlockCard.kt` | P1.4 |
| **P3.4** | `ChatViewModel` & `AppUiViewModel` 联调接入 `StreamManager` 与 `LocalRepository` | `chat-integrator` | `ui/viewmodel/AppUiViewModel.kt`, `ChatViewModel.kt`, 接入 `MainActivity.kt` / `GeminiAppRoot.kt` | P2.5, P3.1–P3.3 |

### Phase 4: 笔记本 3-Tab 工作区与完整多格式文件预览 UX（并行）
| 任务 ID | 任务内容 | 角色 | 交付物 | 依赖 |
| :--- | :--- | :--- | :--- | :--- |
| **P4.1** | `NotebookViewModel`、3-Tab 工作区壳层、顶栏、指令配置弹窗与作用域对话页 | `notebook-core-engineer` | `ui/viewmodel/NotebookViewModel.kt`, `ui/notebook/NotebookScreen.kt`, `NotebookTopBar.kt`, `NotebookInstructionsSheet.kt`, `NotebookChatTab.kt`, `CreateNotebookDialog.kt` | P3.4 |
| **P4.2** | 笔记本来源页 (`SourcesTab`) 与笔记页 (`NotesTab` + 编辑器 + 转为来源) | `notebook-panels-engineer` | `ui/notebook/SourcesTab.kt`, `AddTextSourceDialog.kt`, `NotesTab.kt`, `NoteEditorSheet.kt`, `SaveToNotebookSheet.kt` | P3.4 |
| **P4.3** | 文件选择菜单、粘贴长文本弹窗与全屏多格式文件预览器 | `file-ux-engineer` | `ui/files/AttachBottomSheet.kt`, `PasteSnippetDialog.kt`, `FilePreviewDialog.kt`, `FileTypeBadge.kt` | P3.4 |
| **P4.4** | Phase 4 集成接入与笔记本上下文 Grounding 验证 | `phase-verifier` | 将笔记本与文件弹窗接入 `GeminiAppRoot.kt`，验证来源勾选与 `[来源N]` 引用 | P4.1–P4.3 |

### Phase 5: 全局搜索、完整设置页、桌面端备份互通与体验打磨（并行）
| 任务 ID | 任务内容 | 角色 | 交付物 | 依赖 |
| :--- | :--- | :--- | :--- | :--- |
| **P5.1** | 全局搜索弹窗（5 范围胶囊）与通用提示/确认弹窗 | `search-resilience-engineer` | `ui/search/SearchScreen.kt`, `ui/components/ConfirmDialog.kt`, `ErrorBanner.kt`, `SnackbarHost` | P4.4 |
| **P5.2** | 完整设置页（API 与模型、外观、常规、生成参数、数据与备份导入/导出） | `settings-engineer` | `ui/viewmodel/SettingsViewModel.kt`, `ui/settings/SettingsScreen.kt`, `ProvidersSection.kt`, `ProviderEditorSheet.kt`, `AppearanceSection.kt`, `GenerationSection.kt`, `DataStorageSection.kt` | P4.4 |
| **P5.3** | 全量路由联调、Edge-to-Edge 键盘避让、动效与浅/深色令牌微调 | `polish-engineer` | 最终整合 `GeminiAppRoot.kt`，优化流式节流、IME `imePadding()` 与深浅色对比度 | P5.1, P5.2 |

### Phase 6: JVM 单测全覆盖、`Android16_16KB` 8 截图视觉审计与签名 Release APK
| 任务 ID | 任务内容 | 角色 | 交付物 | 依赖 |
| :--- | :--- | :--- | :--- | :--- |
| **P6.1** | 全量 JVM 单元测试与 `schemaVersion: 1` 桌面端备份互通测试 | `qa-unit-engineer` | `./gradlew :app:testDebugUnitTest` 100% 通过 | P5.3 |
| **P6.2** | `Android16_16KB` 模拟器 8 截图视觉审计（含问题修复闭环） | `visual-auditor` | 启动 `Android16_16KB`，安装 Debug/Release APK，抓取 8 张核心界面截图并输出 `docs/03-visual-audit-report.md`：<br>1) 浅色首页空态 2) 深色首页空态 3) 侧滑抽屉（含笔记本与历史） 4) 活跃流式对话（含思考过程与代码块） 5) 附件预览条与文件预览弹窗 6) 笔记本-来源页 7) 笔记本-笔记页 8) 设置页（API 与模型） | P6.1 |
| **P6.3** | 签名 Release APK 构建与 16KB 对齐/无 `.so` 校验 | `release-engineer` | 生成签名 `app-release.apk`，校验 APK 内零 `.so` 文件、无排除项字符串、可在 `Android16_16KB` 正常冷启动 | P6.2 |

---

## 5. 风险登记册与缓解策略 (Risk Register)

| 风险 | 严重度 | 缓解策略 |
| :--- | :--- | :--- |
| **PDF 文本提取在无原生 `.so` 下的覆盖度** | 中 | 结合 Android 系统原生 `PdfRenderer`（缩略图/页数）+ 纯 Kotlin PDF 内容流解析器（FlateDecode + `BT/ET` 文本操作符 + `ToUnicode` CMap）；同时对 Gemini Native 模型优先走二进制直传或 Files API，确保复杂扫描件/排版 PDF 100% 可读。 |
| **大文件/大文档导致 OOM** | 高 | 所有流式读取严格执行字节与字符上限（单文件提取上限 200K 字符，ZIP 防炸弹解压上限 20MB / 500 文件，图片缩略图采用 `inSampleSize` 降采样）。 |
| **Android Keystore 在 JVM 单测环境不可用** | 中 | `SecretVault` 定义抽象接口，`AndroidKeystoreSecretVault` 用于真机/模拟器，`InMemorySecretVault` 用于 JVM 单元测试，保证 100% 可测。 |
| **并发写入损坏 JSON 文件** | 高 | `LocalRepository` 内置 `Mutex` 串行写队列 + `AtomicFileOps`（先写 `.tmp` -> `fsync` -> 原子 `renameTo`），崩溃零损坏。 |
| **16KB 页大小兼容性问题** | 高 | 架构层严禁引入任何包含 `.so` 的第三方库（零 Room/SQLCipher/PDFium/Skia 扩展），从根源实现 100% 16KB 页大小安全。 |

---

## 6. 最终验收门禁 (Verification Gates)
1. **构建门禁**：`./gradlew :app:testDebugUnitTest :app:assembleRelease` 退出码 `0`，零 KSP/KAPT 任务，APK 内 `.so` 文件数为 `0`。
2. **数据互通门禁**：单元测试验证 `gemini-desktop` 导出的 `schemaVersion: 1` JSON 备份可无损导入 Android 端，且 Android 端导出的备份可被桌面端 Schema 完整解析。
3. **范围红线门禁**：静态扫描与运行态检查确认不存在任何排除项文案与入口（`共享屏幕`、`已安排`、`学生`、`任务模式`、`库`、`更多`）。
4. **视觉审计门禁**：`Android16_16KB` 模拟器完成 8 张核心界面截图审查，浅/深色主题、环境光晕、抽屉、对话、笔记本与设置页全部达标。
