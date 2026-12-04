package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.pinDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "calcvault_secure_pin_store",
)

class PinStorageRepository(private val context: Context) {

    private object Keys {
        val PIN_PAYLOAD = stringPreferencesKey("encrypted_pin_payload_v1")
    }

    val hasPinFlow: Flow<Boolean> = context.pinDataStore.data.map { prefs ->
        !prefs[Keys.PIN_PAYLOAD].isNullOrBlank()
    }

    suspend fun isPinSet(): Boolean = hasPinFlow.first()

    suspend fun savePin(pin: String) = withContext(Dispatchers.IO) {
        require(pin.length == PIN_LENGTH && pin.all { it.isDigit() }) {
            "PIN must be exactly $PIN_LENGTH digits"
        }
        val salt = ByteArray(SALT_BYTES).apply { SecureRandom().nextBytes(this) }
        val hash = derivePinHash(pin, salt)
        val rawRecord = "${encodeBase64(salt)}:${encodeBase64(hash)}"
        val storedValue = encryptWithKeystore(rawRecord) ?: "PLAIN_HASH:$rawRecord"
        context.pinDataStore.edit { prefs ->
            prefs[Keys.PIN_PAYLOAD] = storedValue
        }
    }

    suspend fun verifyPin(pin: String): Boolean = withContext(Dispatchers.IO) {
        if (pin.length != PIN_LENGTH || !pin.all { it.isDigit() }) return@withContext false
        val storedValue = context.pinDataStore.data.first()[Keys.PIN_PAYLOAD] ?: return@withContext false
        val rawRecord = if (storedValue.startsWith("PLAIN_HASH:")) {
            storedValue.removePrefix("PLAIN_HASH:")
        } else {
            decryptWithKeystore(storedValue) ?: return@withContext false
        }
        val parts = rawRecord.split(":")
        if (parts.size != 2) return@withContext false
        val salt = decodeBase64(parts[0]) ?: return@withContext false
        val expectedHash = decodeBase64(parts[1]) ?: return@withContext false
        val candidateHash = derivePinHash(pin, salt)
        MessageDigest.isEqual(expectedHash, candidateHash)
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
        return runCatching {
            val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, HASH_BITS)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        }.getOrElse {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(salt)
            md.digest(pin.toByteArray(Charsets.UTF_8))
        }
    }

    private fun getOrCreateAesKey(): SecretKey? = runCatching {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return@runCatching existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        keyGenerator.generateKey()
    }.getOrNull()

    private fun encryptWithKeystore(plaintext: String): String? = runCatching {
        val secretKey = getOrCreateAesKey() ?: return null
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        "KS_GCM:${encodeBase64(iv)}:${encodeBase64(ciphertext)}"
    }.getOrNull()

    private fun decryptWithKeystore(encoded: String): String? = runCatching {
        if (!encoded.startsWith("KS_GCM:")) return null
        val parts = encoded.split(":")
        if (parts.size != 3) return null
        val iv = decodeBase64(parts[1]) ?: return null
        val ciphertext = decodeBase64(parts[2]) ?: return null
        val secretKey = getOrCreateAesKey() ?: return null
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    private fun encodeBase64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decodeBase64(text: String): ByteArray? = runCatching {
        Base64.decode(text, Base64.NO_WRAP)
    }.getOrNull()

    companion object {
        const val PIN_LENGTH = 4
        private const val SALT_BYTES = 16
        private const val PBKDF2_ITERATIONS = 65_536
        private const val HASH_BITS = 256
        private const val GCM_TAG_BITS = 128
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "calcvault_pin_aes_gcm_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
