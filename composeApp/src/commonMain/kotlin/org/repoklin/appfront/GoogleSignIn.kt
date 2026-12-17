package org.repoklin.appfront

data class GoogleIdentity(
    val email: String,
    val idToken: String
)

expect suspend fun signInWithGoogle(): Result<GoogleIdentity>
