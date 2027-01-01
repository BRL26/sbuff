plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.brl.sbuff"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.brl.sbuff"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "1.0.3"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            // proot and its loader are executed from nativeLibraryDir, so they must be
            // extracted to disk at install time instead of staying compressed in the APK.
            useLegacyPackaging = true
            keepDebugSymbols += "**/libproot.so"
            keepDebugSymbols += "**/libproot-loader.so"
        }
    }

    androidResources {
        noCompress += "tgz"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
