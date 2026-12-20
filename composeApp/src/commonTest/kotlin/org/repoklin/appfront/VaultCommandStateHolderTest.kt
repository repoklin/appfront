package org.repoklin.appfront

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VaultCommandStateHolderTest {
    private val session = AuthSession(
        email = "owner@example.test",
        userId = "firebase-owner-1",
        token = "firebase-token",
        source = "test"
    )
    private val key = ByteArray(32) { 6 }

    @Test
    fun mergeVaultPageKeepsExistingEntriesAndDeduplicatesNewEntries() {
        val original = item("Existing").copy(id = "same-id")
        val incomingDuplicate = item("Updated existing").copy(id = "same-id")
        val firstNew = item("First new").copy(id = "new-id")
        val duplicateNew = item("Repeated new").copy(id = "new-id")
        val otherNew = item("Other new").copy(id = "other-id")

        val merged = mergeVaultPage(
            current = listOf(original),
            incoming = listOf(incomingDuplicate, firstNew, duplicateNew, otherNew)
        )

        assertEquals(listOf("same-id", "new-id", "other-id"), merged.map { it.id })
        assertEquals("Existing", merged.first().title)
        assertEquals("First new", merged[1].title)
    }

    @Test
    fun failedPageRequestCanBeRetriedWithTheSameCursor() = runTest {
        val repository = FakeVaultRepository()
        val holder = VaultCommandStateHolder(repository)
        val cursor = "b".repeat(32)
        repository.pageResult = Result.failure(IllegalStateException("temporary network failure"))

        val firstAttempt = holder.loadNextPage(session, key, cursor)

        assertTrue(firstAttempt.isFailure)
        assertEquals(cursor, repository.pageCursor)
        assertEquals(1, repository.pageCalls)

        repository.pageResult = Result.success(VaultPage(listOf(item("Retried page")), null))
        val retry = holder.loadNextPage(session, key, cursor)

        assertTrue(retry.isSuccess)
        assertEquals(cursor, repository.pageCursor)
        assertEquals(2, repository.pageCalls)
        assertEquals(listOf("Retried page"), retry.getOrThrow().entries.map { it.title })
    }

    @Test
    fun loadsNextVaultPageUsingTheAuthenticatedSessionAndOpaqueCursor() = runTest {
        val repository = FakeVaultRepository().apply {
            pageResult = Result.success(VaultPage(listOf(item("Second page")), null))
        }
        val holder = VaultCommandStateHolder(repository)
        val cursor = "f".repeat(32)

        val result = holder.loadNextPage(session, key, cursor, limit = 25)

        assertTrue(result.isSuccess)
        assertEquals(listOf("Second page"), result.getOrThrow().entries.map { it.title })
        assertEquals(1, repository.pageCalls)
        assertEquals(cursor, repository.pageCursor)
        assertEquals(25, repository.pageLimit)
    }

    @Test
    fun createReportsSuccessOnlyAfterRepositoryConfirmsPersistence() = runTest {
        val repository = FakeVaultRepository()
        val holder = VaultCommandStateHolder(repository)
        val item = item("New record")

        val result = holder.create(session, key, item)

        assertTrue(result.isSuccess)
        assertEquals(1, repository.saveCalls)
        assertEquals(item.title, result.getOrThrow().title)
    }

    @Test
    fun failedUpdateAndDeleteRemainFailures() = runTest {
        val repository = FakeVaultRepository().apply {
            updateResult = Result.failure(IllegalStateException("write rejected"))
            deleteResult = Result.failure(IllegalStateException("delete rejected"))
        }
        val holder = VaultCommandStateHolder(repository)
        val target = item("Existing")

        val update = holder.toggleFavorite(session, key, target)
        val delete = holder.delete(session, key, target.id)

        assertTrue(update.isFailure)
        assertEquals("write rejected", update.exceptionOrNull()?.message)
        assertTrue(delete.isFailure)
        assertEquals("delete rejected", delete.exceptionOrNull()?.message)
    }

    @Test
    fun favoriteUpdatePersistsTheChangedValue() = runTest {
        val repository = FakeVaultRepository()
        val holder = VaultCommandStateHolder(repository)

        val result = holder.toggleFavorite(session, key, item("Favorite", favorite = false))

        assertTrue(result.isSuccess)
        assertTrue(repository.lastUpdatedItem?.favorite == true)
        assertTrue(result.getOrThrow().favorite)
    }

    @Test
    fun importReportsExactPartialResultsAndStopsAtFirstFailure() = runTest {
        val imported = listOf("First", "Second", "Third", "Fourth").mapIndexed { index, title ->
            item(title).copy(id = index.toString(16).padStart(32, '0'))
        }
        val repository = FakeVaultRepository().apply {
            saveHandler = { value ->
                if (value.title == "Third") {
                    Result.failure(IllegalStateException("Firestore unavailable"))
                } else {
                    Result.success(value)
                }
            }
        }
        val holder = VaultCommandStateHolder(repository)
        val result = holder.importItems(
            session,
            key,
            imported
        ).getOrThrow()

        assertEquals(4, result.requestedCount)
        assertEquals(2, result.savedCount)
        assertEquals(2, result.failedCount)
        assertFalse(result.isComplete)
        assertEquals("Firestore unavailable", result.failure?.message)
        assertEquals(imported.take(2).map { it.id }, result.savedItems.map { it.id })
        assertEquals(3, repository.saveCalls)
    }

    @Test
    fun importRejectsIdsThatWouldBeReplacedByFreshServerIds() = runTest {
        val repository = FakeVaultRepository()
        val holder = VaultCommandStateHolder(repository)

        val result = holder.importItems(session, key, listOf(item("Legacy UUID")), requireStableIds = true)

        assertTrue(result.isFailure)
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun importAllowsTemporaryIdsAndUsesTheServerGeneratedIdForCsvRecords() = runTest {
        val csvItem = item("CSV import")
        val repository = FakeVaultRepository()
        val holder = VaultCommandStateHolder(repository)

        val result = holder.importItems(session, key, listOf(csvItem)).getOrThrow()

        assertTrue(result.isComplete)
        assertEquals(1, result.savedCount)
        assertEquals("persisted-${csvItem.id}", result.savedItems.single().id)
        assertEquals(1, repository.saveCalls)
    }

    @Test
    fun importStopsWhenRepositoryChangesAStableBackupId() = runTest {
        val stableId = "a".repeat(32)
        val repository = FakeVaultRepository().apply {
            saveHandler = { value -> Result.success(value.copy(id = "b".repeat(32))) }
        }
        val holder = VaultCommandStateHolder(repository)

        val result = holder.importItems(session, key, listOf(item("Backup entry").copy(id = stableId)), requireStableIds = true)
            .getOrThrow()

        assertEquals(0, result.savedCount)
        assertFalse(result.isComplete)
        assertTrue(result.failure?.message.orEmpty().contains("changed an imported record ID"))
        assertEquals(1, repository.saveCalls)
    }

    @Test
    fun repeatedSubmissionForSameCreateIsRejectedWhileFirstWriteIsInFlight() = runTest {
        val repository = FakeVaultRepository()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Result<VaultItem>>()
        repository.saveHandler = {
            started.complete(Unit)
            release.await()
        }
        val holder = VaultCommandStateHolder(repository)
        val value = item("Single submit")

        val first = async { holder.create(session, key, value) }
        started.await()
        val second = holder.create(session, key, value)

        assertTrue(second.isFailure)
        assertTrue(second.exceptionOrNull()?.message.orEmpty().contains("already in progress"))
        assertEquals(1, repository.saveCalls)

        release.complete(Result.success(value.copy(id = "persisted")))
        assertTrue(first.await().isSuccess)
        assertEquals(1, repository.saveCalls)
    }

    @Test
    fun legacyMigrationPartialFailureCanRetrySameFileWithoutDuplicatingSavedRecords() = runTest {
        val legacyJson = listOf(
            legacyRecordJson("0".repeat(32), "First legacy record"),
            legacyRecordJson("1".repeat(32), "Second legacy record"),
            legacyRecordJson("2".repeat(32), "Third legacy record")
        ).joinToString(prefix = "[", postfix = "]")
        val legacyItems = LegacyVaultMigrationCodec.parse(legacyJson)

        val firstRepository = FakeVaultRepository().apply {
            saveHandler = { value ->
                if (value.title == "Third legacy record") {
                    Result.failure(IllegalStateException("temporary Firestore failure"))
                } else {
                    Result.success(value)
                }
            }
        }
        val firstHolder = VaultCommandStateHolder(firstRepository)
        val firstAttempt = firstHolder.importItems(
            session,
            key,
            legacyItems,
            requireStableIds = true
        ).getOrThrow()

        assertEquals(3, firstAttempt.requestedCount)
        assertEquals(2, firstAttempt.savedCount)
        assertEquals(1, firstAttempt.failedCount)
        assertFalse(firstAttempt.isComplete)

        val alreadyMigratedIds = firstAttempt.savedItems.mapTo(mutableSetOf()) { it.id }
        val retryCandidates = entriesMissingFromVault(legacyItems, alreadyMigratedIds)
        assertEquals(1, retryCandidates.size)
        assertEquals("Third legacy record", retryCandidates.single().title)

        val retryRepository = FakeVaultRepository().apply {
            saveHandler = { value -> Result.success(value) }
        }
        val retryHolder = VaultCommandStateHolder(retryRepository)
        val retry = retryHolder.importItems(
            session,
            key,
            retryCandidates,
            requireStableIds = true
        ).getOrThrow()

        val finalIds = alreadyMigratedIds + retry.savedItems.map { it.id }
        val skippedOnRetry = legacyItems.size - retryCandidates.size

        assertTrue(retry.isComplete)
        assertEquals(1, retry.requestedCount)
        assertEquals(1, retry.savedCount)
        assertEquals(0, retry.failedCount)
        assertEquals(2, skippedOnRetry)
        assertEquals(3, finalIds.size)
        assertEquals(legacyItems.map { it.id }.toSet(), finalIds)
        assertEquals(1, retryRepository.saveCalls)
    }

    @Test
    fun duplicateConcurrentLegacyImportsAreRejectedForTheSameStableBatch() = runTest {
        val imported = listOf(item("Legacy retry").copy(id = "c".repeat(32)))
        val repository = FakeVaultRepository()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Result<VaultItem>>()
        repository.saveHandler = {
            started.complete(Unit)
            release.await()
        }
        val holder = VaultCommandStateHolder(repository)

        val first = async {
            holder.importItems(session, key, imported, requireStableIds = true)
        }
        started.await()
        val duplicate = holder.importItems(session, key, imported, requireStableIds = true)

        assertTrue(duplicate.isFailure)
        assertTrue(duplicate.exceptionOrNull()?.message.orEmpty().contains("already in progress"))
        assertEquals(1, repository.saveCalls)

        release.complete(Result.success(imported.single()))
        val result = first.await().getOrThrow()
        assertTrue(result.isComplete)
        assertEquals(1, result.savedCount)
        assertEquals(1, repository.saveCalls)
    }

    private fun legacyRecordJson(id: String, title: String): String = SimpleJson.objectJson(
        "id" to id,
        "kind" to "NOTE",
        "title" to title,
        "encryptedPayload" to SimpleJson.objectJson(
            "subtitle" to "Legacy note",
            "note" to "Legacy private text"
        ),
        "iv" to LegacyVaultMigrationCodec.LEGACY_IV_MARKER,
        "favorite" to false
    )

    private fun item(title: String, favorite: Boolean = false) = VaultItem(
        id = title.lowercase().replace(' ', '-') + "-record",
        kind = VaultKind.NOTE,
        title = title,
        subtitle = "Secure note",
        favorite = favorite
    )

    private class FakeVaultRepository : VaultRepository {
        var saveCalls = 0
        var saveHandler: (suspend (VaultItem) -> Result<VaultItem>)? = null
        var updateResult: Result<VaultItem>? = null
        var deleteResult: Result<Unit>? = null
        var lastUpdatedItem: VaultItem? = null
        var pageCalls = 0
        var pageCursor: String? = null
        var pageLimit: Int? = null
        var pageResult: Result<VaultPage> = Result.success(VaultPage(emptyList(), null))

        override suspend fun loginFirebaseToken(idToken: String): Result<AuthSession> =
            Result.success(AuthSession("owner@example.test", "firebase-owner-1", idToken, "test"))

        override suspend fun createDevicePairingCode(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<DevicePairingCode> = Result.success(DevicePairingCode("code", "later"))

        override suspend fun recoverVaultKey(
            token: String,
            firebaseUid: String,
            pairingCode: String
        ): Result<ByteArray> = Result.success(ByteArray(32))

        override suspend fun registerVaultKey(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<String> = Result.success("fingerprint")

        override suspend fun remoteVaultIsEmpty(token: String): Result<Boolean> = Result.success(true)

        override suspend fun fetchVault(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<List<VaultItem>> = Result.success(emptyList())

        override suspend fun fetchVaultPage(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            limit: Int,
            cursor: String?
        ): Result<VaultPage> {
            pageCalls += 1
            pageCursor = cursor
            pageLimit = limit
            return pageResult
        }

        override suspend fun saveItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            item: VaultItem
        ): Result<VaultItem> {
            saveCalls += 1
            return saveHandler?.invoke(item) ?: Result.success(item.copy(id = "persisted-${item.id}"))
        }

        override suspend fun updateItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            item: VaultItem
        ): Result<VaultItem> {
            lastUpdatedItem = item
            return updateResult ?: Result.success(item)
        }

        override suspend fun deleteItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            itemId: String
        ): Result<Unit> = deleteResult ?: Result.success(Unit)
    }
}
