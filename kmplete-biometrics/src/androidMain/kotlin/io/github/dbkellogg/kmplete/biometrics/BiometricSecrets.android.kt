package io.github.dbkellogg.kmplete.biometrics

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt
import io.github.dbkellogg.kmplete.storage.SecureStorage
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual fun platformBiometricSecrets(name: String, invalidateOnNewEnrollment: Boolean): BiometricSecrets =
    AndroidBiometricSecrets(name, invalidateOnNewEnrollment)

/**
 * Each value: a fresh AES-256 key encrypts it (GCM); the store's RSA public key
 * wraps that AES key. The RSA private key stays in the Keystore and only works
 * for a cipher unlocked by a strong biometric scan.
 *
 * The wrapped records sit in an ordinary [SecureStorage], so key names stay
 * hidden and [contains] needs no prompt.
 */
internal class AndroidBiometricSecrets(
    name: String,
    private val invalidateOnNewEnrollment: Boolean,
) : BiometricSecrets {
    private val alias = "kmplete.secrets.$name.rsa"
    private val records = SecureStorage("kmplete.secrets.$name")
    private val biometrics = Biometrics()

    override suspend fun put(key: String, value: ByteArray) {
        // Generating an RSA key in the Keystore can take seconds: keep it off the main thread.
        val record = withContext(Dispatchers.IO) { seal(value) }
        records.putBytes(key, record.encode())
    }

    private fun seal(value: ByteArray): Record {
        val publicKey = keyStore().getCertificate(alias)?.publicKey ?: generateKeyPair()
        // Wrap with a software copy of the public key: the Keystore's own copy is
        // bound to the same authentication as the private key.
        val wrapper =
            Cipher.getInstance(RSA).apply {
                init(Cipher.ENCRYPT_MODE, KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(publicKey.encoded)), OAEP)
            }
        val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val sealer = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, aesKey) }
        return Record(wrapper.doFinal(aesKey.encoded), sealer.iv + sealer.doFinal(value))
    }

    override suspend fun get(key: String, prompt: Prompt): SecretResult {
        val stored = records.getBytes(key) ?: return SecretResult.NotFound

        // Not enrolled, locked out and the like: say so before touching the key,
        // which can't tell them apart from "invalidated".
        when (val availability = biometrics.availability()) {
            is Availability.Available -> Unit
            Availability.NotEnrolled -> return SecretResult.NotAuthenticated(AuthResult.NotEnrolled)
            Availability.NoHardware ->
                return SecretResult.NotAuthenticated(AuthResult.Unavailable(UnavailableReason.HardwareUnavailable, "No biometric hardware."))
            is Availability.LockedOut -> return SecretResult.NotAuthenticated(AuthResult.LockedOut(availability.until))
            is Availability.Unavailable ->
                return SecretResult.NotAuthenticated(AuthResult.Unavailable(availability.reason, availability.message))
        }

        val cipher =
            withContext(Dispatchers.IO) {
                val privateKey = keyStore().getKey(alias, null) as PrivateKey? ?: return@withContext null
                try {
                    Cipher.getInstance(RSA).apply { init(Cipher.DECRYPT_MODE, privateKey, OAEP) }
                } catch (_: KeyPermanentlyInvalidatedException) {
                    null
                }
            } ?: return invalidated()

        val unlocked =
            when (val outcome = showPrompt(prompt, allowDevicePasscode = false, crypto = BiometricPrompt.CryptoObject(cipher))) {
                is PromptOutcome.NotShown -> return SecretResult.NotAuthenticated(outcome.result)
                is PromptOutcome.Done ->
                    if (outcome.result is AuthenticationResult.Success) {
                        (outcome.result as AuthenticationResult.Success).crypto?.cipher
                            ?: return SecretResult.NotAuthenticated(AuthResult.Error("The prompt returned no cipher."))
                    } else {
                        return SecretResult.NotAuthenticated(resultFor(outcome.result))
                    }
            }

        return withContext(Dispatchers.IO) {
            val record = Record.decode(stored)
            val aesKey = SecretKeySpec(unlocked.doFinal(record.wrappedKey), "AES")
            val opener =
                Cipher.getInstance(AES).apply {
                    init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, record.sealed, 0, IV_BYTES))
                }
            SecretResult.Found(opener.doFinal(record.sealed, IV_BYTES, record.sealed.size - IV_BYTES))
        }
    }

    override suspend fun contains(key: String): Boolean = records.contains(key)

    override suspend fun remove(key: String) = records.remove(key)

    override suspend fun clear() {
        records.clear()
        keyStore().deleteEntry(alias)
    }

    /** The key pair is gone or no longer usable, so every secret in this store is unreadable. */
    private suspend fun invalidated(): SecretResult {
        clear()
        return SecretResult.Invalidated
    }

    private fun generateKeyPair(): java.security.PublicKey {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(invalidateOnNewEnrollment)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        // Every use needs its own strong biometric scan.
                        setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    } else {
                        @Suppress("DEPRECATION")
                        setUserAuthenticationValidityDurationSeconds(-1)
                    }
                }.build()
        return KeyPairGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE)
            .apply { initialize(spec) }
            .generateKeyPair()
            .public
    }

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val RSA = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
        const val AES = "AES/GCM/NoPadding"
        const val IV_BYTES = 12

        // The Keystore only supports SHA-1 for OAEP's mask function.
        val OAEP = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
    }
}

/** [wrappedKey] length (2 bytes), [wrappedKey], then the IV and AES-GCM ciphertext. */
internal class Record(val wrappedKey: ByteArray, val sealed: ByteArray) {
    fun encode(): ByteArray =
        byteArrayOf((wrappedKey.size ushr 8).toByte(), wrappedKey.size.toByte()) + wrappedKey + sealed

    companion object {
        fun decode(bytes: ByteArray): Record {
            val length = (bytes[0].toInt() and 0xff shl 8) or (bytes[1].toInt() and 0xff)
            return Record(bytes.copyOfRange(2, 2 + length), bytes.copyOfRange(2 + length, bytes.size))
        }
    }
}
