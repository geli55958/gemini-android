package com.geminidesktop.android.domain.util

import platform.Foundation.NSRecursiveLock

actual class PlatformLock actual constructor() {
    @PublishedApi
    internal val nativeLock = NSRecursiveLock()

    actual inline fun <T> withLock(block: () -> T): T {
        nativeLock.lock()
        return try {
            block()
        } finally {
            nativeLock.unlock()
        }
    }
}
