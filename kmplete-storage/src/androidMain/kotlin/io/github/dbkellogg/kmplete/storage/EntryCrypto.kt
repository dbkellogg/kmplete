package io.github.dbkellogg.kmplete.storage

import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/** Seals entries and names them. */
internal interface EntryCrypto {
    /**
     * True when the keys were made just now. Anything already stored was sealed
     * under keys that are gone (a backup restored onto another phone, say), so it
     * can't be read.
     */
    val keysAreNew: Boolean

    /** The id an entry for [key] is stored under: not reversible to the key. */
    fun entryId(key: String): String

    fun seal(plain: ByteArray, associated: ByteArray): ByteArray

    /** @throws javax.crypto.AEADBadTagException if [sealed] was changed or sealed differently. */
    fun open(sealed: ByteArray, associated: ByteArray): ByteArray
}

/** AES-256-GCM for values and HMAC-SHA256 for ids, with whatever keys it's given. */
internal class JcaEntryCrypto(
    private val aesKey: SecretKey,
    private val macKey: SecretKey,
    override val keysAreNew: Boolean,
) : EntryCrypto {
    override fun entryId(key: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(macKey)
        return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(mac.doFinal(key.encodeToByteArray()))
    }

    override fun seal(plain: ByteArray, associated: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The cipher picks a fresh random IV; the Keystore insists on it.
        cipher.init(Cipher.ENCRYPT_MODE, aesKey)
        cipher.updateAAD(associated)
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "Unexpected IV size ${iv.size}" }
        return iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray, associated: ByteArray): ByteArray {
        require(sealed.size > IV_BYTES) { "Too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        cipher.updateAAD(associated)
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/**
 * The store's keys in the Android Keystore, made on first use. The keys never
 * leave the Keystore (or the device's secure hardware, where it has some).
 */
internal fun keystoreCrypto(alias: String): EntryCrypto {
    val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    val aesAlias = "$alias.aes"
    val macAlias = "$alias.hmac"
    val haveBoth = keyStore.containsAlias(aesAlias) && keyStore.containsAlias(macAlias)
    if (!haveBoth) {
        // One without the other is no use: start both again.
        keyStore.deleteEntry(aesAlias)
        keyStore.deleteEntry(macAlias)
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec
                    .Builder(aesAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE).run {
            init(KeyGenParameterSpec.Builder(macAlias, KeyProperties.PURPOSE_SIGN).build())
            generateKey()
        }
    }
    return JcaEntryCrypto(
        aesKey = keyStore.getKey(aesAlias, null) as SecretKey,
        macKey = keyStore.getKey(macAlias, null) as SecretKey,
        keysAreNew = !haveBoth,
    )
}

private const val KEYSTORE = "AndroidKeyStore"
