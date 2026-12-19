package org.repoklin.appfront

import eu.anifantakis.lib.ksafe.KSafe
import eu.anifantakis.lib.ksafe.KSafeConfig
import eu.anifantakis.lib.ksafe.KSafeMemoryPolicy
import eu.anifantakis.lib.ksafe.awaitCacheReady

actual fun createPlatformVaultKeyStorage(context: Any?): VaultKeyStorage {
    val store = KSafe(
        fileName = "vault",
        memoryPolicy = KSafeMemoryPolicy.ENCRYPTED,
        config = KSafeConfig(appNamespace = "org.repoklin.appfront")
    )
    return VaultKeyStorage(store)
}

actual suspend fun preparePlatformVaultKeyStorage(store: KSafe) {
    // WebCrypto decryption is asynchronous; do not read the key before cache hydration.
    store.awaitCacheReady()
}
