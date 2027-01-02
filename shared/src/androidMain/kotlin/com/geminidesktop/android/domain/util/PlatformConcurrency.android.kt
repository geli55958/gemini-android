package com.geminidesktop.android.domain.util

actual class PlatformLock actual constructor() {
    @PublishedApi
    internal val monitor = Any()

    actual inline fun <T> withLock(block: () -> T): T = synchronized(monitor) { block() }
}
