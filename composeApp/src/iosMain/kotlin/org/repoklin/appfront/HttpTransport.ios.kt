package org.repoklin.appfront

import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.Foundation.create
import kotlin.coroutines.resume

actual suspend fun executeHttpRequest(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?,
    appCheckToken: String?
): HttpResponseData = suspendCancellableCoroutine { continuation ->
    val nsUrl = NSURL.URLWithString(url)
    if (nsUrl == null) {
        continuation.resume(HttpResponseData(0, "Invalid request URL"))
        return@suspendCancellableCoroutine
    }

    val request = NSMutableURLRequest.requestWithURL(nsUrl).apply {
        HTTPMethod = method
        timeoutInterval = 30.0
        setValue("application/json", forHTTPHeaderField = "Content-Type")
        if (!bearerToken.isNullOrBlank()) {
            setValue("Bearer $bearerToken", forHTTPHeaderField = "Authorization")
        }
        if (!appCheckToken.isNullOrBlank()) {
            setValue(appCheckToken, forHTTPHeaderField = "X-Firebase-AppCheck")
        }
        if (body != null && (method == "POST" || method == "PUT" || method == "PATCH")) {
            HTTPBody = NSString.create(string = body).dataUsingEncoding(NSUTF8StringEncoding)
        }
    }

    val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
        if (!continuation.isActive) return@dataTaskWithRequest
        if (error != null) {
            continuation.resume(HttpResponseData(0, error.localizedDescription))
            return@dataTaskWithRequest
        }
        val status = (response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
        val responseBody = data?.let {
            NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString()
        }.orEmpty()
        continuation.resume(HttpResponseData(status, responseBody))
    }
    continuation.invokeOnCancellation { task.cancel() }
    task.resume()
}
