package org.documinder.android.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class VaultCipher {
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized
    private fun key(create: Boolean): SecretKey {
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "The vault key is unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    fun encrypt(scope: String, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        cipher.updateAAD(scope.encodeToByteArray())
        val encrypted = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(1 + cipher.iv.size + encrypted.size)
            .put(FORMAT_VERSION).put(cipher.iv).put(encrypted).array()
    }

    fun decrypt(scope: String, bytes: ByteArray): ByteArray {
        require(bytes.size >= 29 && bytes[0] == FORMAT_VERSION) { "Invalid vault data" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, bytes, 1, 12))
        cipher.updateAAD(scope.encodeToByteArray())
        return cipher.doFinal(bytes, 13, bytes.size - 13)
    }

    private companion object {
        const val ALIAS = "documinder-records-v1"
        const val FORMAT_VERSION: Byte = 1
    }
}
