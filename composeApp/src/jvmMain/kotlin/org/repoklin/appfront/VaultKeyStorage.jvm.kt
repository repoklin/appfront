package org.repoklin.appfront

import eu.anifantakis.lib.ksafe.KSafe
import eu.anifantakis.lib.ksafe.KSafeConfig
import eu.anifantakis.lib.ksafe.KSafeMemoryPolicy

actual fun createPlatformVaultKeyStorage(context: Any?): VaultKeyStorage {
    val store = KSafe(
        fileName = "vault",
        memoryPolicy = KSafeMemoryPolicy.ENCRYPTED,
        config = KSafeConfig(appNamespace = "org.repoklin.appfront")
    )
    return VaultKeyStorage(store)
}

actual suspend fun preparePlatformVaultKeyStorage(store: KSafe) {
    // JVM KSafe uses the OS secret store (DPAPI, Keychain, or Secret Service).
}
