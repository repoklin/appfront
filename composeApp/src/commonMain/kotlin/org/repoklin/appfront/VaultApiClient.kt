package org.repoklin.appfront

data class DevicePairingCode(val code: String, val expiresAt: String)

class VaultKeyMismatchException(message: String) : IllegalStateException(message)

data class AuthSession(
    val email: String,
    val userId: String,
    val token: String,
    val source: String
)

object VaultApiClient {
    private const val GENERIC_SERVER_TITLE = "Encrypted entry"
    private const val GENERIC_SERVER_KIND = "NOTE"

    suspend fun loginFirebaseToken(
        baseUrl: String,
        idToken: String
    ): Result<AuthSession> {
        if (idToken.isBlank()) return Result.failure(IllegalArgumentException("Firebase ID token is required"))
        return runCatching {
            val url = "${baseUrl.trimEnd('/')}/api/auth/firebase"
            val payload = SimpleJson.objectJson("idToken" to idToken)
            val response = executeHttpRequest(url = url, method = "POST", body = payload)
            check(response.statusCode in 200..299) { "Google account verification failed (${response.statusCode})" }

            val data = SimpleJson.parseObject(response.body)
            val uid = data["uid"]?.toString().orEmpty()
            val email = data["email"]?.toString().orEmpty()
            check(uid.isNotBlank()) { "The server did not return a verified Firebase UID" }

            // Firebase ID token remains the bearer token; no second application JWT is issued.
            AuthSession(email = email, userId = uid, token = idToken, source = "srvback")
        }
    }

    /**
     * Creates a five-minute, one-time encrypted vault-key transfer. The wrapping secret
     * is returned only in the out-of-band pairing code and is never sent to the backend.
     */
    suspend fun createDevicePairingCode(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray
    ): Result<DevicePairingCode> = runCatching {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(token.isNotBlank()) { "Firebase ID token is required" }
        require(vaultKey.size == 32) { "A 256-bit vault key is required" }
        registerVaultKey(baseUrl, token, firebaseUid, vaultKey).getOrThrow()

        val transferId = VaultCrypto.generateEntryId()
        val wrappingKey = dev.whyoleg.cryptography.random.CryptographyRandom.Default.nextBytes(32)
        try {
            val encrypted = VaultCrypto.encrypt(
                keyBytes = wrappingKey,
                plaintext = vaultKey,
                firebaseUid = firebaseUid,
                entryId = transferId
            )
            val body = SimpleJson.objectJson(
                "id" to transferId,
                "algorithm" to encrypted.algorithm,
                "schemaVersion" to encrypted.schemaVersion,
                "nonce" to VaultBase64.encode(encrypted.nonce),
                "ciphertext" to VaultBase64.encode(encrypted.ciphertext)
            )
            val response = executeProtectedHttpRequest(
                url = "${baseUrl.trimEnd('/')}/api/vault/key-transfers",
                method = "POST",
                body = body,
                bearerToken = token
            )
            check(response.statusCode in 200..299) {
                "Could not create device pairing code (${response.statusCode})"
            }
            val server = SimpleJson.parseObject(response.body)
            check(server["id"]?.toString() == transferId) {
                "Server returned a different transfer ID"
            }
            val expiresAt = server["expiresAt"]?.toString()
                ?: error("Server did not return the transfer expiry time")
            val keyPart = VaultBase64.encode(wrappingKey)
                .trimEnd('=')
                .replace('+', '-')
                .replace('/', '_')
            DevicePairingCode(
                code = "KRIPTA1.$transferId.$keyPart",
                expiresAt = expiresAt
            )
        } finally {
            wrappingKey.fill(0)
        }
    }

