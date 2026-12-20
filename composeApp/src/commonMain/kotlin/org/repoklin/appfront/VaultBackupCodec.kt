package org.repoklin.appfront

/**
 * Versioned, client-only encrypted vault backup envelope.
 *
 * The entire entry collection is serialized in memory and encrypted with the existing
 * per-vault AES-256-GCM key. Only format metadata, the UID-bound key fingerprint, nonce,
 * ciphertext and authentication tag are written to the backup document.
 *
 * This codec does not perform network or file-system I/O. The caller must save the
 * returned envelope as a local file and must keep the vault key recoverable through an
 * already trusted device.
 */
object VaultBackupCodec {
    const val FORMAT = "kripta-encrypted-vault-backup"
    const val FORMAT_VERSION = 1
    const val FILE_EXTENSION = "kripta"

    private const val MAX_BACKUP_CHARS = 50_000_000

    suspend fun export(
        firebaseUid: String,
        vaultKey: ByteArray,
        items: List<VaultItem>
    ): String {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required." }
        require(vaultKey.size == 32) { "A 256-bit vault key is required." }

        val backupId = VaultCrypto.generateEntryId()
        val plaintext = SimpleJson.objectJson(
            "items" to items.map(::itemToMap)
        ).encodeToByteArray()
        try {
            val encrypted = VaultCrypto.encrypt(
                keyBytes = vaultKey,
                plaintext = plaintext,
                firebaseUid = firebaseUid,
                entryId = backupId
            )
            return SimpleJson.objectJson(
                "format" to FORMAT,
                "formatVersion" to FORMAT_VERSION,
                "firebaseUid" to firebaseUid,
                "backupId" to backupId,
                "algorithm" to encrypted.algorithm,
                "schemaVersion" to encrypted.schemaVersion,
                "keyFingerprint" to VaultCrypto.keyFingerprint(firebaseUid, vaultKey),
                "nonce" to VaultBase64.encode(encrypted.nonce),
                "ciphertext" to VaultBase64.encode(encrypted.ciphertext)
            )
        } finally {
            plaintext.fill(0)
        }
    }

    suspend fun restore(
        firebaseUid: String,
        vaultKey: ByteArray,
        backup: String
    ): List<VaultItem> {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required." }
        require(vaultKey.size == 32) { "A 256-bit vault key is required." }
        require(backup.isNotBlank() && backup.length <= MAX_BACKUP_CHARS) {
            "Backup file is empty or exceeds the supported size."
        }

        val envelope = SimpleJson.parseObject(backup)
        require(envelope["format"] == FORMAT) { "This is not a Kripta encrypted vault backup." }
        require(envelope["formatVersion"]?.toString()?.toIntOrNull() == FORMAT_VERSION) {
            "This backup format version is not supported."
        }
        require(envelope["firebaseUid"] == firebaseUid) {
            "This backup belongs to a different Firebase account."
        }

        val backupId = envelope["backupId"]?.toString().orEmpty()
        require(backupId.matches(Regex("[a-f0-9]{32}"))) { "The backup ID is malformed." }

        val algorithm = envelope["algorithm"]?.toString().orEmpty()
        val schemaVersion = envelope["schemaVersion"]?.toString()?.toIntOrNull()
            ?: error("The backup schema version is missing.")
        require(algorithm == VaultCrypto.ALGORITHM && schemaVersion == VaultCrypto.SCHEMA_VERSION) {
            "This backup uses an unsupported encryption format."
        }

        val expectedFingerprint = VaultCrypto.keyFingerprint(firebaseUid, vaultKey)
        require(envelope["keyFingerprint"] == expectedFingerprint) {
            "The provided trusted-device key does not match this backup."
        }

        val nonce = VaultBase64.decode(envelope["nonce"]?.toString() ?: error("Backup nonce is missing."))
        val ciphertext = VaultBase64.decode(
            envelope["ciphertext"]?.toString() ?: error("Backup ciphertext is missing.")
        )
        val plaintext = VaultCrypto.decrypt(
            keyBytes = vaultKey,
            payload = VaultCrypto.EncryptedPayload(
                algorithm = algorithm,
                schemaVersion = schemaVersion,
                nonce = nonce,
                ciphertext = ciphertext
            ),
            firebaseUid = firebaseUid,
            entryId = backupId
        )

        try {
            val payload = SimpleJson.parseObject(plaintext.decodeToString())
            val rawItems = payload["items"] as? List<*>
                ?: error("The decrypted backup does not contain a valid entries collection.")
            return rawItems.mapIndexed { index, raw ->
                val row = raw as? Map<*, *>
                    ?: error("Backup entry ${index + 1} is malformed.")
                mapToItem(row, index)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun itemToMap(item: VaultItem): Map<String, Any?> = mapOf(
        "id" to item.id,
        "kind" to item.kind.name,
        "title" to item.title,
        "subtitle" to item.subtitle,
        "username" to item.username,
        "secret" to item.secret,
        "seedPhrase" to item.seedPhrase,
        "network" to item.network,
        "otpSecret" to item.otpSecret,
        "holder" to item.holder,
        "bankOrIssuer" to item.bankOrIssuer,
        "accountOrCardNumber" to item.accountOrCardNumber,
        "securityCode" to item.securityCode,
        "expiry" to item.expiry,
        "docNumber" to item.docNumber,
        "url" to item.url,
        "note" to item.note,
        "favorite" to item.favorite
    )

    private fun mapToItem(row: Map<*, *>, index: Int): VaultItem {
        val kindName = row["kind"]?.toString()
            ?: error("Backup entry ${index + 1} has no kind.")
        val kind = VaultKind.entries.firstOrNull { it.name == kindName }
            ?: error("Backup entry ${index + 1} has an unknown kind.")
        val id = row["id"]?.toString().orEmpty()
        require(id.isNotBlank()) { "Backup entry ${index + 1} has no ID." }
        val title = row["title"]?.toString().orEmpty()
        require(title.isNotBlank()) { "Backup entry ${index + 1} has no title." }

        return VaultItem(
            id = id,
            kind = kind,
            title = title,
            subtitle = row["subtitle"]?.toString() ?: kind.shortLabel,
            username = row["username"]?.toString().orEmpty(),
            secret = row["secret"]?.toString().orEmpty(),
            seedPhrase = row["seedPhrase"]?.toString().orEmpty(),
            network = row["network"]?.toString().orEmpty(),
            otpSecret = row["otpSecret"]?.toString().orEmpty(),
            holder = row["holder"]?.toString().orEmpty(),
            bankOrIssuer = row["bankOrIssuer"]?.toString().orEmpty(),
            accountOrCardNumber = row["accountOrCardNumber"]?.toString().orEmpty(),
            securityCode = row["securityCode"]?.toString().orEmpty(),
            expiry = row["expiry"]?.toString().orEmpty(),
            docNumber = row["docNumber"]?.toString().orEmpty(),
            url = row["url"]?.toString().orEmpty(),
            note = row["note"]?.toString().orEmpty(),
            favorite = row["favorite"] as? Boolean ?: false
        )
    }
}
