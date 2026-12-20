package org.repoklin.appfront

import eu.anifantakis.lib.ksafe.KSafe
import eu.anifantakis.lib.ksafe.KSafeEncryptedProtection
import eu.anifantakis.lib.ksafe.KSafeProtectionLevel
import eu.anifantakis.lib.ksafe.KSafeWriteMode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Per-device custody for the random 256-bit vault data key.
 *
 * The data key is protected by KSafe before it is persisted. The OS/browser owns the
 * wrapping key; the app never writes the raw data key to ordinary preferences or Firestore.
 *
 * This local data key is NOT a login credential. Google/Firebase remains the only login.
 * A missing key must never be silently replaced when remote records already exist.
 */
interface VaultKeyCustody {
    suspend fun prepare()
    suspend fun loadExisting(firebaseUid: String): ByteArray?
    suspend fun provisionForEmptyVault(firebaseUid: String, remoteVaultIsEmpty: Boolean): ByteArray
    override suspend fun storeRecoveredKey(
        firebaseUid: String,
        recoveredKey: ByteArray,
        replaceExistingAfterVerifiedTransfer: Boolean = false
    )
    suspend fun deleteForAccount(firebaseUid: String)
}

class VaultKeyStorage internal constructor(internal val store: KSafe) : VaultKeyCustody {
    private val mutex = Mutex()

    override suspend fun prepare() {
        preparePlatformVaultKeyStorage(store)
        check(store.protectionInfo.isEncryptionOperational) {
            "Secure device storage is unavailable. Use a supported OS key store or secure browser context."
        }
    }

    override suspend fun loadExisting(firebaseUid: String): ByteArray? = mutex.withLock {
        loadExistingUnlocked(firebaseUid)
    }

    private suspend fun loadExistingUnlocked(firebaseUid: String): ByteArray? {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        val name = storageName(firebaseUid)
        val encoded = store.get(name, "")
        if (encoded.isBlank()) {
            check(store.getKeyInfo(name) == null) {
                "The device vault key exists but cannot be read. Refusing to generate a replacement."
            }
            return null
        }

        val info = store.getKeyInfo(name)
            ?: error("The device vault key is missing its protection metadata.")
        check(info.protection != null) { "The device vault key is not encrypted at rest." }
        check(info.level >= KSafeProtectionLevel.SANDBOX_PROTECTED) {
            "The OS did not provide protected key storage. Vault access is disabled on this device."
        }

        val key = VaultBase64.decode(encoded)
        check(key.size == 32) { "The stored vault key is malformed. Refusing to replace it." }
        return key
    }

    /**
     * Provisions a device key only when the backend confirms that the account has no records.
     * Existing remote data without a local key requires an explicit trusted-device recovery flow.
     */
    override suspend fun provisionForEmptyVault(firebaseUid: String, remoteVaultIsEmpty: Boolean): ByteArray =
        mutex.withLock {
            require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
            loadExistingUnlocked(firebaseUid)?.let { return@withLock it }
            check(remoteVaultIsEmpty) {
                "This account already has encrypted vault records, but this device has no trusted key. Pair a trusted device to recover access."
            }

            val name = storageName(firebaseUid)
            val generated = VaultCrypto.generateVaultKey()
            store.put(
                name,
                VaultBase64.encode(generated),
                KSafeWriteMode.Encrypted(
                    protection = KSafeEncryptedProtection.HARDWARE_ISOLATED,
                    requireUnlockedDevice = true
                )
            )

            val savedInfo = store.getKeyInfo(name)
                ?: error("The secure vault key was not persisted.")
            if (savedInfo.protection == null || savedInfo.level < KSafeProtectionLevel.SANDBOX_PROTECTED) {
                store.delete(name)
                error("The OS did not provide protected key storage. The newly-created key was discarded.")
            }

            val stored = store.get<String>(name, "")
            check(stored.isNotBlank() && VaultBase64.decode(stored).contentEquals(generated)) {
                "The secure vault key could not be verified after persistence."
            }
            generated
        }

    /**
     * Stores a key received through a one-time trusted-device transfer.
     * An existing, different key is never overwritten.
     */
    suspend fun storeRecoveredKey(
        firebaseUid: String,
        recoveredKey: ByteArray,
        replaceExistingAfterVerifiedTransfer: Boolean = false
    ) = mutex.withLock {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(recoveredKey.size == 32) { "Recovered vault key must be 256 bits" }
        val existing = loadExistingUnlocked(firebaseUid)
        if (existing != null) {
            if (existing.contentEquals(recoveredKey)) return@withLock
            check(replaceExistingAfterVerifiedTransfer) {
                "This device already has a different vault key. Complete an authenticated trusted-device transfer before replacing it."
            }
        }

        val name = storageName(firebaseUid)
        store.put(
            name,
            VaultBase64.encode(recoveredKey),
            KSafeWriteMode.Encrypted(
                protection = KSafeEncryptedProtection.HARDWARE_ISOLATED,
                requireUnlockedDevice = true
            )
        )
        val info = store.getKeyInfo(name)
            ?: error("The recovered vault key was not persisted.")
        if (info.protection == null || info.level < KSafeProtectionLevel.SANDBOX_PROTECTED) {
            store.delete(name)
            error("The OS did not provide protected key storage. The recovered key was discarded.")
        }
        val stored = store.get<String>(name, "")
        check(stored.isNotBlank() && VaultBase64.decode(stored).contentEquals(recoveredKey)) {
            "The recovered key could not be verified after secure persistence."
        }
    }

    override suspend fun deleteForAccount(firebaseUid: String) {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        store.delete(storageName(firebaseUid))
    }

    private fun storageName(firebaseUid: String): String =
        "vault_key_" + firebaseUid.encodeToByteArray().joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
}

/** Android supplies its application Context; other targets use their native secure store. */
expect fun createPlatformVaultKeyStorage(context: Any? = null): VaultKeyStorage

/** Browser KSafe storage must finish decrypting its encrypted cache before first access. */
expect suspend fun preparePlatformVaultKeyStorage(store: KSafe)
