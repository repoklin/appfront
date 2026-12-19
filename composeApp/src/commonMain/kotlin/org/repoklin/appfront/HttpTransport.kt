package org.repoklin.appfront

data class HttpResponseData(
    val statusCode: Int,
    val body: String
)

/**
 * Platform runtime configuration. Browser builds use the current origin by default;
 * native production builds must provide an HTTPS API URL in their build settings.
 */
expect fun defaultBackendBaseUrl(): String
expect fun browserAppCheckSiteKey(): String

expect suspend fun executeHttpRequest(
    url: String,
    method: String = "GET",
    body: String? = null,
    bearerToken: String? = null,
    appCheckToken: String? = null
): HttpResponseData

expect suspend fun getFirebaseAppCheckToken(): String

/** Obtain a current Firebase ID token, refreshing it with the platform SDK if required. */
expect suspend fun getCurrentFirebaseIdToken(): String

/**
 * App Check and Firebase Authentication are mandatory for every protected endpoint.
 * The supplied token is retained as an explicit session-presence check; the current
 * Firebase SDK token is fetched immediately before sending the request.
 */
suspend fun executeProtectedHttpRequest(
    url: String,
    method: String = "GET",
    body: String? = null,
    bearerToken: String
): HttpResponseData {
    require(bearerToken.isNotBlank()) { "Firebase ID token is required" }
    val freshFirebaseToken = getCurrentFirebaseIdToken()
    require(freshFirebaseToken.isNotBlank()) { "Google/Firebase session expired. Sign in again." }
    val appCheckToken = getFirebaseAppCheckToken()
    require(appCheckToken.isNotBlank()) { "A valid Firebase App Check token is required" }
    return executeHttpRequest(
        url = url,
        method = method,
        body = body,
        bearerToken = freshFirebaseToken,
        appCheckToken = appCheckToken
    )
}
