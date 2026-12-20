package org.repoklin.appfront

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
    onImport: (List<VaultItem>) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isExporting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<List<VaultItem>?>(null) }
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
                        if (newItems.isNotEmpty()) onImport(newItems)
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
                status?.let { Text(it) }
                error?.let { Text(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
