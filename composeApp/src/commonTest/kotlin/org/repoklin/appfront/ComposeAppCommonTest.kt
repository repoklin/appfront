package org.repoklin.appfront

import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ComposeAppCommonTest {
    @Test
    fun passwordGeneratorRespectsLengthAndCharacterClasses() {
        val options = PasswordOptions(length = 32, upper = true, lower = true, numbers = true, symbols = true)
        repeat(100) {
            val password = PasswordGenerator.generate(options)
            assertEquals(32, password.length)
            assertTrue(password.any { it in "ABCDEFGHJKLMNPQRSTUVWXYZ" })
            assertTrue(password.any { it in "abcdefghijkmnopqrstuvwxyz" })
            assertTrue(password.any { it in "23456789" })
            assertTrue(password.any { it in "!@#\$%^&*()-_=+[]{}" })
        }
    }

    @Test
    fun passwordGeneratorRejectsInvalidOptions() {
        assertFailsWith<IllegalArgumentException> {
            PasswordGenerator.generate(PasswordOptions(upper = false, lower = false, numbers = false, symbols = false))
        }
        assertFailsWith<IllegalArgumentException> { PasswordGenerator.generate(PasswordOptions(length = 7)) }
        assertFailsWith<IllegalArgumentException> { PasswordGenerator.generate(PasswordOptions(length = 65)) }
    }

    @Test
    fun vaultEncryptionRoundTripsWithAuthenticatedMetadata() = runTest {
        val key = VaultCrypto.generateVaultKey()
        val uid = "firebase-user-123"
        val entryId = VaultCrypto.generateEntryId()
        val plaintext = """{"password":"private-value","note":"never sent in clear text"}""".encodeToByteArray()

        val encrypted = VaultCrypto.encrypt(key, plaintext, uid, entryId)
        val decrypted = VaultCrypto.decrypt(key, encrypted, uid, entryId)

        assertEquals(VaultCrypto.ALGORITHM, encrypted.algorithm)
        assertEquals(VaultCrypto.SCHEMA_VERSION, encrypted.schemaVersion)
        assertEquals(12, encrypted.nonce.size)
        assertContentEquals(plaintext, decrypted)
        assertTrue(!encrypted.ciphertext.decodeToString().contains("private-value"))
    }

    @Test
    fun vaultEncryptionRejectsTamperingAndWrongAssociatedData() = runTest {
        val key = VaultCrypto.generateVaultKey()
        val uid = "firebase-user-123"
        val entryId = VaultCrypto.generateEntryId()
        val encrypted = VaultCrypto.encrypt(key, "secret".encodeToByteArray(), uid, entryId)
        val tamperedBytes = encrypted.ciphertext.copyOf()
        tamperedBytes[tamperedBytes.lastIndex] = (tamperedBytes.last().toInt() xor 1).toByte()
        val tampered = encrypted.copy(ciphertext = tamperedBytes)

        assertFails { VaultCrypto.decrypt(key, tampered, uid, entryId) }
        assertFails { VaultCrypto.decrypt(key, encrypted, uid, VaultCrypto.generateEntryId()) }
    }

    @Test
    fun vaultEncryptionRejectsWrongKeyAndUnsupportedVersion() = runTest {
        val key = VaultCrypto.generateVaultKey()
        val uid = "firebase-user-123"
        val entryId = VaultCrypto.generateEntryId()
        val encrypted = VaultCrypto.encrypt(key, "secret".encodeToByteArray(), uid, entryId)
        val wrongKey = VaultCrypto.generateVaultKey()
        assertFails { VaultCrypto.decrypt(wrongKey, encrypted, uid, entryId) }
        assertFailsWith<IllegalArgumentException> {
            VaultCrypto.decrypt(key, encrypted.copy(schemaVersion = 99), uid, entryId)
        }
    }

    @Test
    fun vaultEncryptionUsesFreshNonces() = runTest {
        val key = VaultCrypto.generateVaultKey()
        val uid = "firebase-user-123"
        val nonces = mutableSetOf<String>()
        repeat(200) {
            val id = VaultCrypto.generateEntryId()
            val encrypted = VaultCrypto.encrypt(key, "same secret".encodeToByteArray(), uid, id)
            val nonce = encrypted.nonce.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
            nonces += nonce
        }
        assertEquals(200, nonces.size)
    }

    @Test
    fun vaultBase64RoundTripsBinaryPayloads() {
        val samples = listOf(
            byteArrayOf(0),
            byteArrayOf(0, 1),
            byteArrayOf(0, 1, 2),
            ByteArray(12) { it.toByte() },
            ByteArray(257) { (it * 31).toByte() }
        )
        samples.forEach { sample ->
            assertContentEquals(sample, VaultBase64.decode(VaultBase64.encode(sample)))
        }
    }

    @Test
    fun vaultBase64RejectsMalformedInput() {
        assertFails { VaultBase64.decode("not-base64") }
        assertFails { VaultBase64.decode("A===") }
        assertFails { VaultBase64.decode("AA=A") }
    }

    @Test
    fun trustedDeviceKeyEnvelopeCanOnlyBeOpenedWithThePairingSecretAndIdentity() = runTest {
        val vaultKey = VaultCrypto.generateVaultKey()
        val pairingSecret = dev.whyoleg.cryptography.random.CryptographyRandom.Default.nextBytes(32)
        val uid = "firebase-user-123"
        val transferId = VaultCrypto.generateEntryId()
        val envelope = VaultCrypto.encrypt(pairingSecret, vaultKey, uid, transferId)

        val recovered = VaultCrypto.decrypt(pairingSecret, envelope, uid, transferId)
        assertContentEquals(vaultKey, recovered)
        assertFails {
            VaultCrypto.decrypt(
                dev.whyoleg.cryptography.random.CryptographyRandom.Default.nextBytes(32),
                envelope,
                uid,
                transferId
            )
        }
        assertFails {
            VaultCrypto.decrypt(pairingSecret, envelope, "another-user", transferId)
        }
        assertFails {
            VaultCrypto.decrypt(pairingSecret, envelope, uid, VaultCrypto.generateEntryId())
        }
        pairingSecret.fill(0)
    }

    @Test
    fun vaultKeyFingerprintIsStableAndBoundToUidAndKey() = runTest {
        val key = ByteArray(32) { (it * 7 + 3).toByte() }
        val sameKey = key.copyOf()
        val differentKey = ByteArray(32) { (it * 11 + 9).toByte() }

        val first = VaultCrypto.keyFingerprint("firebase-user-123", key)
        val second = VaultCrypto.keyFingerprint("firebase-user-123", sameKey)
        val anotherUser = VaultCrypto.keyFingerprint("firebase-user-456", key)
        val anotherKey = VaultCrypto.keyFingerprint("firebase-user-123", differentKey)

        assertEquals(first, second)
        assertEquals(64, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
        assertTrue(first != anotherUser)
        assertTrue(first != anotherKey)

        key.fill(0)
        sameKey.fill(0)
        differentKey.fill(0)
    }
}
