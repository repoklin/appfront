package org.repoklin.appfront

data class GoogleIdentity(
    val email: String,
    val idToken: String
)

expect suspend fun signInWithGoogle(context: Any? = null): Result<GoogleIdentity>

expect suspend fun signOutFromGoogle(context: Any? = null)
