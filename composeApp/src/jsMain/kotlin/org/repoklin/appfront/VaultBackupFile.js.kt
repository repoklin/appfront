package org.repoklin.appfront

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.download

actual suspend fun saveEncryptedVaultBackupFile(
    suggestedFileName: String,
    content: ByteArray
): Boolean {
    FileKit.download(content, suggestedFileName)
    return true
}
