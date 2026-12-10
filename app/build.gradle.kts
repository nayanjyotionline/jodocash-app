plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing comes from environment variables (set by the GitHub build
// from repository secrets). Without them, only the test (debug) APK is built.
val keystoreFile: String? = System.getenv("ANDROID_KEYSTORE_FILE")
val runNumber: Int = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 0

android {
    namespace = "com.jodocash.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jodocash.app"   // same as app 1.x, so 2.0 installs as an update
        minSdk = 26
        targetSdk = 35
        versionCode = 200 + runNumber           // always higher than any 1.x build
        versionName = "2.0.$runNumber"
        // The website the app shows.
        buildConfigField("String", "BASE_URL", "\"https://jodocash.com/\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        // Lint warnings must never stop a build of the app.
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.webkit:webkit:1.12.1")
}
