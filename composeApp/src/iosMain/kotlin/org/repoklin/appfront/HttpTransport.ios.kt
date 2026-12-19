package org.repoklin.appfront

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType

private val iosHttpClient by lazy { HttpClient(Darwin) }

actual suspend fun executeHttpRequest(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?,
    appCheckToken: String?
): HttpResponseData {
    val response = iosHttpClient.request(url) {
        this.method = HttpMethod.parse(method)
        contentType(ContentType.Application.Json)
        if (body != null) setBody(body)
        if (!bearerToken.isNullOrBlank()) {
            header("Authorization", "Bearer $bearerToken")
        }
        if (!appCheckToken.isNullOrBlank()) {
            header("X-Firebase-AppCheck", appCheckToken)
        }
    }
    return HttpResponseData(
        statusCode = response.status.value,
        body = response.bodyAsText()
    )
}
