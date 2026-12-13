plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}
android {
    namespace = "hu.fokusz"
    compileSdk = 35
    defaultConfig { applicationId = "hu.fokusz"; minSdk = 26; targetSdk = 35; versionCode = 32; versionName = "3.10.0" }
    buildFeatures { compose = true }
    // Állandó aláírás: a kulcsfájl a CI FOKUSZ_KEYSTORE_B64 titkából jön (a jelszó opcionálisan
    // a FOKUSZ_KEYSTORE_PASSWORD titokból). Nélküle a kiadási APK is a hibakereső kulccsal
    // készül, ami minden fordítógépen más, ezért akkor a frissítéshez újratelepítés kell.
    val releaseStore = System.getenv("FOKUSZ_KEYSTORE_FILE")?.takeIf { it.isNotBlank() && file(it).exists() }
    val releasePassword = System.getenv("FOKUSZ_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
    val stableSigning = releaseStore != null && releasePassword != null
    signingConfigs {
        create("fokusz") {
            if (stableSigning) {
                storeFile = file(releaseStore!!)
                storeType = "pkcs12"
                storePassword = releasePassword
                keyAlias = "fokusz"
                keyPassword = releasePassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (stableSigning) "fokusz" else "debug")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    // A nagy, helyi ML Kit modellhez tartozó natív könyvtárakat tömörítve
    // csomagoljuk, hogy mobilon/tableten kisebb legyen az APK.
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation(platform("com.google.firebase:firebase-bom:34.4.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-nearby:19.3.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.zxing:core:3.5.4")
    testImplementation("junit:junit:4.13.2")
    // Az Android org.json csak csonk a JVM-teszteknél; a valódi könyvtár kell a JSON-feldolgozás teszteléséhez.
    testImplementation("org.json:json:20240303")
}
