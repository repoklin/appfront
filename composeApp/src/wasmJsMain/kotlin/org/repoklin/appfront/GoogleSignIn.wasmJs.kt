@file:OptIn(ExperimentalWasmJsInterop::class)

package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.JsFun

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
private external fun startWasmGoogleSignIn(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
)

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
private external fun startWasmFirebaseSignOut(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
)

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
private external fun startWasmAppCheckToken(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    siteKey: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
)

actual suspend fun getFirebaseAppCheckToken(): String = suspendCoroutine { continuation ->
    startWasmAppCheckToken(
        FirebaseConfig.API_KEY,
        FirebaseConfig.AUTH_DOMAIN,
        FirebaseConfig.PROJECT_ID,
        FirebaseConfig.APP_ID,
        browserAppCheckSiteKey().ifBlank { FirebaseConfig.APP_CHECK_RECAPTCHA_SITE_KEY },
        onSuccess = { continuation.resume(it) },
        onFailure = { continuation.resumeWithException(IllegalStateException(it)) }
    )
}


@JsFun("() => { const c = window.KRIPTA_CONFIG || {}; return c.apiBaseUrl || window.location.origin; }")
private external fun wasmBackendBaseUrl(): String

@JsFun("() => { const c = window.KRIPTA_CONFIG || {}; return c.appCheckRecaptchaSiteKey || ''; }")
private external fun wasmBrowserAppCheckSiteKey(): String

@JsFun("""
(apiKey, authDomain, projectId, appId, onSuccess, onFailure) => {
    (async () => {
        const appModule = await import('firebase/app');
        const authModule = await import('firebase/auth');
        const app = appModule.getApps().find(item => item.name === '[DEFAULT]')
            || appModule.initializeApp({ apiKey, authDomain, projectId, appId });
        const user = authModule.getAuth(app).currentUser;
        if (!user) throw new Error('No signed-in Google/Firebase user. Sign in again.');
        const idToken = await user.getIdToken(false);
        if (!idToken) throw new Error('Firebase did not return a refreshed ID token.');
        onSuccess(idToken);
    })().catch(error => onFailure(String(error && error.message ? error.message : error)));
}
""")
private external fun startWasmRefreshFirebaseIdToken(
    apiKey: String,
    authDomain: String,
    projectId: String,
    appId: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit
)

actual fun defaultBackendBaseUrl(): String = wasmBackendBaseUrl().trimEnd('/')
actual fun browserAppCheckSiteKey(): String = wasmBrowserAppCheckSiteKey()

actual suspend fun getCurrentFirebaseIdToken(): String = suspendCoroutine { continuation ->
    startWasmRefreshFirebaseIdToken(
        FirebaseConfig.API_KEY,
        FirebaseConfig.AUTH_DOMAIN,
        FirebaseConfig.PROJECT_ID,
        FirebaseConfig.APP_ID,
        onSuccess = { continuation.resume(it) },
        onFailure = { continuation.resumeWithException(IllegalStateException(it)) }
    )
}
