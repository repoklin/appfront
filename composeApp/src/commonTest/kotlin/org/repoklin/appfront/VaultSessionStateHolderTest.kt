package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class VaultSessionStateHolderTest {
    private val session = AuthSession(
        email = "owner@example.test",
        userId = "firebase-owner-1",
        token = "firebase-id-token",
        source = "test"
    )

    @Test
    fun opensExistingDeviceKeyAndLoadsEncryptedVault() = runTest {
        val key = ByteArray(32) { (it + 1).toByte() }
        val repository = FakeVaultRepository().apply {
            remoteIsEmpty = false
            items = listOf(testItem())
        }
        val custody = FakeKeyCustody().apply { existingKey = key.copyOf() }
        val result = VaultSessionStateHolder(repository, custody).open(session)

        assertTrue(result.isSuccess)
        val opened = result.getOrThrow()
        assertContentEquals(key, opened.key)
        assertEquals(listOf(testItem()), opened.items)
        assertEquals(1, repository.registerCalls)
        assertEquals(1, repository.fetchCalls)
        assertEquals(0, repository.remoteEmptyCalls)
        assertFalse(custody.provisionCalled)
    }

    @Test
    fun opensOnlyTheFirstPageAndPreservesTheContinuationCursor() = runTest {
        val repository = FakeVaultRepository().apply {
            remoteIsEmpty = false
            items = listOf(testItem())
            pageNextCursor = "a".repeat(32)
        }
        val key = ByteArray(32) { 4 }
        val custody = FakeKeyCustody().apply { existingKey = key.copyOf() }

        val result = VaultSessionStateHolder(repository, custody).open(session)

        assertTrue(result.isSuccess)
        assertEquals(listOf(testItem()), result.getOrThrow().items)
        assertEquals("a".repeat(32), result.getOrThrow().nextCursor)
        assertEquals(1, repository.fetchPageCalls)
        assertEquals(50, repository.lastPageLimit)
        assertEquals(null, repository.lastPageCursor)
    }

    @Test
    fun provisionsOnlyWhenRemoteVaultIsEmpty() = runTest {
        val repository = FakeVaultRepository().apply { remoteIsEmpty = true }
        val custody = FakeKeyCustody()
        val result = VaultSessionStateHolder(repository, custody).open(session)

        assertTrue(result.isSuccess)
        assertTrue(custody.provisionCalled)
        assertEquals(true, custody.lastRemoteEmptyValue)
        assertEquals(1, repository.registerCalls)
        assertEquals(1, repository.fetchCalls)
    }

    @Test
    fun requiresTrustedDeviceWhenRemoteDataExistsWithoutLocalKey() = runTest {
        val repository = FakeVaultRepository().apply { remoteIsEmpty = false }
        val custody = FakeKeyCustody()
        val result = VaultSessionStateHolder(repository, custody).open(session)

        assertTrue(result.isFailure)
        assertIs<TrustedDevicePairingRequiredException>(result.exceptionOrNull())
        assertFalse(custody.provisionCalled)
        assertEquals(0, repository.registerCalls)
        assertEquals(0, repository.fetchCalls)
    }

    @Test
    fun keyFingerprintMismatchRequiresPairingAndClearsAcquiredKey() = runTest {
        val key = ByteArray(32) { 7 }
        val repository = FakeVaultRepository().apply {
            registerFailure = VaultKeyMismatchException("fingerprint mismatch")
        }
        val custody = FakeKeyCustody().apply { existingKey = key }
        val result = VaultSessionStateHolder(repository, custody).open(session)

        assertTrue(result.isFailure)
        assertIs<TrustedDevicePairingRequiredException>(result.exceptionOrNull())
        assertTrue(key.all { it == 0.toByte() })
        assertEquals(0, repository.fetchCalls)
    }

    @Test
    fun failedVaultReadClearsKeyBytesBeforeReturningFailure() = runTest {
        val key = ByteArray(32) { 9 }
        val repository = FakeVaultRepository().apply {
            fetchFailure = IllegalStateException("network unavailable")
        }
        val custody = FakeKeyCustody().apply { existingKey = key }
        val result = VaultSessionStateHolder(repository, custody).open(session)

        assertTrue(result.isFailure)
        assertTrue(key.all { it == 0.toByte() })
        assertEquals("network unavailable", result.exceptionOrNull()?.message)
    }

    @Test
    fun trustedDevicePairingPersistsRecoveredKeyBeforeOpeningVault() = runTest {
        val recovered = ByteArray(32) { (it * 3).toByte() }
        val repository = FakeVaultRepository().apply {
            recoverKey = recovered.copyOf()
            items = listOf(testItem())
        }
        val custody = FakeKeyCustody()
        val result = VaultSessionStateHolder(repository, custody).pair(session, "KRIPTA1.transfer.secret")

        assertTrue(result.isSuccess)
        assertContentEquals(recovered, result.getOrThrow().key)
        assertContentEquals(recovered, custody.savedRecoveredKey)
        assertEquals(1, repository.recoverCalls)
        assertEquals(1, repository.fetchCalls)
        assertEquals("KRIPTA1.transfer.secret", repository.lastPairingCode)
    }

    @Test
    fun failedReadAfterPairingClearsRecoveredKeyBytes() = runTest {
        val recovered = ByteArray(32) { 11 }
        val repository = FakeVaultRepository().apply {
            recoverKey = recovered
            fetchFailure = IllegalStateException("Firestore unavailable")
        }
        val result = VaultSessionStateHolder(repository, FakeKeyCustody())
            .pair(session, "KRIPTA1.transfer.secret")

        assertTrue(result.isFailure)
        assertTrue(recovered.all { it == 0.toByte() })
        assertEquals("Firestore unavailable", result.exceptionOrNull()?.message)
    }

    private fun testItem() = VaultItem(
        id = "0123456789abcdef0123456789abcdef",
        kind = VaultKind.NOTE,
        title = "Test note",
        subtitle = "Secure note"
    )

    private class FakeKeyCustody : VaultKeyCustody {
        var existingKey: ByteArray? = null
        var provisionedKey = ByteArray(32) { 3 }
        var provisionCalled = false
        var lastRemoteEmptyValue: Boolean? = null
        var savedRecoveredKey: ByteArray? = null

        override suspend fun prepare() = Unit
        override suspend fun loadExisting(firebaseUid: String): ByteArray? = existingKey
        override suspend fun provisionForEmptyVault(firebaseUid: String, remoteVaultIsEmpty: Boolean): ByteArray {
            provisionCalled = true
            lastRemoteEmptyValue = remoteVaultIsEmpty
            return provisionedKey
        }
        override suspend fun storeRecoveredKey(
            firebaseUid: String,
            recoveredKey: ByteArray,
            replaceExistingAfterVerifiedTransfer: Boolean
        ) {
            savedRecoveredKey = recoveredKey.copyOf()
        }
        override suspend fun deleteForAccount(firebaseUid: String) = Unit
    }

    private class FakeVaultRepository : VaultRepository {
        var remoteIsEmpty = true
        var registerFailure: Throwable? = null
        var fetchFailure: Throwable? = null
        var items: List<VaultItem> = emptyList()
        var recoverKey = ByteArray(32) { 5 }
        var remoteEmptyCalls = 0
        var registerCalls = 0
        var fetchCalls = 0
        var recoverCalls = 0
        var lastPairingCode: String? = null
        var fetchPageCalls = 0
        var lastPageLimit: Int? = null
        var lastPageCursor: String? = null
        var pageNextCursor: String? = null

        override suspend fun loginFirebaseToken(idToken: String): Result<AuthSession> =
            Result.success(AuthSession("owner@example.test", "firebase-owner-1", idToken, "test"))

        override suspend fun createDevicePairingCode(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<DevicePairingCode> = Result.success(DevicePairingCode("KRIPTA1.test.secret", "later"))

        override suspend fun recoverVaultKey(
            token: String,
            firebaseUid: String,
            pairingCode: String
        ): Result<ByteArray> {
            recoverCalls += 1
            lastPairingCode = pairingCode
            return Result.success(recoverKey)
        }

        override suspend fun registerVaultKey(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<String> {
            registerCalls += 1
            return registerFailure?.let { Result.failure(it) } ?: Result.success("fingerprint")
        }

        override suspend fun remoteVaultIsEmpty(token: String): Result<Boolean> {
            remoteEmptyCalls += 1
            return Result.success(remoteIsEmpty)
        }

        override suspend fun fetchVault(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray
        ): Result<List<VaultItem>> {
            fetchCalls += 1
            return fetchFailure?.let { Result.failure(it) } ?: Result.success(items)
        }

        override suspend fun fetchVaultPage(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            limit: Int,
            cursor: String?
        ): Result<VaultPage> {
            fetchPageCalls += 1
            lastPageLimit = limit
            lastPageCursor = cursor
            return fetchVault(token, firebaseUid, vaultKey).map { VaultPage(it, pageNextCursor) }
        }

        override suspend fun saveItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            item: VaultItem
        ): Result<VaultItem> = Result.success(item.copy(id = "0123456789abcdef0123456789abcdef"))

        override suspend fun updateItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            item: VaultItem
        ): Result<VaultItem> = Result.success(item)

        override suspend fun deleteItem(
            token: String,
            firebaseUid: String,
            vaultKey: ByteArray,
            itemId: String
        ): Result<Unit> = Result.success(Unit)
    }
}
