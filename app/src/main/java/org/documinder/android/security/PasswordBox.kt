package org.documinder.android.security

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object PasswordBox {
    private val magic = byteArrayOf(0x44, 0x4D, 0x4E, 0x44, 1)
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private const val ITERATIONS = 600_000
    val overhead = magic.size + SALT_BYTES + NONCE_BYTES + TAG_BYTES
    private val random = SecureRandom()

    fun seal(password: CharArray, plaintext: ByteArray): ByteArray {
        require(password.size in 12..256)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = magic + salt + nonce
        return header + cipher(Cipher.ENCRYPT_MODE, password, header).doFinal(plaintext)
    }

    fun open(password: CharArray, encrypted: ByteArray): ByteArray {
        require(password.size in 12..256)
        require(encrypted.size >= overhead && magic.indices.all { encrypted[it] == magic[it] })
        val dataOffset = overhead - TAG_BYTES
        return cipher(Cipher.DECRYPT_MODE, password, encrypted.copyOfRange(0, dataOffset))
            .doFinal(encrypted, dataOffset, encrypted.size - dataOffset)
    }

    private fun cipher(mode: Int, password: CharArray, header: ByteArray): Cipher {
        val salt = header.copyOfRange(magic.size, magic.size + SALT_BYTES)
        val nonce = header.copyOfRange(magic.size + SALT_BYTES, header.size)
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val bytes = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(bytes, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(header)
            }
        } finally {
            bytes.fill(0)
        }
    }
}

internal class WipingBuffer : ByteArrayOutputStream() {
    override fun close() {
        buf.fill(0)
        reset()
        super.close()
    }
}
