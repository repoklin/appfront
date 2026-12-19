# Kripta frontend

This submodule contains the Compose Multiplatform client. The root repository
includes it as the appfront Git submodule; changes here must be merged in this
repository before the root submodule pointer is updated.

## Authentication

The JavaScript browser target signs in through Firebase Authentication with
the Google provider, then sends the Firebase ID token to srvback at
POST /api/auth/firebase.

The Android target uses Google Credential Manager and Firebase Authentication.
Set these build properties before running Android builds:

- FIREBASE_WEB_CLIENT_ID: the OAuth 2.0 Web application client ID used as
  the Credential Manager server client ID.
- FIREBASE_ANDROID_APP_ID: the Android App ID from the Firebase Console.

They can be provided as environment variables or Gradle properties
(-PfirebaseWebClientId=... and -PfirebaseAndroidAppId=...). Do not commit
private service-account credentials or signing secrets. Enable Google as a
provider in Firebase Authentication and register the Android app's SHA-1 and
SHA-256 certificate fingerprints in Firebase Console.

The iOS target still requires the GoogleSignIn and FirebaseAuth Swift Package
Manager dependencies to be added to its host Xcode application. Desktop still
requires a registered installed-app OAuth client and loopback PKCE flow. The
Kotlin/Wasm target still needs its Firebase JavaScript interop adapter. These
targets intentionally fail closed rather than pretending authentication works.

## Encrypted vault and device key custody

The client encrypts vault entry fields with AES-256-GCM before sending any
create/update request. The authenticated associated data binds the payload to
the Firebase UID, schema version, and client-generated entry ID. The server
stores only the encrypted envelope and generic outer metadata.

A random 256-bit vault data key is protected locally using KSafe:

- Android: Android Keystore.
- iOS: Apple Keychain / Secure Enclave where available.
- Desktop: the operating system secret store.
- JavaScript and Wasm browsers: a non-extractable WebCrypto key scoped to the
  browser origin.

The key is not a login password. Google/Firebase is the only authentication
mechanism. The app does not silently generate a replacement key if encrypted
remote records already exist and the device key is missing; those accounts
must complete trusted-device recovery before the data can be opened. Trusted
device pairing/recovery and explicit migration of legacy plaintext records
are still tracked work and must be completed before production release.

WebCrypto performs asynchronous decryption, so the web startup path waits for
KSafe's encrypted cache hydration before reading the local key.

## Build and run

From this directory, run:

    ./gradlew :composeApp:allTests
    ./gradlew :composeApp:jsBrowserProductionWebpack
    ./gradlew :composeApp:assembleDebug -PfirebaseWebClientId=<web-client-id> -PfirebaseAndroidAppId=<android-app-id>

For Android builds, the equivalent environment variables
FIREBASE_WEB_CLIENT_ID and FIREBASE_ANDROID_APP_ID can be exported instead.
The root Docker Compose configuration builds the browser bundle and serves it
on host port 80. For the complete local stack, environment setup, and
submodule workflow, see the root README (../README.md).

## Source sets

- composeApp/src/commonMain: shared UI, AES-GCM envelope, key lifecycle,
  and API client.
- composeApp/src/jsMain: browser Firebase/Google authentication.
- composeApp/src/androidMain: Android Credential Manager, Firebase Auth,
  and Android Keystore-backed key storage.
- composeApp/src/iosMain, jvmMain, and webMain: platform key storage
  and platform-specific authentication/entry points.
