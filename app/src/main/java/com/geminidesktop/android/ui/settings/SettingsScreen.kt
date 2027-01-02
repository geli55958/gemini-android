package com.geminidesktop.android.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiTheme
import com.geminidesktop.android.viewmodel.AppUpdateUiState
import com.geminidesktop.android.viewmodel.SettingsViewModel

enum class SettingsSection(val label: String) {
    PROVIDERS("API 与模型"),
    CN_SEARCH("国内补盲"),
    MEMORY("全局记忆"),
    APPEARANCE("外观与主题"),
    PROFILE("个人资料与常规"),
    GENERATION("生成参数"),
    GESTURES("手势与操作"),
    DATA("数据与存储")
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    initialSection: SettingsSection = SettingsSection.PROVIDERS,
    updateUiState: AppUpdateUiState = AppUpdateUiState(),
    onCheckForUpdates: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    onOpenReleasesInBrowser: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val colors = GeminiTheme.colors
    var activeSection by rememberSaveable { mutableStateOf(initialSection) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        containerColor = colors.bgCanvas,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bgCanvas)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = GeminiTheme.bodyFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsSection.entries.forEach { section ->
                        val selected = section == activeSection
                        val showDot = section == SettingsSection.PROFILE && updateUiState.hasBadge
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (selected) colors.bgSurfaceActive else colors.bgSurfaceTonal
                                )
                                .clickable { activeSection = section }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = section.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) colors.accentPrimary else colors.textSecondary
                                )
                                if (showDot) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(colors.statusDanger)
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (activeSection) {
                SettingsSection.PROVIDERS -> ProvidersSettingsSection(
                    providers = uiState.providers,
                    isTestingConnection = uiState.isTestingConnection,
                    isFetchingModels = uiState.isFetchingModels,
                    testResult = uiState.testResult,
                    onSaveProvider = viewModel::saveProvider,
                    onDeleteProvider = viewModel::deleteProvider,
                    onTestConnection = { protocol, baseUrl, draftKey, existingId ->
                        viewModel.testConnection(protocol, baseUrl, draftKey, existingId)
                    },
                    onFetchModels = { protocol, baseUrl, draftKey, existingId ->
                        viewModel.fetchModels(protocol, baseUrl, draftKey, existingId)
                    },
                    onClearTestResult = viewModel::clearTestResult
                )

                SettingsSection.CN_SEARCH -> CnSearchSettingsSection(
                    cnSearch = uiState.settings.cnSearch,
                    engineStatuses = uiState.cnEngineStatuses,
                    resetConfirmed = uiState.cnResetConfirmed,
                    onModeChange = viewModel::updateCnSearchMode,
                    onEngineToggle = viewModel::setCnEngineEnabled,
                    onTimeoutChange = viewModel::updateCnSearchTimeout,
                    onResetRuntime = viewModel::resetCnSearchState,
                    onRefreshStatuses = viewModel::refreshCnEngineStatuses
                )

                SettingsSection.MEMORY -> MemorySettingsSection(
                    memorySettings = uiState.settings.memory,
                    memories = uiState.memories,
                    onToggleGlobalMemory = viewModel::updateGlobalMemoryEnabled,
                    onToggleAutoExtract = viewModel::updateAutoExtractMemory,
                    onToggleCrossChatRecall = viewModel::updateCrossChatRecallEnabled,
                    onMaxRecallSnippetsChange = viewModel::updateMaxRecallSnippets,
                    onAddMemory = viewModel::addMemory,
                    onUpdateMemory = viewModel::updateMemory,
                    onToggleMemoryEntry = viewModel::toggleMemory,
                    onDeleteMemoryEntry = viewModel::deleteMemory,
                    onClearAllMemories = viewModel::clearAllMemories
                )

                SettingsSection.APPEARANCE -> AppearanceSettingsSection(
                    settings = uiState.settings,
                    onThemeChange = viewModel::updateTheme,
                    onThemeToneChange = viewModel::updateThemeTone,
                    onFontPresetChange = viewModel::updateFontPreset,
                    onBodyFontSizeChange = viewModel::updateBodyFontSizeSp
                )

                SettingsSection.PROFILE -> ProfileGeneralSection(
                    profile = uiState.settings.profile,
                    generation = uiState.settings.generation,
                    onSaveDisplayName = viewModel::updateDisplayName,
                    onUpdateAvatar = viewModel::updateAvatar,
                    onShowMessage = viewModel::showStatusMessage,
                    onUpdateGeneration = viewModel::updateGeneration,
                    updateUiState = updateUiState,
                    onCheckForUpdates = onCheckForUpdates,
                    onOpenUpdateDialog = onOpenUpdateDialog,
                    onOpenReleasesInBrowser = onOpenReleasesInBrowser
                )

                SettingsSection.GENERATION -> GenerationSettingsSection(
                    generation = uiState.settings.generation,
                    onUpdateGeneration = viewModel::updateGeneration
                )

                SettingsSection.GESTURES -> GesturesSettingsSection(
                    generation = uiState.settings.generation,
                    onUpdateGeneration = viewModel::updateGeneration
                )

                SettingsSection.DATA -> DataStorageSection(
                    stats = uiState.storageStats,
                    onExportBackupJson = viewModel::exportBackupJson,
                    onImportBackupJson = viewModel::importBackupJson,
                    onCleanBlobs = viewModel::cleanUnreferencedBlobs,
                    onClearAllData = viewModel::clearAllData
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
