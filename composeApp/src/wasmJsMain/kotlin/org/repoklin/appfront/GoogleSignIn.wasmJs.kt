@file:OptIn(ExperimentalWasmJsInterop::class)

package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsFun

@JsFun("""
(apiKey, authDomain, projectId, appId, onSuccess, onFailure) => {
    (async () => {
        const appModule = await import('firebase/app');
        const authModule = await import('firebase/auth');
        const options = { apiKey, authDomain, projectId, appId };
        const app = appModule.getApps().find(item => item.name === '[DEFAULT]')
            || appModule.initializeApp(options);
        const auth = authModule.getAuth(app);
        const result = await authModule.signInWithPopup(auth, new authModule.GoogleAuthProvider());
        const email = result.user && result.user.email;
        if (!email) throw new Error('The Google account did not provide an email address.');
        const idToken = await result.user.getIdToken();
        onSuccess(JSON.stringify({ email, idToken }));
    })().catch(error => onFailure(String(error && error.message ? error.message : error)));
}
""")
private fun startWasmGoogleSignIn(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
) {
    error("JavaScript implementation is provided by @JsFun.")
}

@JsFun("""
(apiKey, authDomain, projectId, appId, onSuccess, onFailure) => {
    (async () => {
        const appModule = await import('firebase/app');
        const authModule = await import('firebase/auth');
        const options = { apiKey, authDomain, projectId, appId };
        const app = appModule.getApps().find(item => item.name === '[DEFAULT]')
            || appModule.initializeApp(options);
        await authModule.signOut(authModule.getAuth(app));
        onSuccess('ok');
    })().catch(error => onFailure(String(error && error.message ? error.message : error)));
}
""")
private fun startWasmFirebaseSignOut(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
) {
    error("JavaScript implementation is provided by @JsFun.")
}

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> = runCatching {
    val json = suspendCoroutine<String> { continuation ->
        startWasmGoogleSignIn(
            FirebaseConfig.API_KEY,
            FirebaseConfig.AUTH_DOMAIN,
            FirebaseConfig.PROJECT_ID,
            FirebaseConfig.APP_ID,
            onSuccess = { continuation.resume(it) },
            onFailure = { continuation.resumeWithException(IllegalStateException(it)) }
        )
    }
    val data = SimpleJson.parseObject(json)
    val email = data["email"]?.toString()?.takeIf { it.isNotBlank() }
        ?: error("Google did not provide an email address.")
    val idToken = data["idToken"]?.toString()?.takeIf { it.isNotBlank() }
        ?: error("Firebase did not provide an ID token.")
    GoogleIdentity(email, idToken)
}

actual suspend fun signOutFromGoogle(context: Any?) {
    suspendCoroutine<Unit> { continuation ->
        startWasmFirebaseSignOut(
            FirebaseConfig.API_KEY,
            FirebaseConfig.AUTH_DOMAIN,
            FirebaseConfig.PROJECT_ID,
            FirebaseConfig.APP_ID,
            onSuccess = { continuation.resume(Unit) },
            onFailure = { continuation.resumeWithException(IllegalStateException(it)) }
        )
    }
}


@JsFun("""
(apiKey, authDomain, projectId, appId, siteKey, onSuccess, onFailure) => {
    (async () => {
        if (!siteKey) throw new Error('Set FirebaseConfig.APP_CHECK_RECAPTCHA_SITE_KEY to enable Firebase App Check for Wasm.');
        const appModule = await import('firebase/app');
        const checkModule = await import('firebase/app-check');
        const options = { apiKey, authDomain, projectId, appId };
        const app = appModule.getApps().find(item => item.name === '[DEFAULT]')
            || appModule.initializeApp(options);
        const appCheck = app._kriptaAppCheck || (app._kriptaAppCheck =
            checkModule.initializeAppCheck(app, {
                provider: new checkModule.ReCaptchaV3Provider(siteKey),
                isTokenAutoRefreshEnabled: true
            }));
        const result = await checkModule.getToken(appCheck, false);
        if (!result || !result.token) throw new Error('Firebase App Check did not return a token.');
        onSuccess(result.token);
    })().catch(error => onFailure(String(error && error.message ? error.message : error)));
}
""")
private fun startWasmAppCheckToken(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    siteKey: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
) {
    error("JavaScript implementation is supplied by @JsFun.")
}

actual suspend fun getFirebaseAppCheckToken(): String = suspendCoroutine { continuation ->
    startWasmAppCheckToken(
        FirebaseConfig.API_KEY,
        FirebaseConfig.AUTH_DOMAIN,
        FirebaseConfig.PROJECT_ID,
        FirebaseConfig.APP_ID,
        FirebaseConfig.APP_CHECK_RECAPTCHA_SITE_KEY,
        onSuccess = { continuation.resume(it) },
        onFailure = { continuation.resumeWithException(IllegalStateException(it)) }
    )
}
