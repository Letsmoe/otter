plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.apollo)
}

// Shared by the phone app (:app) and the TV app (:tv): the GraphQL client, the embedded backend
// with its plugin bundles, profiles and the stores that follow the backend. No screens.
android {
    namespace = "com.letsmoe.otter.core"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        // Not 47832 (Capacitor app): both may run at once.
        buildConfigField("int", "BACKEND_PORT", "47833")
        // Stream-only port on the Wi-Fi interface, read by Chromecasts.
        buildConfigField("int", "BACKEND_LAN_PORT", "47834")
        // Loopback only: the phone's encoder that draws captions and hints into the TV's picture.
        buildConfigField("int", "OVERLAY_PORT", "47835")
        // Set when building for the TV emulator: the "ip:port" of the computer that forwards to its LAN port.
        buildConfigField("String", "PAIRING_ADDRESS", "\"${providers.environmentVariable("OTTER_PAIRING_ADDRESS").orElse("").get()}\"")
        // The CI run that built this APK, 0 for local builds; the updater compares it with the build number in APK names.
        buildConfigField("int", "BUILD_NUMBER", providers.environmentVariable("OTTER_BUILD_NUMBER").orElse("0").get())
        buildConfigField("String", "VERSION_NAME", "\"${providers.environmentVariable("OTTER_VERSION_NAME").orElse("0.0.0").get()}\"")
        // "release" or "nightly": the update channel this APK was published on (CI sets it).
        buildConfigField("String", "UPDATE_CHANNEL", "\"${providers.environmentVariable("OTTER_UPDATE_CHANNEL").orElse("release").get()}\"")
        // GitHub's API for the repository whose releases the updater installs; a test build can point it at a local server.
        val updateApi = providers.environmentVariable("OTTER_UPDATE_API").orElse("https://api.github.com/repos/Letsmoe/otter")
        buildConfigField("String", "UPDATE_API", "\"${updateApi.get()}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Profile avatars are shared with the Capacitor app (static/avatars/*.webp → assets/avatars).
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addStaticSourceDirectory("../../mobile/static")
    }
}

apollo {
    service("otter") {
        packageName.set("com.letsmoe.otter.graphql")
        schemaFiles.from(file("../../backend/internal/api/graphql/schema/otter.graphql"))
    }
}

dependencies {
    api(libs.apollo.runtime)
    api(libs.posthog.android)
    api(libs.androidx.core)
    api(libs.coroutines.android)
    // Shared view models keep Compose state (mutableStateOf); no composables live here.
    api(platform(libs.compose.bom))
    api(libs.compose.runtime)
    api(libs.lifecycle.viewmodel)
    // The player's shared parts: stream picking, media items, tracks, captions, audio processors.
    api(libs.media3.exoplayer)
    api(libs.media3.exoplayer.hls)
    api(libs.media3.ui)
    // Trailers: YouTube keys resolved to stream URLs (TrailerStreamResolver).
    implementation(libs.newpipe.extractor)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    testImplementation(libs.junit)
}
