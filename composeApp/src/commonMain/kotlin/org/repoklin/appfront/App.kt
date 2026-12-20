package org.repoklin.appfront

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jetbrains.compose.ui.tooling.preview.Preview

private val CanvasBg = Color(0xFFF8FAFC)
private val Obsidian = Color(0xFF0F172A)
private val Emerald = Color(0xFF059669)
private val BorderLight = Color(0xFFE2E8F0)
private val MutedText = Color(0xFF64748B)

private enum class AuthStage {
    SIGNED_OUT,
    LOADING_VAULT,
    UNLOCKED
}

private enum class FilterTab(val label: String, val kind: VaultKind?) {
    ALL("Tudo", null),
    CREDENTIAL("Contas", VaultKind.CREDENTIAL),
    CRYPTO("Cripto", VaultKind.CRYPTO),
    PAYMENT("Pagos", VaultKind.PAYMENT),
    DOCS("Docs", VaultKind.IDENTITY)
}

@Composable
@Preview
fun App(vaultKeyStorage: VaultKeyStorage, authContext: Any? = null) {
    val colorScheme = lightColorScheme(
        primary = Emerald,
        onPrimary = Color.White,
        secondary = Obsidian,
        onSecondary = Color.White,
        background = CanvasBg,
        surface = Color.White,
        onBackground = Obsidian,
        onSurface = Obsidian
    )

    MaterialTheme(colorScheme = colorScheme) {
        val scope = rememberCoroutineScope()
        var stage by remember { mutableStateOf(AuthStage.SIGNED_OUT) }
        var session by remember { mutableStateOf<AuthSession?>(null) }
        var vaultKey by remember { mutableStateOf<ByteArray?>(null) }
        val srvbackUrl = remember { defaultBackendBaseUrl().trimEnd('/') }
        var activeTab by remember { mutableStateOf(FilterTab.ALL) }
        var searchQuery by remember { mutableStateOf("") }
        var vaultItems by remember { mutableStateOf(listOf<VaultItem>()) }
        var selectedItemId by remember { mutableStateOf<String?>(null) }
        var showCreateDialog by remember { mutableStateOf(false) }
        var showGeneratorDialog by remember { mutableStateOf(false) }
        var showCsvDialog by remember { mutableStateOf(false) }
        var requiresPairing by remember { mutableStateOf(false) }
        var pairingInput by remember { mutableStateOf("") }
        var isPairing by remember { mutableStateOf(false) }
        var pairingCodeToShow by remember { mutableStateOf<DevicePairingCode?>(null) }
        val clipboardManager = LocalClipboardManager.current
        var vaultLoadError by remember { mutableStateOf<String?>(null) }
        var operationError by remember { mutableStateOf<String?>(null) }
        var retryAttempt by remember { mutableStateOf(0) }

        LaunchedEffect(stage, session?.userId, retryAttempt) {
            if (stage != AuthStage.LOADING_VAULT) return@LaunchedEffect
            val activeSession = session
            if (activeSession == null || activeSession.userId.isBlank() || activeSession.token.isBlank()) {
                vaultLoadError = "The verified Google session is missing. Sign in again."
                return@LaunchedEffect
            }

            vaultLoadError = null
            requiresPairing = false
            var pairingRequiredForThisAttempt = false
            val result = runCatching {
                vaultKeyStorage.prepare()

                val existingKey = vaultKeyStorage.loadExisting(activeSession.userId)
                val activeKey = existingKey ?: run {
                    val remoteIsEmpty = VaultApiClient.remoteVaultIsEmpty(
                        srvbackUrl,
                        activeSession.token
                    ).getOrThrow()
                    if (!remoteIsEmpty) {
                        pairingRequiredForThisAttempt = true
                        error("This account already has encrypted records and needs a trusted-device pairing code.")
                    }
                    vaultKeyStorage.provisionForEmptyVault(activeSession.userId, remoteIsEmpty)
                }

                VaultApiClient.registerVaultKey(
                    baseUrl = srvbackUrl,
                    token = activeSession.token,
                    firebaseUid = activeSession.userId,
                    vaultKey = activeKey
                ).onFailure { error ->
                    if (error is VaultKeyMismatchException) {
                        pairingRequiredForThisAttempt = true
                    }
                }.getOrThrow()

                val loadedItems = VaultApiClient.fetchSrvbackVault(
                    baseUrl = srvbackUrl,
                    token = activeSession.token,
                    firebaseUid = activeSession.userId,
                    vaultKey = activeKey
                ).getOrThrow()

                activeKey to loadedItems
            }

            result.onSuccess { (activeKey, loadedItems) ->
                if (session?.userId == activeSession.userId) {
                    vaultKey?.fill(0)
                    vaultKey = activeKey
                    vaultItems = loadedItems
                    selectedItemId = null
                    requiresPairing = false
                    pairingInput = ""
                    stage = AuthStage.UNLOCKED
                } else {
                    activeKey.fill(0)
                }
            }.onFailure { error ->
                requiresPairing = pairingRequiredForThisAttempt
                if (pairingRequiredForThisAttempt) pairingInput = ""
                vaultLoadError = if (pairingRequiredForThisAttempt) {
                    "This device does not have the registered vault key, or the account already contains encrypted records. Enter a one-time code from another trusted device."
                } else {
                    error.message ?: "Could not safely open the encrypted vault."
                }
            }
        }

        when (stage) {
            AuthStage.SIGNED_OUT -> LoginScreen(
                srvbackUrl = srvbackUrl,
                authContext = authContext,
                onAuthenticated = { authSession ->
                    vaultKey?.fill(0)
                    vaultKey = null
                    vaultItems = emptyList()
                    session = authSession
                    vaultLoadError = null
                    stage = AuthStage.LOADING_VAULT
                }
            )

            AuthStage.LOADING_VAULT -> VaultLoadingScreen(
                email = session?.email.orEmpty(),
                error = vaultLoadError,
                requiresPairing = requiresPairing,
                pairingCode = pairingInput,
                isPairing = isPairing,
                onPairingCodeChange = { pairingInput = it },
                onPairDevice = {
                    val activeSession = session
                    if (activeSession == null || isPairing) {
                        vaultLoadError = "Sign in again before pairing this device."
                    } else {
                        isPairing = true
                        scope.launch {
                            val paired = runCatching {
                                val recoveredKey = VaultApiClient.recoverVaultKey(
                                    baseUrl = srvbackUrl,
                                    token = activeSession.token,
                                    firebaseUid = activeSession.userId,
                                    pairingCode = pairingInput
                                ).getOrThrow()
                                try {
                                    vaultKeyStorage.storeRecoveredKey(
                                        firebaseUid = activeSession.userId,
                                        recoveredKey = recoveredKey,
                                        replaceExistingAfterVerifiedTransfer = true
                                    )
                                    val loadedItems = VaultApiClient.fetchSrvbackVault(
                                        baseUrl = srvbackUrl,
                                        token = activeSession.token,
                                        firebaseUid = activeSession.userId,
                                        vaultKey = recoveredKey
                                    ).getOrThrow()
                                    recoveredKey to loadedItems
                                } catch (error: Throwable) {
                                    recoveredKey.fill(0)
                                    throw error
                                }
                            }
                            paired.onSuccess { (recoveredKey, loadedItems) ->
                                if (session?.userId == activeSession.userId) {
                                    vaultKey?.fill(0)
                                    vaultKey = recoveredKey
                                    vaultItems = loadedItems
                                    selectedItemId = null
                                    pairingInput = ""
                                    requiresPairing = false
                                    isPairing = false
                                    stage = AuthStage.UNLOCKED
                                } else {
                                    recoveredKey.fill(0)
                                    isPairing = false
                                }
                            }.onFailure { error ->
                                isPairing = false
                                vaultLoadError = error.message ?: "Could not recover the vault key."
                            }
                        }
                    }
                },
                onRetry = {
                    vaultLoadError = null
                    retryAttempt += 1
                },
                onSignOut = {
                    scope.launch { runCatching { signOutFromGoogle(authContext) } }
                    vaultKey?.fill(0)
                    vaultKey = null
                    session = null
                    vaultItems = emptyList()
                    selectedItemId = null
                    pairingInput = ""
                    requiresPairing = false
                    stage = AuthStage.SIGNED_OUT
                }
            )

            AuthStage.UNLOCKED -> VaultWorkspace(
                userEmail = session?.email ?: "",
                activeTab = activeTab,
                onSelectTab = { activeTab = it },
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                items = vaultItems,
                selectedItemId = selectedItemId,
                onSelectItem = { selectedItemId = it },
                onOpenCreate = { showCreateDialog = true },
                onOpenGenerator = { showGeneratorDialog = true },
                onOpenCsv = { showCsvDialog = true },
                onAddTrustedDevice = {
                    val activeSession = session
                    val activeKey = vaultKey
                    if (activeSession == null || activeKey == null) {
                        operationError = "The vault is locked. Reopen it before adding a trusted device."
                    } else {
                        scope.launch {
                            VaultApiClient.createDevicePairingCode(
                                baseUrl = srvbackUrl,
                                token = activeSession.token,
                                firebaseUid = activeSession.userId,
                                vaultKey = activeKey
                            ).onSuccess { pairingCodeToShow = it }
                                .onFailure { error ->
                                    operationError = error.message ?: "Could not create a device pairing code."
                                }
                        }
                    }
                },
                onDeleteItem = { target ->
                    val activeSession = session
                    val activeKey = vaultKey
                    if (activeSession == null || activeKey == null) {
                        operationError = "The vault is locked. Reopen it before deleting an item."
                    } else {
                        scope.launch {
                            VaultApiClient.deleteSrvbackItem(
                                baseUrl = srvbackUrl,
                                token = activeSession.token,
                                firebaseUid = activeSession.userId,
                                vaultKey = activeKey,
                                itemId = target.id
                            ).onSuccess {
                                vaultItems = vaultItems.filterNot { it.id == target.id }
                                if (selectedItemId == target.id) selectedItemId = null
                            }.onFailure { error ->
                                operationError = error.message ?: "Could not delete the encrypted entry."
                            }
                        }
                    }
                },
                onToggleFavorite = { target ->
                    val activeSession = session
                    val activeKey = vaultKey
                    if (activeSession == null || activeKey == null) {
                        operationError = "The vault is locked. Reopen it before changing favorites."
                    } else {
                        val updatedItem = target.copy(favorite = !target.favorite)
                        scope.launch {
                            VaultApiClient.updateSrvbackItem(
                                baseUrl = srvbackUrl,
                                token = activeSession.token,
                                firebaseUid = activeSession.userId,
                                vaultKey = activeKey,
                                item = updatedItem
                            ).onSuccess { saved ->
                                vaultItems = vaultItems.map { if (it.id == target.id) saved else it }
                            }.onFailure { error ->
                                operationError = error.message ?: "Could not update the encrypted entry."
                            }
                        }
                    }
                },
                onLock = {
                    scope.launch { runCatching { signOutFromGoogle(authContext) } }
                    selectedItemId = null
                    vaultItems = emptyList()
                    vaultKey?.fill(0)
                    vaultKey = null
                    session = null
                    pairingInput = ""
                    requiresPairing = false
                    stage = AuthStage.SIGNED_OUT
                },
                onSignOut = {
                    scope.launch { runCatching { signOutFromGoogle(authContext) } }
                    selectedItemId = null
                    vaultKey?.fill(0)
                    vaultKey = null
                    session = null
                    vaultItems = emptyList()
                    stage = AuthStage.SIGNED_OUT
                }
            )
        }

        if (showCreateDialog) {
            CreateItemDialog(
                defaultKind = activeTab.kind ?: VaultKind.CREDENTIAL,
                onDismiss = { showCreateDialog = false },
                onSave = { newItem ->
                    val activeSession = session
                    val activeKey = vaultKey
                    if (activeSession == null || activeKey == null) {
                        operationError = "The vault is locked. Reopen it before adding an item."
                    } else {
                        scope.launch {
                            VaultApiClient.saveSrvbackItem(
                                baseUrl = srvbackUrl,
                                token = activeSession.token,
                                firebaseUid = activeSession.userId,
                                vaultKey = activeKey,
                                item = newItem
                            ).onSuccess { saved ->
                                vaultItems = listOf(saved) + vaultItems
                                selectedItemId = saved.id
                                showCreateDialog = false
                            }.onFailure { error ->
                                operationError = error.message ?: "Could not save the encrypted entry."
                            }
                        }
                    }
                }
            )
        }

        if (pairingCodeToShow != null) {
            val details = pairingCodeToShow!!
            AlertDialog(
                onDismissRequest = { pairingCodeToShow = null },
                title = { Text("Add a trusted device") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("On the new device, sign in with the same Google account and enter this one-time code.")
                        SelectionContainer {
                            Text(
                                details.code,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            "Expires at ${details.expiresAt}. The code can be claimed once. Keep it private and share it only with your trusted device.",
                            fontSize = 12.sp,
                            color = MutedText
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        clipboardManager.setText(AnnotatedString(details.code))
                    }) {
                        Text("Copy code")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pairingCodeToShow = null }) {
                        Text("Close")
                    }
                }
            )
        }

        if (showGeneratorDialog) {
            PasswordGeneratorDialog(onDismiss = { showGeneratorDialog = false })
        }

        if (showCsvDialog) {
            CsvImportExportDialog(
                items = vaultItems,
                onDismiss = { showCsvDialog = false },
                onImport = { imported ->
                    val activeSession = session
                    val activeKey = vaultKey
                    if (activeSession == null || activeKey == null) {
                        operationError = "The vault is locked. Reopen it before importing."
                    } else {
                        scope.launch {
                            val savedItems = mutableListOf<VaultItem>()
                            var failure: Throwable? = null
                            for (item in imported) {
                                val saved = VaultApiClient.saveSrvbackItem(
                                    baseUrl = srvbackUrl,
                                    token = activeSession.token,
                                    firebaseUid = activeSession.userId,
                                    vaultKey = activeKey,
                                    item = item
                                )
                                if (saved.isSuccess) {
                                    savedItems += saved.getOrThrow()
                                } else {
                                    failure = saved.exceptionOrNull()
                                    break
                                }
                            }
                            if (savedItems.isNotEmpty()) vaultItems = savedItems + vaultItems
                            if (failure == null) {
                                showCsvDialog = false
                            } else if (savedItems.isEmpty()) {
                                // Nothing was committed, so the user can safely retry the same CSV.
                                operationError = "No entries were imported. The CSV remains available for retry. ${failure.message.orEmpty()}"
                            } else {
                                // Some entries were already committed. Close the import dialog to avoid
                                // a full-file retry that would create duplicates.
                                showCsvDialog = false
                                operationError = "Partial import: ${savedItems.size} of ${imported.size} entries were saved. Do not import the full CSV again; remove the successful entries from the source before retrying. ${failure.message.orEmpty()}"
                            }
                        }
                    }
                }
            )
        }

        if (operationError != null) {
            AlertDialog(
                onDismissRequest = { operationError = null },
                title = { Text("Vault operation failed") },
                text = { Text(operationError.orEmpty()) },
                confirmButton = {
                    TextButton(onClick = { operationError = null }) {
                        Text("OK")
                    }
                }
            )
        }
    }
}

