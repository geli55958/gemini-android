package com.geminidesktop.android.shared

/**
 * Returns the host OS and runtime version string (Android / iOS) for cross-platform diagnostics.
 */
expect fun currentPlatformName(): String
