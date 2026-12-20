package org.repoklin.appfront

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.readString
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val MAX_BACKUP_FILE_BYTES = 50_000_000L

/** Preserves existing records and makes repeated restore of the same backup idempotent. */
internal fun entriesMissingFromVault(
    backupEntries: List<VaultItem>,
    existingIds: Set<String>
): List<VaultItem> {
    val seenIds = existingIds.toMutableSet()
    return backupEntries.filter { seenIds.add(it.id) }
}

@Composable
internal fun VaultBackupDialog(
    firebaseUid: String,
    vaultKey: ByteArray,
    onLoadAllItems: suspend () -> List<VaultItem>,
    onDismiss: () -> Unit,
    onImport: (List<VaultItem>, isLegacyMigration: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isExporting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<List<VaultItem>?>(null) }
    var pendingLegacyMigration by remember { mutableStateOf<List<VaultItem>?>(null) }
    var confirmLegacyOwner by remember { mutableStateOf(false) }
    var existingIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val filePicker = rememberFilePickerLauncher(
        type = FileKitType.File("kripta"),
        onError = { failure ->
            error = failure.message ?: "Could not open the backup file picker."
        }
    ) { file: PlatformFile? ->
        if (file != null) {
            scope.launch {
                error = null
                status = "Validating encrypted backup…"
                try {
                    require(file.size() in 1..MAX_BACKUP_FILE_BYTES) {
                        "The selected backup is empty or exceeds the 50 MB limit."
                    }
                    val backupText = file.readString()
                    val restored = VaultBackupCodec.restore(
                        firebaseUid = firebaseUid,
                        vaultKey = vaultKey,
                        backup = backupText
                    )
                    require(restored.isNotEmpty()) { "The backup does not contain any vault entries." }
                    val currentVault = onLoadAllItems()
                    existingIds = currentVault.mapTo(mutableSetOf()) { it.id }
                    pendingRestore = restored
                    status = null
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    error = failure.message ?: "The encrypted backup could not be restored."
                    status = null
                }
            }
        }
    }

    val legacyFilePicker = rememberFilePickerLauncher(
        type = FileKitType.File("json"),
        onError = { failure ->
            error = failure.message ?: "Could not open the legacy JSON file picker."
        }
    ) { file: PlatformFile? ->
        if (file != null) {
            scope.launch {
                error = null
                status = "Inspecting legacy plaintext export…"
                try {
                    require(file.size() in 1..MAX_BACKUP_FILE_BYTES) {
                        "The legacy export is empty or exceeds the 50 MB limit."
                    }
                    val sourceBytes = file.readBytes()
                    val legacyItems = try {
                        LegacyVaultMigrationCodec.parse(sourceBytes.decodeToString())
                    } finally {
                        sourceBytes.fill(0)
                    }
                    val currentVault = onLoadAllItems()
                    existingIds = currentVault.mapTo(mutableSetOf()) { it.id }
                    pendingLegacyMigration = legacyItems
                    confirmLegacyOwner = false
                    status = null
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    error = failure.message ?: "The legacy plaintext export could not be parsed safely."
                    status = null
                }
            }
        }
    }

    val legacyItems = pendingLegacyMigration
    if (legacyItems != null) {
        val newItems = entriesMissingFromVault(legacyItems, existingIds)
        val skippedExisting = legacyItems.size - newItems.size
        val counts = newItems.groupingBy { it.kind.shortLabel }.eachCount()
            .entries.joinToString { "${it.value} ${it.key}" }
        AlertDialog(
            onDismissRequest = {
                pendingLegacyMigration = null
                confirmLegacyOwner = false
            },
            title = { Text("Migrate legacy vault records") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${legacyItems.size} legacy records were parsed using the exact previous srvback format.")
                    Text("${newItems.size} records are new to this vault; $skippedExisting IDs already exist and will be skipped.")
                    if (newItems.isNotEmpty()) Text("New records: $counts.")
                    Text(
                        "Important: the old field named encryptedPayload was actually plaintext JSON. The old iv value 'v1-kmp' was only a marker, not encryption. This JSON file contains readable secrets until this device encrypts each record for the new vault."
                    )
                    Text(
                        "The legacy file has no verified Firebase UID. You must confirm that it belongs to the same person/account as the Google account currently signed in."
                    )
                    Checkbox(
                        checked = confirmLegacyOwner,
                        onCheckedChange = { confirmLegacyOwner = it }
                    )
                    Text("I confirm that this legacy export belongs to the current account and I want to migrate its new records.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingLegacyMigration = null
                        confirmLegacyOwner = false
                        if (newItems.isNotEmpty()) onImport(newItems, true)
                    },
                    enabled = confirmLegacyOwner && newItems.isNotEmpty()
                ) {
                    Text(if (newItems.isEmpty()) "All legacy records already exist" else "Encrypt and migrate ${newItems.size} records")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingLegacyMigration = null
                        confirmLegacyOwner = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
        return
    }

    val restoreItems = pendingRestore
    if (restoreItems != null) {
        val newItems = entriesMissingFromVault(restoreItems, existingIds)
        val skippedExisting = restoreItems.size - newItems.size
        val counts = newItems.groupingBy { it.kind.shortLabel }.eachCount()
            .entries.joinToString { "${it.value} ${it.key}" }
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Review encrypted backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${restoreItems.size} records were authenticated and decrypted successfully.")
                    Text("${newItems.size} records are new to this vault; $skippedExisting existing records will be skipped by their stable IDs.")
                    if (newItems.isNotEmpty()) {
                        Text("New records: $counts.")
                    }
                    Text("Existing records are never overwritten. Re-importing the same backup is idempotent: records already restored are skipped.")
                    Text("Only continue if this is the backup you intended to restore.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestore = null
                        if (newItems.isNotEmpty()) onImport(newItems, false)
                    },
                    enabled = newItems.isNotEmpty()
                ) {
                    Text(if (newItems.isEmpty()) "All records already exist" else "Import ${newItems.size} new records")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("Cancel")
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Encrypted vault backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Create a .kripta file containing an AES-256-GCM encrypted snapshot of every record in this Firebase account's vault. All server pages are loaded before encryption."
                )
                Text(
                    "The backup is bound to this Firebase account and the current vault key. Keep a trusted device available: the file cannot be restored without the same vault key."
                )
                Button(
                    onClick = {
                        if (!isExporting) {
                            isExporting = true
                            error = null
                            status = "Encrypting backup…"
                            scope.launch {
                                try {
                                    val allItems = onLoadAllItems()
                                    val document = VaultBackupCodec.export(
                                        firebaseUid = firebaseUid,
                                        vaultKey = vaultKey,
                                        items = allItems
                                    )
                                    val documentBytes = document.encodeToByteArray()
                                    require(documentBytes.size.toLong() <= MAX_BACKUP_FILE_BYTES) {
                                        "The encrypted backup exceeds the supported 50 MB file size."
                                    }
                                    val saved = saveEncryptedVaultBackupFile(
                                        suggestedFileName = "kripta-vault-backup.kripta",
                                        content = documentBytes
                                    )
                                    status = if (saved) {
                                        "Encrypted backup saved."
                                    } else {
                                        "Backup save was cancelled."
                                    }
                                } catch (failure: Throwable) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not save the encrypted backup."
                                    status = null
                                } finally {
                                    isExporting = false
                                }
                            }
                        }
                    },
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isExporting) "Creating backup…" else "Save encrypted backup")
                }
                OutlinedButton(
                    onClick = { filePicker.launch() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Restore from .kripta file")
                }
                OutlinedButton(
                    onClick = { legacyFilePicker.launch() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Migrate legacy JSON export")
                }
                status?.let { Text(it) }
                error?.let { Text(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
