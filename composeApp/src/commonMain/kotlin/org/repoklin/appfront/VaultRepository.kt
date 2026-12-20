package org.repoklin.appfront

/**
 * Application boundary for authenticated vault operations.
 *
 * UI and session orchestration depend on this contract rather than the HTTP singleton.
 */
data class VaultPage(
    val entries: List<VaultItem>,
    val nextCursor: String?
)

/** Merge another page without replacing a newer local copy of an existing record. */
fun mergeVaultPage(current: List<VaultItem>, incoming: List<VaultItem>): List<VaultItem> {
    val knownIds = current.mapTo(mutableSetOf()) { it.id }
    val newEntries = incoming.filter { knownIds.add(it.id) }
    return current + newEntries
}

interface VaultRepository {
    suspend fun loginFirebaseToken(idToken: String): Result<AuthSession>
    suspend fun createDevicePairingCode(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray
    ): Result<DevicePairingCode>
    suspend fun recoverVaultKey(
        token: String,
        firebaseUid: String,
        pairingCode: String
    ): Result<ByteArray>
    suspend fun registerVaultKey(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray
    ): Result<String>
    suspend fun remoteVaultIsEmpty(token: String): Result<Boolean>
    suspend fun fetchVault(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray
    ): Result<List<VaultItem>>

    /**
     * Fetches one bounded page. The default implementation preserves compatibility
     * with test fakes and alternative repositories that only support full reads.
     */
    suspend fun fetchVaultPage(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        limit: Int = 50,
        cursor: String? = null
    ): Result<VaultPage> = fetchVault(token, firebaseUid, vaultKey).map { VaultPage(it, null) }
    suspend fun saveItem(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem>
    suspend fun updateItem(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem>
    suspend fun deleteItem(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        itemId: String
    ): Result<Unit>
}

/** Production adapter. HTTP transport remains in VaultApiClient. */
class SrvbackVaultRepository(
    private val baseUrl: String
) : VaultRepository {
    override suspend fun loginFirebaseToken(idToken: String) =
        VaultApiClient.loginFirebaseToken(baseUrl, idToken)

    override suspend fun createDevicePairingCode(token: String, firebaseUid: String, vaultKey: ByteArray) =
        VaultApiClient.createDevicePairingCode(baseUrl, token, firebaseUid, vaultKey)

    override suspend fun recoverVaultKey(token: String, firebaseUid: String, pairingCode: String) =
        VaultApiClient.recoverVaultKey(baseUrl, token, firebaseUid, pairingCode)

    override suspend fun registerVaultKey(token: String, firebaseUid: String, vaultKey: ByteArray) =
        VaultApiClient.registerVaultKey(baseUrl, token, firebaseUid, vaultKey)

    override suspend fun remoteVaultIsEmpty(token: String) =
        VaultApiClient.remoteVaultIsEmpty(baseUrl, token)

    override suspend fun fetchVault(token: String, firebaseUid: String, vaultKey: ByteArray) =
        VaultApiClient.fetchSrvbackVault(baseUrl, token, firebaseUid, vaultKey)

    override suspend fun fetchVaultPage(
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        limit: Int,
        cursor: String?
    ) = VaultApiClient.fetchSrvbackVaultPage(baseUrl, token, firebaseUid, vaultKey, limit, cursor)

    override suspend fun saveItem(token: String, firebaseUid: String, vaultKey: ByteArray, item: VaultItem) =
        VaultApiClient.saveSrvbackItem(baseUrl, token, firebaseUid, vaultKey, item)

    override suspend fun updateItem(token: String, firebaseUid: String, vaultKey: ByteArray, item: VaultItem) =
        VaultApiClient.updateSrvbackItem(baseUrl, token, firebaseUid, vaultKey, item)

    override suspend fun deleteItem(token: String, firebaseUid: String, vaultKey: ByteArray, itemId: String) =
        VaultApiClient.deleteSrvbackItem(baseUrl, token, firebaseUid, vaultKey, itemId)
}
