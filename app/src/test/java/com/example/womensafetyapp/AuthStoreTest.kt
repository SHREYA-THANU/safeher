package com.example.womensafetyapp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthStoreTest {

    @Test
    fun saltedHashDiffersFromPlaintextAndVerifies() {
        val password = "secret123"
        val salt1 = AuthStore.generateSalt()
        val salt2 = AuthStore.generateSalt()

        val hash1 = AuthStore.hashPassword(password, salt1)
        val hash2 = AuthStore.hashPassword(password, salt2)

        assertNotEquals(AuthStore.toHex(hash1), password)
        assertNotEquals(AuthStore.toHex(hash1), AuthStore.toHex(hash2))
        assertTrue(AuthStore.verifyPassword(password, salt1, hash1))
        assertFalse(AuthStore.verifyPassword("wrongpass", salt1, hash1))
    }
}
