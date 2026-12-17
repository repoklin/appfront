package org.repoklin.appfront

data class HttpResponseData(
    val statusCode: Int,
    val body: String
)

expect suspend fun executeHttpRequest(
    url: String,
    method: String = "GET",
    body: String? = null,
    bearerToken: String? = null
): HttpResponseData
