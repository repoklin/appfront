package org.repoklin.appfront

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates durable vault writes outside Compose.
 *
 * In-flight operation keys reject accidental double clicks/repeated submits for the same
 * operation while allowing unrelated records to be updated independently.
 */
class VaultCommandStateHolder(
    private val repository: VaultRepository
) {
    private val inFlightMutex = Mutex()
    private val inFlight = mutableSetOf<String>()

    suspend fun loadNextPage(
        session: AuthSession,
        vaultKey: ByteArray,
        cursor: String,
        limit: Int = 50
    ): Result<VaultPage> = guarded("page:$cursor") {
        repository.fetchVaultPage(
            token = session.token,
            firebaseUid = session.userId,
            vaultKey = vaultKey,
            limit = limit,
            cursor = cursor
        )
    }

    suspend fun create(
        session: AuthSession,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem> = guarded("create:${item.id}") {
        repository.saveItem(session.token, session.userId, vaultKey, item)
    }

    suspend fun update(
        session: AuthSession,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem> = guarded("update:${item.id}") {
        repository.updateItem(session.token, session.userId, vaultKey, item)
    }

    suspend fun toggleFavorite(
        session: AuthSession,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem> = update(session, vaultKey, item.copy(favorite = !item.favorite))

    suspend fun delete(
        session: AuthSession,
        vaultKey: ByteArray,
        itemId: String
    ): Result<Unit> = guarded("delete:$itemId") {
        repository.deleteItem(session.token, session.userId, vaultKey, itemId)
    }

    suspend fun importItems(
        session: AuthSession,
        vaultKey: ByteArray,
        items: List<VaultItem>,
        requireStableIds: Boolean = false
    ): Result<VaultImportResult> {
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("There are no valid entries to import."))
        }
        if (requireStableIds && items.any { !it.id.matches(Regex("[a-f0-9]{32}")) }) {
            return Result.failure(
                IllegalArgumentException("Imported records must retain their original 128-bit IDs.")
            )
        }
        return guarded("import:${items.hashCode()}") {
            val saved = mutableListOf<VaultItem>()
            var failure: Throwable? = null
            for (item in items) {
                val result = repository.saveItem(session.token, session.userId, vaultKey, item)
                if (result.isSuccess) {
                    val persisted = result.getOrThrow()
                    if (requireStableIds && persisted.id != item.id) {
                        failure = IllegalStateException(
                            "The server changed an imported record ID; the restore was stopped to prevent duplicate records."
                        )
                        break
                    }
                    saved += persisted
                } else {
                    failure = result.exceptionOrNull()
                    break
                }
            }
            Result.success(
                VaultImportResult(
                    requestedCount = items.size,
                    savedItems = saved,
                    failure = failure
                )
            )
        }
    }

    private suspend fun <T> guarded(
        operationKey: String,
        action: suspend () -> Result<T>
    ): Result<T> {
        val claimed = inFlightMutex.withLock { inFlight.add(operationKey) }
        if (!claimed) {
            return Result.failure(IllegalStateException("This vault operation is already in progress."))
        }
        return try {
            action()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            Result.failure(error)
        } finally {
            inFlightMutex.withLock { inFlight.remove(operationKey) }
        }
    }
}

data class VaultImportResult(
    val requestedCount: Int,
    val savedItems: List<VaultItem>,
    val failure: Throwable?
) {
    val savedCount: Int get() = savedItems.size
    val failedCount: Int get() = requestedCount - savedItems.size
    val isComplete: Boolean get() = failure == null
}
