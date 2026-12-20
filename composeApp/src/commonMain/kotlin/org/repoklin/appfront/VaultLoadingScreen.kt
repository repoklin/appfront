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
internal fun VaultLoadingScreen(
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

