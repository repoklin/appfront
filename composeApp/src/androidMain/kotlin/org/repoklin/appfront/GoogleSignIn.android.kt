package org.repoklin.appfront

import android.app.Activity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

private fun firebaseApp(activity: Activity): FirebaseApp {
    val app = runCatching { FirebaseApp.getInstance() }.getOrElse {
        val androidAppId = BuildConfig.FIREBASE_ANDROID_APP_ID
        require(androidAppId.isNotBlank()) {
            "Set FIREBASE_ANDROID_APP_ID to the Android App ID from the Firebase console."
        }
        val options = FirebaseOptions.Builder()
            .setApiKey(FirebaseConfig.API_KEY)
            .setApplicationId(androidAppId)
            .setProjectId(FirebaseConfig.PROJECT_ID)
            .build()
        FirebaseApp.initializeApp(activity.applicationContext, options)
            ?: error("Could not initialize Firebase. Check the Android Firebase configuration.")
    }

    // Debug provider is allowed only in debug builds. Release always uses Play Integrity.
    val appCheck = FirebaseAppCheck.getInstance(app)
    appCheck.installAppCheckProviderFactory(
        if (BuildConfig.DEBUG) DebugAppCheckProviderFactory.getInstance()
        else PlayIntegrityAppCheckProviderFactory.getInstance()
    )
    return app
}

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> = runCatching {
    val activity = context as? Activity
        ?: error("Google sign-in requires the foreground Android Activity.")
    val webClientId = BuildConfig.FIREBASE_WEB_CLIENT_ID
    require(webClientId.isNotBlank()) {
        "Set FIREBASE_WEB_CLIENT_ID (the OAuth Web application client ID) before building the Android app."
    }

    val credentialManager = CredentialManager.create(activity)
    val googleOption = GetGoogleIdOption.Builder()
        .setServerClientId(webClientId)
        .setFilterByAuthorizedAccounts(false)
        .setAutoSelectEnabled(false)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleOption)
        .build()

    val response = credentialManager.getCredential(activity, request)
    val credential = response.credential as? CustomCredential
        ?: error("Google did not return a supported ID-token credential.")
    require(credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        "The selected credential is not a Google ID token."
    }
    val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken

    val auth = FirebaseAuth.getInstance(firebaseApp(activity))
    val authResult = auth.signInWithCredential(
        GoogleAuthProvider.getCredential(googleIdToken, null)
    ).await()
    val user = authResult.user ?: error("Firebase did not return an authenticated user.")
    val email = user.email?.takeIf { it.isNotBlank() }
        ?: error("The Google account did not provide an email address.")
    val firebaseIdToken = user.getIdToken(false).await().token
        ?: error("Firebase did not return an ID token.")
    GoogleIdentity(email = email, idToken = firebaseIdToken)
}

actual suspend fun signOutFromGoogle(context: Any?) {
    val activity = context as? Activity ?: return
    val app = runCatching { FirebaseApp.getInstance() }.getOrNull() ?: return
    FirebaseAuth.getInstance(app).signOut()
    CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())
}


actual fun defaultBackendBaseUrl(): String {
    val configured = BuildConfig.KRIPTA_API_BASE_URL.trim().trimEnd('/')
    if (configured.isNotBlank()) {
        require(BuildConfig.DEBUG || configured.startsWith("https://")) {
            "Android release builds must use an HTTPS KRIPTA_API_BASE_URL."
        }
        return configured
    }
    check(BuildConfig.DEBUG) {
        "Set KRIPTA_API_BASE_URL to an HTTPS API endpoint for Android release builds."
    }
    return "http://10.0.2.2:8080"
}

actual fun browserAppCheckSiteKey(): String = ""

actual suspend fun getCurrentFirebaseIdToken(): String {
    val app = FirebaseApp.getInstance()
    val user = FirebaseAuth.getInstance(app).currentUser
        ?: error("No signed-in Google/Firebase user. Sign in again.")
    return user.getIdToken(false).await().token
        ?: error("Firebase could not refresh the current ID token. Sign in again.")
}
