package org.repoklin.appfront

import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

private external fun fetch(input: String, init: dynamic): dynamic

actual suspend fun executeHttpRequest(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?,
    appCheckToken: String?
): HttpResponseData = suspendCoroutine { cont ->
    val options = js("({})")
    options.method = method
    val headers = js("({})")
    headers["Content-Type"] = "application/json"
    if (bearerToken != null) {
        headers["Authorization"] = "Bearer $bearerToken"
    }
    if (appCheckToken != null) {
        headers["X-Firebase-AppCheck"] = appCheckToken
    }
    options.headers = headers
    if (body != null) {
        options.body = body
    }

    val promise: dynamic = fetch(url, options)
    promise.then({ res: dynamic ->
        val status: Int = res.status as Int
        res.text().then({ text: dynamic ->
            cont.resume(HttpResponseData(status, text as String))
        })
    }).catch({ err: dynamic ->
        cont.resume(HttpResponseData(0, err?.message?.toString() ?: "Network error"))
    })
}
