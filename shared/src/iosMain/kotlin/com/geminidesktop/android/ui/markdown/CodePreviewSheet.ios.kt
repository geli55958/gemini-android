@file:OptIn(ExperimentalForeignApi::class)

package com.geminidesktop.android.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

private class SandboxedHtmlState(var lastHtml: String = "")

private class SandboxedNavigationDelegate : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit
    ) {
        val scheme = decidePolicyForNavigationAction.request.URL?.scheme?.lowercase()
        val allow = scheme == null || scheme == "about" || scheme == "data"
        decisionHandler(
            if (allow) {
                WKNavigationActionPolicy.WKNavigationActionPolicyAllow
            } else {
                WKNavigationActionPolicy.WKNavigationActionPolicyCancel
            }
        )
    }
}

@Composable
actual fun PlatformHtmlPreviewWebView(
    html: String,
    baseUrl: String?,
    modifier: Modifier
) {
    // Retain strong references to delegate & state since WKWebView.navigationDelegate is weak.
    val delegate = remember { SandboxedNavigationDelegate() }
    val state = remember { SandboxedHtmlState() }

    UIKitView(
        modifier = modifier,
        factory = {
            val config = WKWebViewConfiguration().apply {
                websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
            }
            WKWebView(frame = CGRectZero.readValue(), configuration = config).apply {
                navigationDelegate = delegate
                state.lastHtml = html
                val nsBaseUrl = baseUrl?.let { NSURL.URLWithString(it) }
                loadHTMLString(html, baseURL = nsBaseUrl)
            }
        },
        update = { webView ->
            if (state.lastHtml != html) {
                state.lastHtml = html
                val nsBaseUrl = baseUrl?.let { NSURL.URLWithString(it) }
                webView.loadHTMLString(html, baseURL = nsBaseUrl)
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.navigationDelegate = null
        }
    )
}
