package org.repoklin.appfront

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.SHA256

/**
 * Versioned client-side vault encryption.
 *
 * The encoded ciphertext format is [12-byte nonce | AES-GCM ciphertext | 16-byte tag].
 * The API layer may split the nonce from the ciphertext, but must recombine them in
 * this exact order before calling decrypt().
 */
object VaultCrypto {
    const val ALGORITHM = "AES-256-GCM"
    const val SCHEMA_VERSION = 1
    private const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16

    private val aesGcm by lazy { CryptographyProvider.Default.get(AES.GCM) }

    data class EncryptedPayload(
        val algorithm: String,
        val schemaVersion: Int,
        val nonce: ByteArray,
        val ciphertext: ByteArray
    )

    suspend fun generateVaultKey(): ByteArray =
        aesGcm.keyGenerator(AES.Key.Size.B256).generateKey()
            .encodeToByteArray(AES.Key.Format.RAW)

    /**
     * A one-way verifier for a uniformly random vault key. The backend stores only this
     * SHA-256 fingerprint to prevent two devices from initializing the same empty vault
     * with different keys; it cannot derive the vault key from this value.
     */
    suspend fun keyFingerprint(firebaseUid: String, keyBytes: ByteArray): String {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(keyBytes.size == KEY_BYTES) { "Vault key must be 256 bits." }
        val input = "kripta-vault-key|$SCHEMA_VERSION|$firebaseUid|".encodeToByteArray() + keyBytes
        val digest = CryptographyProvider.Default.get(SHA256).hasher().hash(input)
        return digest.joinToString(separator = "") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }

    fun generateEntryId(): String =
        dev.whyoleg.cryptography.random.CryptographyRandom.Default.nextBytes(16)
            .joinToString(separator = "") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }

    /**
     * Keep a stable 128-bit ID when importing a backup or legacy record.
     * UI/CSV-generated placeholder IDs are not server IDs and receive a fresh ID.
     */
    fun serverEntryId(preferredId: String): String =
        preferredId.takeIf { it.matches(Regex("[a-f0-9]{32}")) } ?: generateEntryId()

    fun associatedData(firebaseUid: String, entryId: String): ByteArray {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required." }
        require(entryId.matches(Regex("[a-f0-9]{32}"))) { "Invalid vault entry ID." }
        return "kripta|$SCHEMA_VERSION|$firebaseUid|$entryId".encodeToByteArray()
    }

    suspend fun encrypt(
        keyBytes: ByteArray,
        plaintext: ByteArray,
        firebaseUid: String,
        entryId: String
    ): EncryptedPayload {
        require(keyBytes.size == KEY_BYTES) { "Vault key must be 256 bits." }
        require(plaintext.isNotEmpty()) { "Vault content cannot be empty." }
        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, keyBytes)
        val combined = key.cipher().encrypt(
            plaintext = plaintext,
            associatedData = associatedData(firebaseUid, entryId)
        )
        require(combined.size >= NONCE_BYTES + TAG_BYTES) { "Cryptographic provider returned an invalid AES-GCM payload." }
        return EncryptedPayload(
            algorithm = ALGORITHM,
            schemaVersion = SCHEMA_VERSION,
            nonce = combined.copyOfRange(0, NONCE_BYTES),
            ciphertext = combined.copyOfRange(NONCE_BYTES, combined.size)
        )
    }

    suspend fun decrypt(
        keyBytes: ByteArray,
        payload: EncryptedPayload,
        firebaseUid: String,
        entryId: String
    ): ByteArray {
        require(keyBytes.size == KEY_BYTES) { "Vault key must be 256 bits." }
        require(payload.algorithm == ALGORITHM && payload.schemaVersion == SCHEMA_VERSION) {
            "Unsupported encrypted vault payload version."
        }
        require(payload.nonce.size == NONCE_BYTES && payload.ciphertext.size >= TAG_BYTES) {
            "Malformed encrypted vault payload."
        }
        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, keyBytes)
        val combined = payload.nonce + payload.ciphertext
        return key.cipher().decrypt(
            ciphertext = combined,
            associatedData = associatedData(firebaseUid, entryId)
        )
    }
}
