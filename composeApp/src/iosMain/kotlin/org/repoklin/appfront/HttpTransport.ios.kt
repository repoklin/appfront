package org.repoklin.appfront

actual suspend fun executeHttpRequest(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?
): HttpResponseData = HttpResponseData(0, "Local session mode")
