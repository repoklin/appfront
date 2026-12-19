package org.repoklin.appfront

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val vaultKeyStorage = createPlatformVaultKeyStorage()
    ComposeViewport {
        App(vaultKeyStorage)
    }
}