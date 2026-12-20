package org.repoklin.appfront

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.ui.tooling.preview.Preview

@Composable
@Preview
internal fun VaultLockedScreen(
    email: String,
    error: String?,
    onUnlock: () -> Unit,
    onSignOut: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg),
        color = CanvasBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 440.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "Kripta",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Obsidian
            )
            Spacer(Modifier.height(12.dp))
            Text("Cofre bloqueado", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(email, color = MutedText)
            Spacer(Modifier.height(12.dp))
            Text(
                "Sua sessão Google continua ativa. Desbloqueie usando o armazenamento protegido deste dispositivo.",
                color = MutedText
            )
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(error, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onUnlock) {
                Text("Desbloquear cofre")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onSignOut) {
                Text("Sair da conta Google")
            }
        }
    }
}
