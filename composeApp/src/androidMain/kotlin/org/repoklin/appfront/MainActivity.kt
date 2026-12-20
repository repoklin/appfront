package org.repoklin.appfront

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalContext
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.manualFileKitCoreInitialization

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        FileKit.manualFileKitCoreInitialization(this)
        val vaultKeyStorage = createPlatformVaultKeyStorage(applicationContext)
        setContent {
            App(vaultKeyStorage, this)
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App(createPlatformVaultKeyStorage(LocalContext.current), LocalContext.current)
}