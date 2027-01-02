package com.geminidesktop.android.shared

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/**
 * Primary SwiftUI entry point exported in `Shared.framework` as
 * `MainViewControllerKt.MainViewController()`.
 */
fun MainViewController(): UIViewController = ComposeUIViewController {
    KmpSmokeScreen()
}
