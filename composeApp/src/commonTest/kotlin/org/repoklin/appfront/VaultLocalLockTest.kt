package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class VaultLocalLockTest {
    @Test
    fun localLockPreservesFirebaseSessionAndClearsInMemoryVaultSecrets() {
        val session = AuthSession(
            email = "owner@example.test",
            userId = "firebase-owner-1",
            token = "firebase-id-token",
            source = "google"
        )
        val key = ByteArray(32) { (it + 1).toByte() }
        val records = listOf(
            VaultItem(
                id = "entry-1",
                kind = VaultKind.NOTE,
                title = "Private note",
                subtitle = "Encrypted note",
                note = "secret text"
            )
        )

        val result = lockVaultLocally(session, key, records)

        assertSame(session, result.session)
        assertNull(result.vaultKey)
        assertTrue(result.items.isEmpty())
        assertContentEquals(ByteArray(32), key)
    }

    @Test
    fun lockingWithoutAnAuthenticatedSessionStillClearsAnySuppliedKey() {
        val key = ByteArray(32) { 7 }
        val result = lockVaultLocally(null, key, emptyList())

        assertNull(result.session)
        assertNull(result.vaultKey)
        assertTrue(result.items.isEmpty())
        assertEquals(0, key.count { it != 0.toByte() })
    }
}
