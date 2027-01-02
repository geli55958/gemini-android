package com.geminidesktop.android.data.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.geminidesktop.android.domain.util.AppBase64
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import okio.Path
import okio.Path.Companion.toPath
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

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
 * Android Keystore backed AES-256-GCM [SecretVault].
 * Encrypts each secret individually and stores only ciphertext + IV in `secrets.enc.json`.
 */
class AndroidKeystoreSecretVault(
    private val storagePath: Path,
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : SecretVault {

    constructor(
        storageFile: File,
        keyAlias: String = DEFAULT_KEY_ALIAS
    ) : this(
        storagePath = storageFile.absolutePath.toPath(),
        keyAlias = keyAlias
    )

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
        val ciphertext = cipher.doFinal(trimmed.encodeToByteArray())

        val record = EncryptedSecretRecord(
            ivBase64 = AppBase64.encodeToString(iv),
            ciphertextBase64 = AppBase64.encodeToString(ciphertext)
        )
        val envelope = loadEnvelopeLocked()
        val updated = envelope.copy(secrets = envelope.secrets + (keyRef to record))
        AtomicFileStore.writeJsonAtomic(storagePath, updated)
    }

    override suspend fun getSecret(keyRef: String): String? = mutex.withLock {
        val record = loadEnvelopeLocked().secrets[keyRef] ?: return@withLock null
        val secretKey = getExistingSecretKey() ?: return@withLock null
        return@withLock runCatching {
            val iv = AppBase64.decode(record.ivBase64)
            val ciphertext = AppBase64.decode(record.ciphertextBase64)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            cipher.doFinal(ciphertext).decodeToString()
        }.getOrNull()
    }

    override suspend fun deleteSecret(keyRef: String) = mutex.withLock {
        deleteSecretLocked(keyRef)
    }

    override suspend fun hasSecret(keyRef: String): Boolean = mutex.withLock {
        loadEnvelopeLocked().secrets.containsKey(keyRef)
    }

    override suspend fun clearAll(): Unit = mutex.withLock {
        AtomicFileStore.deleteQuietly(storagePath)
    }

    private fun deleteSecretLocked(keyRef: String) {
        val envelope = loadEnvelopeLocked()
        if (envelope.secrets.containsKey(keyRef)) {
            val updated = envelope.copy(secrets = envelope.secrets - keyRef)
            AtomicFileStore.writeJsonAtomic(storagePath, updated)
        }
    }

    private fun loadEnvelopeLocked(): EncryptedSecretEnvelope {
        return AtomicFileStore.readJsonOrNull<EncryptedSecretEnvelope>(storagePath)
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
