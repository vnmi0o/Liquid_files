/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Protects what is written to disk. */
interface SyncCipher {
    fun encrypt(text: String): String

    /** Null if it cannot be read with this key. */
    fun decrypt(text: String): String?
}

/** With a key that Android keeps and never hands out. */
class SyncKeystoreCipher : SyncCipher {
    override fun encrypt(text: String): String =
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, synchronized(LOCK) { key() ?: newKey() })
            Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
        } catch (e: GeneralSecurityException) {
            throw IOException(e)
        } catch (e: ProviderException) {
            throw IOException(e)
        }

    override fun decrypt(text: String): String? =
        try {
            val sealed = Base64.decode(text, Base64.NO_WRAP)
            key()?.let { key ->
                val cipher = Cipher.getInstance(TRANSFORMATION)
                val spec = GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES)
                cipher.init(Cipher.DECRYPT_MODE, key, spec)
                String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES))
            }
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: ProviderException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun key(): SecretKey? =
        KeyStore.getInstance(PROVIDER).run {
            load(null)
            getKey(ALIAS, null) as SecretKey?
        }

    private fun newKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            init(
                KeyGenParameterSpec.Builder(ALIAS, purposes)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "sync"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        val LOCK = Any()
    }
}
