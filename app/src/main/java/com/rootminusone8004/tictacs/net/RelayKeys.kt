package com.rootminusone8004.tictacs.net

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What a game's secret key turns into: the room name the relay sees (a one-way hash), and the AES-GCM
 * key that keeps the game itself hidden from the relay and the tunnel.
 */
class RelayKeys private constructor(val room: String, key: ByteArray) {
    private val key = SecretKeySpec(key, "AES")
    private val random = SecureRandom()

    /** Encrypts [plain] as `[nonce][ciphertext + tag]`. */
    fun seal(plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        return nonce + cipher.doFinal(plain)
    }

    /** Decrypts what [seal] made, or returns null if it was changed or made with another key. */
    fun open(sealed: ByteArray): ByteArray? {
        if (sealed.size < NONCE_BYTES + TAG_BITS / 8) return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
            cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val ITERATIONS = 20_000

        /** Slow on purpose, so the short key is hard to guess from the room name. Call off the main thread. */
        fun derive(secretKey: String): RelayKeys {
            val password = secretKey.toByteArray()
            // The first 16 bytes are plenty for a room name.
            val room = pbkdf2(password, "tictacs-room-v1").take(16).joinToString("") { "%02x".format(it) }
            return RelayKeys(room, pbkdf2(password, "tictacs-enc-v1"))
        }

        /** One 32-byte block of PBKDF2-HMAC-SHA256, written out because Android 7 has no SecretKeyFactory for it. */
        private fun pbkdf2(password: ByteArray, salt: String): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(password, "HmacSHA256"))
            var u = mac.doFinal(salt.toByteArray() + byteArrayOf(0, 0, 0, 1))
            val out = u.copyOf()
            repeat(ITERATIONS - 1) {
                u = mac.doFinal(u)
                for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
            }
            return out
        }
    }
}
