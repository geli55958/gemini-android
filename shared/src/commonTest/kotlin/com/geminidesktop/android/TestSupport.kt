package com.geminidesktop.android

import com.geminidesktop.android.domain.util.AppIdGenerator
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * Shared KMP test utilities safe across Android JVM (`testDebugUnitTest`) and iOS Simulator (`iosSimulatorArm64Test`).
 */
internal object KmpTestSupport {

    fun createTempDir(prefix: String): Path {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "gemini_kmp_${prefix}_${AppIdGenerator.randomUuid()}"
        FileSystem.SYSTEM.createDirectories(dir)
        return dir
    }

    fun deleteTempDir(dir: Path?) {
        if (dir == null) return
        runCatching {
            if (FileSystem.SYSTEM.exists(dir)) {
                FileSystem.SYSTEM.deleteRecursively(dir)
            }
        }
    }

    /**
     * Polls [predicate] using real wall-clock time on [Dispatchers.Default] so tests running inside
     * `runTest` reliably wait for background `Dispatchers.IO` / `viewModelScope` coroutines.
     */
    suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: suspend () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(timeoutMs) {
                while (!predicate()) {
                    delay(15L)
                }
            }
        }
    }

    fun mockHttpClient(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): HttpClient = HttpClient(MockEngine(handler)) {
        expectSuccess = false
    }
}
