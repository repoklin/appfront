package org.repoklin.appfront

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() {
    val vaultKeyStorage = createPlatformVaultKeyStorage()
    application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Kripta",
    ) {
        App(vaultKeyStorage)
    }
    }
}