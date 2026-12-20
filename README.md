# Kripta frontend

This submodule contains the Compose Multiplatform client. The root repository
includes it as the `appfront` Git submodule; changes here must be merged in
this repository before the root submodule pointer is updated.

## Authentication

Google is the only account authentication provider. The app signs in with
Google through Firebase Authentication and sends the Firebase ID token to
srvback as the Bearer token. The backend does not issue a second application JWT.

Production-supported sign-in implementations:

- Android: Google Credential Manager + Firebase Authentication.
- iOS: GoogleSignIn + Firebase Authentication through the SwiftUI host bridge.
- JavaScript browser: Firebase Google popup.
- Kotlin/Wasm browser: Firebase Google popup through the Firebase JS SDK.

Desktop JVM is an experimental developer target only. It uses an installed-app
OAuth authorization-code flow with PKCE and a loopback callback on 127.0.0.1,
but it is excluded from the production support matrix until a production
Firebase App Check attestation provider is available.

Android build settings (environment variables or Gradle properties):

- `FIREBASE_WEB_CLIENT_ID`: OAuth Web application client ID, used by
  Credential Manager as its server client ID.
- `FIREBASE_ANDROID_APP_ID`: Android App ID from the Firebase Console.

Gradle property equivalents are `-PfirebaseWebClientId=...` and
`-PfirebaseAndroidAppId=...`. Register the Android app with Firebase and add
its SHA-1/SHA-256 signing fingerprints. Google must be enabled as a provider
in Firebase Authentication.

For iOS, add the Firebase-generated `GoogleService-Info.plist` to the
`iosApp` target. Configure `GOOGLE_IOS_CLIENT_ID`,
`GOOGLE_IOS_REVERSED_CLIENT_ID` and `KRIPTA_API_BASE_URL` in the Xcode build
settings using values from Firebase Console and the deployed API. Do not
commit service-account keys or other private credentials.

## Firebase App Check

Every authenticated vault API request sends both `Authorization: Bearer
<Firebase ID token>` and `X-Firebase-AppCheck`. The backend verifies both.
App Check is complementary to Firebase Authentication.

Register each app/platform in Firebase Console under **Security → App Check**:

- Android release uses Play Integrity. Link the app to the same Google Cloud
  project and register the SHA-256 signing-certificate fingerprint.
  Debug builds use the Firebase App Check debug provider; register its emitted
  debug token in Firebase Console.
- iOS simulators use the App Check debug provider. Physical devices use
  App Attest (with DeviceCheck fallback on older systems). The app target has
  the App Attest production entitlement; the Apple Developer App ID and
  provisioning profile must also enable App Attest.
- JavaScript and Wasm browsers use reCAPTCHA v3. Set the public site key in
  the root Compose environment as `APP_CHECK_RECAPTCHA_SITE_KEY`; the Nginx
  entrypoint places it in the public runtime config consumed by both targets.
  Serve WebCrypto apps from HTTPS or localhost; insecure origins cannot use
  WebCrypto.
- Desktop currently supports only a registered Firebase App Check debug token
  supplied as `FIREBASE_DESKTOP_APPCHECK_DEBUG_TOKEN`. A production desktop
  attestation provider is not yet implemented, so Desktop is not production
  ready with App Check enforcement enabled.

Do not place reCAPTCHA secret keys, service-account keys, or signing secrets
in the client. Only the public reCAPTCHA site key belongs in the frontend.

## Encrypted vault and device key custody

Vault entry fields are encrypted with AES-256-GCM before a create/update
request reaches the network. The authenticated associated data binds each
payload to the Firebase UID, schema version, and client-generated entry ID.
The server stores a versioned opaque envelope (algorithm, schema version,
nonce, ciphertext) and generic outer metadata, not decrypted passwords,
account numbers, notes, or titles.

A random 256-bit vault data key is protected locally using KSafe. The wrapping
key is owned by the platform storage provider:

- Android: Android Keystore.
- iOS: Apple Keychain / Secure Enclave where available.
- Desktop: operating-system secret store.
- JavaScript and Wasm browsers: non-extractable WebCrypto key scoped to the
  browser origin.

The vault data key is not a login password. Google/Firebase is the only login
mechanism. The app never silently replaces a missing device key when remote encrypted
records exist; it refuses access instead of orphaning the old data.

Trusted-device recovery is implemented as a five-minute, single-use transfer.
The trusted device encrypts the vault data key with a fresh random wrapping
secret and uploads only the AES-GCM envelope. The pairing code contains the
transfer ID and wrapping secret, and must be shared only through a trusted
out-of-band channel. The new device must authenticate as the same Firebase UID;
the backend atomically consumes the envelope and cannot decrypt it. A transfer
can be claimed only once and expired transfers are rejected.

**Still not production complete:** legacy plaintext migration and a reviewed
account-wide recovery policy for the loss of every trusted device remain
pending. Do not store critical production data until the legacy migration path
has been tested and users have a documented recovery/export strategy.

