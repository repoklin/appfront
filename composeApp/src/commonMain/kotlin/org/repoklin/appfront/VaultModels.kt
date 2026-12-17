package org.repoklin.appfront

enum class VaultKind(val label: String, val shortLabel: String) {
    CREDENTIAL("Contas & Senhas", "Contas"),
    CRYPTO("Carteiras Cripto", "Cripto"),
    PAYMENT("Pagamentos", "Pagos"),
    IDENTITY("Documentos & IDs", "Docs"),
    NOTE("Notas Seguras", "Notas")
}

data class VaultItem(
    val id: String,
    val kind: VaultKind,
    val title: String,
    val subtitle: String,
    val username: String = "",
    val secret: String = "",
    val seedPhrase: String = "",
    val network: String = "",
    val otpSecret: String = "",
    val holder: String = "",
    val bankOrIssuer: String = "",
    val accountOrCardNumber: String = "",
    val securityCode: String = "",
    val expiry: String = "",
    val docNumber: String = "",
    val url: String = "",
    val note: String = "",
    val favorite: Boolean = false
)
