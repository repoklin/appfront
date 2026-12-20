package org.repoklin.appfront

/**
 * Saves an already encrypted vault backup using the platform's native document saver
 * or a browser download. The function never receives or stores the plaintext vault key.
 */
expect suspend fun saveEncryptedVaultBackupFile(
    suggestedFileName: String,
    content: ByteArray
): Boolean
