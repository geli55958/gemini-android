@file:OptIn(ExperimentalForeignApi::class)

package com.geminidesktop.android.di

import com.geminidesktop.android.data.storage.IosKeychainSecretVault
import kotlinx.cinterop.ExperimentalForeignApi
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/**
 * Resolves the iOS Application Support directory for app data storage (excluded from user-visible
 * Files app and protected by the iOS app sandbox).
 */
fun defaultIosDataRootDir(): Path {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null
    )
    val base = url?.path?.trimEnd('/') ?: "/tmp"
    return "$base/gemini_ios_data".toPath()
}

/**
 * Creates a production iOS [AppContainer] wired with Okio storage and [IosKeychainSecretVault].
 */
fun createIosAppContainer(): AppContainer = AppContainer(
    dataRootDir = defaultIosDataRootDir(),
    secretVault = IosKeychainSecretVault()
)
