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


@Composable
internal fun VaultWorkspace(
    userEmail: String,
    activeTab: FilterTab,
    onSelectTab: (FilterTab) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    items: List<VaultItem>,
    hasMoreItems: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    selectedItemId: String?,
    onSelectItem: (String?) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenGenerator: () -> Unit,
    onOpenCsv: () -> Unit,
    onOpenBackup: () -> Unit,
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
                        TextButton(onClick = onOpenBackup, modifier = Modifier.fillMaxWidth()) {
                            Text("Backup criptografado", modifier = Modifier.fillMaxWidth())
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
                    if (hasMoreItems) {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !isLoadingMore,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(if (isLoadingMore) "Carregando..." else "Carregar mais registros")
                        }
                    }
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
                                    OutlinedButton(onClick = onOpenBackup) { Text("Backup") }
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
                                    TextButton(onClick = onOpenBackup) { Text("Backup", fontSize = 12.sp) }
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
                    if (hasMoreItems) {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !isLoadingMore,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(if (isLoadingMore) "Carregando..." else "Carregar mais registros")
                        }
                    }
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
internal fun ItemListContent(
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
internal fun DetailCard(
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
internal fun DetailField(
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

