package com.geminidesktop.android

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.ui.DebugDemoSeeder
import com.geminidesktop.android.ui.DemoUiDirective
import com.geminidesktop.android.ui.GeminiApp
import com.geminidesktop.android.viewmodel.ChatViewModel
import com.geminidesktop.android.viewmodel.NotebookViewModel
import com.geminidesktop.android.viewmodel.SearchViewModel
import com.geminidesktop.android.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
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

    private var demoDirective by mutableStateOf<DemoUiDirective?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

        setContent {
            GeminiApp(
                viewModel = chatViewModel,
                notebookViewModel = notebookViewModel,
                searchViewModel = searchViewModel,
                settingsViewModel = settingsViewModel,
                fileIngestionService = appContainer.fileIngestionService,
                blobStore = appContainer.blobStore,
                demoDirective = demoDirective
            )
        }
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
                DebugDemoSeeder.seedAndResolve(appContainer.repository, scenario)
            } ?: return@launch

            chatViewModel.refreshWorkspace()
            notebookViewModel.refreshNotebooks()
            settingsViewModel.reload()

            when {
                result.activeNotebookId != null -> {
                    chatViewModel.setDrawerOpen(false)
                    notebookViewModel.openNotebook(result.activeNotebookId)
                }
                result.activeConversationId != null -> {
                    notebookViewModel.closeNotebook()
                    chatViewModel.setDrawerOpen(false)
                    chatViewModel.selectConversation(result.activeConversationId)
                }
                else -> {
                    notebookViewModel.closeNotebook()
                    chatViewModel.newChat()
                    chatViewModel.setDrawerOpen(result.openDrawer)
                }
            }

            if (!result.searchQuery.isNullOrBlank()) {
                searchViewModel.setQuery(result.searchQuery)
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
}
