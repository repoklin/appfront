package org.repoklin.appfront

data class HttpResponseData(
    val statusCode: Int,
    val body: String
)

expect suspend fun executeHttpRequest(
    url: String,
    method: String = "GET",
    body: String? = null,
    bearerToken: String? = null,
    appCheckToken: String? = null
): HttpResponseData

expect suspend fun getFirebaseAppCheckToken(): String

/**
 * App Check is mandatory for every authenticated API endpoint. Public Firebase sign-in
 * verification calls use executeHttpRequest directly because they are explicitly public.
 */
suspend fun executeProtectedHttpRequest(
    url: String,
    method: String = "GET",
    body: String? = null,
    bearerToken: String
): HttpResponseData {
    require(bearerToken.isNotBlank()) { "Firebase ID token is required" }
    val appCheckToken = getFirebaseAppCheckToken()
    require(appCheckToken.isNotBlank()) { "A valid Firebase App Check token is required" }
    return executeHttpRequest(
        url = url,
        method = method,
        body = body,
        bearerToken = bearerToken,
        appCheckToken = appCheckToken
    )
}
