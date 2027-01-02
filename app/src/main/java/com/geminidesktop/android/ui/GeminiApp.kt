package com.geminidesktop.android.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.geminidesktop.android.data.files.FileIngestionService
import com.geminidesktop.android.data.files.ingestUri
import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.update.ApkInstaller
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.ConversationSummary
import com.geminidesktop.android.domain.model.NotebookSummary
import com.geminidesktop.android.domain.model.SourceMessageRef
import com.geminidesktop.android.domain.model.ThemeMode
import com.geminidesktop.android.ui.chat.ChatThread
import com.geminidesktop.android.ui.chat.FloatingComposer
import com.geminidesktop.android.ui.chat.HomeHero
import com.geminidesktop.android.ui.chat.ModelPickerSheet
import com.geminidesktop.android.ui.chat.ScrollToBottomFab
import com.geminidesktop.android.ui.chat.TopChatBar
import com.geminidesktop.android.ui.common.ConfirmDialog
import com.geminidesktop.android.ui.common.GeminiToastSnackbarHost
import com.geminidesktop.android.ui.common.rememberGeminiHaptics
import com.geminidesktop.android.ui.drawer.NavigationDrawerScreen
import com.geminidesktop.android.ui.drawer.PushSlideDrawerContainer
import com.geminidesktop.android.ui.files.AttachBottomSheet
import com.geminidesktop.android.ui.files.AttachmentChipStrip
import com.geminidesktop.android.ui.files.FilePreviewSheet
import com.geminidesktop.android.ui.files.PasteSnippetDialog
import com.geminidesktop.android.ui.markdown.CodePreviewSheet
import com.geminidesktop.android.ui.markdown.MarkdownRenderer
import com.geminidesktop.android.ui.notebook.CreateNotebookDialog
import com.geminidesktop.android.ui.notebook.NotebookWorkspaceScreen
import com.geminidesktop.android.ui.notebook.SaveToNotebookSheet
import com.geminidesktop.android.ui.search.SearchScreen
import com.geminidesktop.android.ui.settings.SettingsScreen
import com.geminidesktop.android.ui.theme.GeminiAndroidTheme
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.ui.update.AppUpdateDialog
import com.geminidesktop.android.viewmodel.AppUpdateViewModel
import com.geminidesktop.android.viewmodel.ChatViewModel
import com.geminidesktop.android.viewmodel.NotebookViewModel
import com.geminidesktop.android.viewmodel.SearchViewModel
import com.geminidesktop.android.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppOverlay {
    NONE,
    SEARCH,
    SETTINGS
}

data class DemoUiDirective(
    val id: Long = 0L,
    val overlay: AppOverlay = AppOverlay.NONE,
    val openAttachSheet: Boolean = false,
    val notebookInitialTab: Int = 1
)

private enum class FilePickerTarget {
    CHAT,
    NOTEBOOK_SOURCE
}

private data class SaveToNotebookTarget(
    val conversationId: String,
    val messageId: String?,
    val initialTitle: String,
    val content: String,
    val initialNotebookId: String? = null
)

