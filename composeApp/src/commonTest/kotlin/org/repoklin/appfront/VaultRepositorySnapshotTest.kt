package org.repoklin.appfront

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class VaultRepositorySnapshotTest {
    private val key = ByteArray(32) { 4 }

    @Test
    fun fetchAllVaultPagesReadsThroughFinalCursorAndDeduplicatesIDs() = runTest {
        val first = item("first")
        val second = item("second")
        val repeatedFirst = first.copy(title = "A stale duplicate from the next page")
        val third = item("third")
        val repository = FakeRepository(
            pages = mapOf(
                null to VaultPage(listOf(first, second), "cursor-one"),
                "cursor-one" to VaultPage(listOf(repeatedFirst, third), null)
            )
        )

        val result = repository.fetchAllVaultPages(
            token = "firebase-token",
            firebaseUid = "owner-uid",
            vaultKey = key
        )

        assertEquals(listOf("first", "second", "third"), result.map { it.id })
        assertEquals(listOf(null, "cursor-one"), repository.requestedCursors)
        assertEquals(listOf(100, 100), repository.requestedLimits)
        assertTrue(repository.requestedUids.all { it == "owner-uid" })
        assertTrue(repository.requestedTokens.all { it == "firebase-token" })
    }

    @Test
    fun repeatedContinuationCursorFailsClosedInsteadOfLooping() = runTest {
        val repository = FakeRepository(
            pages = mapOf(
                null to VaultPage(listOf(item("first")), "same-cursor"),
                "same-cursor" to VaultPage(listOf(item("second")), "same-cursor")
            )
        )

        val error = assertFailsWith<IllegalStateException> {
            repository.fetchAllVaultPages("token", "uid", key)
        }

        assertTrue(error.message.orEmpty().contains("repeated vault page cursor"))
        assertEquals(2, repository.requestedCursors.size)
    }

    @Test
    fun maximumPageCountPreventsUnboundedSnapshotTraversal() = runTest {
        val repository = FakeRepository(
            pages = mapOf(
                null to VaultPage(listOf(item("first")), "cursor-one"),
                "cursor-one" to VaultPage(listOf(item("second")), "cursor-two")
            )
        )

        val error = assertFailsWith<IllegalStateException> {
            repository.fetchAllVaultPages(
                token = "token",
                firebaseUid = "uid",
                vaultKey = key,
                maxPages = 1
            )
        }

        assertTrue(error.message.orEmpty().contains("too many pages"))
        assertEquals(1, repository.requestedCursors.size)
    }

    @Test
    fun pageSizeMustRespectTheServerMaximum() = runTest {
        val repository = FakeRepository(emptyMap())
        assertFailsWith<IllegalArgumentException> {
            repository.fetchAllVaultPages("token", "uid", key, pageSize = 101)
        }
        assertTrue(repository.requestedCursors.isEmpty())
    }

    private fun item(id: String) = VaultItem(
        id = id,
        kind = VaultKind.NOTE,
        title = id,
        subtitle = "Secure note"
    )

    private class FakeRepository(
        private val pages: Map<String?, VaultPage>
    ) : VaultRepository {
        val requestedCursors = mutableListOf<String?>()
        val requestedLimits = mutableListOf<Int>()
        val requestedUids = mutableListOf<String>()
        val requestedTokens = mutableListOf<String>()

        override suspend fun loginFirebaseToken(idToken: String): Result<AuthSession> =
            Result.failure(UnsupportedOperationException())

        override suspend fun createDevicePairingCode(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<DevicePairingCode> = Result.failure(UnsupportedOperationException())

        override suspend fun recoverVaultKey(
            token: String,
            firebaseUid: String,
            pairingCode: String
        ): Result<ByteArray> = Result.failure(UnsupportedOperationException())

        override suspend fun registerVaultKey(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<String> = Result.failure(UnsupportedOperationException())

        override suspend fun remoteVaultIsEmpty(token: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun fetchVault(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<List<VaultItem>> = Result.failure(UnsupportedOperationException())

        override suspend fun fetchVaultPage(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            limit: Int,
            cursor: String?
        ): Result<VaultPage> {
            requestedCursors += cursor
            requestedLimits += limit
            requestedUids += firebaseUid
            requestedTokens += token
            return pages[cursor]?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Unexpected cursor: $cursor"))
        }

        override suspend fun saveItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            item: VaultItem
        ): Result<VaultItem> = Result.failure(UnsupportedOperationException())

        override suspend fun updateItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            item: VaultItem
        ): Result<VaultItem> = Result.failure(UnsupportedOperationException())

        override suspend fun deleteItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            itemId: String
        ): Result<Unit> = Result.failure(UnsupportedOperationException())
    }
}
