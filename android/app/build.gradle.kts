plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.lebapppsy.habitcheck"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.lebapppsy.habitcheck"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The signing key is never in this repository. Every version must be signed
    // with the same one, or phones refuse to update the installed app.
    val keyFile = System.getenv("HABITCHECK_KEYSTORE")
    if (keyFile != null) signingConfigs.create("release") {
        storeFile = file(keyFile)
        storePassword = System.getenv("HABITCHECK_KEYSTORE_PASSWORD")
        keyAlias = "habitcheck"
        keyPassword = System.getenv("HABITCHECK_KEYSTORE_PASSWORD")
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// The app shows the same page as the website, bundled so that it opens offline.
val bundlePage = tasks.register<Sync>("bundlePage") {
    from(rootDir.parentFile) { include("index.html", "manifest.webmanifest", "fonts/*.woff2", "icons/*.png") }
    into(layout.buildDirectory.dir("page/web"))
}
android.sourceSets["main"].assets.srcDir(files(layout.buildDirectory.dir("page")).builtBy(bundlePage))
tasks.matching { it.name.contains("Assets") || it.name.contains("lint", ignoreCase = true) }.configureEach { dependsOn(bundlePage) }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("junit:junit:4.13.2")
}
