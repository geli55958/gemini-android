package com.geminidesktop.android.shared

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.geminidesktop.android.di.createIosAppContainer
import com.geminidesktop.android.ui.GeminiApp
import platform.UIKit.UIViewController

/**
 * Primary SwiftUI entry point exported in `Shared.framework` as
 * `MainViewControllerKt.MainViewController()`.
 */
fun MainViewController(): UIViewController = ComposeUIViewController {
    val container = remember { createIosAppContainer() }
    GeminiApp(container = container)
}
