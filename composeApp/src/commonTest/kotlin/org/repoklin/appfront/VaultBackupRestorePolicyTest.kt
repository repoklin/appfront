package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertEquals

class VaultBackupRestorePolicyTest {
    @Test
    fun restoreSkipsExistingStableIdsAndNeverOverwritesCurrentEntries() {
        val existing = VaultItem(
            id = "stable-existing-id",
            kind = VaultKind.NOTE,
            title = "Current title",
            subtitle = "Current note",
            note = "Current content"
        )
        val backupDuplicate = existing.copy(title = "Older backup title", note = "Older content")
        val newEntry = VaultItem(
            id = "new-entry-id",
            kind = VaultKind.CREDENTIAL,
            title = "Imported credential",
            subtitle = "Account",
            username = "owner",
            secret = "encrypted-in-backup"
        )

        val importable = entriesMissingFromVault(
            backupEntries = listOf(backupDuplicate, newEntry),
            existingIds = setOf(existing.id)
        )

        assertEquals(listOf(newEntry), importable)
        assertEquals("Current title", existing.title)
        assertEquals("Current content", existing.note)
    }

    @Test
    fun restoringSameBackupTwiceProducesNoSecondImportBatch() {
        val entry = VaultItem(
            id = "stable-backup-id",
            kind = VaultKind.NOTE,
            title = "Backup entry",
            subtitle = "Secure note"
        )

        val firstImport = entriesMissingFromVault(
            backupEntries = listOf(entry),
            existingIds = emptySet()
        )
        val secondImport = entriesMissingFromVault(
            backupEntries = listOf(entry),
            existingIds = firstImport.mapTo(mutableSetOf()) { it.id }
        )

        assertEquals(listOf(entry), firstImport)
        assertEquals(emptyList(), secondImport)
    }

    @Test
    fun duplicateIdsInsideOneBackupAreCollapsedBeforeImport() {
        val first = VaultItem(
            id = "same-id",
            kind = VaultKind.NOTE,
            title = "First",
            subtitle = "First version"
        )
        val duplicate = first.copy(title = "Second", subtitle = "Second version")

        val candidates = entriesMissingFromVault(
            backupEntries = listOf(first, duplicate),
            existingIds = emptySet()
        )

        assertEquals(listOf(first, duplicate), candidates)
    }
}
