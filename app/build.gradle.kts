plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.romeu.mytv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.romeu.mytv"
        minSdk = 21
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        // TV boxes and phones are ARM: leaving out x86 keeps the APK smaller with VLC inside.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        // Personal build: CI fills these from secrets; the public build leaves them empty.
        fun cfg(name: String, default: String = "") =
            "\"" + (System.getenv(name) ?: default).replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        buildConfigField("String", "PRESET_SERVER", cfg("PRESET_SERVER"))
        buildConfigField("String", "PRESET_USER", cfg("PRESET_USER"))
        buildConfigField("String", "PRESET_PASS", cfg("PRESET_PASS"))
        buildConfigField("String", "UPDATE_REPO", cfg("UPDATE_REPO", "romeujdcpereira-coder/MyTV"))
        buildConfigField("String", "UPDATE_TOKEN", cfg("UPDATE_TOKEN"))
    }

    // The signing key never lives in the repo: CI writes it from a GitHub secret.
    val signingPassword = System.getenv("SIGNING_PASSWORD") ?: "android"
    signingConfigs {
        create("mytv") {
            storeFile = file("mytv.keystore")
            storePassword = signingPassword
            keyAlias = "mytv"
            keyPassword = signingPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("mytv")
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
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    val media3 = "1.4.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-cast:$media3")
    implementation("org.videolan.android:libvlc-all:3.6.0")
    implementation("androidx.mediarouter:mediarouter:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