@Composable
private fun VaultLoadingScreen(
    email: String,
    error: String?,
    requiresPairing: Boolean,
    pairingCode: String,
    isPairing: Boolean,
    onPairingCodeChange: (String) -> Unit,
    onPairDevice: () -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(CanvasBg).safeContentPadding().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Kripta", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Obsidian)
                Text(email, fontSize = 13.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (error == null) {
                    CircularProgressIndicator()
                    Text("Preparing secure device storage and loading your encrypted vault.")
                } else {
                    Text(error, color = Color(0xFFBE123C), fontSize = 13.sp)
                    if (requiresPairing) {
                        OutlinedTextField(
                            value = pairingCode,
                            onValueChange = onPairingCodeChange,
                            label = { Text("Trusted device pairing code") },
                            placeholder = { Text("KRIPTA1...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isPairing
                        )
                        Button(
                            onClick = onPairDevice,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = pairingCode.isNotBlank() && !isPairing
                        ) {
                            if (isPairing) CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            else Text("Recover vault on this device")
                        }
                    } else {
                        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                            Text("Retry")
                        }
                    }
                }
                TextButton(onClick = onSignOut) {
                    Text("Sign out")
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    srvbackUrl: String,
    authContext: Any?,
    onAuthenticated: (AuthSession) -> Unit
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .safeContentPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
        ) {
            Column(
                modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Kripta", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Obsidian)
                Text(
                    "Entre com sua conta Google para acessar seu cofre.",
                    fontSize = 14.sp,
                    color = MutedText
                )

                if (errorMsg != null) {
                    Text(errorMsg!!, color = Color(0xFFBE123C), fontSize = 13.sp)
                }

                Button(
                    enabled = !loading,
                    onClick = {
                        loading = true
                        errorMsg = null
                        scope.launch {
                            signInWithGoogle(authContext)
                                .onSuccess { identity ->
                                    VaultApiClient.loginFirebaseToken(srvbackUrl, identity.idToken)
                                        .onSuccess { onAuthenticated(it) }
                                        .onFailure { errorMsg = it.message ?: "Não foi possível autenticar." }
                                }
                                .onFailure { errorMsg = it.message ?: "Não foi possível entrar com Google." }
                            loading = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Obsidian)
                ) {
                    Text(if (loading) "Conectando..." else "Continuar com Google")
                }
            }
        }
    }
}

@Composable
private fun VaultWorkspace(
    userEmail: String,
    activeTab: FilterTab,
    onSelectTab: (FilterTab) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    items: List<VaultItem>,
    selectedItemId: String?,
    onSelectItem: (String?) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenGenerator: () -> Unit,
    onOpenCsv: () -> Unit,
    onAddTrustedDevice: () -> Unit,
    onDeleteItem: (VaultItem) -> Unit,
    onToggleFavorite: (VaultItem) -> Unit,
    onLock: () -> Unit,
    onSignOut: () -> Unit
) {
    val filtered = remember(items, activeTab, searchQuery) {
        val q = searchQuery.trim().lowercase()
        items.filter { item ->
            val tabMatch = when (activeTab) {
                FilterTab.ALL -> true
                FilterTab.DOCS -> item.kind == VaultKind.IDENTITY || item.kind == VaultKind.NOTE
                else -> item.kind == activeTab.kind
            }
            val queryMatch = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.subtitle.lowercase().contains(q) ||
                item.username.lowercase().contains(q)
            tabMatch && queryMatch
        }
    }

    val selectedItem = remember(items, selectedItemId) {
        items.firstOrNull { it.id == selectedItemId }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .safeContentPadding()
    ) {
        val isWide = maxWidth >= 840.dp

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(240.dp)
                        .fillMaxHeight()
                        .background(Color.White)
                        .border(1.dp, BorderLight)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Kripta", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Obsidian)
                        Spacer(Modifier.height(6.dp))
                        FilterTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectTab(tab) },
                                color = if (selected) Obsidian else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = tab.label,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    color = if (selected) Color.White else MutedText,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        HorizontalDivider(color = BorderLight, modifier = Modifier.padding(vertical = 8.dp))

                        TextButton(onClick = onOpenGenerator, modifier = Modifier.fillMaxWidth()) {
                            Text("Gerador de Senhas", modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = onOpenCsv, modifier = Modifier.fillMaxWidth()) {
                            Text("Importar / Exportar CSV", modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = onAddTrustedDevice, modifier = Modifier.fillMaxWidth()) {
                            Text("Adicionar dispositivo confiável", modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(userEmail, fontSize = 12.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onLock, modifier = Modifier.weight(1f)) {
                                Text("Bloquear", fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = onSignOut) {
                                Text("Sair", fontSize = 12.sp)
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .background(Color.White)
                        .border(1.dp, BorderLight)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = { Text("Buscar...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onOpenCreate,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald)
                        ) {
                            Text("Novo")
                        }
                    }

                    HorizontalDivider(color = BorderLight)

                    ItemListContent(
                        items = filtered,
                        selectedId = selectedItemId,
                        onSelect = { onSelectItem(it.id) },
                        onOpenCreate = onOpenCreate
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(24.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (selectedItem != null) {
                        DetailCard(
                            item = selectedItem,
                            onToggleFavorite = { onToggleFavorite(selectedItem) },
                            onDelete = { onDeleteItem(selectedItem) }
                        )
                    } else {
                        Surface(
                            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
                        ) {
                            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Cofre Kripta", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Selecione um registro na lista, importe seu CSV ou clique em Novo.",
                                    fontSize = 14.sp,
                                    color = MutedText
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onOpenGenerator) { Text("Gerador") }
                                    OutlinedButton(onClick = onOpenCsv) { Text("Importar CSV") }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = CanvasBg,
                topBar = {
                    Surface(color = Color.White, tonalElevation = 0.dp) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Kripta", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Obsidian)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = onOpenCsv) { Text("CSV", fontSize = 12.sp) }
                                    TextButton(onClick = onAddTrustedDevice) { Text("Vincular", fontSize = 12.sp) }
                                    TextButton(onClick = onOpenGenerator) { Text("Gerar", fontSize = 12.sp) }
                                    Button(
                                        onClick = onOpenCreate,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Emerald)
                                    ) {
                                        Text("+ Novo", fontSize = 13.sp)
                                    }
                                }
                            }
                            HorizontalDivider(color = BorderLight)
                        }
                    }
                },
                bottomBar = {
                    NavigationBar(containerColor = Color.White) {
                        FilterTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { onSelectTab(tab) },
                                icon = {
                                    Text(
                                        text = tab.label.take(1),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Buscar senhas, carteiras, cartões...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                    ItemListContent(
                        items = filtered,
                        selectedId = selectedItemId,
                        onSelect = { onSelectItem(it.id) },
                        onOpenCreate = onOpenCreate
                    )
                }
            }

            if (selectedItem != null) {
                AlertDialog(
                    onDismissRequest = { onSelectItem(null) },
                    confirmButton = {
                        TextButton(onClick = { onSelectItem(null) }) {
                            Text("Fechar")
                        }
                    },
                    text = {
                        DetailCard(
                            item = selectedItem,
                            onToggleFavorite = { onToggleFavorite(selectedItem) },
                            onDelete = { onDeleteItem(selectedItem) }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun ItemListContent(
    items: List<VaultItem>,
    selectedId: String?,
    onSelect: (VaultItem) -> Unit,
    onOpenCreate: () -> Unit
) {
    if (items.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Nenhum registro ainda", fontWeight = FontWeight.SemiBold, color = Obsidian)
                Text(
                    "Adicione contas, frases semente cripto, pagamentos ou documentos.",
                    fontSize = 13.sp,
                    color = MutedText
                )
                Button(
                    onClick = onOpenCreate,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Obsidian)
                ) {
                    Text("Adicionar item")
                }
            }
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(items, key = { it.id }) { item ->
            val selected = item.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (selected) Color(0xFFECFDF5) else Color.White)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Obsidian,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.kind.shortLabel} · ${item.subtitle}",
                        fontSize = 12.sp,
                        color = MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = BorderLight)
        }
    }
}

@Composable
private fun DetailCard(
    item: VaultItem,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var revealSecret by remember(item.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(item.kind.label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Emerald)
        Text(item.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Obsidian)

        if (item.username.isNotBlank()) {
            DetailField("Usuário", item.username) { clipboard.setText(AnnotatedString(item.username)) }
        }
        if (item.secret.isNotBlank()) {
            DetailField(
                label = "Senha / PIN",
                value = if (revealSecret) item.secret else "••••••••••••",
                mono = true
            ) { clipboard.setText(AnnotatedString(item.secret)) }
        }
        if (item.otpSecret.isNotBlank()) {
            DetailField("Segredo 2FA / OTP", if (revealSecret) item.otpSecret else "••••••••", mono = true) {
                clipboard.setText(AnnotatedString(item.otpSecret))
            }
        }
        if (item.seedPhrase.isNotBlank()) {
            val words = item.seedPhrase.trim().split(Regex("\\s+"))
            Text("Frase Semente (${words.size} palavras)", fontSize = 12.sp, color = MutedText)
            Text(
                text = if (revealSecret) words.mapIndexed { idx, w -> "${idx + 1}. $w" }.joinToString("  ") else "•••••••• •••••••• ••••••••",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = Obsidian
            )
            TextButton(onClick = { clipboard.setText(AnnotatedString(item.seedPhrase)) }) {
                Text("Copiar frase semente")
            }
        }
        if (item.accountOrCardNumber.isNotBlank()) {
            DetailField(
                label = "Cartão / Conta",
                value = if (revealSecret) item.accountOrCardNumber else "•••• ${item.accountOrCardNumber.takeLast(4)}",
                mono = true
            ) { clipboard.setText(AnnotatedString(item.accountOrCardNumber)) }
        }
        if (item.docNumber.isNotBlank()) {
            DetailField("Número do Documento", item.docNumber, mono = true) {
                clipboard.setText(AnnotatedString(item.docNumber))
            }
        }
        if (item.note.isNotBlank()) {
            DetailField("Observações", item.note) { clipboard.setText(AnnotatedString(item.note)) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { revealSecret = !revealSecret }) {
                Text(if (revealSecret) "Ocultar" else "Revelar")
            }
            OutlinedButton(onClick = onToggleFavorite) {
                Text(if (item.favorite) "Desafixar" else "Favoritar")
            }
            TextButton(onClick = onDelete) {
                Text("Excluir", color = Color(0xFFBE123C))
            }
        }
    }
}

@Composable
private fun DetailField(
    label: String,
    value: String,
    mono: Boolean = false,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = MutedText)
            Text(
                text = value,
                fontSize = 14.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                color = Obsidian
            )
        }
        TextButton(onClick = onCopy) {
            Text("Copiar", fontSize = 12.sp)
        }
    }
}

@Composable
private fun PasswordGeneratorDialog(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var length by remember { mutableStateOf(20f) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var numbers by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(true) }
    var generated by remember { mutableStateOf(PasswordGenerator.generate()) }

    fun regen() {
        generated = PasswordGenerator.generate(
            PasswordOptions(length.toInt(), upper, lower, numbers, symbols)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerador de Senhas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CanvasBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
                ) {
                    Text(
                        text = generated,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
                Text("Comprimento: ${length.toInt()}", fontSize = 13.sp)
                Slider(
                    value = length,
                    onValueChange = { length = it; regen() },
                    valueRange = 8f..48f
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = upper, onClick = { upper = !upper; regen() }, label = { Text("A-Z") })
                    FilterChip(selected = lower, onClick = { lower = !lower; regen() }, label = { Text("a-z") })
                    FilterChip(selected = numbers, onClick = { numbers = !numbers; regen() }, label = { Text("0-9") })
                    FilterChip(selected = symbols, onClick = { symbols = !symbols; regen() }, label = { Text("!@#") })
                }
            }
        },
        confirmButton = {
            Button(onClick = { clipboard.setText(AnnotatedString(generated)); onDismiss() }) {
                Text("Copiar e fechar")
            }
        },
        dismissButton = {
            TextButton(onClick = { regen() }) { Text("Nova senha") }
        }
    )
}

@Composable
private fun CsvImportExportDialog(
    items: List<VaultItem>,
    onDismiss: () -> Unit,
    onImport: (List<VaultItem>) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var csvInput by remember { mutableStateOf("") }
    var exportKind by remember { mutableStateOf(VaultKind.CREDENTIAL) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var showPlaintextExportWarning by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar & Exportar CSV") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Cole o conteúdo CSV (contas, cripto, pagamentos, IDs ou notas):", fontSize = 12.sp, color = MutedText)
                OutlinedTextField(
                    value = csvInput,
                    onValueChange = { csvInput = it },
                    minLines = 4,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val parsed = CsvCodec.importCsv(csvInput)
                        if (parsed.isEmpty()) {
                            feedback = "Nenhum registro válido encontrado."
                        } else {
                            // Parent closes this dialog only after the server confirms every write.
                            // Keep the original CSV visible on a failed or partial import.
                            feedback = "Importação enviada. Aguarde a confirmação do servidor."
                            onImport(parsed)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Importar CSV")
                }

                HorizontalDivider(color = BorderLight)

                Text("Exportar categoria para área de transferência:", fontSize = 12.sp, color = MutedText)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VaultKind.entries.forEach { k ->
                        FilterChip(
                            selected = exportKind == k,
                            onClick = { exportKind = k },
                            label = { Text(k.shortLabel, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showPlaintextExportWarning = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Copiar CSV")
                }

                if (feedback != null) {
                    Text(feedback!!, fontSize = 12.sp, color = Emerald)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )

    if (showPlaintextExportWarning) {
        AlertDialog(
            onDismissRequest = { showPlaintextExportWarning = false },
            title = { Text("Plaintext CSV export") },
            text = {
                Text(
                    "CSV files are NOT encrypted. Anyone who can access the copied text or saved CSV can read the exported passwords, recovery phrases, payment details and notes. Prefer the encrypted .kripta backup. Continue only when you understand this risk and have a safe destination."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val csv = CsvCodec.exportCsv(items, exportKind)
                        clipboard.setText(AnnotatedString(csv))
                        feedback = "Plaintext CSV of ${exportKind.label} copied. Keep it private and delete temporary copies."
                        showPlaintextExportWarning = false
                    }
                ) {
                    Text("Copy plaintext CSV")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlaintextExportWarning = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CreateItemDialog(
    defaultKind: VaultKind,
    onDismiss: () -> Unit,
    onSave: (VaultItem) -> Unit
) {
    var kind by remember { mutableStateOf(defaultKind) }
    var title by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var seedPhrase by remember { mutableStateOf("") }
    var network by remember { mutableStateOf("") }
    var accountNumber by remember { mutableStateOf("") }
    var docNumber by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo registro") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VaultKind.entries.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(k.shortLabel, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (kind == VaultKind.CREDENTIAL) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Usuário / E-mail") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { secret = it },
                        label = { Text("Senha") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { secret = PasswordGenerator.generate() }) {
                        Text("Gerar senha forte", fontSize = 12.sp)
                    }
                }
                if (kind == VaultKind.CRYPTO) {
                    OutlinedTextField(
                        value = network,
                        onValueChange = { network = it },
                        label = { Text("Rede (Ethereum, Solana...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = seedPhrase,
                        onValueChange = { seedPhrase = it },
                        label = { Text("Frase Semente (12 ou 24 palavras)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (kind == VaultKind.PAYMENT) {
                    OutlinedTextField(
                        value = accountNumber,
                        onValueChange = { accountNumber = it },
                        label = { Text("Número do Cartão ou Conta") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (kind == VaultKind.IDENTITY) {
                    OutlinedTextField(
                        value = docNumber,
                        onValueChange = { docNumber = it },
                        label = { Text("Número do Documento") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Observações") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim().ifEmpty { kind.shortLabel }
                    val sub = when (kind) {
                        VaultKind.CREDENTIAL -> username.ifBlank { "Conta" }
                        VaultKind.CRYPTO -> network.ifBlank { "Carteira" }
                        VaultKind.PAYMENT -> accountNumber.takeLast(4).ifBlank { "Pagamento" }
                        VaultKind.IDENTITY -> docNumber.ifBlank { "Documento" }
                        VaultKind.NOTE -> "Nota segura"
                    }
                    onSave(
                        VaultItem(
                            id = "${cleanTitle.hashCode()}-${note.hashCode()}-${seedPhrase.length}",
                            kind = kind,
                            title = cleanTitle,
                            subtitle = sub,
                            username = username,
                            secret = secret,
                            seedPhrase = seedPhrase,
                            network = network,
                            accountOrCardNumber = accountNumber,
                            docNumber = docNumber,
                            note = note
                        )
                    )
                }
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}