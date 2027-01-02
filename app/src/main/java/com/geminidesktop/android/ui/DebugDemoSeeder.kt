package com.geminidesktop.android.ui

import com.geminidesktop.android.BuildConfig
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.AttachmentExtractionStatus
import com.geminidesktop.android.domain.model.Conversation
import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageStatus
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.ModelCapabilities
import com.geminidesktop.android.domain.model.ModelConfig
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookInstructionPreset
import com.geminidesktop.android.domain.model.NotebookNote
import com.geminidesktop.android.domain.model.NotebookNoteOrigin
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.NotebookSourceOrigin
import com.geminidesktop.android.domain.model.ProviderConfig
import com.geminidesktop.android.domain.model.ProviderProtocol
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.domain.model.ThinkingMode
import com.geminidesktop.android.domain.model.UserProfile
import com.geminidesktop.android.domain.util.AppClock

data class DemoSeedResult(
    val scenario: String,
    val activeConversationId: String? = null,
    val activeNotebookId: String? = null,
    val openDrawer: Boolean = false,
    val searchQuery: String? = null,
    val directive: DemoUiDirective = DemoUiDirective(id = System.nanoTime())
)

/**
 * DEBUG-only demo data seeder for deterministic emulator visual audits.
 * Never executes in release builds.
 */
object DebugDemoSeeder {

    private const val DEMO_PROVIDER_ID = "demo-provider-gemini"
    private const val DEMO_MODEL_PRO = "gemini-2.5-pro"
    private const val DEMO_MODEL_FLASH = "gemini-2.5-flash"

    private const val NB_C_LANG = "demo-nb-c"
    private const val NB_MATH_ANALYSIS = "demo-nb-math"
    private const val NB_LINEAR_ALGEBRA = "demo-nb-algebra"

    private const val CONV_RICH_CHAT = "demo-conv-iqoo"
    private const val CONV_AI_STUDIO = "demo-conv-aistudio"
    private const val CONV_NB_C = "demo-conv-nb-c"

