package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class VaultStableEntryIdTest {
    @Test
    fun backupEntryIdsArePreservedForIdempotentRestore() {
        val stableId = "0123456789abcdef0123456789abcdef"

        assertEquals(stableId, VaultCrypto.serverEntryId(stableId))
    }

    @Test
    fun legacyUuidIdsCanBeNormalizedBeforeMigration() {
        val normalizedLegacyId = "12345678abcdef901234567890abcdef"

        assertEquals(normalizedLegacyId, VaultCrypto.serverEntryId(normalizedLegacyId))
    }

    @Test
    fun csvAndUiPlaceholderIDsAreReplacedWithServerCompatibleRandomIds() {
        val placeholder = "csv-0-123456"
        val serverId = VaultCrypto.serverEntryId(placeholder)

        assertNotEquals(placeholder, serverId)
        assertTrue(serverId.matches(Regex("[a-f0-9]{32}")))
    }
}
