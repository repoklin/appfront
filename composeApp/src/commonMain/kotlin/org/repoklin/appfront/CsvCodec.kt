package org.repoklin.appfront

object CsvCodec {

    fun parseRows(text: String): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < clean.length) {
            val ch = clean[i]
            val next = if (i + 1 < clean.length) clean[i + 1] else '\u0000'

            if (inQuotes) {
                if (ch == '"' && next == '"') {
                    field.append('"')
                    i += 2
                    continue
                } else if (ch == '"') {
                    inQuotes = false
                } else {
                    field.append(ch)
                }
            } else {
                when {
                    ch == '"' -> inQuotes = true
                    ch == ',' -> {
                        row.add(field.toString())
                        field.clear()
                    }
                    ch == '\r' && next == '\n' -> {
                        row.add(field.toString())
                        rows.add(row)
                        row = mutableListOf()
                        field.clear()
                        i += 2
                        continue
                    }
                    ch == '\n' || ch == '\r' -> {
                        row.add(field.toString())
                        rows.add(row)
                        row = mutableListOf()
                        field.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }

        return rows.filter { r -> r.any { it.trim().isNotEmpty() } }
    }

    private fun looksLikeSeedPhrase(text: String): Boolean {
        val words = text.trim().split(Regex("\\s+")).filter { it.matches(Regex("^[a-zA-Z]{2,12}$")) }
        return words.size == 12 || words.size == 15 || words.size == 18 || words.size == 24
    }

    private fun isCryptoTitle(title: String): Boolean {
        val lower = title.lowercase()
        return listOf("metamask", "wallet", "ronin", "trust", "daedalus", "phantom", "ledger", "trezor")
            .any { lower.contains(it) }
    }

    fun importCsv(csvText: String): List<VaultItem> {
        val rows = parseRows(csvText)
        if (rows.size < 2) return emptyList()

        val headers = rows[0].map { it.trim() }
        val index = headers.withIndex().associate { it.value to it.index }
        fun get(r: List<String>, col: String): String {
            val i = index[col] ?: return ""
            return r.getOrNull(i)?.trim() ?: ""
        }

        val result = mutableListOf<VaultItem>()
        rows.drop(1).forEachIndexed { idx, r ->
            val id = "csv-$idx-${r.joinToString("").hashCode()}"
            when {
                index.containsKey("password") && index.containsKey("title") -> {
                    val title = get(r, "title").ifEmpty { get(r, "url") }.ifEmpty { get(r, "username") }.ifEmpty { "Conta" }
                    val note = get(r, "note")
                    val password = get(r, "password")
                    val username = get(r, "username")
                    val url = get(r, "url")
                    val category = get(r, "category")
                    val otpUrl = get(r, "otpUrl")

                    if (looksLikeSeedPhrase(note) || (isCryptoTitle(title) && note.split(Regex("\\s+")).size >= 12)) {
                        result.add(
                            VaultItem(
                                id = id,
                                kind = VaultKind.CRYPTO,
                                title = title,
                                subtitle = category.ifEmpty { "Carteira Cripto" },
                                username = username,
                                secret = password,
                                seedPhrase = note,
                                network = category.ifEmpty { "Multi-chain" },
                                url = url
                            )
                        )
                    } else {
                        result.add(
                            VaultItem(
                                id = id,
                                kind = VaultKind.CREDENTIAL,
                                title = title,
                                subtitle = username.ifEmpty { url.ifEmpty { "Conta" } },
                                username = username,
                                secret = password,
                                otpSecret = otpUrl,
                                url = url,
                                note = note
                            )
                        )
                    }
                }

                index.containsKey("cc_number") || index.containsKey("routing_number") -> {
                    val type = get(r, "type").lowercase()
                    val bank = get(r, "issuing_bank")
                    val accNum = get(r, "account_number")
                    val ccNum = get(r, "cc_number")
                    val title = get(r, "item_name")
                        .ifEmpty { get(r, "account_name") }
                        .ifEmpty { bank }
                        .ifEmpty { if (type == "bank") "Conta Bancária" else "Cartão" }
                    result.add(
                        VaultItem(
                            id = id,
                            kind = VaultKind.PAYMENT,
                            title = title,
                            subtitle = if (type == "bank") "$bank · $accNum".trim() else "$bank · ${ccNum.takeLast(4)}".trim(),
                            holder = get(r, "account_holder").ifEmpty { get(r, "name") },
                            bankOrIssuer = bank,
                            accountOrCardNumber = ccNum.ifEmpty { accNum },
                            securityCode = get(r, "code"),
                            expiry = listOf(get(r, "expiration_month"), get(r, "expiration_year")).filter { it.isNotEmpty() }.joinToString("/"),
                            note = get(r, "note")
                        )
                    )
                }

                index.containsKey("issue_date") && index.containsKey("place_of_issue") -> {
                    val docType = get(r, "type").ifEmpty { "Documento" }
                    val name = get(r, "name")
                    val number = get(r, "number")
                    result.add(
                        VaultItem(
                            id = id,
                            kind = VaultKind.IDENTITY,
                            title = if (name.isNotEmpty()) "$docType — $name" else docType,
                            subtitle = number.ifEmpty { docType },
                            holder = name,
                            docNumber = number,
                            note = listOf(get(r, "issue_date"), get(r, "expiration_date"), get(r, "place_of_issue")).filter { it.isNotEmpty() }.joinToString(" · ")
                        )
                    )
                }

                index.containsKey("first_name") || index.containsKey("email_type") -> {
                    val fullName = listOf(get(r, "first_name"), get(r, "last_name")).filter { it.isNotEmpty() }.joinToString(" ")
                    val email = get(r, "email")
                    val title = get(r, "item_name").ifEmpty { fullName }.ifEmpty { email }.ifEmpty { "Dado Pessoal" }
                    result.add(
                        VaultItem(
                            id = id,
                            kind = VaultKind.IDENTITY,
                            title = title,
                            subtitle = email.ifEmpty { get(r, "phone_number") }.ifEmpty { "Pessoal" },
                            username = email,
                            holder = fullName,
                            docNumber = get(r, "phone_number"),
                            note = get(r, "address")
                        )
                    )
                }

                index.containsKey("title") && index.containsKey("note") -> {
                    result.add(
                        VaultItem(
                            id = id,
                            kind = VaultKind.NOTE,
                            title = get(r, "title").ifEmpty { "Nota Segura" },
                            subtitle = get(r, "category").ifEmpty { "Nota" },
                            note = get(r, "note")
                        )
                    )
                }
            }
        }
        return result
    }

    private fun escapeCell(v: String): String {
        return if (v.contains('"') || v.contains(',') || v.contains('\n') || v.contains('\r')) {
            "\"${v.replace("\"", "\"\"")}\""
        } else {
            v
        }
    }

    fun exportCsv(items: List<VaultItem>, kind: VaultKind): String {
        val filtered = items.filter { it.kind == kind }
        return when (kind) {
            VaultKind.CREDENTIAL -> {
                val header = "username,title,password,note,url,otpUrl"
                val rows = filtered.map {
                    listOf(it.username, it.title, it.secret, it.note, it.url, it.otpSecret).joinToString(",") { c -> escapeCell(c) }
                }
                (listOf(header) + rows).joinToString("\n")
            }
            VaultKind.CRYPTO -> {
                val header = "title,network,walletAddress,seedPhrase,password,url,note"
                val rows = filtered.map {
                    listOf(it.title, it.network, it.username, it.seedPhrase, it.secret, it.url, it.note).joinToString(",") { c -> escapeCell(c) }
                }
                (listOf(header) + rows).joinToString("\n")
            }
            VaultKind.PAYMENT -> {
                val header = "title,account_holder,issuing_bank,account_or_card,code,expiry,note"
                val rows = filtered.map {
                    listOf(it.title, it.holder, it.bankOrIssuer, it.accountOrCardNumber, it.securityCode, it.expiry, it.note).joinToString(",") { c -> escapeCell(c) }
                }
                (listOf(header) + rows).joinToString("\n")
            }
            VaultKind.IDENTITY -> {
                val header = "title,name,number,email,note"
                val rows = filtered.map {
                    listOf(it.title, it.holder, it.docNumber, it.username, it.note).joinToString(",") { c -> escapeCell(c) }
                }
                (listOf(header) + rows).joinToString("\n")
            }
            VaultKind.NOTE -> {
                val header = "title,note,category"
                val rows = filtered.map {
                    listOf(it.title, it.note, it.subtitle).joinToString(",") { c -> escapeCell(c) }
                }
                (listOf(header) + rows).joinToString("\n")
            }
        }
    }
}
