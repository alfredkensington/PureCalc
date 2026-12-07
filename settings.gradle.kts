pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Robolectric's runtime jars are ~200 MB each; fetch them from Google's mirror of Maven
        // Central, which copes better with large downloads than repo.maven.apache.org.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content { includeGroup("org.robolectric") }
        }
        mavenCentral()
    }
}

rootProject.name = "PureCalc"

include(":core")

// The Android app needs an Android SDK. The pure-Kotlin :core module (maths engine,
// editor, parser) builds and tests on any JVM, so CI and SDK-less machines still work.
val localProps = java.util.Properties().apply {
    val f = file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasAndroidSdk = localProps.getProperty("sdk.dir") != null ||
    System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null
if (hasAndroidSdk) {
    include(":app")
} else {
    logger.lifecycle("PureCalc: no Android SDK found (sdk.dir / ANDROID_HOME) - building :core only.")
}
