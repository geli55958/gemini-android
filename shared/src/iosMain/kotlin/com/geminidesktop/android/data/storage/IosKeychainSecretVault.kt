@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.geminidesktop.android.data.storage

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy

/**
 * Apple Keychain Services backed [SecretVault] for iOS (`platform.Security`).
 *
 * Uses `CFDictionaryCreateMutable` with explicit `CFBridgingRetain`/`CFRelease` lifecycle
 * management and stores each API key with [kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly].
 */
class IosKeychainSecretVault(
    private val serviceName: String = DEFAULT_SERVICE_NAME
) : SecretVault {

    private val mutex = Mutex()

    override suspend fun setSecret(keyRef: String, secret: String): Unit = mutex.withLock {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            deleteSecretLocked(keyRef)
            return@withLock
        }
        val secretData = bytesToNsData(trimmed.encodeToByteArray())
        withRetained(serviceName, keyRef, secretData) { serviceCf, accountCf, dataCf ->
            val queryEntries = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecClass to kSecClassGenericPassword,
                kSecAttrService to serviceCf,
                kSecAttrAccount to accountCf
            )
            val updateEntries = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecValueData to dataCf,
                kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            )
            withCfDictionary(queryEntries) { queryRef ->
                val updateStatus = withCfDictionary(updateEntries) { attrsRef ->
                    SecItemUpdate(queryRef, attrsRef)
                }
                if (updateStatus == errSecItemNotFound) {
                    val addStatus = withCfDictionary(queryEntries + updateEntries) { addRef ->
                        SecItemAdd(addRef, null)
                    }
                    if (addStatus != errSecSuccess) {
                        error("iOS Keychain SecItemAdd failed with OSStatus=$addStatus")
                    }
                } else if (updateStatus != errSecSuccess) {
                    error("iOS Keychain SecItemUpdate failed with OSStatus=$updateStatus")
                }
            }
        }
    }

    override suspend fun getSecret(keyRef: String): String? = mutex.withLock {
        withRetained(serviceName, keyRef) { serviceCf, accountCf ->
            val queryEntries = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecClass to kSecClassGenericPassword,
                kSecAttrService to serviceCf,
                kSecAttrAccount to accountCf,
                kSecReturnData to kCFBooleanTrue,
                kSecMatchLimit to kSecMatchLimitOne
            )
            withCfDictionary(queryEntries) { queryRef ->
                memScoped {
                    val resultRef = alloc<CFTypeRefVar>()
                    val status = SecItemCopyMatching(queryRef, resultRef.ptr)
                    if (status != errSecSuccess) return@withCfDictionary null
                    val raw = resultRef.value ?: return@withCfDictionary null
                    val data = CFBridgingRelease(raw) as? NSData ?: return@withCfDictionary null
                    nsDataToBytes(data).decodeToString()
                }
            }
        }
    }

    override suspend fun deleteSecret(keyRef: String): Unit = mutex.withLock {
        deleteSecretLocked(keyRef)
    }

    override suspend fun hasSecret(keyRef: String): Boolean = mutex.withLock {
        withRetained(serviceName, keyRef) { serviceCf, accountCf ->
            val queryEntries = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecClass to kSecClassGenericPassword,
                kSecAttrService to serviceCf,
                kSecAttrAccount to accountCf,
                kSecMatchLimit to kSecMatchLimitOne
            )
            withCfDictionary(queryEntries) { queryRef ->
                SecItemCopyMatching(queryRef, null) == errSecSuccess
            }
        }
    }

    override suspend fun clearAll(): Unit = mutex.withLock {
        withRetained(serviceName) { serviceCf ->
            val queryEntries = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecClass to kSecClassGenericPassword,
                kSecAttrService to serviceCf
            )
            withCfDictionary(queryEntries) { queryRef ->
                SecItemDelete(queryRef)
            }
        }
    }

    private fun deleteSecretLocked(keyRef: String) {
        withRetained(serviceName, keyRef) { serviceCf, accountCf ->
            val queryEntries = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecClass to kSecClassGenericPassword,
                kSecAttrService to serviceCf,
                kSecAttrAccount to accountCf
            )
            withCfDictionary(queryEntries) { queryRef ->
                SecItemDelete(queryRef)
            }
        }
    }

    private inline fun <T> withRetained(a: Any, block: (CFTypeRef?) -> T): T {
        val ra = CFBridgingRetain(a)
        return try {
            block(ra)
        } finally {
            if (ra != null) CFRelease(ra)
        }
    }

    private inline fun <T> withRetained(a: Any, b: Any, block: (CFTypeRef?, CFTypeRef?) -> T): T {
        val ra = CFBridgingRetain(a)
        val rb = CFBridgingRetain(b)
        return try {
            block(ra, rb)
        } finally {
            if (rb != null) CFRelease(rb)
            if (ra != null) CFRelease(ra)
        }
    }

    private inline fun <T> withRetained(
        a: Any,
        b: Any,
        c: Any,
        block: (CFTypeRef?, CFTypeRef?, CFTypeRef?) -> T
    ): T {
        val ra = CFBridgingRetain(a)
        val rb = CFBridgingRetain(b)
        val rc = CFBridgingRetain(c)
        return try {
            block(ra, rb, rc)
        } finally {
            if (rc != null) CFRelease(rc)
            if (rb != null) CFRelease(rb)
            if (ra != null) CFRelease(ra)
        }
    }

    private inline fun <T> withCfDictionary(
        entries: List<Pair<CFTypeRef?, CFTypeRef?>>,
        block: (CFDictionaryRef?) -> T
    ): T {
        val dict = CFDictionaryCreateMutable(null, entries.size.convert(), null, null)
            ?: error("CFDictionaryCreateMutable returned null")
        return try {
            for ((k, v) in entries) {
                if (k != null && v != null) {
                    CFDictionaryAddValue(dict, k, v)
                }
            }
            block(dict)
        } finally {
            CFRelease(dict)
        }
    }

    private fun bytesToNsData(bytes: ByteArray): NSData {
        if (bytes.isEmpty()) return NSData()
        return bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
    }

    private fun nsDataToBytes(data: NSData): ByteArray {
        val length = data.length.toInt()
        if (length == 0) return ByteArray(0)
        val out = ByteArray(length)
        val src = data.bytes ?: return ByteArray(0)
        out.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, data.length)
        }
        return out
    }

    companion object {
        const val DEFAULT_SERVICE_NAME = "com.geminidesktop.ios.secret_vault.v1"
    }
}
