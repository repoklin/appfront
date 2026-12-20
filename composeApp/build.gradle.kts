import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_11) } }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework { baseName = "ComposeApp"; isStatic = true }
    }
    jvm()
    js { browser(); binaries.executable() }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser(); binaries.executable() }

    sourceSets {
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-core:3.6.3")
            implementation("io.ktor:ktor-client-darwin:3.6.3")
        }
        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
            implementation("androidx.credentials:credentials:1.5.0")
            implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
            implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
            implementation("com.google.firebase:firebase-auth:25.0.0")
            implementation("com.google.firebase:firebase-appcheck-playintegrity:20.1.1")
            implementation("com.google.firebase:firebase-appcheck-debug:20.1.1")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.ksafe)
            implementation("io.github.vinceglb:filekit-dialogs-compose:0.13.0")
            implementation("dev.whyoleg.cryptography:cryptography-random:0.6.0")
            implementation("dev.whyoleg.cryptography:cryptography-core:0.6.0")
            implementation("dev.whyoleg.cryptography:cryptography-provider-optimal:0.6.0")
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
        }
        jsMain.dependencies { implementation(npm("firebase", "12.6.0")) }
        wasmJsMain.dependencies { implementation(npm("firebase", "12.6.0")) }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

val firebaseWebClientId = providers.gradleProperty("firebaseWebClientId")
    .orElse(providers.environmentVariable("FIREBASE_WEB_CLIENT_ID"))
    .getOrElse("")
val firebaseAndroidAppId = providers.gradleProperty("firebaseAndroidAppId")
    .orElse(providers.environmentVariable("FIREBASE_ANDROID_APP_ID"))
    .getOrElse("")
val kriptaApiBaseUrl = providers.gradleProperty("kriptaApiBaseUrl")
    .orElse(providers.environmentVariable("KRIPTA_API_BASE_URL"))
    .getOrElse("")

android {
    namespace = "org.repoklin.appfront"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "org.repoklin.appfront"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "FIREBASE_WEB_CLIENT_ID", "\"$firebaseWebClientId\"")
        buildConfigField("String", "FIREBASE_ANDROID_APP_ID", "\"$firebaseAndroidAppId\"")
        buildConfigField("String", "KRIPTA_API_BASE_URL", "\"$kriptaApiBaseUrl\"")
    }
    buildFeatures { buildConfig = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
    buildTypes { getByName("release") { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies { debugImplementation(compose.uiTooling) }

compose.desktop {
    application {
        mainClass = "org.repoklin.appfront.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "org.repoklin.appfront"
            packageVersion = "1.0.0"
            modules("jdk.unsupported", "java.management")
        }
    }
}
