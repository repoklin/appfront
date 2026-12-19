@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsFun

@JsFun("""
(url, method, body, bearerToken, onSuccess, onFailure) => {
    const headers = { "Content-Type": "application/json" };
    if (bearerToken) headers["Authorization"] = "Bearer " + bearerToken;
    const options = { method, headers };
    if (body !== null) options.body = body;

    fetch(url, options)
        .then(async response => onSuccess(response.status, await response.text()))
        .catch(error => onFailure(String(error && error.message ? error.message : error)));
}
""")
private fun performWasmFetch(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?,
    onSuccess: (Int, String) -> Unit,
    onFailure: (String) -> Unit
) {
    error("JavaScript implementation is supplied by @JsFun.")
}

actual suspend fun executeHttpRequest(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?
): HttpResponseData = suspendCoroutine { continuation ->
    performWasmFetch(
        url = url,
        method = method,
        body = body,
        bearerToken = bearerToken,
        onSuccess = { status, responseBody ->
            continuation.resume(HttpResponseData(status, responseBody))
        },
        onFailure = { message ->
            continuation.resume(HttpResponseData(0, message))
        }
    )
}
