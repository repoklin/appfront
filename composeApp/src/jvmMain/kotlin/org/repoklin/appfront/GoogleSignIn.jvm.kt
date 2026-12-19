package org.repoklin.appfront

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLEncoder
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64

@Volatile private var desktopRefreshToken: String? = null

private val desktopHttpClient: HttpClient by lazy {
    HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()
}

private fun randomUrlToken(byteCount: Int): String {
    val bytes = ByteArray(byteCount).also(SecureRandom()::nextBytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

private fun formEncode(values: Map<String, String>): String =
    values.entries.joinToString("&") { (key, value) ->
        URLEncoder.encode(key, StandardCharsets.UTF_8) + "=" +
            URLEncoder.encode(value, StandardCharsets.UTF_8)
    }

private fun sendForm(url: String, values: Map<String, String>): String {
    val request = HttpRequest.newBuilder(URI(url))
        .timeout(Duration.ofSeconds(30))
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(formEncode(values)))
        .build()
    val response = desktopHttpClient.send(request, HttpResponse.BodyHandlers.ofString())
    check(response.statusCode() in 200..299) {
        "OAuth token exchange failed (HTTP ${response.statusCode()})."
    }
    return response.body()
}

private fun sendJson(url: String, json: String): String {
    val request = HttpRequest.newBuilder(URI(url))
        .timeout(Duration.ofSeconds(30))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(json))
        .build()
    val response = desktopHttpClient.send(request, HttpResponse.BodyHandlers.ofString())
    check(response.statusCode() in 200..299) {
        "Firebase Google credential exchange failed (HTTP ${response.statusCode()})."
    }
    return response.body()
}

