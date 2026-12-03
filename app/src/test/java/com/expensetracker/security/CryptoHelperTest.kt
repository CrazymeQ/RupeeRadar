package com.expensetracker.security

import org.junit.Assert.*
import org.junit.Test
import javax.crypto.AEADBadTagException

/**
 * 10 pure-JVM tests for [CryptoHelper].
 * No Android framework required.
 */
class CryptoHelperTest {

    private val passphrase = "correct-horse-battery-staple".toCharArray()

    // ── Round-trip ────────────────────────────────────────────────────────────

    @Test
    fun encrypt_thenDecrypt_returnsOriginalBytes() {
        val original = "Hello, Expense Tracker!".toByteArray()
        val blob     = CryptoHelper.encrypt(original, passphrase.copyOf())
        val result   = CryptoHelper.decrypt(blob, passphrase.copyOf())
        assertArrayEquals(original, result)
    }

    @Test
    fun encrypt_thenDecrypt_emptyPayload_roundTrips() {
        val blob   = CryptoHelper.encrypt(ByteArray(0), passphrase.copyOf())
        val result = CryptoHelper.decrypt(blob, passphrase.copyOf())
        assertArrayEquals(ByteArray(0), result)
    }

    @Test
    fun encrypt_thenDecrypt_largePayload_roundTrips() {
        val original = ByteArray(50_000) { it.toByte() }
        val blob     = CryptoHelper.encrypt(original, passphrase.copyOf())
        val result   = CryptoHelper.decrypt(blob, passphrase.copyOf())
        assertArrayEquals(original, result)
    }

    @Test
    fun encrypt_thenDecrypt_utf8Json_roundTrips() {
        val json   = """{"amount":1234.56,"merchant":"Swiggy","category":"Food"}"""
        val blob   = CryptoHelper.encrypt(json.toByteArray(Charsets.UTF_8), passphrase.copyOf())
        val result = String(CryptoHelper.decrypt(blob, passphrase.copyOf()), Charsets.UTF_8)
        assertEquals(json, result)
    }

    // ── Ciphertext opaqueness ─────────────────────────────────────────────────

    @Test
    fun encrypt_producesNonEmptyBlob_longerThanPlaintext() {
        val original = "test data".toByteArray()
        val blob     = CryptoHelper.encrypt(original, passphrase.copyOf())
        assertTrue("Blob should be longer than plaintext", blob.size > original.size)
    }

    @Test
    fun encrypt_twiceSamePlaintext_producesDifferentBlobs() {
        val original = "same input".toByteArray()
        val blob1    = CryptoHelper.encrypt(original, passphrase.copyOf())
        val blob2    = CryptoHelper.encrypt(original, passphrase.copyOf())
        // Different random salt + IV → different ciphertext
        assertFalse(blob1.contentEquals(blob2))
    }

    // ── Wrong passphrase → exception ─────────────────────────────────────────

    @Test(expected = AEADBadTagException::class)
    fun decrypt_wrongPassphrase_throwsAEADBadTagException() {
        val blob = CryptoHelper.encrypt("secret".toByteArray(), passphrase.copyOf())
        CryptoHelper.decrypt(blob, "wrong-passphrase".toCharArray())
    }

    // ── Corrupted ciphertext ──────────────────────────────────────────────────

    @Test(expected = Exception::class)
    fun decrypt_corruptedCiphertext_throws() {
        val blob = CryptoHelper.encrypt("data".toByteArray(), passphrase.copyOf())
        // Flip the last byte (auth tag region)
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 0xFF).toByte()
        CryptoHelper.decrypt(blob, passphrase.copyOf())
    }

    // ── Key derivation stability ──────────────────────────────────────────────

    @Test
    fun deriveKey_samePassphraseSameSalt_producesIdenticalKey() {
        val salt = CryptoHelper.generateSalt()
        val key1 = CryptoHelper.deriveKey(passphrase.copyOf(), salt)
        val key2 = CryptoHelper.deriveKey(passphrase.copyOf(), salt)
        assertArrayEquals(key1.encoded, key2.encoded)
    }

    @Test
    fun deriveKey_differentSalt_producesDifferentKey() {
        val salt1 = CryptoHelper.generateSalt()
        val salt2 = CryptoHelper.generateSalt()
        val key1  = CryptoHelper.deriveKey(passphrase.copyOf(), salt1)
        val key2  = CryptoHelper.deriveKey(passphrase.copyOf(), salt2)
        assertFalse(key1.encoded.contentEquals(key2.encoded))
    }
}
