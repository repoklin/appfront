package org.repoklin.appfront

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

actual suspend fun executeHttpRequest(
    url: String,
    method: String,
    body: String?,
    bearerToken: String?,
    appCheckToken: String?
): HttpResponseData = suspendCoroutine { cont ->
    thread(start = true) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("Content-Type", "application/json")
                if (!bearerToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
                if (!appCheckToken.isNullOrBlank()) {
                    setRequestProperty("X-Firebase-AppCheck", appCheckToken)
                }
                if (body != null && (method == "POST" || method == "PUT")) {
                    doOutput = true
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(body)
                    }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            cont.resume(HttpResponseData(code, text))
        } catch (ex: Exception) {
            cont.resume(HttpResponseData(0, ex.message ?: "Network error"))
        } finally {
            conn?.disconnect()
        }
    }
}

actual suspend fun getFirebaseAppCheckToken(): String =
    System.getenv("FIREBASE_DESKTOP_APPCHECK_DEBUG_TOKEN")
        ?.takeIf { it.isNotBlank() }
        ?: error("Desktop protected API access requires a registered Firebase App Check debug token in FIREBASE_DESKTOP_APPCHECK_DEBUG_TOKEN. A production desktop attestation provider is not configured.")
