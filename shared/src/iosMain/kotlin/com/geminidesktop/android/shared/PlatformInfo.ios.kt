package com.geminidesktop.android.shared

import platform.UIKit.UIDevice

actual fun currentPlatformName(): String {
    val device = UIDevice.currentDevice
    return "${device.systemName} ${device.systemVersion}"
}
