package com.example.vpn

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class TunnelCrypto(psk: String) {
    private val keySpec: SecretKeySpec?
    private val random = SecureRandom()

    val isEnabled: Boolean
        get() = keySpec != null

    init {
        val trimmed = psk.trim()
        keySpec = if (trimmed.isEmpty()) {
            null
        } else {
            val digest = MessageDigest.getInstance("SHA-256")
            val keyBytes = digest.digest(trimmed.toByteArray(Charsets.UTF_8))
            SecretKeySpec(keyBytes, "AES")
        }
    }

    fun encrypt(plaintext: ByteArray): ByteArray {
        val key = keySpec ?: return plaintext
        val iv = ByteArray(IV_SIZE)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return iv + ciphertext
    }

    fun decrypt(data: ByteArray): ByteArray? {
        val key = keySpec ?: return data
        if (data.size <= IV_SIZE + 16) return null
        return try {
            val iv = data.copyOfRange(0, IV_SIZE)
            val ciphertext = data.copyOfRange(IV_SIZE, data.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
    }
}
