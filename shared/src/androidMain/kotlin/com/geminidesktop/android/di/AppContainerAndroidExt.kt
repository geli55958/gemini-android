package com.geminidesktop.android.di

import android.content.Context
import com.geminidesktop.android.data.storage.AndroidKeystoreSecretVault
import com.geminidesktop.android.data.storage.SecretVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import okio.Path.Companion.toPath
import java.io.File

/**
 * Android/JVM convenience factory functions matching the original `AppContainer(context)` and
 * `AppContainer(File, ...)` constructor signatures.
 */
fun AppContainer(context: Context): AppContainer {
    val root = File(context.filesDir, "gemini_android_data")
    return AppContainer(
        dataRootDir = root.absolutePath.toPath(),
        secretVault = AndroidKeystoreSecretVault(File(root, "secrets.enc.json"))
    )
}

fun AppContainer(
    dataRootDir: File,
    secretVault: SecretVault = AndroidKeystoreSecretVault(File(dataRootDir, "secrets.enc.json")),
    appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
): AppContainer = AppContainer(
    dataRootDir = dataRootDir.absolutePath.toPath(),
    secretVault = secretVault,
    appScope = appScope
)
