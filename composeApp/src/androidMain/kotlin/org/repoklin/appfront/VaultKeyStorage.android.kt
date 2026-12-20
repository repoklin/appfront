package org.repoklin.appfront

import android.content.Context
import eu.anifantakis.lib.ksafe.KSafe
import eu.anifantakis.lib.ksafe.KSafeConfig
import eu.anifantakis.lib.ksafe.KSafeMemoryPolicy

actual fun createPlatformVaultKeyStorage(context: Any?): VaultKeyStorage {
    val appContext = (context as? Context)?.applicationContext
        ?: error("Android application Context is required for secure vault storage.")
    val store = KSafe(
        context = appContext,
        fileName = "vault",
        memoryPolicy = KSafeMemoryPolicy.ENCRYPTED,
        config = KSafeConfig(appNamespace = "org.repoklin.appfront")
    )
    return VaultKeyStorage(store)
}

actual suspend fun preparePlatformVaultKeyStorage(store: KSafe) {
    // Android Keystore-backed KSafe is initialized synchronously by the platform factory.
}
