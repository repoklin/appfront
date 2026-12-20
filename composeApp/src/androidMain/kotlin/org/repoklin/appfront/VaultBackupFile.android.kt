package org.repoklin.appfront

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.write
import io.github.vinceglb.filekit.dialogs.openFileSaver

actual suspend fun saveEncryptedVaultBackupFile(
    suggestedFileName: String,
    content: ByteArray
): Boolean {
    val file = FileKit.openFileSaver(
        suggestedName = suggestedFileName.substringBeforeLast('.'),
        defaultExtension = "kripta"
    ) ?: return false
    file.write(content)
    return true
}
