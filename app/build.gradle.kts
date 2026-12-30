
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val appVersion = providers.gradleProperty("tekio.version").get()
val (major, minor, patch) = appVersion.split(".").map { it.toInt() }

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

    // Test builds are signed with one debug key kept beside the app, so a new
    // build installs over the last one on the phone instead of asking for an
    // uninstall. It signs nothing that goes to the store.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        // Installs beside the app from the store, and talks to staging, which
        // shares its database with production.
        debug {
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            buildConfigField("String", "API_URL", "\"https://stg-api.tekio.fyi/\"")
            buildConfigField("String", "WEB_URL", "\"https://stg-app.tekio.fyi/\"")
            buildConfigField("boolean", "STAGING", "true")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "API_URL", "\"https://api.tekio.fyi/\"")
            buildConfigField("String", "WEB_URL", "\"https://app.tekio.fyi/\"")
            buildConfigField("boolean", "STAGING", "false")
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
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
}
