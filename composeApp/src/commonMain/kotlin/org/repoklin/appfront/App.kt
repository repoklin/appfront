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

internal val CanvasBg = Color(0xFFF8FAFC)
internal val Obsidian = Color(0xFF0F172A)
internal val Emerald = Color(0xFF059669)
internal val BorderLight = Color(0xFFE2E8F0)
internal val MutedText = Color(0xFF64748B)

private enum class AuthStage {
    SIGNED_OUT,
    LOADING_VAULT,
    UNLOCKED
}

internal enum class FilterTab(val label: String, val kind: VaultKind?) {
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

