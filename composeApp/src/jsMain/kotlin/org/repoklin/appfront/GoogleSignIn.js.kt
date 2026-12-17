package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.JsNonModule

@JsModule("firebase/app")
@JsNonModule
private external fun initializeApp(options: dynamic): dynamic

@JsModule("firebase/auth")
@JsNonModule
private external fun getAuth(app: dynamic): dynamic

@JsModule("firebase/auth")
@JsNonModule
private external class GoogleAuthProvider {
    constructor()
}

@JsModule("firebase/auth")
@JsNonModule
private external fun signInWithPopup(auth: dynamic, provider: GoogleAuthProvider): dynamic

private val firebaseApp by lazy {
    val options = js("({})")
    options.apiKey = FirebaseConfig.API_KEY
    options.authDomain = FirebaseConfig.AUTH_DOMAIN
    options.projectId = FirebaseConfig.PROJECT_ID
    options.appId = FirebaseConfig.APP_ID
    initializeApp(options)
}

actual suspend fun signInWithGoogle(): Result<GoogleIdentity> = suspendCoroutine { continuation ->
    val auth = getAuth(firebaseApp)
    val provider = GoogleAuthProvider()
    signInWithPopup(auth, provider)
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
