package com.geminidesktop.android.ui.common

import androidx.compose.ui.window.DialogProperties

actual fun nonDraggableSheetDialogProperties(): DialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false
)
