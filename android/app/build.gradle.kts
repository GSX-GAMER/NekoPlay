plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.nekoplay.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nekoplay.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.4.0-neko"

        val creatorName = (project.findProperty("nekoCreatorName") as String?) ?: "GSX-GAMER"
        val creatorGithub = (project.findProperty("nekoCreatorGithub") as String?) ?: "https://github.com/GSX-GAMER"
        buildConfigField("String", "CREATOR_NAME", "\"$creatorName\"")
        buildConfigField("String", "CREATOR_GITHUB", "\"$creatorGithub\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64", "armeabi-v7a")
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        // Default release & debug flavor keeping Nekoplay's real package ID (`com.nekoplay.app`).
        create("standard") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("String", "OEM_CAPSULE_FLAVOR", "\"standard\"")
        }

        // Personal / local sideload testing flavor for OEM allowlisted live capsules:
        // - Vivo / iQOO Global OriginOS Origin Island: "com.apple.android.music"
        // - OPPO ColorOS Fluid Cloud / Realme UI & OnePlus OxygenOS Live Alerts:
        //   "org.videolan.vlc", "com.apple.android.music", "com.spotify.music",
        //   "com.google.android.apps.youtube.music", or "com.soundcloud.android"
        // Override from CLI with:
        //   .\gradlew.bat assembleOemCapsuleTestDebug -PoemCapsuleAppId=org.videolan.vlc
        create("oemCapsuleTest") {
            dimension = "distribution"
            val testAppId = (project.findProperty("oemCapsuleAppId") as String?)
                ?.takeIf { it.isNotBlank() }
                ?: "com.apple.android.music"
            applicationId = testAppId
            versionNameSuffix = "-oem-capsule"
            buildConfigField("String", "OEM_CAPSULE_FLAVOR", "\"oemCapsuleTest ($testAppId)\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    onVariants(
        selector().withFlavor("distribution" to "standard").withBuildType("debug")
    ) { variant ->
        // Preserves `com.nekoplay.app.debug` for standard debug builds while keeping
        // `oemCapsuleTest` verbatim (no `.debug` suffix) to match OEM allowlists.
        variant.applicationId.set("com.nekoplay.app.debug")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Core & Compose
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    // Material 3 Expressive (1.4.0-alpha15: MotionScheme.expressive() + expressive motion physics, AGP 8.9.2 / API 35 compatible)
    implementation("androidx.compose.material3:material3:1.4.0-alpha15")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.9")

    // Coroutines & Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    // Hilt DI
    implementation("com.google.dagger:hilt-android:2.56.1")
    ksp("com.google.dagger:hilt-compiler:2.56.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Image loading
    implementation("io.coil-kt:coil-compose:2.7.0")

    // DataStore preferences & AndroidX WebKit (X-Requested-With control for Google Sign-In)
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("androidx.webkit:webkit:1.12.1")

    // Media3 (ExoPlayer + HLS + DASH for 24-bit Hi-Res FLAC + MediaSessionService + OkHttp DataSource)
    val media3Version = "1.6.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")

    // Networking for ExoPlayer HTTP headers & optional local Discord companion bridge
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // UniFFI Kotlin bindings native runtime (JNA AAR bundles libjnidispatch.so per ABI)
    implementation("net.java.dev.jna:jna:5.15.0@aar")

    // Testing & Debug
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
}
