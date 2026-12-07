plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val robolectricRuntime: Configuration by configurations.creating
val robolectricRuntimeDir = layout.buildDirectory.dir("robolectric-runtime")
val copyRobolectricRuntime = tasks.register<Copy>("copyRobolectricRuntime") {
    from(robolectricRuntime)
    into(robolectricRuntimeDir)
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("purecalc.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
            // Robolectric's Android runtime is resolved by Gradle (cached, retried) rather than
            // downloaded by Robolectric itself at test time.
            it.dependsOn(copyRobolectricRuntime)
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", robolectricRuntimeDir.get().asFile.absolutePath)
        }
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

    // Screenshot tests: Robolectric renders the real activities with native graphics on the JVM.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    robolectricRuntime("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7") { isTransitive = false }
}
