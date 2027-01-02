package com.geminidesktop.android.data.storage

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Cross-platform abstraction for storing sensitive provider API keys without persisting plaintext on disk.
 */
interface SecretVault {
    suspend fun setSecret(keyRef: String, secret: String)
    suspend fun getSecret(keyRef: String): String?
    suspend fun deleteSecret(keyRef: String)
    suspend fun hasSecret(keyRef: String): Boolean
    suspend fun clearAll()

    companion object {
        fun maskApiKey(rawKey: String?): String {
            val trimmed = rawKey?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            if (trimmed.length <= 8) return "••••"
            return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
        }
    }
}

/**
 * In-memory [SecretVault] for unit tests and ephemeral environments.
 */
class InMemorySecretVault : SecretVault {
    private val mutex = Mutex()
    private val store = mutableMapOf<String, String>()

    override suspend fun setSecret(keyRef: String, secret: String): Unit = mutex.withLock {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            store.remove(keyRef)
        } else {
            store[keyRef] = trimmed
        }
    }

    override suspend fun getSecret(keyRef: String): String? = mutex.withLock {
        store[keyRef]
    }

    override suspend fun deleteSecret(keyRef: String): Unit = mutex.withLock {
        store.remove(keyRef)
    }

    override suspend fun hasSecret(keyRef: String): Boolean = mutex.withLock {
        store.containsKey(keyRef)
    }

    override suspend fun clearAll() = mutex.withLock {
        store.clear()
    }
}
