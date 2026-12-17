package org.repoklin.appfront

actual suspend fun signInWithGoogle(): Result<GoogleIdentity> =
    Result.failure(IllegalStateException("O login com Google está disponível na versão Web/JS."))
