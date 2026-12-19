package org.repoklin.appfront

import eu.anifantakis.lib.ksafe.KSafe
import eu.anifantakis.lib.ksafe.KSafeConfig
import eu.anifantakis.lib.ksafe.KSafeEncryptedProtection
import eu.anifantakis.lib.ksafe.KSafeMemoryPolicy
import eu.anifantakis.lib.ksafe.KSafeProtectionLevel
import eu.anifantakis.lib.ksafe.KSafeWriteMode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Per-device custody for the random 256-bit vault data key.
 *
 * The random data key is encrypted by KSafe before it is persisted. Android uses Android
 * Keystore, Apple platforms use Keychain/Secure Enclave where available, Desktop uses the
 * OS secret store, and browsers use a non-extractable WebCrypto key in IndexedDB.
 *
 * This local key is deliberately NOT a login credential. Google/Firebase remains the only
 * authentication mechanism. A missing device key must never be replaced when remote entries
 * already exist, because doing so would orphan the user's encrypted vault.
 */
class VaultKeyStorage internal constructor(internal val store: KSafe) {
    private val mutex = Mutex()

    suspend fun prepare() {
        check(store.protectionInfo.isEncryptionOperational) {
            "Secure device storage is unavailable. Use a supported OS key store or a secure browser context."
        }
        preparePlatformVaultKeyStorage(store)
    }

    suspend fun loadExisting(firebaseUid: String): ByteArray? = mutex.withLock {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        val name = storageName(firebaseUid)
        val encoded = store.get(name, "")
        if (encoded.isBlank()) {
            check(store.getKeyInfo(name) == null) {
                "The device vault key exists but cannot be read. Refusing to generate a replacement."
            }
            return@withLock null
        }

        val info = store.getKeyInfo(name)
            ?: error("The device vault key is missing its protection metadata.")
        check(info.protection != null) { "The device vault key is not encrypted at rest." }
        check(info.level >= KSafeProtectionLevel.SANDBOX_PROTECTED) {
            "The OS did not provide a protected key store. Vault access is disabled on this device."
        }

        val key = VaultBase64.decode(encoded)
        check(key.size == 32) { "The stored vault key is malformed. Refusing to replace it." }
        key
    }

    /**
     * Creates a first-device key only when the server confirms that no vault records exist.
     * Existing encrypted records without a local key require trusted-device recovery; silently
     * minting a new key would make those records permanently unreadable.
     */
    suspend fun provisionForEmptyVault(firebaseUid: String, remoteVaultIsEmpty: Boolean): ByteArray =
        mutex.withLock {
            require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
            loadExisting(firebaseUid)?.let { return@withLock it }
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
            check(savedInfo.protection != null && savedInfo.level >= KSafeProtectionLevel.SANDBOX_PROTECTED) {
                store.delete(name)
                "The OS did not provide protected key storage. The newly-created key was discarded."
            }
            val stored = store.get<String>(name, "")
            check(stored.isNotBlank() && VaultBase64.decode(stored).contentEquals(generated)) {
                "The secure vault key could not be verified after persistence."
            }
            generated
        }

    suspend fun deleteForAccount(firebaseUid: String) {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        store.delete(storageName(firebaseUid))
    }

    private fun storageName(firebaseUid: String): String =
        "vault_key_" + firebaseUid.encodeToByteArray().joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
}

/** Called by each platform entry point; Android supplies its application Context. */
expect fun createPlatformVaultKeyStorage(context: Any? = null): VaultKeyStorage

/** KSafe cache preload is asynchronous only on browser targets. */
expect suspend fun preparePlatformVaultKeyStorage(store: KSafe)
