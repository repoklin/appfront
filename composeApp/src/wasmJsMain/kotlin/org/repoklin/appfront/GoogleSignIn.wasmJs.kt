package org.repoklin.appfront

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> =
    Result.failure(
        IllegalStateException(
            "Google sign-in is not configured for the Wasm browser target yet. Use the JavaScript web target."
        )
    )

actual suspend fun signOutFromGoogle(context: Any?) = Unit
