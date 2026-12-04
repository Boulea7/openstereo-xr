plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.boulea7.openstereo"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.boulea7.openstereo"
        minSdk = 35
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        // Instrumented tests (WP4) use a dedicated runner that never opens a
        // Spatial window; the class is added with the androidTest sources.
        testInstrumentationRunner = "io.github.boulea7.openstereo.MediaTestRunner"

        ndk { abiFilters.add("arm64-v8a") }
        androidResources { noCompress += listOf("tflite", "webm", "mp4") }
    }

    // Keep native arm64-v8a .so libraries uncompressed and 16 KB ELF page-aligned
    // (Android 16 & PICO Vibe Lab contract).
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            // Vendored kernel logic runs on the JVM against Android stubs;
            // return defaults instead of throwing for unused framework calls.
            isReturnDefaultValues = true
            // Merged manifest/resources on the unit-test classpath (Roborazzi
            // screenshot tests are enabled in WP5).
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)

    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.foundation)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)

    // On-device MiDaS depth runtime (kernel vendored in WP2). Weights are never
    // committed; tools/prepare_model.py stages the pinned file at build time
    // (Gradle wiring lands in WP7). Missing model auto-degrades to quick depth.
    implementation("com.google.ai.edge.litert:litert:1.4.2")
    implementation("com.google.ai.edge.litert:litert-gpu:1.4.2")

    // Controller exposes StateFlow<OpenState>; the core controller itself stays
    // free of Compose/Android View and is unit-tested with deterministic fakes.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")

    testImplementation(libs.junit)

    // Instrumented tests (WP4 migration of the stereo-viewer device suites plus
    // manifest/asset guards). MediaTestRunner never opens a Spatial window.
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(libs.androidx.test.core)
}

// Required by PICO Spatial BOM so upstream Compose UI artifacts do not collide
// with the Spatial UI forks shipped by com.pico.spatial.
configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}
