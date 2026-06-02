package com.expensetracker.security

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM crypto utilities for backup/restore (§9.3).
 *
 * Key derivation:  PBKDF2WithHmacSHA256, 150 000 iterations, 256-bit output.
 * Encryption:      AES-256-GCM, 12-byte random IV, 128-bit auth tag.
 *
 * Wire format written by [encrypt]:
 *   [4 bytes] salt length  (big-endian int)
 *   [N bytes] salt
 *   [4 bytes] IV length    (big-endian int)
 *   [12 bytes] IV
 *   [M bytes] ciphertext + GCM auth tag
 *
 * No Android framework imports — fully unit-testable on JVM.
 */
object CryptoHelper {

    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS       = 150_000
    private const val KEY_LENGTH_BITS  = 256
    private const val SALT_LENGTH      = 32    // bytes
    private const val IV_LENGTH        = 12    // bytes (96-bit GCM nonce)
    private const val AES_GCM          = "AES/GCM/NoPadding"
    private const val TAG_LENGTH_BITS  = 128

    /**
     * Derives an AES-256 key from [passphrase] + [salt] using PBKDF2.
     * [salt] must be cryptographically random (use [generateSalt]).
     */
    fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKey {
        val spec    = PBEKeySpec(passphrase, salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
        val encoded = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(encoded, "AES")
    }

    /** Encrypt [plaintext] with a key derived from [passphrase]. Returns the full wire blob. */
    fun encrypt(plaintext: ByteArray, passphrase: CharArray): ByteArray {
        val salt   = generateSalt()
        val iv     = generateIv()
        val key    = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance(AES_GCM).apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        }
        val ciphertext = cipher.doFinal(plaintext)
        return assembleBlob(salt, iv, ciphertext)
    }

    /**
     * Decrypt a blob produced by [encrypt].
     * @throws javax.crypto.AEADBadTagException if the passphrase is wrong or data is corrupted.
     */
    fun decrypt(blob: ByteArray, passphrase: CharArray): ByteArray {
        val (salt, iv, ciphertext) = parseBlob(blob)
        val key    = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance(AES_GCM).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        }
        return cipher.doFinal(ciphertext)
    }

    fun generateSalt(): ByteArray = ByteArray(SALT_LENGTH).also { SecureRandom().nextBytes(it) }
    fun generateIv():   ByteArray = ByteArray(IV_LENGTH).also   { SecureRandom().nextBytes(it) }

    // ── Wire format helpers ───────────────────────────────────────────────────

    private fun assembleBlob(salt: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val size = 4 + salt.size + 4 + iv.size + ciphertext.size
        return ByteArray(size).also { out ->
            var pos = 0
            pos = writeInt(out, pos, salt.size)
            salt.copyInto(out, pos); pos += salt.size
            pos = writeInt(out, pos, iv.size)
            iv.copyInto(out, pos);   pos += iv.size
            ciphertext.copyInto(out, pos)
        }
    }

    private data class Blob(val salt: ByteArray, val iv: ByteArray, val ciphertext: ByteArray)

    private fun parseBlob(blob: ByteArray): Blob {
        var pos = 0
        val saltLen = readInt(blob, pos);  pos += 4
        val salt    = blob.copyOfRange(pos, pos + saltLen); pos += saltLen
        val ivLen   = readInt(blob, pos);  pos += 4
        val iv      = blob.copyOfRange(pos, pos + ivLen);   pos += ivLen
        val ct      = blob.copyOfRange(pos, blob.size)
        return Blob(salt, iv, ct)
    }

    private fun writeInt(buf: ByteArray, offset: Int, value: Int): Int {
        buf[offset]     = (value ushr 24).toByte()
        buf[offset + 1] = (value ushr 16).toByte()
        buf[offset + 2] = (value ushr  8).toByte()
        buf[offset + 3] = (value        ).toByte()
        return offset + 4
    }

    private fun readInt(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
        ((buf[offset + 1].toInt() and 0xFF) shl 16) or
        ((buf[offset + 2].toInt() and 0xFF) shl  8) or
         (buf[offset + 3].toInt() and 0xFF)
}