    suspend fun seedAndResolve(
        repository: LocalRepository,
        scenarioRaw: String
    ): DemoSeedResult? {
        if (!BuildConfig.DEBUG) return null
        val scenario = scenarioRaw.trim().lowercase()
        val now = AppClock.nowEpochMillis()

        val themeMode = when (scenario) {
            "home_dark", "chat_dark" -> ThemeMode.DARK
            else -> ThemeMode.LIGHT
        }

        // 1. Settings with displayName = "戈" & active provider/model
        val currentSettings = repository.getSettings()
        repository.saveSettings(
            currentSettings.copy(
                theme = themeMode,
                profile = currentSettings.profile.copy(displayName = "戈"),
                activeProviderId = DEMO_PROVIDER_ID,
                activeModelId = DEMO_MODEL_PRO
            )
        )

        // 2. Configured mock provider (OPENAI_COMPATIBLE or Gemini with demo key so hasConfiguredProvider == true)
        val demoProvider = ProviderConfig(
            id = DEMO_PROVIDER_ID,
            name = "Google Gemini",
            protocol = ProviderProtocol.GEMINI_NATIVE,
            baseUrl = "https://generativelanguage.googleapis.com",
            enabled = true,
            apiKeyRef = "demo_gemini_key_ref",
            hasApiKey = true,
            apiKeyPreview = "AIza...demo",
            models = listOf(
                ModelConfig(
                    id = DEMO_MODEL_PRO,
                    displayName = "Gemini 2.5 Pro",
                    providerId = DEMO_PROVIDER_ID,
                    enabled = true,
                    capabilities = ModelCapabilities(
                        vision = true,
                        pdfNative = true,
                        audioNative = true,
                        videoNative = true,
                        thinking = true,
                        maxContextTokens = 1_000_000,
                        maxOutputTokens = 65_536
                    ),
                    defaultThinkingMode = null
                ),
                ModelConfig(
                    id = DEMO_MODEL_FLASH,
                    displayName = "Gemini 2.5 Flash",
                    providerId = DEMO_PROVIDER_ID,
                    enabled = true,
                    capabilities = ModelCapabilities(
                        vision = true,
                        pdfNative = true,
                        thinking = true,
                        maxContextTokens = 1_000_000,
                        maxOutputTokens = 65_536
                    ),
                    defaultThinkingMode = null
                )
            ),
            createdAt = now - 86_400_000L * 5,
            updatedAt = now - 60_000L
        )
        repository.saveProvider(demoProvider, rawApiKey = "AIzaSyDemoKeyForEmulatorVisualAudit123456")

        // 3. Notebooks: c语言 / 数学分析 / 高等代数
        val nbCSource1 = NotebookSource(
            id = "demo-src-c-1",
            notebookId = NB_C_LANG,
            origin = NotebookSourceOrigin.TEXT,
            title = "C语言指针与内存模型讲义.md",
            enabled = true,
            parseStatus = AttachmentExtractionStatus.READY,
            inlineText = "指针变量存储的是内存地址。使用 malloc 分配堆内存后必须在所有分支中配对调用 free，避免内存泄漏与悬空指针。",
            charCount = 62,
            estimatedTokens = 32,
            createdAt = now - 3_600_000L * 5,
            updatedAt = now - 3_600_000L * 5
        )
        val nbCSource2 = NotebookSource(
            id = "demo-src-c-2",
            notebookId = NB_C_LANG,
            origin = NotebookSourceOrigin.TEXT,
            title = "结构体对齐与位域速查表.txt",
            enabled = true,
            parseStatus = AttachmentExtractionStatus.READY,
            inlineText = "结构体成员按自身对齐模数与 #pragma pack 较小值对齐，总大小为最大成员对齐模数的整数倍。",
            charCount = 46,
            estimatedTokens = 24,
            createdAt = now - 3_600_000L * 3,
            updatedAt = now - 3_600_000L * 3
        )
        val nbCNote1 = NotebookNote(
            id = "demo-note-c-1",
            notebookId = NB_C_LANG,
            title = "指针与数组退化规则总结",
            content = "- 数组名在表达式中通常会退化为指向首元素的指针。\n- 例外：`sizeof(arr)` 与 `&arr` 不会退化。\n- 堆内存分配务必检查 `ptr == NULL`。",
            origin = NotebookNoteOrigin.MANUAL,
            pinned = true,
            createdAt = now - 3_600_000L * 2,
            updatedAt = now - 3_600_000L * 2
        )

        repository.saveNotebook(
            Notebook(
                id = NB_C_LANG,
                title = "c语言",
                icon = "book-open",
                pinned = true,
                description = "C语言指针、内存管理与编译原理学习笔记",
                instructionPreset = NotebookInstructionPreset.TUTOR,
                instructions = "结合来源讲义给出清晰例子，并在引用处标注 [来源1]、[来源2]。",
                strictGrounding = true,
                defaultProviderId = DEMO_PROVIDER_ID,
                defaultModelId = DEMO_MODEL_PRO,
                sources = listOf(nbCSource1, nbCSource2),
                notes = listOf(nbCNote1),
                conversationIds = listOf(CONV_NB_C),
                createdAt = now - 86_400_000L * 3,
                updatedAt = now - 600_000L
            )
        )
        repository.saveNotebook(
            Notebook(
                id = NB_MATH_ANALYSIS,
                title = "数学分析",
                icon = "book-open",
                description = "实数完备性、极限与多元微积分",
                createdAt = now - 86_400_000L * 2,
                updatedAt = now - 3_600_000L * 6
            )
        )
        repository.saveNotebook(
            Notebook(
                id = NB_LINEAR_ALGEBRA,
                title = "高等代数",
                icon = "book-open",
                description = "线性空间、矩阵分解与二次型",
                createdAt = now - 86_400_000L,
                updatedAt = now - 3_600_000L * 12
            )
        )

        // 4. Rich active chat: iQOO 15 系统 (with 思考过程 + GFM table + math + Kotlin code block + 2 versions)
        val userMsgId = "demo-msg-user-1"
        val userVerId = "demo-ver-user-1"
        val assistantMsgId = "demo-msg-asst-1"
        val richAnswerV1 = """
            下面是 **iQOO 15 系统** 在流畅度与调度层面的核心对比：

            | 维度 | OriginOS 调度策略 | 实测表现 |
            | --- | --- | --- |
            | 帧率稳定性 | 超级帧率 + 异构计算 | 120fps 抖动 < 0.8ms |
            | 后台保活 | 内存融合 5.0 | 32 个常用应用驻留 |
            | 触控响应 | 瞬时采样率 3000Hz | 端到端延迟显著降低 |

            在调度能耗模型中，单帧预算满足公式：${'$'}T_{\text{frame}} = \frac{1000}{120} \approx 8.33\text{ ms}${'$'}。

            ```kotlin
            data class FrameBudget(val fps: Int) {
                fun budgetMs(): Double = 1000.0 / fps
            }

            fun main() {
                println("120fps 单帧预算: ${'$'}{FrameBudget(120).budgetMs()} ms")
            }
            ```
        """.trimIndent()

        val richAnswerV2 = """
            **iQOO 15 系统** 的核心优势在于低延迟动画与高负载温控协同：
            - 全链路动效与 120Hz 高刷同步；
            - 支持大内存驻留与按需压缩。
        """.trimIndent()

        repository.saveConversation(
            Conversation(
                id = CONV_RICH_CHAT,
                title = "iQOO 15 系统",
                pinned = true,
                providerId = DEMO_PROVIDER_ID,
                modelId = DEMO_MODEL_PRO,
                messages = listOf(
                    Message(
                        id = userMsgId,
                        conversationId = CONV_RICH_CHAT,
                        role = MessageRole.USER,
                        versions = listOf(
                            MessageVersion(
                                id = userVerId,
                                content = "帮我总结一下 iQOO 15 系统的流畅度调度亮点，并用表格和 Kotlin 示例说明 120fps 帧预算。",
                                createdAt = now - 180_000L,
                                updatedAt = now - 180_000L
                            )
                        ),
                        activeVersionIndex = 0,
                        createdAt = now - 180_000L
                    ),
                    Message(
                        id = assistantMsgId,
                        conversationId = CONV_RICH_CHAT,
                        parentMessageId = userMsgId,
                        parentVersionId = userVerId,
                        role = MessageRole.ASSISTANT,
                        versions = listOf(
                            MessageVersion(
                                id = "demo-ver-asst-1",
                                content = richAnswerV1,
                                thinkingContent = "1. 梳理 iQOO 15 系统（OriginOS）在帧率、内存保活与触控响应三个维度的核心亮点。\n2. 构造简洁的 GFM 对比表格，并给出 120fps 单帧时间预算公式与 Kotlin 代码示例。",
                                thinkingDurationMs = 2_400L,
                                responseDurationMs = 3_100L,
                                providerId = DEMO_PROVIDER_ID,
                                modelId = DEMO_MODEL_PRO,
                                status = MessageStatus.COMPLETED,
                                createdAt = now - 170_000L,
                                updatedAt = now - 170_000L
                            ),
                            MessageVersion(
                                id = "demo-ver-asst-2",
                                content = richAnswerV2,
                                thinkingContent = "整理精简版总结，突出动效与温控协同。",
                                thinkingDurationMs = 1_100L,
                                responseDurationMs = 1_500L,
                                providerId = DEMO_PROVIDER_ID,
                                modelId = DEMO_MODEL_PRO,
                                status = MessageStatus.COMPLETED,
                                createdAt = now - 120_000L,
                                updatedAt = now - 120_000L
                            )
                        ),
                        activeVersionIndex = 0,
                        createdAt = now - 170_000L
                    )
                ),
                createdAt = now - 180_000L,
                updatedAt = now - 120_000L
            )
        )

        // 5. Second chat: AI Studio app开源
        repository.saveConversation(
            Conversation(
                id = CONV_AI_STUDIO,
                title = "AI Studio app开源",
                providerId = DEMO_PROVIDER_ID,
                modelId = DEMO_MODEL_FLASH,
                messages = listOf(
                    Message(
                        id = "demo-msg-ai-1",
                        conversationId = CONV_AI_STUDIO,
                        role = MessageRole.USER,
                        versions = listOf(
                            MessageVersion(
                                id = "demo-ver-ai-1",
                                content = "开源一个 Android AI Studio 客户端需要注意哪些架构设计？",
                                createdAt = now - 7_200_000L,
                                updatedAt = now - 7_200_000L
                            )
                        ),
                        createdAt = now - 7_200_000L
                    ),
                    Message(
                        id = "demo-msg-ai-2",
                        conversationId = CONV_AI_STUDIO,
                        parentMessageId = "demo-msg-ai-1",
                        parentVersionId = "demo-ver-ai-1",
                        role = MessageRole.ASSISTANT,
                        versions = listOf(
                            MessageVersion(
                                id = "demo-ver-ai-2",
                                content = "建议采用纯本地优先存储 + Keystore 密钥隔离 + 协议无关的流式引擎，方便社区按需扩展多模型供应商。",
                                providerId = DEMO_PROVIDER_ID,
                                modelId = DEMO_MODEL_FLASH,
                                status = MessageStatus.COMPLETED,
                                createdAt = now - 7_190_000L,
                                updatedAt = now - 7_190_000L
                            )
                        ),
                        createdAt = now - 7_190_000L
                    )
                ),
                createdAt = now - 7_200_000L,
                updatedAt = now - 7_190_000L
            )
        )

        // 6. Notebook conversation with [来源1] citation
        repository.saveConversation(
            Conversation(
                id = CONV_NB_C,
                title = "指针与堆内存释放规范",
                notebookId = NB_C_LANG,
                providerId = DEMO_PROVIDER_ID,
                modelId = DEMO_MODEL_PRO,
                messages = listOf(
                    Message(
                        id = "demo-msg-nb-1",
                        conversationId = CONV_NB_C,
                        role = MessageRole.USER,
                        versions = listOf(
                            MessageVersion(
                                id = "demo-ver-nb-1",
                                content = "根据讲义，使用 malloc 分配内存后需要注意什么？",
                                createdAt = now - 900_000L,
                                updatedAt = now - 900_000L
                            )
                        ),
                        createdAt = now - 900_000L
                    ),
                    Message(
                        id = "demo-msg-nb-2",
                        conversationId = CONV_NB_C,
                        parentMessageId = "demo-msg-nb-1",
                        parentVersionId = "demo-ver-nb-1",
                        role = MessageRole.ASSISTANT,
                        versions = listOf(
                            MessageVersion(
                                id = "demo-ver-nb-2",
                                content = "根据 [来源1]，使用 `malloc` 分配堆内存后必须在所有执行分支中配对调用 `free`，同时将指针置为 `NULL` 以避免内存泄漏与悬空指针。",
                                providerId = DEMO_PROVIDER_ID,
                                modelId = DEMO_MODEL_PRO,
                                status = MessageStatus.COMPLETED,
                                createdAt = now - 890_000L,
                                updatedAt = now - 890_000L
                            )
                        ),
                        createdAt = now - 890_000L
                    )
                ),
                createdAt = now - 900_000L,
                updatedAt = now - 890_000L
            )
        )

        val directiveId = System.nanoTime()
        return when (scenario) {
            "home_light", "home_dark" -> DemoSeedResult(
                scenario = scenario,
                directive = DemoUiDirective(id = directiveId, overlay = AppOverlay.NONE)
            )
            "drawer" -> DemoSeedResult(
                scenario = scenario,
                openDrawer = true,
                directive = DemoUiDirective(id = directiveId, overlay = AppOverlay.NONE)
            )
            "attach_sheet" -> DemoSeedResult(
                scenario = scenario,
                directive = DemoUiDirective(
                    id = directiveId,
                    overlay = AppOverlay.NONE,
                    openAttachSheet = true
                )
            )
            "chat_light", "chat_dark" -> DemoSeedResult(
                scenario = scenario,
                activeConversationId = CONV_RICH_CHAT,
                directive = DemoUiDirective(id = directiveId, overlay = AppOverlay.NONE)
            )
            "notebook" -> DemoSeedResult(
                scenario = scenario,
                activeNotebookId = NB_C_LANG,
                directive = DemoUiDirective(
                    id = directiveId,
                    overlay = AppOverlay.NONE,
                    notebookInitialTab = 1
                )
            )
            "settings" -> DemoSeedResult(
                scenario = scenario,
                directive = DemoUiDirective(id = directiveId, overlay = AppOverlay.SETTINGS)
            )
            "search" -> DemoSeedResult(
                scenario = scenario,
                searchQuery = "iQOO",
                directive = DemoUiDirective(id = directiveId, overlay = AppOverlay.SEARCH)
            )
            else -> DemoSeedResult(
                scenario = scenario,
                directive = DemoUiDirective(id = directiveId, overlay = AppOverlay.NONE)
            )
        }
    }
}
