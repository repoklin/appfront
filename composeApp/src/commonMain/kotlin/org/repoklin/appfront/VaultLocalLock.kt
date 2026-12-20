package org.repoklin.appfront

/**
 * Result of a local vault lock.
 *
 * The authenticated Firebase session is intentionally preserved while decrypted
 * application data and the in-memory vault key are discarded.
 */
data class LocalVaultLockResult(
    val session: AuthSession?,
    val vaultKey: ByteArray?,
    val items: List<VaultItem>
)

fun lockVaultLocally(
    session: AuthSession?,
    vaultKey: ByteArray?,
    items: List<VaultItem>
): LocalVaultLockResult {
    vaultKey?.fill(0)
    return LocalVaultLockResult(
        session = session,
        vaultKey = null,
        items = emptyList()
    )
}
