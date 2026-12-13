package com.geminidesktop.android.data.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Abstraction for storing sensitive provider API keys without persisting plaintext on disk.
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

@Serializable
private data class EncryptedSecretRecord(
    val ivBase64: String,
    val ciphertextBase64: String
)

@Serializable
private data class EncryptedSecretEnvelope(
    val schemaVersion: Int = 1,
    val secrets: Map<String, EncryptedSecretRecord> = emptyMap()
)

/**
 * Android Keystore backed AES-256-GCM SecretVault.
 * Encrypts each secret individually and stores only ciphertext + IV in `secrets.enc.json`.
 */
class AndroidKeystoreSecretVault(
    private val storageFile: File,
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : SecretVault {

    private val mutex = Mutex()

    override suspend fun setSecret(keyRef: String, secret: String) = mutex.withLock {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            deleteSecretLocked(keyRef)
            return@withLock
        }
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8))

        val record = EncryptedSecretRecord(
            ivBase64 = Base64.getEncoder().encodeToString(iv),
            ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertext)
        )
        val envelope = loadEnvelopeLocked()
        val updated = envelope.copy(secrets = envelope.secrets + (keyRef to record))
        AtomicFileStore.writeJsonAtomic(storageFile, updated)
    }

    override suspend fun getSecret(keyRef: String): String? = mutex.withLock {
        val record = loadEnvelopeLocked().secrets[keyRef] ?: return@withLock null
        val secretKey = getExistingSecretKey() ?: return@withLock null
        return@withLock runCatching {
            val iv = Base64.getDecoder().decode(record.ivBase64)
            val ciphertext = Base64.getDecoder().decode(record.ciphertextBase64)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    override suspend fun deleteSecret(keyRef: String) = mutex.withLock {
        deleteSecretLocked(keyRef)
    }

    override suspend fun hasSecret(keyRef: String): Boolean = mutex.withLock {
        loadEnvelopeLocked().secrets.containsKey(keyRef)
    }

    override suspend fun clearAll(): Unit = mutex.withLock {
        AtomicFileStore.deleteQuietly(storageFile)
    }

    private fun deleteSecretLocked(keyRef: String) {
        val envelope = loadEnvelopeLocked()
        if (envelope.secrets.containsKey(keyRef)) {
            val updated = envelope.copy(secrets = envelope.secrets - keyRef)
            AtomicFileStore.writeJsonAtomic(storageFile, updated)
        }
    }

    private fun loadEnvelopeLocked(): EncryptedSecretEnvelope {
        return AtomicFileStore.readJsonOrNull<EncryptedSecretEnvelope>(storageFile)
            ?: EncryptedSecretEnvelope()
    }

    private fun getExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(keyAlias, null) as? SecretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        getExistingSecretKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val AES_KEY_SIZE_BITS = 256
        private const val GCM_TAG_LENGTH_BITS = 128
        const val DEFAULT_KEY_ALIAS = "gemini_android_secret_vault_v1"
    }
}

/**
 * In-memory SecretVault for JVM unit tests and non-Android test environments.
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
