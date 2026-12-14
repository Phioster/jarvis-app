plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "org.phioster.jarvis"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.phioster.jarvis"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        // Nur arm64: das Zielgeraet ist ein Nothing Phone 3. Alle ABIs im
        // sherpa-onnx-AAR wuerden das APK unnoetig aufblaehen.
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures {
        compose = true
        // fuer BuildConfig.DEBUG: das Gespraechsprotokoll gibt es nur im Debug-Build
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    sourceSets["main"].java.srcDirs("src/main/kotlin")
    sourceSets["test"].java.srcDirs("src/test/kotlin")

    signingConfigs {
        // Fester Debug-Schluessel: GitHub-Runner erzeugen sonst bei jedem
        // Lauf einen neuen, wodurch jedes Update eine andere Signatur haette
        // und die App vor dem Installieren deinstalliert werden muesste —
        // samt hinterlegtem API-Schluessel. Die Datei liegt nicht im Repo;
        // der Bau legt sie aus einem GitHub-Secret ab. Fehlt sie (z. B. in
        // einem Fork), signiert Gradle mit seinem eigenen Debug-Schluessel.
        val fest = rootProject.file("debug.keystore")
        if (fest.exists()) {
            getByName("debug") {
                storeFile = fest
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("debug") }
        release { isMinifyEnabled = false }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Claude: offizielles Anthropic-SDK (Messages-API mit Streaming).
    implementation("com.anthropic:anthropic-java:3.16.0")
    // sherpa-onnx (Piper-Stimme). Kein Maven-Central-Artefakt vorhanden
    // (com.k2fsa.sherpa.onnx ist dort nicht veroeffentlicht) -- der
    // "sherpa-onnx-AAR holen"-Schritt in build.yml laedt das offizielle
    // GitHub-Release-Asset vor diesem Build nach app/libs/.
    implementation(files("libs/sherpa-onnx.aar"))

    testImplementation("org.jetbrains.kotlin:kotlin-test")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
