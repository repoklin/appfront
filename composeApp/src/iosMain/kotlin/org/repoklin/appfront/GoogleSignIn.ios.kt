package org.repoklin.appfront

import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> = runCatching {
    suspendCancellableCoroutine { continuation ->
        val center = NSNotificationCenter.defaultCenter
        var observer: Any? = null
        observer = center.addObserverForName(
            name = "KriptaGoogleSignInCompleted",
            `object` = null,
            queue = NSOperationQueue.mainQueue()
        ) { notification ->
            observer?.let(center::removeObserver)
            if (!continuation.isActive) return@addObserverForName

            val userInfo = notification?.userInfo
            val error = userInfo?.get("error") as? String
            if (!error.isNullOrBlank()) {
                continuation.resumeWithException(IllegalStateException(error))
                return@addObserverForName
            }
            val email = userInfo?.get("email") as? String
            val idToken = userInfo?.get("idToken") as? String
            if (email.isNullOrBlank() || idToken.isNullOrBlank()) {
                continuation.resumeWithException(
                    IllegalStateException("The iOS Google sign-in bridge returned an incomplete Firebase identity.")
                )
                return@addObserverForName
            }
            continuation.resume(GoogleIdentity(email = email, idToken = idToken))
        }

        continuation.invokeOnCancellation {
            observer?.let(center::removeObserver)
        }
        center.postNotificationName("KriptaGoogleSignInRequested", null, null)
    }
}

actual suspend fun signOutFromGoogle(context: Any?) {
    NSNotificationCenter.defaultCenter.postNotificationName("KriptaGoogleSignOutRequested", null, null)
}


actual suspend fun getFirebaseAppCheckToken(): String =
    suspendCancellableCoroutine { continuation ->
        val center = NSNotificationCenter.defaultCenter
        var observer: Any? = null
        observer = center.addObserverForName(
            name = "KriptaAppCheckTokenCompleted",
            `object` = null,
            queue = NSOperationQueue.mainQueue()
        ) { notification ->
            observer?.let(center::removeObserver)
            if (!continuation.isActive) return@addObserverForName
            val userInfo = notification?.userInfo
            val error = userInfo?.get("error") as? String
            if (!error.isNullOrBlank()) {
                continuation.resumeWithException(IllegalStateException(error))
                return@addObserverForName
            }
            val token = userInfo?.get("token") as? String
            if (token.isNullOrBlank()) {
                continuation.resumeWithException(
                    IllegalStateException("Firebase App Check did not return a token.")
                )
            } else {
                continuation.resume(token)
            }
        }
        continuation.invokeOnCancellation { observer?.let(center::removeObserver) }
        center.postNotificationName("KriptaAppCheckTokenRequested", null, null)
    }


actual fun defaultBackendBaseUrl(): String {
    val configured = platform.Foundation.NSBundle.mainBundle
        .objectForInfoDictionaryKey("KRIPTA_API_BASE_URL") as? String
    val value = configured?.trim()?.trimEnd('/').orEmpty()
    require(value.startsWith("https://") || value.startsWith("http://127.0.0.1:")) {
        "Set KRIPTA_API_BASE_URL in the iOS Xcode build settings. Release builds require HTTPS."
    }
    return value
}

actual fun browserAppCheckSiteKey(): String = ""

actual suspend fun getCurrentFirebaseIdToken(): String =
    suspendCancellableCoroutine { continuation ->
        val center = NSNotificationCenter.defaultCenter
        var observer: Any? = null
        observer = center.addObserverForName(
            name = "KriptaFirebaseIdTokenCompleted",
            `object` = null,
            queue = NSOperationQueue.mainQueue()
        ) { notification ->
            observer?.let(center::removeObserver)
            if (!continuation.isActive) return@addObserverForName
            val userInfo = notification?.userInfo
            val error = userInfo?.get("error") as? String
            if (!error.isNullOrBlank()) {
                continuation.resumeWithException(IllegalStateException(error))
                return@addObserverForName
            }
            val token = userInfo?.get("idToken") as? String
            if (token.isNullOrBlank()) {
                continuation.resumeWithException(
                    IllegalStateException("Firebase did not return a refreshed ID token.")
                )
            } else {
                continuation.resume(token)
            }
        }
        continuation.invokeOnCancellation { observer?.let(center::removeObserver) }
        center.postNotificationName("KriptaFirebaseIdTokenRequested", null, null)
    }
