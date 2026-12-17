# Kripta frontend

This submodule contains the Compose Multiplatform client. The root repository
includes it as the `appfront` Git submodule; changes here must be committed and
merged in the frontend repository before updating the root submodule pointer.

## Google sign-in

The browser client signs in through Firebase Authentication with the Google
provider, then exchanges the Firebase ID token with `srvback` at
`POST /api/auth/firebase`. Enable Google as a sign-in provider in Firebase
Console and authorize `localhost` (plus any deployed web hostname).

The web build reads its public Firebase client configuration from
`FirebaseConfig.kt`. API keys in browser code identify the Firebase project;
restrict them by allowed APIs and web referrers in Google Cloud Console.

Google sign-in is currently implemented for the Kotlin/JS browser target.
Android, iOS, desktop, and Kotlin/Wasm builds keep the shared UI compilable but
report that this sign-in adapter is web-only.

## Build and run

From this directory:

```sh
./gradlew :composeApp:jvmTest
./gradlew :composeApp:jsBrowserProductionWebpack
./gradlew :composeApp:assembleDebug
```

The root Docker Compose configuration builds the browser bundle and serves it
on host port 80. For the complete local stack, environment setup, and
submodule workflow, see the root [`README.md`](../README.md).

## Source sets

- `composeApp/src/commonMain`: shared UI, data models, and API client.
- `composeApp/src/jsMain`: browser Firebase/Google authentication and HTTP.
- `composeApp/src/androidMain`, `iosMain`, `jvmMain`, and `wasmJsMain`:
  platform-specific entry points and adapters.