WebCrypto operations are asynchronous. Browser startup waits for KSafe's
encrypted cache hydration before reading the device key.

## Incremental vault loading

The client opens the vault with the first bounded page from srvback:

- `GET /api/vault/page?limit=50` loads at most 50 records.
- The authenticated Firebase UID is supplied by the verified session; the client never chooses an owner UID.
- When the user selects **Carregar mais registros**, the client sends the opaque `nextCursor` returned by the previous page.
- The backend caps page size at 100 and returns only records in the authenticated user's Firestore collection.
- The client verifies each record's UID-bound key fingerprint and AES-GCM associated data before displaying it, then deduplicates by stable entry ID when merging the next page.

The legacy unbounded `GET /api/vault` endpoint remains available for older clients, but the current Compose app uses the paginated route. A failed page request leaves the cursor unchanged so the user can retry.

## Encrypted backup and restore

The vault provides a **Backup criptografado** action for a local `.kripta` file. Android,
iOS and desktop use the native document saver; JavaScript and Wasm download the encrypted
file through the browser. The backup loads all cursor pages from srvback before encrypting,
so it is not limited to the records currently visible in the list.

Restore accepts only the versioned AES-256-GCM envelope for the same Firebase UID and vault
key. It verifies the file before showing a preview, skips stable IDs that already exist and
never overwrites current records. Importing the same backup a second time does not create
duplicates. Keep at least one trusted device: a backup cannot be decrypted without the
original random vault key. The backend never receives the backup file or plaintext vault
contents.

CSV export is still plaintext and requires a separate explicit confirmation.

## Legacy plaintext migration

The current client has a strict on-device importer for the previous srvback JSON response shape (`encryptedPayload` JSON string plus the legacy marker `iv = v1-kmp`). That old payload was plaintext, not ciphertext. The importer rejects unknown formats and requires the user to confirm that the UID-less export belongs to the currently signed-in Firebase account. It normalizes the old UUID to a stable 32-hex ID, skips entries already migrated, and sends each new record only through the AES-256-GCM write path.

The old PostgreSQL-backed server was replaced by Firestore; the current API does not read the old SQL table. A JSON export must first be obtained from a still-running legacy server or from a restored copy of the old PostgreSQL database. See [Legacy plaintext migration](docs/LEGACY_PLAINTEXT_MIGRATION.md) for the exact schema, export commands and migration procedure. The JSON export contains plaintext secrets; keep it private and remove temporary copies after verification.

## Build and run

From this directory:

    ./gradlew kotlinUpgradeYarnLock
    ./gradlew :composeApp:allTests
    ./gradlew :composeApp:jsBrowserProductionWebpack
    ./gradlew :composeApp:wasmJsBrowserProductionWebpack
    ./gradlew :composeApp:assembleDebug -PfirebaseWebClientId=<web-client-id> -PfirebaseAndroidAppId=<android-app-id>

For Android builds, the same properties can be exported as environment
variables. When adding or changing npm dependencies for JS/Wasm, run
`./gradlew kotlinUpgradeYarnLock` and commit the updated
`kotlin-js-store/yarn.lock`. CI runs this task before the multiplatform test
suite as a safety net. For iOS, use the `iosApp/iosApp.xcodeproj` Xcode scheme
and configure the Firebase plist and OAuth build settings above.

The root Docker Compose configuration builds the browser bundle and serves it
on host port 80. Nginx proxies same-origin `/api/*` requests to `srvback:8080`;
set `FRONTEND_API_URL` only when the browser must call a separate external API
origin. `APP_CHECK_RECAPTCHA_SITE_KEY` is a public site key, not a secret.
For the complete local stack, environment setup, and submodule workflow, see
the root README (`../README.md`).

## Source sets

- `composeApp/src/commonMain`: shared UI, AES-GCM envelope, secure key
  lifecycle, and API client.
- `composeApp/src/androidMain`: Credential Manager, Firebase Auth, Play
  Integrity App Check, Android Keystore key custody, and HTTP transport.
- `composeApp/src/iosMain` and `iosApp/iosApp`: SwiftUI bridge, Google Sign-In,
  Firebase Auth/App Check, NSURLSession transport, and Apple key custody.
- `composeApp/src/jsMain` and `wasmJsMain`: Firebase Auth/App Check and
  browser Fetch transports.
- `composeApp/src/jvmMain`: Desktop OAuth PKCE, OS key custody, and HTTP
  transport; production App Check attestation remains pending.

## Reverse-proxy logging

The Nginx access log uses a minimized format: client IP, timestamp, HTTP
method, normalized path, status, response size and request duration. It uses
`$uri` rather than the raw request line, so query parameters such as vault
key fingerprints are not retained. Referer values, request headers (including
Authorization and Firebase App Check), and request bodies are not logged.
The runtime Docker image validates the Nginx configuration with `nginx -t`.
