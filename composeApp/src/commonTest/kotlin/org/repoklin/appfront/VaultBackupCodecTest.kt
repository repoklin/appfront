package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class VaultBackupCodecTest {
    private val firebaseUid = "firebase-owner-1"
    private val vaultKey = ByteArray(32) { (it + 1).toByte() }
    private val items = listOf(
        VaultItem(
            id = "0123456789abcdef0123456789abcdef",
            kind = VaultKind.CREDENTIAL,
            title = "Personal email",
            subtitle = "alice@example.test",
            username = "alice@example.test",
            secret = "secret-password-!234",
            otpSecret = "otp-seed-value",
            url = "https://example.test",
            note = "private account note",
            favorite = true
        ),
        VaultItem(
            id = "abcdef0123456789abcdef0123456789",
            kind = VaultKind.CRYPTO,
            title = "Cold wallet",
            subtitle = "Ethereum",
            seedPhrase = "word1 word2 word3 word4",
            network = "Ethereum",
            securityCode = "hidden-value"
        )
    )

    @Test
    fun backupRoundTripPreservesEveryVaultField() = runTest {
        val backup = VaultBackupCodec.export(firebaseUid, vaultKey, items)

        val restored = VaultBackupCodec.restore(firebaseUid, vaultKey, backup)

        assertEquals(items, restored)
    }

    @Test
    fun exportedEnvelopeDoesNotContainPlaintextSecrets() = runTest {
        val backup = VaultBackupCodec.export(firebaseUid, vaultKey, items)

        assertFalse(backup.contains("secret-password-!234"))
        assertFalse(backup.contains("otp-seed-value"))
        assertFalse(backup.contains("word1 word2 word3 word4"))
        assertTrue(backup.contains(VaultBackupCodec.FORMAT))
        assertTrue(backup.contains(VaultCrypto.ALGORITHM))
    }

    @Test
    fun wrongVaultKeyIsRejectedBeforeDecryptingBackup() = runTest {
        val backup = VaultBackupCodec.export(firebaseUid, vaultKey, items)
        val wrongKey = ByteArray(32) { 99 }

        val error = expectFailure {
            VaultBackupCodec.restore(firebaseUid, wrongKey, backup)
        }

        assertTrue(error.message.orEmpty().contains("does not match"))
    }

    @Test
    fun backupFromAnotherAccountIsRejected() = runTest {
        val backup = VaultBackupCodec.export(firebaseUid, vaultKey, items)

        val error = expectFailure {
            VaultBackupCodec.restore("another-firebase-user", vaultKey, backup)
        }

        assertTrue(error.message.orEmpty().contains("different Firebase account"))
    }

    @Test
    fun tamperedCiphertextFailsAuthentication() = runTest {
        val backup = VaultBackupCodec.export(firebaseUid, vaultKey, items)
        val envelope = SimpleJson.parseObject(backup).toMutableMap()
        val ciphertext = envelope["ciphertext"] as String
        val first = if (ciphertext.first() == 'A') 'B' else 'A'
        envelope["ciphertext"] = first + ciphertext.drop(1)
        val tampered = SimpleJson.objectJson(*envelope.toList().toTypedArray())

        val error = expectFailure {
            VaultBackupCodec.restore(firebaseUid, vaultKey, tampered)
        }
        assertTrue(error !is IllegalArgumentException || !error.message.orEmpty().contains("different Firebase account"))
    }

    @Test
    fun unknownFormatVersionIsRejected() = runTest {
        val backup = VaultBackupCodec.export(firebaseUid, vaultKey, items)
        val envelope = SimpleJson.parseObject(backup).toMutableMap()
        envelope["formatVersion"] = 999
        val unsupported = SimpleJson.objectJson(*envelope.toList().toTypedArray())

        val error = expectFailure {
            VaultBackupCodec.restore(firebaseUid, vaultKey, unsupported)
        }

        assertTrue(error.message.orEmpty().contains("not supported"))
    }

    @Test
    fun malformedLegacyCsvOrJsonIsNotTreatedAsEncryptedBackup() = runTest {
        val error = expectFailure {
            VaultBackupCodec.restore(firebaseUid, vaultKey, """{"title":"old plaintext entry","secret":"legacy secret"}""")
        }
        assertTrue(error is IllegalArgumentException)
    }

    private suspend fun expectFailure(block: suspend () -> Unit): Throwable {
        try {
            block()
        } catch (error: Throwable) {
            return error
        }
        throw AssertionError("Expected the backup operation to fail.")
    }
}
