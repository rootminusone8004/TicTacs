import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The newest CHANGELOG.md entry sets the version, unless CI passes one with -PversionName.
val appVersionName: String = providers.gradleProperty("versionName").orNull
    ?: providers.fileContents(rootProject.layout.projectDirectory.file("CHANGELOG.md")).asText.orNull
        ?.let { Regex("""##\s*\[(\d+\.\d+\.\d+)]""").find(it)?.groupValues?.get(1) }
    ?: error("No version found: CHANGELOG.md needs an entry like '## [1.0.0]'")

// 1.2.3 becomes 10203.
val appVersionCode: Int = providers.gradleProperty("versionCode").orNull?.toInt()
    ?: appVersionName.split('.').map(String::toInt).let { (major, minor, patch) ->
        major * 10000 + minor * 100 + patch
    }

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun signingValue(property: String, variable: String): String? =
    keystoreProperties.getProperty(property) ?: System.getenv(variable)?.takeIf(String::isNotEmpty)

android {
    namespace = "com.rootminusone8004.tictacs"
    buildToolsVersion = "37.0.0"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    dependenciesInfo {
        // Same as Bazarnote: no dependency metadata in the APK or bundle.
        includeInApk = false
        includeInBundle = false
    }

    defaultConfig {
        applicationId = "com.rootminusone8004.tictacs"
        minSdk = 24
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        create("release") {
            val keystore = file(keystoreProperties.getProperty("storeFile") ?: "release.jks")
            val password = signingValue("storePassword", "KEYSTORE_PASSWORD")
            if (keystore.exists() && password != null) {
                storeFile = keystore
                storePassword = password
                keyAlias = signingValue("keyAlias", "KEY_ALIAS") ?: "key0"
                keyPassword = signingValue("keyPassword", "KEY_PASSWORD") ?: password
            }
        }
    }

    buildTypes {
        release {
            // Without a keystore the APK gets the debug key: fine for testing, not for publishing.
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
                ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Tests run in their own JVM; keep it small and single (6 GB build limit).
                it.maxHeapSize = "1g"
                it.maxParallelForks = 1
            }
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    // Online play: a WebSocket to the relay
    implementation(libs.okhttp)

    // QR codes: drawing an invite, and scanning a friend's
    implementation(libs.zxing.core)
    implementation(libs.zxing.embedded)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // Real org.json for plain unit tests (android.jar only has stubs).
    testImplementation(libs.org.json)
    // Runs the Compose UI tests on the JVM, without an emulator.
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
