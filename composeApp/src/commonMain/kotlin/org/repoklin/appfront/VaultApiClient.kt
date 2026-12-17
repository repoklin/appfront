package org.repoklin.appfront

data class AuthSession(
    val email: String,
    val userId: String,
    val token: String,
    val source: String
)

object VaultApiClient {

    suspend fun loginFirebaseToken(
        baseUrl: String,
        idToken: String
    ): Result<AuthSession> {
        val url = "${baseUrl.trimEnd('/')}/api/auth/firebase"
        val payload = SimpleJson.objectJson("idToken" to idToken)
        val res = executeHttpRequest(url = url, method = "POST", body = payload)
        if (res.statusCode !in 200..299) {
            val parsed = SimpleJson.parseObject(res.body)
            val err = parsed["error"]?.toString() ?: "Falha na autenticação Google (${res.statusCode})"
            return Result.failure(IllegalStateException(err))
        }
        val data = SimpleJson.parseObject(res.body)
        val token = data["token"]?.toString().orEmpty()
        val userId = data["userId"]?.toString().orEmpty()
        val email = data["email"]?.toString().orEmpty()
        if (token.isEmpty()) {
            return Result.failure(IllegalStateException("Token não retornado pelo servidor"))
        }
        return Result.success(AuthSession(email = email, userId = userId, token = token, source = "srvback"))
    }

    suspend fun fetchSrvbackVault(
        baseUrl: String,
        token: String
    ): Result<List<VaultItem>> {
        val url = "${baseUrl.trimEnd('/')}/api/vault"
        val res = executeHttpRequest(url = url, method = "GET", bearerToken = token)
        if (res.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Erro ao carregar cofre (${res.statusCode})"))
        }
        val arr = SimpleJson.parseArray(res.body)
        val items = arr.mapNotNull { row ->
            val id = row["id"]?.toString() ?: return@mapNotNull null
            val kindStr = row["kind"]?.toString() ?: "NOTE"
            val kind = VaultKind.entries.firstOrNull { it.name == kindStr } ?: VaultKind.NOTE
            val title = row["title"]?.toString() ?: "Sem título"
            val rawPayload = row["encryptedPayload"]?.toString() ?: "{}"
            val favorite = row["favorite"] as? Boolean ?: false
            val details = SimpleJson.parseObject(rawPayload)
            VaultItem(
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
                favorite = favorite
            )
        }
        return Result.success(items)
    }

    suspend fun saveSrvbackItem(
        baseUrl: String,
        token: String,
        item: VaultItem
    ): Result<VaultItem> {
        val url = "${baseUrl.trimEnd('/')}/api/vault"
        val detailsJson = SimpleJson.objectJson(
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
            "note" to item.note
        )
        val body = SimpleJson.objectJson(
            "kind" to item.kind.name,
            "title" to item.title,
            "encryptedPayload" to detailsJson,
            "iv" to "v1-kmp",
            "favorite" to item.favorite
        )
        val res = executeHttpRequest(url = url, method = "POST", body = body, bearerToken = token)
        if (res.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Erro ao salvar (${res.statusCode})"))
        }
        val data = SimpleJson.parseObject(res.body)
        val serverId = data["id"]?.toString() ?: item.id
        return Result.success(item.copy(id = serverId))
    }

    suspend fun deleteSrvbackItem(
        baseUrl: String,
        token: String,
        itemId: String
    ): Result<Unit> {
        val url = "${baseUrl.trimEnd('/')}/api/vault/$itemId"
        val res = executeHttpRequest(url = url, method = "DELETE", bearerToken = token)
        if (res.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Erro ao excluir (${res.statusCode})"))
        }
        return Result.success(Unit)
    }
}
