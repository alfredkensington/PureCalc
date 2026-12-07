plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.purecalc"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.purecalc"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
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

    // Keep the Algebrite bundle uncompressed so the WebView can stream it straight from the APK.
    androidResources {
        noCompress.add("js")
    }
}

dependencies {
    // Framework-only UI: no AndroidX, so the APK stays small and has no third-party runtime code
    // beyond Algebrite.
    implementation(project(":core"))
}
