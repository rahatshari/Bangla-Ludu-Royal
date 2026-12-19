plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

fun computeVersionCodeFromName(verName: String, fallback: Int = 20802): Int {
    val parts = verName.trim().removePrefix("v").removePrefix("V")
        .split('.', '-', '_')
        .mapNotNull { it.toIntOrNull() }
    if (parts.isEmpty()) return fallback
    val major = parts.getOrElse(0) { 2 }
    val minor = parts.getOrElse(1) { 4 }
    val patch = parts.getOrElse(2) { 1 }
    return (major * 10_000 + minor * 100 + patch).coerceAtLeast(fallback)
}

val rawReleaseTag = (project.findProperty("releaseTag") as? String)?.trim().orEmpty()
val resolvedVersionName = rawReleaseTag.removePrefix("v").removePrefix("V").ifBlank { "2.8.2" }
val resolvedVersionCode = computeVersionCodeFromName(resolvedVersionName, fallback = 20802)

android {
    namespace = "com.ludu.game"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ludu.game"
        minSdk = 24
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        // Lock BOTH debug and release builds to the same permanent project keystore so local builds,
        // GitHub Actions CI builds, and In-App Auto-Updates NEVER hit Android signature conflicts!
        val fixedKeystore = file(System.getenv("RELEASE_STORE_FILE") ?: "keystore/ludu-royal-signing.keystore")
        val fixedStorePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: "android"
        val fixedKeyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "androiddebugkey"
        val fixedKeyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: "android"

        getByName("debug") {
            storeFile = fixedKeystore
            storePassword = fixedStorePassword
            keyAlias = fixedKeyAlias
            keyPassword = fixedKeyPassword
        }
        create("release") {
            storeFile = fixedKeystore
            storePassword = fixedStorePassword
            keyAlias = fixedKeyAlias
            keyPassword = fixedKeyPassword
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    androidResources {
        generateLocaleConfig = false
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,*.SF,*.DSA,*.RSA,versions/9/OSGI-INF/MANIFEST.MF}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Peer-reviewed RFC 8236 J-PAKE (Password-Authenticated Key Exchange) eliminating offline PIN attacks
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    // Agora Voice-only SDK for crystal-clear real-time voice chat with friends
    implementation("io.agora.rtc:voice-sdk:4.4.1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
