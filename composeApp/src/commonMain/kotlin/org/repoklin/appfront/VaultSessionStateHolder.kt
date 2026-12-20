package org.repoklin.appfront

import kotlinx.coroutines.CancellationException

/**
 * Coordinates the safe transition from a Firebase-authenticated session to an unlocked
 * encrypted vault. No UI framework or HTTP implementation is referenced here.
 */
class VaultSessionStateHolder(
    private val repository: VaultRepository,
    private val keyCustody: VaultKeyCustody
) {
    suspend fun open(session: AuthSession): Result<OpenedVault> {
        var acquiredKey: ByteArray? = null
        return try {
            require(session.userId.isNotBlank()) { "Verified Firebase UID is required." }
            require(session.token.isNotBlank()) { "Firebase ID token is required." }

            keyCustody.prepare()
            val localKey = keyCustody.loadExisting(session.userId)
            val key = localKey ?: run {
                val remoteIsEmpty = repository.remoteVaultIsEmpty(session.token).getOrThrow()
                if (!remoteIsEmpty) {
                    throw TrustedDevicePairingRequiredException(
                        "This account already contains encrypted records. Pair a trusted device to recover its key."
                    )
                }
                keyCustody.provisionForEmptyVault(session.userId, remoteVaultIsEmpty = true)
            }
            acquiredKey = key

            repository.registerVaultKey(session.token, session.userId, key).getOrElse { error ->
                if (error is VaultKeyMismatchException) {
                    throw TrustedDevicePairingRequiredException(
                        "This device does not have the registered vault key. Pair a trusted device to recover access.",
                        error
                    )
                }
                throw error
            }

            val page = repository.fetchVaultPage(session.token, session.userId, key).getOrThrow()
            acquiredKey = null
            Result.success(OpenedVault(key, page.entries, page.nextCursor))
        } catch (error: Throwable) {
            acquiredKey?.fill(0)
            if (error is CancellationException) throw error
            Result.failure(error)
        }
    }

    suspend fun pair(session: AuthSession, pairingCode: String): Result<OpenedVault> {
        var recoveredKey: ByteArray? = null
        return try {
            require(session.userId.isNotBlank()) { "Verified Firebase UID is required." }
            require(session.token.isNotBlank()) { "Firebase ID token is required." }
            require(pairingCode.isNotBlank()) { "A trusted-device pairing code is required." }

            val key = repository.recoverVaultKey(session.token, session.userId, pairingCode).getOrThrow()
            recoveredKey = key
            keyCustody.storeRecoveredKey(
                firebaseUid = session.userId,
                recoveredKey = key,
                replaceExistingAfterVerifiedTransfer = true
            )
            val page = repository.fetchVaultPage(session.token, session.userId, key).getOrThrow()
            recoveredKey = null
            Result.success(OpenedVault(key, page.entries, page.nextCursor))
        } catch (error: Throwable) {
            recoveredKey?.fill(0)
            if (error is CancellationException) throw error
            Result.failure(error)
        }
    }
}

data class OpenedVault(
    val key: ByteArray,
    val items: List<VaultItem>,
    val nextCursor: String? = null
)

class TrustedDevicePairingRequiredException(
    message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)