@Composable
fun GeminiApp(
    viewModel: ChatViewModel,
    notebookViewModel: NotebookViewModel,
    searchViewModel: SearchViewModel,
    settingsViewModel: SettingsViewModel,
    updateViewModel: AppUpdateViewModel,
    fileIngestionService: FileIngestionService,
    blobStore: BlobStore,
    demoDirective: DemoUiDirective? = null,
    onWorkspaceReady: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val nbState by notebookViewModel.uiState.collectAsState()
    val settingsUiState by settingsViewModel.uiState.collectAsState()
    val updateUiState by updateViewModel.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = rememberGeminiHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val fileProviderAuthority = remember(context) { "${context.packageName}.fileprovider" }

    val launchApkInstall: (File) -> Unit = { apkFile ->
        ApkInstaller.launchInstall(context, apkFile).onFailure { err ->
            updateViewModel.reportInstallLaunchFailure(
                "拉起系统安装器失败：${err.message ?: "请稍后重试"}"
            )
        }
    }

    val unknownSourcesPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        updateViewModel.onInstallPermissionReturned(
            canRequestPackageInstalls = ApkInstaller.canRequestPackageInstalls(context),
            onLaunchInstall = launchApkInstall
        )
    }

    var activeOverlay by remember { mutableStateOf(AppOverlay.NONE) }
    val effectiveSettings = if (activeOverlay == AppOverlay.SETTINGS) {
        settingsUiState.settings
    } else {
        uiState.settings
    }

    val isDark = when (effectiveSettings.theme) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    // Sync edge-to-edge system bar icon contrast with active light/dark theme
    LaunchedEffect(uiState.isWorkspaceLoaded, isDark, context) {
        if (!uiState.isWorkspaceLoaded) return@LaunchedEffect
        val activity = context as? ComponentActivity ?: return@LaunchedEffect
        val style = if (isDark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    var notebookInitialTab by remember { mutableIntStateOf(1) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showPasteSnippetDialog by remember { mutableStateOf(false) }
    var showCreateNotebookDialog by remember { mutableStateOf(false) }
    var previewAttachment by remember { mutableStateOf<Attachment?>(null) }
    var saveToNotebookTarget by remember { mutableStateOf<SaveToNotebookTarget?>(null) }
    var filePickerTarget by remember { mutableStateOf(FilePickerTarget.CHAT) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var codePreviewTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renamingConversation by remember { mutableStateOf<ConversationSummary?>(null) }
    var renamingNotebook by remember { mutableStateOf<NotebookSummary?>(null) }
    var deletingConversation by remember { mutableStateOf<ConversationSummary?>(null) }
    var deletingNotebook by remember { mutableStateOf<NotebookSummary?>(null) }

    LaunchedEffect(demoDirective?.id) {
        val directive = demoDirective ?: return@LaunchedEffect
        notebookInitialTab = directive.notebookInitialTab
        activeOverlay = directive.overlay
        showAttachSheet = directive.openAttachSheet
        if (directive.overlay == AppOverlay.SETTINGS) {
            settingsViewModel.reload()
        }
    }

    fun openSearch() {
        viewModel.setDrawerOpen(false)
        activeOverlay = AppOverlay.SEARCH
    }

    fun openSettings() {
        viewModel.setDrawerOpen(false)
        settingsViewModel.reload()
        activeOverlay = AppOverlay.SETTINGS
    }

    fun closeOverlay() {
        val wasSettings = activeOverlay == AppOverlay.SETTINGS
        if (wasSettings) {
            viewModel.syncSettingsImmediate(settingsUiState.settings)
        }
        activeOverlay = AppOverlay.NONE
        if (wasSettings) {
            viewModel.refreshWorkspace()
            notebookViewModel.refreshNotebooks()
        }
    }

    val activeNotebook = nbState.activeNotebook

    // BackHandler stack: Search/Settings -> Notebook -> Drawer -> Home
    BackHandler(enabled = activeOverlay != AppOverlay.NONE || activeNotebook != null || uiState.drawerOpen) {
        when {
            activeOverlay != AppOverlay.NONE -> closeOverlay()
            activeNotebook != null -> {
                notebookViewModel.closeNotebook()
                viewModel.refreshWorkspace()
            }
            uiState.drawerOpen -> viewModel.setDrawerOpen(false)
        }
    }

    fun ingestUris(uris: List<Uri>, target: FilePickerTarget) {
        if (uris.isEmpty()) return
        scope.launch {
            val ingested = mutableListOf<Attachment>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching {
                        fileIngestionService.ingestUri(context.contentResolver, uri)
                    }.onSuccess { attachment ->
                        ingested += attachment
                    }.onFailure { err ->
                        errors += err.message ?: "无法读取文件"
                    }
                }
            }
            if (ingested.isNotEmpty()) {
                when (target) {
                    FilePickerTarget.CHAT -> viewModel.addPendingAttachments(ingested)
                    FilePickerTarget.NOTEBOOK_SOURCE -> {
                        ingested.forEach { notebookViewModel.addFileSource(it) }
                        viewModel.refreshWorkspace()
                    }
                }
            }
            if (errors.isNotEmpty()) {
                snackbarHostState.showSnackbar(errors.first())
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        ingestUris(uris, filePickerTarget)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            ingestUris(listOf(uri), filePickerTarget)
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        ingestUris(uris, filePickerTarget)
    }

    fun launchCameraCapture() {
        runCatching {
            val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(cameraDir, "capture_${AppClock.nowEpochMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority, photoFile)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure { err ->
            scope.launch {
                snackbarHostState.showSnackbar("无法启动相机: ${err.message ?: "未知错误"}")
            }
        }
    }

    fun shareExportedFile(file: File, mimeType: String, chooserTitle: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure { err ->
            scope.launch {
                snackbarHostState.showSnackbar("分享失败: ${err.message ?: "未知错误"}")
            }
        }
    }

    GeminiAndroidTheme(
        themeMode = effectiveSettings.theme,
        themeTone = effectiveSettings.themeTone,
        fontPreset = effectiveSettings.fontPreset,
        fontSizeScale = effectiveSettings.fontSize,
        bodyFontSizeSp = effectiveSettings.effectiveBodyFontSizeSp()
    ) {
        val colors = GeminiTheme.colors

        if (!uiState.isWorkspaceLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bgCanvas)
            )
            return@GeminiAndroidTheme
        }

        SideEffect {
            onWorkspaceReady?.invoke()
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = colors.bgCanvas,
            snackbarHost = { GeminiToastSnackbarHost(hostState = snackbarHostState) }
        ) { _ ->
            PushSlideDrawerContainer(
                isOpen = uiState.drawerOpen,
                onOpenChange = { open ->
                    if (open != uiState.drawerOpen) haptics.tap()
                    viewModel.setDrawerOpen(open)
                },
                drawerContent = {
                    NavigationDrawerScreen(
                        notebooks = uiState.notebooks,
                        conversations = uiState.conversations,
                        activeNotebookId = activeNotebook?.id ?: uiState.activeConversation?.notebookId,
                        activeConversationId = if (activeNotebook == null) uiState.activeConversation?.id else null,
                        selectedFilter = uiState.drawerFilter,
                        onFilterChange = { viewModel.setDrawerFilter(it) },
                        onOpenSearch = { openSearch() },
                        onClose = { viewModel.setDrawerOpen(false) },
                        onCreateNotebook = {
                            viewModel.setDrawerOpen(false)
                            showCreateNotebookDialog = true
                        },
                        onOpenNotebook = { notebook ->
                            viewModel.setDrawerOpen(false)
                            notebookInitialTab = 1
                            notebookViewModel.openNotebook(notebook.id)
                        },
                        onTogglePinNotebook = {
                            viewModel.togglePinNotebook(it.id)
                            notebookViewModel.refreshNotebooks()
                        },
                        onRenameNotebook = { renamingNotebook = it },
                        onDeleteNotebook = { deletingNotebook = it },
                        onSelectConversation = {
                            if (activeNotebook != null) {
                                notebookViewModel.closeNotebook()
                            }
                            viewModel.selectConversation(it.id)
                        },
                        onShareConversation = { summary ->
                            scope.launch {
                                val text = viewModel.formatConversationForShare(summary.id)
                                if (text.isNotBlank()) {
                                    sharePlainText(context, summary.title, text)
                                } else {
                                    snackbarHostState.showSnackbar("当前对话暂无可分享内容")
                                }
                            }
                        },
                        onTogglePinConversation = { viewModel.togglePinConversation(it.id) },
                        onRenameConversation = { renamingConversation = it },
                        onAddConversationToNotebook = { summary ->
                            viewModel.setDrawerOpen(false)
                            scope.launch {
                                val text = viewModel.formatConversationForShare(summary.id)
                                if (text.isNotBlank()) {
                                    saveToNotebookTarget = SaveToNotebookTarget(
                                        conversationId = summary.id,
                                        messageId = null,
                                        initialTitle = summary.title,
                                        content = text,
                                        initialNotebookId = summary.notebookId
                                    )
                                } else {
                                    snackbarHostState.showSnackbar("当前对话暂无可保存内容")
                                }
                            }
                        },
                        onDeleteConversation = { deletingConversation = it },
                        onOpenSettings = { openSettings() },
                        hasUpdateBadge = updateUiState.hasBadge,
                        onNewChat = {
                            if (activeNotebook != null) {
                                notebookViewModel.closeNotebook()
                            }
                            viewModel.newChat()
                        }
                    )
                },
                mainContent = {
                    if (activeNotebook != null) {
                        val notebookConversations = remember(uiState.conversations, activeNotebook.id) {
                            uiState.conversations.filter { it.notebookId == activeNotebook.id }
                        }
                        NotebookWorkspaceScreen(
                            notebook = activeNotebook,
                            conversations = notebookConversations,
                            activeConversationId = nbState.activeConversation?.id,
                            messages = nbState.activeBranchMessages,
                            composerText = nbState.draftText,
                            onComposerTextChange = { notebookViewModel.updateDraftText(it) },
                            onBack = {
                                notebookViewModel.closeNotebook()
                                viewModel.refreshWorkspace()
                            },
                            onAddFileSource = {
                                filePickerTarget = FilePickerTarget.NOTEBOOK_SOURCE
                                documentLauncher.launch(arrayOf("*/*"))
                            },
                            onAddTextSource = { title, text ->
                                notebookViewModel.addTextSource(title, text)
                                viewModel.refreshWorkspace()
                            },
                            onToggleSource = { sourceId, enabled ->
                                notebookViewModel.toggleSource(sourceId, enabled)
                            },
                            onDeleteSource = { sourceId ->
                                notebookViewModel.deleteSource(sourceId)
                                viewModel.refreshWorkspace()
                            },
                            onSend = { notebookViewModel.sendNotebookMessage() },
                            onStop = { notebookViewModel.stopGeneration() },
                            onAttachClick = {
                                filePickerTarget = FilePickerTarget.NOTEBOOK_SOURCE
                                showAttachSheet = true
                            },
                            onSelectConversation = { convId ->
                                notebookViewModel.selectOrCreateNotebookChat(convId)
                            },
                            onNewConversation = {
                                notebookViewModel.selectOrCreateNotebookChat(null)
                                viewModel.refreshWorkspace()
                            },
                            onSaveReplyToNote = { msgId, content ->
                                saveToNotebookTarget = SaveToNotebookTarget(
                                    conversationId = nbState.activeConversation?.id.orEmpty(),
                                    messageId = msgId,
                                    initialTitle = "",
                                    content = content,
                                    initialNotebookId = activeNotebook.id
                                )
                            },
                            onCreateNote = {
                                notebookViewModel.createNote("未命名笔记")
                                viewModel.refreshWorkspace()
                            },
                            onUpdateNote = { noteId, title, content ->
                                notebookViewModel.updateNote(noteId, title = title, content = content)
                            },
                            onDeleteNote = { noteId ->
                                notebookViewModel.deleteNote(noteId)
                                viewModel.refreshWorkspace()
                            },
                            onPromoteNoteToSource = { noteId ->
                                notebookViewModel.promoteOrSyncNoteToSource(noteId)
                                scope.launch {
                                    snackbarHostState.showSnackbar("已同步为笔记本来源")
                                }
                            },
                            onShareNoteMarkdown = { note ->
                                scope.launch {
                                    val exportFile = withContext(Dispatchers.IO) {
                                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                        val safeName = sanitizeExportFileName(note.title)
                                        File(dir, "$safeName.md").apply {
                                            writeText("# ${note.title}\n\n${note.content}\n", Charsets.UTF_8)
                                        }
                                    }
                                    shareExportedFile(exportFile, "text/markdown", "分享笔记 Markdown")
                                }
                            },
                            onUpdateInstructions = { title, preset, instructions, strictGrounding ->
                                notebookViewModel.updateNotebookMeta(
                                    title = title,
                                    preset = preset,
                                    instructions = instructions,
                                    strictGrounding = strictGrounding
                                )
                                viewModel.refreshWorkspace()
                            },
                            onExportMarkdown = {
                                scope.launch {
                                    val md = notebookViewModel.exportNotebookMarkdown(activeNotebook.id)
                                    if (md.isNullOrBlank()) {
                                        snackbarHostState.showSnackbar("导出失败：笔记本为空")
                                        return@launch
                                    }
                                    val exportFile = withContext(Dispatchers.IO) {
                                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                        val safeName = sanitizeExportFileName(activeNotebook.title)
                                        File(dir, "$safeName.md").apply { writeText(md, Charsets.UTF_8) }
                                    }
                                    shareExportedFile(exportFile, "text/markdown", "导出笔记本 Markdown")
                                }
                            },
                            onExportZip = {
                                scope.launch {
                                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    val safeName = sanitizeExportFileName(activeNotebook.title)
                                    val outFile = File(dir, "$safeName.zip")
                                    val result = notebookViewModel.exportNotebookZip(outFile, activeNotebook.id)
                                    result.onSuccess { file ->
                                        shareExportedFile(file, "application/zip", "导出笔记本 ZIP")
                                    }.onFailure { err ->
                                        snackbarHostState.showSnackbar("导出 ZIP 失败: ${err.message ?: "未知错误"}")
                                    }
                                }
                            },
                            initialTab = notebookInitialTab,
                            streamPhase = nbState.streamingState.phase,
                            streamingMessageId = nbState.streamingState.streamingMessageId,
                            activeErrorMessage = nbState.errorBanner?.message,
                            activeErrorStatusCode = nbState.errorBanner?.statusCode,
                            canSend = !nbState.isStreaming && nbState.draftText.isNotBlank(),
                            onAttachmentClick = { attachment ->
                                previewAttachment = attachment
                            },
                            onCopyAssistant = { text ->
                                haptics.tap()
                                clipboard.setText(AnnotatedString(text))
                                scope.launch {
                                    snackbarHostState.showSnackbar("已复制到剪贴板")
                                }
                            },
                            onRegenerateAssistant = { msgId ->
                                haptics.tap()
                                notebookViewModel.regenerate(msgId)
                            },
                            onShareAssistant = { text ->
                                sharePlainText(
                                    context = context,
                                    subject = activeNotebook.title,
                                    text = text
                                )
                            },
                            onRetryError = {
                                nbState.streamingState.streamingMessageId?.let {
                                    notebookViewModel.regenerate(it)
                                } ?: notebookViewModel.dismissErrorBanner()
                            },
                            onOpenSettings = { openSettings() }
                        )
                    } else {
                        val activeMessages = uiState.activeBranchMessages
                        val isEmptyHome = uiState.activeConversation == null || activeMessages.isEmpty()
                        val chatListState = rememberLazyListState()
                        val density = LocalDensity.current
                        var composerOnlyHeightPx by remember { mutableIntStateOf(0) }
                        val composerOnlyHeightDp = with(density) { composerOnlyHeightPx.toDp() }
                        val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        val imeBottomDp = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                        val bottomInsetDp = maxOf(navBarBottomDp, imeBottomDp)
                        val showScrollToBottom by remember(chatListState, activeMessages.size, isEmptyHome) {
                            derivedStateOf {
                                !isEmptyHome && activeMessages.isNotEmpty() && chatListState.canScrollForward
                            }
                        }
                        val cardShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

                        // Reset scroll state cleanly when switching conversations
                        LaunchedEffect(uiState.activeConversation?.id) {
                            if (activeMessages.isNotEmpty()) {
                                chatListState.scrollToItem(activeMessages.lastIndex)
                            }
                        }

                        val activeDisplayModelName = uiState.activeModelDisplayName

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.bgBackdrop)
                        ) {
                            TopChatBar(
                                modelName = activeDisplayModelName,
                                thinkingMode = uiState.effectiveThinkingMode,
                                userDisplayName = uiState.settings.profile.displayName,
                                userAvatarDataUrl = uiState.settings.profile.avatarDataUrl,
                                onOpenDrawer = {
                                    haptics.tap()
                                    viewModel.setDrawerOpen(true)
                                },
                                onOpenModelPicker = { showModelPicker = true },
                                onNewChat = { viewModel.newChat() },
                                onOpenSettings = { openSettings() }
                            )

                            // Claude-style full-bleed rounded-top white card sheet extending to bottom edge
                            // Pure natural contrast against bgBackdrop — no gray top border or harsh shadow rim
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                shape = cardShape,
                                color = colors.bgChatCard,
                                shadowElevation = 0.dp,
                                border = null
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    // Layer 0: Full-bleed HomeHero or ChatThread scrolling behind floating controls
                                    if (isEmptyHome) {
                                        HomeHero(
                                            displayName = uiState.settings.profile.displayName,
                                            hasConfiguredProvider = uiState.hasConfiguredProvider,
                                            onOpenSettings = { openSettings() },
                                            modifier = Modifier.padding(bottom = 112.dp)
                                        )
                                    } else {
                                        ChatThread(
                                            messages = activeMessages,
                                            streamPhase = uiState.streamPhase,
                                            streamingMessageId = uiState.streamingMessageId,
                                            cnSearchNotice = uiState.cnSearchNotice,
                                            activeErrorMessage = uiState.errorBanner?.message,
                                            activeErrorStatusCode = uiState.errorBanner?.statusCode,
                                            onEditUserMessage = { msgId, newText ->
                                                viewModel.editAndResend(msgId, newText)
                                            },
                                            onCopyUserMessage = { text ->
                                                haptics.tap()
                                                clipboard.setText(AnnotatedString(text))
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("已复制到剪贴板")
                                                }
                                            },
                                            onSwitchVersion = { msgId, versionIdx ->
                                                haptics.tap()
                                                viewModel.switchVersion(msgId, versionIdx)
                                            },
                                            onAttachmentClick = { attachment ->
                                                previewAttachment = attachment
                                            },
                                            onCopyAssistant = { text ->
                                                haptics.tap()
                                                clipboard.setText(AnnotatedString(text))
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("已复制到剪贴板")
                                                }
                                            },
                                            onRegenerateAssistant = { msgId ->
                                                haptics.tap()
                                                viewModel.regenerate(msgId)
                                            },
                                            onShareAssistant = { text ->
                                                sharePlainText(
                                                    context = context,
                                                    subject = uiState.activeConversation?.title ?: "Gemini 回复",
                                                    text = text
                                                )
                                            },
                                            onSaveToNotebook = { msgId, content ->
                                                val convId = uiState.activeConversation?.id.orEmpty()
                                                saveToNotebookTarget = SaveToNotebookTarget(
                                                    conversationId = convId,
                                                    messageId = msgId,
                                                    initialTitle = "",
                                                    content = content,
                                                    initialNotebookId = uiState.activeConversation?.notebookId
                                                )
                                            },
                                            onRetryError = { viewModel.retryLastError() },
                                            onOpenSettings = { openSettings() },
                                            listState = chatListState,
                                            showBuiltInScrollToBottomFab = false,
                                            contentPadding = PaddingValues(
                                                top = 20.dp,
                                                bottom = composerOnlyHeightDp + bottomInsetDp + 28.dp
                                            ),
                                            markdownContent = { text ->
                                                MarkdownRenderer(
                                                    markdown = text,
                                                    onCodePreviewClick = { code, language ->
                                                        codePreviewTarget = code to language
                                                    }
                                                )
                                            }
                                        )
                                    }

                                    // Layer 1a: Soft top edge fade scrim so scrolled text never hard-clips at the rounded sheet top
                                    if (!isEmptyHome) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .fillMaxWidth()
                                                .height(16.dp)
                                                .background(
                                                    Brush.verticalGradient(
                                                        colorStops = arrayOf(
                                                            0.0f to colors.bgCanvas,
                                                            0.45f to colors.bgCanvas.copy(alpha = 0.72f),
                                                            1.0f to Color.Transparent
                                                        )
                                                    )
                                                )
                                        )
                                    }

                                    // Layer 1b: Seamless bottom fade scrim + solid backing reaching all the way to the gesture bar
                                    if (!isEmptyHome) {
                                        val solidBackingHeightDp =
                                            (composerOnlyHeightDp + bottomInsetDp - 20.dp).coerceAtLeast(48.dp)
                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .background(
                                                        Brush.verticalGradient(
                                                            colorStops = arrayOf(
                                                                0.0f to Color.Transparent,
                                                                0.40f to colors.bgCanvas.copy(alpha = 0.45f),
                                                                0.78f to colors.bgCanvas.copy(alpha = 0.90f),
                                                                1.0f to colors.bgCanvas
                                                            )
                                                        )
                                                    )
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(solidBackingHeightDp)
                                                    .background(colors.bgCanvas)
                                            )
                                        }
                                    }

                                    // Layer 2: Floating scroll-to-bottom pill above scrim + elevated composer pill
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .navigationBarsPadding()
                                            .imePadding()
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ScrollToBottomFab(
                                                visible = showScrollToBottom,
                                                onClick = {
                                                    scope.launch {
                                                        val lastIndex = (chatListState.layoutInfo.totalItemsCount - 1)
                                                            .coerceAtLeast(0)
                                                        chatListState.animateScrollToItem(lastIndex)
                                                    }
                                                },
                                                bottomPadding = 16.dp
                                            )
                                        }

                                        FloatingComposer(
                                            value = uiState.draftText,
                                            onValueChange = { viewModel.updateDraftText(it) },
                                            onSend = {
                                                haptics.tap()
                                                viewModel.sendMessage()
                                            },
                                            onStop = { viewModel.stopGeneration() },
                                            onAttachClick = {
                                                filePickerTarget = FilePickerTarget.CHAT
                                                showAttachSheet = true
                                            },
                                            isStreaming = uiState.isStreaming,
                                            canSend = uiState.canSend,
                                            placeholder = if (activeDisplayModelName.isNotBlank()) {
                                                "向 $activeDisplayModelName 提问"
                                            } else {
                                                "向 AI 提问"
                                            },
                                            sendOnEnter = uiState.settings.generation.sendOnEnter,
                                            applyInsets = false,
                                            modifier = Modifier.onSizeChanged { size ->
                                                composerOnlyHeightPx = size.height
                                            },
                                            attachmentStrip = if (uiState.pendingAttachments.isNotEmpty()) {
                                                {
                                                    AttachmentChipStrip(
                                                        attachments = uiState.pendingAttachments,
                                                        onPreview = { att -> previewAttachment = att },
                                                        editable = true,
                                                        onRemove = { att -> viewModel.removePendingAttachment(att.id) },
                                                        resolveBlobFile = { att ->
                                                            blobStore.rawFile(att.blobSha256).takeIf { it.isFile }
                                                        },
                                                        modifier = Modifier.padding(bottom = 8.dp)
                                                    )
                                                }
                                            } else {
                                                null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }

        if (activeOverlay == AppOverlay.SEARCH) {
            SearchScreen(
                viewModel = searchViewModel,
                onBack = { closeOverlay() },
                onOpenConversation = { conversationId ->
                    activeOverlay = AppOverlay.NONE
                    if (activeNotebook != null) {
                        notebookViewModel.closeNotebook()
                    }
                    viewModel.selectConversation(conversationId)
                },
                onOpenNotebook = { notebookId, tabIndex ->
                    activeOverlay = AppOverlay.NONE
                    notebookInitialTab = tabIndex
                    notebookViewModel.openNotebook(notebookId)
                }
            )
        }

        if (activeOverlay == AppOverlay.SETTINGS) {
            SettingsScreen(
                viewModel = settingsViewModel,
                onBack = { closeOverlay() },
                updateUiState = updateUiState,
                onCheckForUpdates = { updateViewModel.checkForUpdatesManually() },
                onOpenUpdateDialog = { updateViewModel.openUpdateDialog() },
                onOpenReleasesInBrowser = { url ->
                    if (!ApkInstaller.openUrlInBrowser(context, url)) {
                        scope.launch {
                            snackbarHostState.showSnackbar("无法打开浏览器，请手动访问 GitHub Releases")
                        }
                    }
                }
            )
        }

        if (showModelPicker) {
            ModelPickerSheet(
                providers = uiState.providers,
                activeProviderId = uiState.activeProviderId,
                activeModelId = uiState.activeModelId,
                thinkingMode = uiState.effectiveThinkingMode,
                onSelectModel = { providerId, modelId ->
                    viewModel.selectModelAndThinking(providerId = providerId, modelId = modelId)
                },
                onSelectThinkingMode = { mode ->
                    viewModel.selectModelAndThinking(thinkingMode = mode)
                },
                onManageProviders = {
                    showModelPicker = false
                    openSettings()
                },
                onDismiss = { showModelPicker = false },
                onRenameModel = { providerId, modelId, customName ->
                    viewModel.renameModel(providerId, modelId, customName)
                }
            )
        }

        if (showAttachSheet) {
            AttachBottomSheet(
                onDismiss = { showAttachSheet = false },
                onPickGallery = {
                    showAttachSheet = false
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                onOpenCamera = {
                    showAttachSheet = false
                    launchCameraCapture()
                },
                onPickFiles = {
                    showAttachSheet = false
                    documentLauncher.launch(arrayOf("*/*"))
                },
                onOpenPasteSnippet = {
                    showAttachSheet = false
                    showPasteSnippetDialog = true
                }
            )
        }

        if (showPasteSnippetDialog) {
            PasteSnippetDialog(
                onDismiss = { showPasteSnippetDialog = false },
                onConfirm = { fileName, content ->
                    showPasteSnippetDialog = false
                    val target = filePickerTarget
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val ext = fileName.substringAfterLast('.', "txt")
                                fileIngestionService.ingestTextSnippet(
                                    text = content,
                                    title = fileName,
                                    languageExtension = ext
                                )
                            }
                        }.onSuccess { attachment ->
                            when (target) {
                                FilePickerTarget.CHAT -> viewModel.addPendingAttachments(listOf(attachment))
                                FilePickerTarget.NOTEBOOK_SOURCE -> {
                                    notebookViewModel.addFileSource(attachment, title = fileName)
                                    viewModel.refreshWorkspace()
                                }
                            }
                        }.onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "无法创建文本片段")
                        }
                    }
                }
            )
        }

        previewAttachment?.let { att ->
            val blobFile = remember(att.blobSha256) {
                blobStore.rawFile(att.blobSha256).takeIf { it.isFile }
            }
            val fullExtractedText by produceState<String?>(initialValue = att.extractedTextPreview, key1 = att.blobSha256) {
                val loaded = withContext(Dispatchers.IO) {
                    blobStore.readExtractedText(att.blobSha256)
                }
                if (!loaded.isNullOrEmpty()) {
                    value = loaded
                }
            }
            FilePreviewSheet(
                attachment = att,
                onDismiss = { previewAttachment = null },
                blobFile = blobFile,
                fullExtractedText = fullExtractedText,
                fileProviderAuthority = fileProviderAuthority
            )
        }

        if (showCreateNotebookDialog) {
            CreateNotebookDialog(
                onDismiss = { showCreateNotebookDialog = false },
                onConfirm = { title, icon, preset, strictGrounding ->
                    showCreateNotebookDialog = false
                    notebookViewModel.createNotebook(
                        title = title,
                        icon = icon,
                        preset = preset,
                        strictGrounding = strictGrounding
                    ) {
                        viewModel.refreshWorkspace()
                    }
                }
            )
        }

        saveToNotebookTarget?.let { target ->
            SaveToNotebookSheet(
                notebooks = uiState.notebooks,
                initialTitle = target.initialTitle,
                content = target.content,
                initialNotebookId = target.initialNotebookId,
                onDismiss = { saveToNotebookTarget = null },
                onSave = { notebookId, noteTitle, content ->
                    saveToNotebookTarget = null
                    val ref = target.messageId?.let {
                        SourceMessageRef(
                            conversationId = target.conversationId,
                            messageId = it,
                            versionId = ""
                        )
                    }
                    notebookViewModel.saveAiReplyToNote(
                        notebookId = notebookId,
                        title = noteTitle,
                        content = content,
                        sourceMessageRef = ref
                    ) {
                        viewModel.refreshWorkspace()
                        scope.launch {
                            snackbarHostState.showSnackbar("已保存到笔记本")
                        }
                    }
                },
                onQuickCreateAndSave = { notebookTitle, noteTitle, content ->
                    saveToNotebookTarget = null
                    val ref = target.messageId?.let {
                        SourceMessageRef(
                            conversationId = target.conversationId,
                            messageId = it,
                            versionId = ""
                        )
                    }
                    notebookViewModel.createNotebook(title = notebookTitle) { created ->
                        notebookViewModel.saveAiReplyToNote(
                            notebookId = created.id,
                            title = noteTitle,
                            content = content,
                            sourceMessageRef = ref
                        ) {
                            viewModel.refreshWorkspace()
                            scope.launch {
                                snackbarHostState.showSnackbar("已创建笔记本并保存笔记")
                            }
                        }
                    }
                }
            )
        }

        codePreviewTarget?.let { (code, language) ->
            CodePreviewSheet(
                code = code,
                language = language,
                onDismiss = { codePreviewTarget = null }
            )
        }

        renamingConversation?.let { target ->
            RenameTitleDialog(
                dialogTitle = "重命名对话",
                initialValue = target.title,
                onConfirm = { newTitle ->
                    viewModel.renameConversation(target.id, newTitle)
                    renamingConversation = null
                },
                onDismiss = { renamingConversation = null }
            )
        }

        renamingNotebook?.let { target ->
            RenameTitleDialog(
                dialogTitle = "重命名笔记本",
                initialValue = target.title,
                onConfirm = { newTitle ->
                    viewModel.renameNotebook(target.id, newTitle)
                    notebookViewModel.refreshNotebooks()
                    renamingNotebook = null
                },
                onDismiss = { renamingNotebook = null }
            )
        }

        deletingConversation?.let { target ->
            ConfirmDialog(
                title = "删除对话",
                message = "确定要删除「${target.title}」吗？此操作无法撤销。",
                confirmText = "删除",
                destructive = true,
                onConfirm = {
                    haptics.confirm()
                    viewModel.deleteConversation(target.id)
                    deletingConversation = null
                },
                onDismiss = { deletingConversation = null }
            )
        }

        deletingNotebook?.let { target ->
            ConfirmDialog(
                title = "删除笔记本",
                message = "确定要删除笔记本「${target.title}」吗？此操作无法撤销。",
                confirmText = "删除",
                destructive = true,
                onConfirm = {
                    haptics.confirm()
                    notebookViewModel.deleteNotebook(target.id) {
                        viewModel.refreshWorkspace()
                    }
                    deletingNotebook = null
                },
                onDismiss = { deletingNotebook = null }
            )
        }

        val availableUpdate = updateUiState.availableUpdate
        if (updateUiState.showUpdateDialog && availableUpdate != null) {
            AppUpdateDialog(
                uiState = updateUiState,
                release = availableUpdate,
                onUpdateNow = {
                    updateViewModel.startDownloadOrInstall(
                        canRequestPackageInstalls = { ApkInstaller.canRequestPackageInstalls(context) },
                        onLaunchInstall = launchApkInstall
                    )
                },
                onRequestInstallPermission = {
                    runCatching {
                        unknownSourcesPermissionLauncher.launch(
                            ApkInstaller.createUnknownAppSourcesSettingsIntent(context)
                        )
                    }.onFailure {
                        updateViewModel.reportInstallLaunchFailure("无法打开系统安装权限设置，请在系统设置中手动授权。")
                    }
                },
                onCancelDownload = { updateViewModel.cancelDownload() },
                onLater = { updateViewModel.dismissUpdateDialog() },
                onIgnoreVersion = { updateViewModel.ignoreAvailableVersion() },
                onOpenInBrowser = { url ->
                    if (!ApkInstaller.openUrlInBrowser(context, url)) {
                        scope.launch {
                            snackbarHostState.showSnackbar("无法打开浏览器，请手动访问 GitHub Releases")
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun RenameTitleDialog(
    dialogTitle: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (text.isNotBlank()) onConfirm(text.trim())
                },
                enabled = text.isNotBlank()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun sanitizeExportFileName(raw: String): String =
    raw.replace(Regex("[^\\w\\u4e00-\\u9fa5.-]+"), "_").take(64).ifBlank { "export" }

private fun sharePlainText(context: Context, subject: String, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, "分享对话内容").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
