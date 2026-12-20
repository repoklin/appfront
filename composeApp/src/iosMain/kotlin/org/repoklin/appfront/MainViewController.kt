package org.repoklin.appfront

import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController() = ComposeUIViewController {
    App(createPlatformVaultKeyStorage())
}