    /**
     * Claims a one-time transfer using only the random transfer ID. The wrapping key
     * stays in the pairing code, so the server cannot decrypt the transferred vault key.
     */
    suspend fun recoverVaultKey(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        pairingCode: String
    ): Result<ByteArray> = runCatching {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(token.isNotBlank()) { "Firebase ID token is required" }

        val parts = pairingCode.trim().split('.')
        require(parts.size == 3 && parts[0] == "KRIPTA1") {
            "Invalid pairing code format"
        }
        val transferId = parts[1]
        require(transferId.matches(Regex("[a-f0-9]{32}"))) { "Invalid pairing transfer ID" }
        val keyPart = parts[2]
        require(keyPart.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid pairing secret" }
        val normalizedKey = keyPart.replace('-', '+').replace('_', '/') + "="
        val wrappingKey = VaultBase64.decode(normalizedKey)
        require(wrappingKey.size == 32) { "Invalid pairing secret length" }

        try {
            val response = executeProtectedHttpRequest(
                url = "${baseUrl.trimEnd('/')}/api/vault/key-transfers/$transferId/claim",
                method = "POST",
                bearerToken = token
            )
            check(response.statusCode in 200..299) {
                "Pairing code is invalid, expired, or already used (${response.statusCode})"
            }
            val server = SimpleJson.parseObject(response.body)
            check(server["id"]?.toString() == transferId) {
                "Server returned a different transfer ID"
            }
            val payload = VaultCrypto.EncryptedPayload(
                algorithm = server["algorithm"]?.toString()
                    ?: error("Transfer response is missing its encryption algorithm"),
                schemaVersion = server["schemaVersion"]?.toString()?.toIntOrNull()
                    ?: error("Transfer response is missing its schema version"),
                nonce = VaultBase64.decode(
                    server["nonce"]?.toString() ?: error("Transfer response is missing its nonce")
                ),
                ciphertext = VaultBase64.decode(
                    server["ciphertext"]?.toString() ?: error("Transfer response is missing its ciphertext")
                )
            )
            val recoveredKey = VaultCrypto.decrypt(
                keyBytes = wrappingKey,
                payload = payload,
                firebaseUid = firebaseUid,
                entryId = transferId
            )
            try {
                registerVaultKey(baseUrl, token, firebaseUid, recoveredKey).getOrThrow()
                recoveredKey
            } catch (error: Throwable) {
                recoveredKey.fill(0)
                throw error
            }
        } finally {
            wrappingKey.fill(0)
        }
    }

    suspend fun registerVaultKey(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray
    ): Result<String> = runCatching {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(token.isNotBlank()) { "Firebase ID token is required" }
        require(vaultKey.size == 32) { "A 256-bit vault key is required" }

        val fingerprint = VaultCrypto.keyFingerprint(firebaseUid, vaultKey)
        val response = executeProtectedHttpRequest(
            url = "${baseUrl.trimEnd('/')}/api/vault/key/initialize",
            method = "POST",
            body = SimpleJson.objectJson(
                "keyFingerprint" to fingerprint,
                "schemaVersion" to VaultCrypto.SCHEMA_VERSION
            ),
            bearerToken = token
        )
        if (response.statusCode == 409) {
            throw VaultKeyMismatchException(
                "The vault is registered to another encryption key. Recover it from a trusted device."
            )
        }
        check(response.statusCode in 200..299) {
            "Could not register the vault key (${response.statusCode})"
        }
        val data = SimpleJson.parseObject(response.body)
        val registered = data["keyFingerprint"]?.toString()
            ?: error("The server did not return the registered key fingerprint")
        check(registered == fingerprint) { "The server registered a different vault key" }
        registered
    }

    suspend fun remoteVaultIsEmpty(baseUrl: String, token: String): Result<Boolean> = runCatching {
        require(token.isNotBlank()) { "Firebase ID token is required" }
        val response = executeProtectedHttpRequest(
            url = "${baseUrl.trimEnd('/')}/api/vault",
            method = "GET",
            bearerToken = token
        )
        check(response.statusCode in 200..299) { "Could not inspect remote vault (${response.statusCode})" }
        SimpleJson.parseArray(response.body).isEmpty()
    }

    /**
     * Legacy overload intentionally fails closed.
     *
     * It is retained only to keep older call sites compiling while key management is
     * being wired in. It never sends the former plaintext JSON payload.
     */
    @Deprecated("Use the overload that supplies the Firebase UID and unlocked vault key")
    suspend fun fetchSrvbackVault(baseUrl: String, token: String): Result<List<VaultItem>> =
        Result.failure(IllegalStateException("Vault reads are disabled until a protected vault key is available on this device."))

    suspend fun fetchSrvbackVault(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray
    ): Result<List<VaultItem>> = runCatching {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(token.isNotBlank()) { "Firebase ID token is required" }
        require(vaultKey.size == 32) { "A 256-bit vault key is required" }

        val url = "${baseUrl.trimEnd('/')}/api/vault"
        val response = executeProtectedHttpRequest(url = url, method = "GET", bearerToken = token)
        check(response.statusCode in 200..299) { "Could not load encrypted vault (${response.statusCode})" }
        val entries = mutableListOf<VaultItem>()
        for (row in SimpleJson.parseArray(response.body)) {
            entries += decryptVaultEntry(row, firebaseUid, vaultKey)
        }
        entries
    }

    /**
     * Loads a single bounded page from srvback. Cursors are opaque server-issued document IDs;
     * only the expected 32-hex format is accepted before placing one in the URL.
     */
    suspend fun fetchSrvbackVaultPage(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        limit: Int = 50,
        cursor: String? = null
    ): Result<VaultPage> = runCatching {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(token.isNotBlank()) { "Firebase ID token is required" }
        require(vaultKey.size == 32) { "A 256-bit vault key is required" }
        require(limit in 1..100) { "Page size must be between 1 and 100" }
        require(cursor == null || cursor.matches(Regex("[a-f0-9]{32}"))) {
            "Invalid vault page cursor"
        }

        val cursorQuery = cursor?.let { "&cursor=$it" }.orEmpty()
        val url = "${baseUrl.trimEnd('/')}/api/vault/page?limit=$limit$cursorQuery"
        val response = executeProtectedHttpRequest(url = url, method = "GET", bearerToken = token)
        check(response.statusCode in 200..299) { "Could not load encrypted vault page (${response.statusCode})" }

        val responseObject = SimpleJson.parseObject(response.body)
        val rawEntries = responseObject["entries"] as? List<*>
            ?: error("Vault page response is missing its entries collection")
        val entries = mutableListOf<VaultItem>()
        rawEntries.forEachIndexed { index, raw ->
            val row = raw as? Map<*, *> ?: error("Vault page entry ${index + 1} is malformed")
            entries += decryptVaultEntry(row, firebaseUid, vaultKey)
        }
        val nextCursor = responseObject["nextCursor"]?.toString()?.takeIf { it.isNotBlank() }
        require(nextCursor == null || nextCursor.matches(Regex("[a-f0-9]{32}"))) {
            "Server returned an invalid vault page cursor"
        }
        VaultPage(entries = entries, nextCursor = nextCursor)
    }

    private suspend fun decryptVaultEntry(
        row: Map<*, *>,
        firebaseUid: String,
        vaultKey: ByteArray
    ): VaultItem {
        val expectedFingerprint = VaultCrypto.keyFingerprint(firebaseUid, vaultKey)
        val id = row["id"]?.toString() ?: error("Vault response is missing an entry ID")
        val storedFingerprint = row["keyFingerprint"]?.toString()
            ?: error("Vault response is missing its key fingerprint")
        check(storedFingerprint == expectedFingerprint) {
            "This record belongs to a different vault key. Pair a trusted device before opening it."
        }
        val algorithm = row["algorithm"]?.toString() ?: error("Vault response is missing its algorithm")
        val schemaVersion = row["schemaVersion"]?.toString()?.toIntOrNull()
            ?: error("Vault response is missing its schema version")
        val nonce = VaultBase64.decode(row["nonce"]?.toString() ?: error("Vault response is missing its nonce"))
        val ciphertext = VaultBase64.decode(
            row["ciphertext"]?.toString() ?: error("Vault response is missing its ciphertext")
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
            entryId = id
        )
        try {
            val details = SimpleJson.parseObject(plaintext.decodeToString())
            val kindName = details["kind"]?.toString() ?: error("Decrypted vault record has no kind")
            val kind = VaultKind.entries.firstOrNull { it.name == kindName }
                ?: error("Decrypted vault record contains an unknown kind")
            val title = details["title"]?.toString() ?: error("Decrypted vault record has no title")

            return VaultItem(
                id = id,
                kind = kind,
                title = title,
                subtitle = details["subtitle"]?.toString() ?: kind.shortLabel,
                username = details["username"]?.toString().orEmpty(),
                secret = details["secret"]?.toString().orEmpty(),
                seedPhrase = details["seedPhrase"]?.toString().orEmpty(),
                network = details["network"]?.toString().orEmpty(),
                otpSecret = details["otpSecret"]?.toString().orEmpty(),
                holder = details["holder"]?.toString().orEmpty(),
                bankOrIssuer = details["bankOrIssuer"]?.toString().orEmpty(),
                accountOrCardNumber = details["accountOrCardNumber"]?.toString().orEmpty(),
                securityCode = details["securityCode"]?.toString().orEmpty(),
                expiry = details["expiry"]?.toString().orEmpty(),
                docNumber = details["docNumber"]?.toString().orEmpty(),
                url = details["url"]?.toString().orEmpty(),
                note = details["note"]?.toString().orEmpty(),
                favorite = details["favorite"] as? Boolean ?: false
            )
        } finally {
            plaintext.fill(0)
        }
    }

    /**
     * Legacy overload intentionally fails closed and never transmits plaintext details.
     */
    @Deprecated("Use the overload that supplies the Firebase UID and unlocked vault key")
    suspend fun saveSrvbackItem(
        baseUrl: String,
        token: String,
        item: VaultItem
    ): Result<VaultItem> = Result.failure(
        IllegalStateException("Vault writes are disabled until a protected vault key is available on this device.")
    )

    suspend fun saveSrvbackItem(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem> = writeEncryptedItem(
        baseUrl = baseUrl,
        token = token,
        firebaseUid = firebaseUid,
        vaultKey = vaultKey,
        item = item,
        method = "POST",
        entryId = VaultCrypto.serverEntryId(item.id)
    )

    suspend fun updateSrvbackItem(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        item: VaultItem
    ): Result<VaultItem> {
        if (!item.id.matches(Regex("[a-f0-9]{32}"))) {
            return Result.failure(IllegalArgumentException("Cannot update a vault record without a valid client-generated ID"))
        }
        return writeEncryptedItem(
            baseUrl = baseUrl,
            token = token,
            firebaseUid = firebaseUid,
            vaultKey = vaultKey,
            item = item,
            method = "PUT",
            entryId = item.id
        )
    }

    private suspend fun writeEncryptedItem(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        item: VaultItem,
        method: String,
        entryId: String
    ): Result<VaultItem> = runCatching {
        require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
        require(token.isNotBlank()) { "Firebase ID token is required" }
        require(vaultKey.size == 32) { "A 256-bit vault key is required" }

        // Every sensitive field, including the real title, kind and favorite flag,
        // stays inside the AES-GCM authenticated ciphertext.
        val plaintext = SimpleJson.objectJson(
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
        ).encodeToByteArray()

        val encrypted = try {
            VaultCrypto.encrypt(vaultKey, plaintext, firebaseUid, entryId)
        } finally {
            plaintext.fill(0)
        }
        val keyFingerprint = VaultCrypto.keyFingerprint(firebaseUid, vaultKey)
        val body = SimpleJson.objectJson(
            "id" to entryId,
            "keyFingerprint" to keyFingerprint,
            // These outer fields are deliberately generic: metadata is not plaintext user data.
            "kind" to GENERIC_SERVER_KIND,
            "title" to GENERIC_SERVER_TITLE,
            "algorithm" to encrypted.algorithm,
            "schemaVersion" to encrypted.schemaVersion,
            "nonce" to VaultBase64.encode(encrypted.nonce),
            "ciphertext" to VaultBase64.encode(encrypted.ciphertext),
            "favorite" to false
        )
        val suffix = if (method == "PUT") "/$entryId" else ""
        val response = executeProtectedHttpRequest(
            url = "${baseUrl.trimEnd('/')}/api/vault$suffix",
            method = method,
            body = body,
            bearerToken = token
        )
        check(response.statusCode in 200..299) { "Could not save encrypted vault entry (${response.statusCode})" }

        val server = SimpleJson.parseObject(response.body)
        check(server["id"]?.toString() == entryId) { "Server returned a different vault entry ID" }
        item.copy(id = entryId)
    }

    suspend fun deleteSrvbackItem(
        baseUrl: String,
        token: String,
        firebaseUid: String,
        vaultKey: ByteArray,
        itemId: String
    ): Result<Unit> {
        if (!itemId.matches(Regex("[a-f0-9]{32}"))) {
            return Result.failure(IllegalArgumentException("Invalid vault entry ID"))
        }
        return runCatching {
            require(firebaseUid.isNotBlank()) { "Firebase UID is required" }
            require(vaultKey.size == 32) { "A 256-bit vault key is required" }
            val fingerprint = VaultCrypto.keyFingerprint(firebaseUid, vaultKey)
            val url = "${baseUrl.trimEnd('/')}/api/vault/$itemId?keyFingerprint=$fingerprint"
            val response = executeProtectedHttpRequest(url = url, method = "DELETE", bearerToken = token)
            check(response.statusCode in 200..299) {
                if (response.statusCode == 409) "This device does not have the registered vault key."
                else "Could not delete vault entry (${response.statusCode})"
            }
            Unit
        }
    }
}
