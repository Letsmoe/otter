plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The Android TV app: its own APK with D-pad screens, sharing :core with the phone app.
android {
    namespace = "com.letsmoe.otter.tv"
    compileSdk = 37

    defaultConfig {
        // Separate from the phone app (com.letsmoe.otter), so both can be sideloaded independently.
        applicationId = "com.letsmoe.otter.tv"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.environmentVariable("OTTER_VERSION_CODE").orElse("1").get().toInt()
        versionName = providers.environmentVariable("OTTER_VERSION_NAME").orElse("0.0.0").get()
    }

    // CI signs with the phone app's fixed key, so released APKs install over each other; local builds keep the debug key.
    val releaseKeystore = providers.environmentVariable("OTTER_KEYSTORE_FILE").orNull
    if (releaseKeystore != null) {
        signingConfigs {
            create("otter") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("OTTER_KEYSTORE_PASSWORD").get()
                keyAlias = "otter"
                keyPassword = providers.environmentVariable("OTTER_KEYSTORE_PASSWORD").get()
            }
        }
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("otter")
            }
            // armeabi-v7a is for Fire TV sticks, which only run 32-bit apps; the x86 backends are for emulators.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    // libotter.so is the Go backend executable, not a library: it must be
    // extracted to nativeLibraryDir to be runnable.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.phosphor.icons)
    implementation(libs.media3.ui)
    // Card previews: the trailer in a TextureView, so it clips to the card's rounded corners.
    implementation(libs.media3.ui.compose)
    // The QR code that pairs a phone.
    implementation(libs.zxing.core)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
