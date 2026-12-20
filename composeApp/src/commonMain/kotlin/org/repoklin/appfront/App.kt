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
    LOCKED,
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
        val vaultRepository = remember(srvbackUrl) { SrvbackVaultRepository(srvbackUrl) }
        val sessionStateHolder = remember(vaultRepository, vaultKeyStorage) {
            VaultSessionStateHolder(vaultRepository, vaultKeyStorage)
        }
        val vaultCommands = remember(vaultRepository) { VaultCommandStateHolder(vaultRepository) }
        var activeTab by remember { mutableStateOf(FilterTab.ALL) }
        var searchQuery by remember { mutableStateOf("") }
        var vaultItems by remember { mutableStateOf(listOf<VaultItem>()) }
        var nextVaultCursor by remember { mutableStateOf<String?>(null) }
        var isLoadingMore by remember { mutableStateOf(false) }
        var selectedItemId by remember { mutableStateOf<String?>(null) }
        var showCreateDialog by remember { mutableStateOf(false) }
        var showGeneratorDialog by remember { mutableStateOf(false) }
        var showCsvDialog by remember { mutableStateOf(false) }
        var showBackupDialog by remember { mutableStateOf(false) }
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
            if (activeSession == null) {
                vaultLoadError = "The verified Google session is missing. Sign in again."
                return@LaunchedEffect
            }

            vaultLoadError = null
            requiresPairing = false
            sessionStateHolder.open(activeSession)
                .onSuccess { openedVault ->
                    if (session?.userId == activeSession.userId) {
                        vaultKey?.fill(0)
                        vaultKey = openedVault.key
                        vaultItems = openedVault.items
                        nextVaultCursor = openedVault.nextCursor
                        isLoadingMore = false
                        selectedItemId = null
                        pairingInput = ""
                        requiresPairing = false
                        stage = AuthStage.UNLOCKED
                    } else {
                        openedVault.key.fill(0)
                    }
                }
                .onFailure { error ->
                    requiresPairing = error is TrustedDevicePairingRequiredException
                    if (requiresPairing) pairingInput = ""
                    vaultLoadError = error.message ?: "Could not safely open the encrypted vault."
                }
        }

        when (stage) {
            AuthStage.SIGNED_OUT -> LoginScreen(
                repository = vaultRepository,
                authContext = authContext,
                onAuthenticated = { authSession ->
                    vaultKey?.fill(0)
                    vaultKey = null
                    vaultItems = emptyList()
                    nextVaultCursor = null
                    isLoadingMore = false
                    session = authSession
                    vaultLoadError = null
                    stage = AuthStage.LOADING_VAULT
                }
            )

            AuthStage.LOCKED -> VaultLockedScreen(
                email = session?.email.orEmpty(),
                error = vaultLoadError,
                onUnlock = {
                    vaultLoadError = null
                    retryAttempt += 1
                    stage = AuthStage.LOADING_VAULT
                },
                onSignOut = {
                    scope.launch { runCatching { signOutFromGoogle(authContext) } }
                    vaultKey?.fill(0)
                    vaultKey = null
                    vaultItems = emptyList()
                    nextVaultCursor = null
                    isLoadingMore = false
                    selectedItemId = null
                    session = null
                    pairingInput = ""
                    requiresPairing = false
                    vaultLoadError = null
                    stage = AuthStage.SIGNED_OUT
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
                            sessionStateHolder.pair(activeSession, pairingInput)
                                .onSuccess { openedVault ->
                                    if (session?.userId == activeSession.userId) {
                                        vaultKey?.fill(0)
                                        vaultKey = openedVault.key
                                        vaultItems = openedVault.items
                                        nextVaultCursor = openedVault.nextCursor
                                        isLoadingMore = false
                                        selectedItemId = null
                                        pairingInput = ""
                                        requiresPairing = false
                                        stage = AuthStage.UNLOCKED
                                    } else {
                                        openedVault.key.fill(0)
                                    }
                                    isPairing = false
                                }
                                .onFailure { error ->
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
                    nextVaultCursor = null
                    isLoadingMore = false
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
                hasMoreItems = nextVaultCursor != null,
                isLoadingMore = isLoadingMore,
                onLoadMore = {
                    val activeSession = session
                    val activeKey = vaultKey
                    val cursor = nextVaultCursor
                    if (activeSession != null && activeKey != null && cursor != null && !isLoadingMore) {
                        isLoadingMore = true
                        scope.launch {
                            vaultCommands.loadNextPage(activeSession, activeKey, cursor)
                                .onSuccess { page ->
                                    if (session?.userId == activeSession.userId && vaultKey === activeKey) {
                                        vaultItems = mergeVaultPage(vaultItems, page.entries)
                                        nextVaultCursor = page.nextCursor
                                        isLoadingMore = false
                                    }
                                }
                                .onFailure { error ->
                                    if (session?.userId == activeSession.userId && vaultKey === activeKey) {
                                        isLoadingMore = false
                                        operationError = error.message ?: "Could not load the next vault page."
                                    }
                                }
                        }
                    }
                },
                selectedItemId = selectedItemId,
                onSelectItem = { selectedItemId = it },
                onOpenCreate = { showCreateDialog = true },
                onOpenGenerator = { showGeneratorDialog = true },
                onOpenCsv = { showCsvDialog = true },
                onOpenBackup = { showBackupDialog = true },
                onAddTrustedDevice = {
                    val activeSession = session
                    val activeKey = vaultKey
                    if (activeSession == null || activeKey == null) {
                        operationError = "The vault is locked. Reopen it before adding a trusted device."
                    } else {
                        scope.launch {
                            vaultRepository.createDevicePairingCode(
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
                            vaultCommands.delete(activeSession, activeKey, target.id).onSuccess {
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
                        scope.launch {
                            vaultCommands.toggleFavorite(activeSession, activeKey, target).onSuccess { saved ->
                                vaultItems = vaultItems.map { if (it.id == target.id) saved else it }
                            }.onFailure { error ->
                                operationError = error.message ?: "Could not update the encrypted entry."
                            }
                        }
                    }
                },
                onLock = {
                    val locked = lockVaultLocally(session, vaultKey, vaultItems)
                    session = locked.session
                    vaultKey = locked.vaultKey
                    vaultItems = locked.items
                    selectedItemId = null
                    nextVaultCursor = null
                    isLoadingMore = false
                    showCreateDialog = false
                    showGeneratorDialog = false
                    showCsvDialog = false
                    showBackupDialog = false
                    pairingCodeToShow = null
                    pairingInput = ""
                    requiresPairing = false
                    isPairing = false
                    operationError = null
                    vaultLoadError = null
                    stage = if (session != null) AuthStage.LOCKED else AuthStage.SIGNED_OUT
                },
                onSignOut = {
                    scope.launch { runCatching { signOutFromGoogle(authContext) } }
                    selectedItemId = null
                    vaultKey?.fill(0)
                    vaultKey = null
                    session = null
                    vaultItems = emptyList()
                    nextVaultCursor = null
                    isLoadingMore = false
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
                            vaultCommands.create(activeSession, activeKey, newItem).onSuccess { saved ->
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

        if (showBackupDialog) {
            val activeSession = session
            val activeKey = vaultKey
            if (activeSession == null || activeKey == null) {
                showBackupDialog = false
                operationError = "The vault is locked. Reopen it before creating or restoring a backup."
            } else {
                VaultBackupDialog(
                    firebaseUid = activeSession.userId,
                    vaultKey = activeKey,
                    onLoadAllItems = {
                        check(session?.userId == activeSession.userId && vaultKey === activeKey) {
                            "The vault was locked or the account changed while preparing the backup."
                        }
                        val allItems = vaultRepository.fetchAllVaultPages(
                            token = activeSession.token,
                            firebaseUid = activeSession.userId,
                            vaultKey = activeKey,
                            pageSize = 100
                        )
                        check(session?.userId == activeSession.userId && vaultKey === activeKey) {
                            "The vault was locked or the account changed before backup completion."
                        }
                        allItems
                    },
                    onDismiss = { showBackupDialog = false },
                    onImport = { restored, isLegacyMigration ->
                        if (session?.userId != activeSession.userId || vaultKey !== activeKey) {
                            showBackupDialog = false
                            operationError = "The vault was locked or the account changed. No import was performed."
                        } else {
                            showBackupDialog = false
                            scope.launch {
                                val result = vaultCommands.importItems(activeSession, activeKey, restored, requireStableIds = true)
                                    .getOrElse { failure ->
                                        operationError = if (isLegacyMigration) {
                                            "No legacy records were migrated. The source file remains unchanged; retry after reviewing the error. ${failure.message.orEmpty()}"
                                        } else {
                                            "No backup records were imported. Retry from the encrypted backup file. ${failure.message.orEmpty()}"
                                        }
                                        return@launch
                                    }
                                if (result.savedItems.isNotEmpty()) {
                                    vaultItems = mergeVaultPage(vaultItems, result.savedItems)
                                }
                                if (result.isComplete) {
                                    operationError = if (isLegacyMigration) {
                                        "Migrated ${result.savedCount} legacy records. Each record was encrypted on this device before it was sent to the new vault."
                                    } else {
                                        "Restored ${result.savedCount} new records from the encrypted backup."
                                    }
                                } else {
                                    operationError = if (isLegacyMigration) {
                                        "Partial legacy migration: ${result.savedCount} of ${result.requestedCount} records were encrypted and saved. Reopen the same export to retry; IDs already migrated will be skipped. ${result.failure?.message.orEmpty()}"
                                    } else {
                                        "Partial backup restore: ${result.savedCount} of ${result.requestedCount} records were saved. Reopen the backup to retry; existing IDs will be skipped. ${result.failure?.message.orEmpty()}"
                                    }
                                }
                            }
                        }
                    }
                )
            }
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
                            val result = vaultCommands.importItems(activeSession, activeKey, imported)
                                .getOrElse { failure ->
                                    operationError = "No entries were imported. The CSV remains available for retry. ${failure.message.orEmpty()}"
                                    return@launch
                                }
                            if (result.savedItems.isNotEmpty()) {
                                vaultItems = result.savedItems + vaultItems
                            }
                            if (result.isComplete) {
                                showCsvDialog = false
                            } else if (result.savedCount == 0) {
                                operationError = "No entries were imported. The CSV remains available for retry. ${result.failure?.message.orEmpty()}"
                            } else {
                                showCsvDialog = false
                                operationError = "Partial import: ${result.savedCount} of ${result.requestedCount} entries were saved. Do not import the full CSV again; remove the successful entries from the source before retrying. ${result.failure?.message.orEmpty()}"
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