private fun awaitOAuthCode(server: ServerSocket, expectedState: String): String {
    server.soTimeout = 240_000
    server.accept().use { socket ->
        socket.soTimeout = 15_000
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        val requestLine = reader.readLine() ?: error("The OAuth callback was empty.")
        while (true) {
            val header = reader.readLine() ?: break
            if (header.isEmpty()) break
        }

        val target = requestLine.split(" ").getOrNull(1)
            ?: error("The OAuth callback request was malformed.")
        val query = URI("http://127.0.0.1$target").rawQuery.orEmpty()
        val parameters = query.split("&")
            .filter { it.isNotBlank() }
            .associate { part ->
                val separator = part.indexOf('=')
                val key = if (separator >= 0) part.substring(0, separator) else part
                val value = if (separator >= 0) part.substring(separator + 1) else ""
                URLDecoder.decode(key, StandardCharsets.UTF_8) to
                    URLDecoder.decode(value, StandardCharsets.UTF_8)
            }

        val responseHtml = if (parameters.containsKey("code")) {
            "Kripta sign-in completed. You can return to the app."
        } else {
            "Kripta sign-in was not completed. You can close this window."
        }
        val responseBytes = """
            <!doctype html><html><head><meta charset="utf-8"><title>Kripta</title></head>
            <body><h2>$responseHtml</h2></body></html>
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val output = socket.getOutputStream()
        output.write(
            ("HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/html; charset=utf-8\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n" +
                "Content-Length: ${responseBytes.size}\r\n\r\n").toByteArray(StandardCharsets.US_ASCII)
        )
        output.write(responseBytes)
        output.flush()

        val returnedState = parameters["state"] ?: error("The OAuth callback did not include state.")
        check(MessageDigest.isEqual(
            expectedState.toByteArray(StandardCharsets.UTF_8),
            returnedState.toByteArray(StandardCharsets.UTF_8)
        )) { "The OAuth state did not match. Sign-in was cancelled." }
        parameters["error"]?.let { error("Google sign-in failed: $it") }
        return parameters["code"] ?: error("Google did not return an authorization code.")
    }
}

actual suspend fun signInWithGoogle(context: Any?): Result<GoogleIdentity> = runCatching {
    withContext(Dispatchers.IO) {
        val clientId = System.getenv("FIREBASE_DESKTOP_CLIENT_ID")
            ?.takeIf { it.isNotBlank() }
            ?: System.getProperty("kripta.google.desktopClientId").orEmpty()
        require(clientId.isNotBlank()) {
            "Set FIREBASE_DESKTOP_CLIENT_ID to a registered Google OAuth Desktop application client ID."
        }
        require(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            "Opening a system browser is not supported in this desktop environment."
        }

        val state = randomUrlToken(32)
        val codeVerifier = randomUrlToken(48)
        val codeChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        )

        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val redirectUri = "http://127.0.0.1:${server.localPort}"
            val authorizationParameters = mapOf(
                "client_id" to clientId,
                "redirect_uri" to redirectUri,
                "response_type" to "code",
                "scope" to "openid email profile",
                "state" to state,
                "code_challenge" to codeChallenge,
                "code_challenge_method" to "S256",
                "access_type" to "online",
                "prompt" to "select_account"
            )
            val authorizationUrl =
                "https://accounts.google.com/o/oauth2/v2/auth?" + formEncode(authorizationParameters)
            Desktop.getDesktop().browse(URI(authorizationUrl))

            val authorizationCode = awaitOAuthCode(server, state)
            val tokenResponse = sendForm(
                "https://oauth2.googleapis.com/token",
                mapOf(
                    "client_id" to clientId,
                    "code" to authorizationCode,
                    "code_verifier" to codeVerifier,
                    "grant_type" to "authorization_code",
                    "redirect_uri" to redirectUri
                )
            )
            val googleIdToken = SimpleJson.parseObject(tokenResponse)["id_token"]?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: error("Google did not return an OpenID Connect ID token.")

            val firebaseResponse = sendJson(
                "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${FirebaseConfig.API_KEY}",
                SimpleJson.objectJson(
                    "postBody" to formEncode(
                        mapOf("id_token" to googleIdToken, "providerId" to "google.com")
                    ),
                    "requestUri" to "http://localhost",
                    "returnIdpCredential" to true,
                    "returnSecureToken" to true
                )
            )
            val firebaseData = SimpleJson.parseObject(firebaseResponse)
            val email = firebaseData["email"]?.toString()?.takeIf { it.isNotBlank() }
                ?: error("Firebase did not return an email address.")
            val firebaseIdToken = firebaseData["idToken"]?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: error("Firebase did not return an ID token.")
            desktopRefreshToken = firebaseData["refreshToken"]?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: error("Firebase did not return a refresh token.")
            GoogleIdentity(email = email, idToken = firebaseIdToken)
        }
    }
}

actual suspend fun signOutFromGoogle(context: Any?) {
    desktopRefreshToken = null
}

actual fun defaultBackendBaseUrl(): String {
    val configured = System.getenv("KRIPTA_API_BASE_URL")
        ?.takeIf { it.isNotBlank() }
        ?: System.getProperty("kripta.apiBaseUrl").orEmpty()
    if (configured.isBlank()) return "http://localhost:8080"
    val environment = System.getenv("KRIPTA_ENV").orEmpty()
    require(environment != "production" || configured.startsWith("https://")) {
        "Desktop production builds must use an HTTPS KRIPTA_API_BASE_URL."
    }
    return configured.trimEnd('/')
}

actual fun browserAppCheckSiteKey(): String = ""

actual suspend fun getCurrentFirebaseIdToken(): String = withContext(Dispatchers.IO) {
    val refresh = desktopRefreshToken?.takeIf { it.isNotBlank() }
        ?: error("The Desktop Firebase session has expired. Sign in again.")
    val response = sendForm(
        "https://securetoken.googleapis.com/v1/token?key=${FirebaseConfig.API_KEY}",
        mapOf("grant_type" to "refresh_token", "refresh_token" to refresh)
    )
    val data = SimpleJson.parseObject(response)
    val idToken = data["id_token"]?.toString()?.takeIf { it.isNotBlank() }
        ?: error("Firebase did not return a refreshed Desktop ID token.")
    data["refresh_token"]?.toString()?.takeIf { it.isNotBlank() }?.let {
        desktopRefreshToken = it
    }
    idToken
}
