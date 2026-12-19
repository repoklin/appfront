package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.JsNonModule

@JsModule("firebase/app")
@JsNonModule
private external object FirebaseAppModule {
    fun initializeApp(options: dynamic): dynamic
}

@JsModule("firebase/auth")
@JsNonModule
private external object FirebaseAuthModule {
    val GoogleAuthProvider: dynamic
    fun getAuth(app: dynamic): dynamic
    fun signInWithPopup(auth: dynamic, provider: dynamic): dynamic
    fun signOut(auth: dynamic): dynamic
}

private val firebaseApp by lazy {
    val options = js("({})")
    options.apiKey = FirebaseConfig.API_KEY
    options.authDomain = FirebaseConfig.AUTH_DOMAIN
    options.projectId = FirebaseConfig.PROJECT_ID
    options.appId = FirebaseConfig.APP_ID
    FirebaseAppModule.initializeApp(options)
}

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> = suspendCoroutine { continuation ->
    val auth = FirebaseAuthModule.getAuth(firebaseApp)
    val providerConstructor = FirebaseAuthModule.GoogleAuthProvider
    val provider = js("new providerConstructor()")
    FirebaseAuthModule.signInWithPopup(auth, provider)
        .then({ credential: dynamic ->
            val user = credential.user
            val email = user.email as? String
            if (email.isNullOrBlank()) {
                continuation.resume(Result.failure(IllegalStateException("A conta Google não retornou um e-mail.")))
            } else {
                user.getIdToken()
                    .then({ idToken: dynamic ->
                        continuation.resume(Result.success(GoogleIdentity(email, idToken as String)))
                    })
                    .catch({ error: dynamic ->
                        continuation.resume(
                            Result.failure(IllegalStateException(error?.message?.toString() ?: "Falha ao obter token Firebase."))
                        )
                    })
            }
        })
        .catch({ error: dynamic ->
            continuation.resume(
                Result.failure(IllegalStateException(error?.message?.toString() ?: "Falha ao autenticar com Google."))
            )
        })
}


actual suspend fun signOutFromGoogle(context: Any?) = suspendCoroutine<Unit> { continuation ->
    val auth = FirebaseAuthModule.getAuth(firebaseApp)
    FirebaseAuthModule.signOut(auth)
        .then({ _: dynamic -> continuation.resume(Unit) })
        .catch({ error: dynamic ->
            continuation.resumeWith(Result.failure(
                IllegalStateException(error?.message?.toString() ?: "Could not sign out from Firebase.")
            ))
        })
}
