package org.repoklin.appfront

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> =
    Result.failure(
        IllegalStateException(
            "Google sign-in for iOS requires the GoogleSignIn and FirebaseAuth Swift Package Manager dependencies in the host Xcode app."
        )
    )

actual suspend fun signOutFromGoogle(context: Any?) = Unit
