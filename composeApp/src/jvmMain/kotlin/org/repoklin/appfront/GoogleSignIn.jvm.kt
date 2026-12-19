package org.repoklin.appfront

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> =
    Result.failure(
        IllegalStateException(
            "Google sign-in for Desktop is not configured. Add a registered desktop OAuth client and loopback PKCE callback before enabling it."
        )
    )

actual suspend fun signOutFromGoogle(context: Any?) = Unit
