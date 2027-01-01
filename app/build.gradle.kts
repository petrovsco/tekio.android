
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val appVersion = providers.gradleProperty("tekio.version").get()
val (major, minor, patch) = appVersion.split(".").map { it.toInt() }

// The test build's own key, for who has it: GitHub's secrets and the laptop that
// installs it. The one beside the app is public, so a build signed with that one
// is not let near anybody's passkeys (RFC 0119).
val testKey = providers.environmentVariable("TEKIO_TEST_KEYSTORE").orNull?.let(::file)

android {
    namespace = "fyi.tekio.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "fyi.tekio.app"
        minSdk = 26
        targetSdk = 36
        versionName = appVersion
        versionCode = major * 1_000_000 + minor * 1_000 + patch
    }

    // Test builds are signed with one key, so a new build installs over the last
    // one on the phone instead of asking for an uninstall. Neither key signs
    // anything that goes to the store.
    signingConfigs {
        getByName("debug") {
            val password = if (testKey == null) "android" else providers.environmentVariable("TEKIO_TEST_KEYSTORE_PASSWORD").get()
            storeFile = testKey ?: file("debug.keystore")
            storePassword = password
            keyAlias = if (testKey == null) "androiddebugkey" else "tekio-test"
            keyPassword = password
        }
    }

    buildTypes {
        // Installs beside the app from the store, and talks to staging, which
        // shares its database with production.
        debug {
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            buildConfigField("String", "API_URL", "\"https://stg-api.tekio.fyi/\"")
            buildConfigField("boolean", "STAGING", "true")
            buildConfigField("boolean", "PASSKEYS", "${testKey != null}")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "API_URL", "\"https://api.tekio.fyi/\"")
            buildConfigField("boolean", "STAGING", "false")
            buildConfigField("boolean", "PASSKEYS", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The views a test build shows without an account, and its tests draw.
    sourceSets { getByName("debug").assets.srcDir(rootDir.resolve("fixtures")) }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Every screen the tests draw is written out as a picture.
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                // Where Robolectric gets Android itself from (settings.gradle.kts).
                it.systemProperty("robolectric.dependency.repo.id", "maven-central-mirror")
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                it.maxHeapSize = "2g"
            }
        }
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":api"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.credentials)
    // What answers on a phone older than Android 14.
    implementation(libs.credentials.play)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
}
