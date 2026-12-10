plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.notchglow"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.notchglow"
        minSdk = 29
        targetSdk = 35
        // Release tags use a monotonic SemVer-derived code; branch CI builds use the workflow run number.
        val releaseVersion = System.getenv("GITHUB_REF_NAME")
            ?.takeIf { it.matches(Regex("^v[0-9]+[.][0-9]+[.][0-9]+$")) }
            ?.removePrefix("v")
        val versionParts = releaseVersion?.split(".")?.mapNotNull { it.toIntOrNull() }
        versionCode = if (versionParts?.size == 3) {
            versionParts[0] * 1_000_000 + versionParts[1] * 1_000 + versionParts[2]
        } else {
            System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        }
        versionName = releaseVersion ?: "1.0.0"
    }

    signingConfigs {
        // A shared test key keeps CI APK signatures stable across builds when the file is committed.
        val sharedKeystore = file("debug.keystore")
        if (sharedKeystore.exists()) {
            getByName("debug") {
                storeFile = sharedKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        create("release") {
            val keystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            } else if (sharedKeystore.exists()) {
                storeFile = sharedKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            } else {
                // Testing fallback only. Never use the debug key for a public release.
                storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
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
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)

    testImplementation("junit:junit:4.13.2")
}
