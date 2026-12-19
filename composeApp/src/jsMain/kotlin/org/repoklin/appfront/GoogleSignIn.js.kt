package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.JsNonModule

@JsModule("firebase/app")
@JsNonModule
private external object FirebaseAppModule {
    fun initializeApp(options: dynamic): dynamic
}

@JsModule("firebase/app-check")
@JsNonModule
private external object FirebaseAppCheckModule {
    val ReCaptchaV3Provider: dynamic
    fun initializeAppCheck(app: dynamic, options: dynamic): dynamic
    fun getToken(appCheck: dynamic, forceRefresh: Boolean = definedExternally): dynamic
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


private val firebaseAppCheck by lazy {
    val siteKey = FirebaseConfig.APP_CHECK_RECAPTCHA_SITE_KEY
    require(siteKey.isNotBlank()) {
        "Set FirebaseConfig.APP_CHECK_RECAPTCHA_SITE_KEY to the public reCAPTCHA v3 site key registered in Firebase App Check."
    }
    val providerConstructor = FirebaseAppCheckModule.ReCaptchaV3Provider
    val provider: dynamic = js("new providerConstructor(siteKey)")
    val options = js("({})")
    options.provider = provider
    options.isTokenAutoRefreshEnabled = true
    FirebaseAppCheckModule.initializeAppCheck(firebaseApp, options)
}

actual suspend fun getFirebaseAppCheckToken(): String = suspendCoroutine { continuation ->
    FirebaseAppCheckModule.getToken(firebaseAppCheck, false)
        .then({ result: dynamic ->
            val token = result.token as? String
            if (token.isNullOrBlank()) {
                continuation.resumeWith(Result.failure(
                    IllegalStateException("Firebase App Check did not return a token.")
                ))
            } else {
                continuation.resume(token)
            }
        })
        .catch({ error: dynamic ->
            continuation.resumeWith(Result.failure(
                IllegalStateException(error?.message?.toString() ?: "Could not obtain Firebase App Check token.")
            ))
        })
}
