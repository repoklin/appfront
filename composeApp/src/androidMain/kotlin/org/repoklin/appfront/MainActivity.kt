package org.repoklin.appfront

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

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