package com.geminidesktop.android

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.geminidesktop.android.data.files.ingestUri
import com.geminidesktop.android.data.update.ApkInstaller
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.ui.DebugDemoSeeder
import com.geminidesktop.android.ui.DemoUiDirective
import com.geminidesktop.android.ui.GeminiApp
import com.geminidesktop.android.ui.update.AndroidUpdateOverlayHost
import com.geminidesktop.android.ui.update.AndroidUpdateSettingsCard
import com.geminidesktop.android.viewmodel.AppUpdateViewModel
import com.geminidesktop.android.viewmodel.ChatViewModel
import com.geminidesktop.android.viewmodel.NotebookViewModel
import com.geminidesktop.android.viewmodel.SearchViewModel
import com.geminidesktop.android.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val appContainer by lazy {
        (application as GeminiApplication).container
    }

    private val chatViewModel: ChatViewModel by viewModels {
        ChatViewModel.factory(appContainer)
    }

    private val notebookViewModel: NotebookViewModel by viewModels {
        NotebookViewModel.factory(appContainer)
    }

    private val searchViewModel: SearchViewModel by viewModels {
        SearchViewModel.factory(appContainer.searchEngine)
    }

    private val settingsViewModel: SettingsViewModel by viewModels {
        SettingsViewModel.Factory(
            repository = appContainer.repository,
            blobStore = appContainer.blobStore,
            backupService = appContainer.backupService,
            geminiClient = appContainer.geminiClient,
            openAIClient = appContainer.openAIClient,
            cnCooldownStore = appContainer.cnCooldownStore,
            cnHttpClient = appContainer.cnHttpClient,
            onResetCnRuntime = { appContainer.cnSearchCoordinator.resetRuntimeState() }
        )
    }

    private val appUpdateViewModel: AppUpdateViewModel by viewModels {
        AppUpdateViewModel.Factory(
            releaseChecker = appContainer.releaseChecker,
            apkDownloadManager = appContainer.apkDownloadManager,
            updatesCacheDir = appContainer.updatesCacheDir,
            currentVersion = BuildConfig.VERSION_NAME
        )
    }

    private var demoDirective by mutableStateOf<DemoUiDirective?>(null)
    private var workspaceReadyToDraw: Boolean = false
    private var preDrawListener: ViewTreeObserver.OnPreDrawListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Eagerly instantiate ChatViewModel so local settings/providers hydration starts immediately
        workspaceReadyToDraw = chatViewModel.uiState.value.isWorkspaceLoaded

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        if (savedInstanceState == null) {
            handleIncomingShareIntent(intent)
            handleDebugDemoIntent(intent)
        }
        appUpdateViewModel.runStartupCheckOnce()

        setContent {
            val updateUiState by appUpdateViewModel.uiState.collectAsState()
            GeminiApp(
                viewModel = chatViewModel,
                notebookViewModel = notebookViewModel,
                searchViewModel = searchViewModel,
                settingsViewModel = settingsViewModel,
                fileIngestionService = appContainer.fileIngestionService,
                blobStore = appContainer.blobStore,
                demoDirective = demoDirective,
                hasUpdateBadge = updateUiState.hasBadge,
                settingsUpdateSection = {
                    AndroidUpdateSettingsCard(
                        updateUiState = updateUiState,
                        onCheckForUpdates = { appUpdateViewModel.checkForUpdatesManually() },
                        onOpenUpdateDialog = { appUpdateViewModel.openUpdateDialog() },
                        onOpenReleasesInBrowser = { url ->
                            ApkInstaller.openUrlInBrowser(this@MainActivity, url)
                        }
                    )
                },
                extraOverlayContent = {
                    AndroidUpdateOverlayHost(
                        updateViewModel = appUpdateViewModel,
                        updateUiState = updateUiState
                    )
                },
                onThemeChanged = { isLoaded, isDark ->
                    if (isLoaded) {
                        val style = if (isDark) {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        }
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    }
                },
                onWorkspaceReady = { markWorkspaceReadyToDraw() }
            )
        }

        if (!workspaceReadyToDraw) {
            val contentView = findViewById<View>(android.R.id.content)
            val listener = object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (workspaceReadyToDraw) {
                        if (contentView.viewTreeObserver.isAlive) {
                            contentView.viewTreeObserver.removeOnPreDrawListener(this)
                        }
                        preDrawListener = null
                        return true
                    }
                    return false
                }
            }
            preDrawListener = listener
            contentView.viewTreeObserver.addOnPreDrawListener(listener)
            lifecycleScope.launch {
                delay(STARTUP_PRE_DRAW_TIMEOUT_MS)
                markWorkspaceReadyToDraw()
            }
        }
    }

    override fun onDestroy() {
        val contentView = findViewById<View>(android.R.id.content)
        preDrawListener?.let { listener ->
            if (contentView != null && contentView.viewTreeObserver.isAlive) {
                contentView.viewTreeObserver.removeOnPreDrawListener(listener)
            }
            preDrawListener = null
        }
        super.onDestroy()
    }

    private fun markWorkspaceReadyToDraw() {
        if (workspaceReadyToDraw) return
        workspaceReadyToDraw = true
        val contentView = findViewById<View>(android.R.id.content) ?: return
        preDrawListener?.let { listener ->
            if (contentView.viewTreeObserver.isAlive) {
                contentView.viewTreeObserver.removeOnPreDrawListener(listener)
            }
            preDrawListener = null
        }
        contentView.invalidate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
        handleDebugDemoIntent(intent)
    }

    private fun handleDebugDemoIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null || !intent.hasExtra("demo_scenario")) return
        val scenario = intent.getStringExtra("demo_scenario")?.trim().orEmpty()
        if (scenario.isEmpty()) return

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                DebugDemoSeeder.seedAndResolve(
                    repository = appContainer.repository,
                    scenarioRaw = scenario,
                    isDebugBuild = BuildConfig.DEBUG
                )
            } ?: return@launch

            chatViewModel.refreshWorkspace()
            notebookViewModel.refreshNotebooks()
            settingsViewModel.reload()

            val activeNotebookId = result.activeNotebookId
            val activeConversationId = result.activeConversationId
            val searchQuery = result.searchQuery

            when {
                activeNotebookId != null -> {
                    chatViewModel.setDrawerOpen(false)
                    notebookViewModel.openNotebook(activeNotebookId)
                }
                activeConversationId != null -> {
                    notebookViewModel.closeNotebook()
                    chatViewModel.setDrawerOpen(false)
                    chatViewModel.selectConversation(activeConversationId)
                }
                else -> {
                    notebookViewModel.closeNotebook()
                    chatViewModel.newChat()
                    chatViewModel.setDrawerOpen(result.openDrawer)
                }
            }

            if (!searchQuery.isNullOrBlank()) {
                searchViewModel.setQuery(searchQuery)
            }
            demoDirective = result.directive
        }
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val sharedUris = when (action) {
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            )
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java
            ).orEmpty()
            else -> emptyList()
        }
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()

        if (sharedUris.isEmpty() && sharedText.isEmpty()) return

        lifecycleScope.launch {
            val ingested = mutableListOf<Attachment>()
            withContext(Dispatchers.IO) {
                for (uri in sharedUris) {
                    runCatching {
                        appContainer.fileIngestionService.ingestUri(contentResolver, uri)
                    }.onSuccess { ingested += it }
                }
                if (sharedText.isNotEmpty()) {
                    val snippetTitle = sharedSubject.ifEmpty { "shared_snippet.txt" }
                    runCatching {
                        appContainer.fileIngestionService.ingestTextSnippet(
                            text = sharedText,
                            title = snippetTitle,
                            languageExtension = "txt"
                        )
                    }.onSuccess { ingested += it }
                }
            }
            if (ingested.isNotEmpty()) {
                notebookViewModel.closeNotebook()
                chatViewModel.addPendingAttachments(ingested)
            }
        }
    }

    companion object {
        private const val STARTUP_PRE_DRAW_TIMEOUT_MS = 1_500L
    }
}
