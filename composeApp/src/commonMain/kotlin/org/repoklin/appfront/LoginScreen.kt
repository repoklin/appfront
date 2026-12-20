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
internal fun LoginScreen(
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

