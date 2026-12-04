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
    // WP7: the pinned MiDaS weights are staged by tools/prepare_model.py into
    // app/build/generated/depth-assets (never committed; *.tflite is gitignored)
    // and merged as assets. When the model is missing the script fetches and
    // verifies it; the app auto-degrades to quick depth at runtime.
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/depth-assets"))
    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            // Vendored kernel logic runs on the JVM against Android stubs;
            // return defaults instead of throwing for unused framework calls.
            isReturnDefaultValues = true
            // Merged manifest/resources on the unit-test classpath (Roborazzi
            // screenshot tests render the real Compose tree under Robolectric).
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

    // JVM Compose screenshot pipeline for the real W1/W2 window content
    // (app/src/test/kotlin/.../screenshot/). Roborazzi hosts the real Compose
    // tree in a Robolectric Activity and writes PNGs; nothing is packaged.
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)

    // Instrumented tests (WP4 migration of the stereo-viewer device suites plus
    // manifest/asset guards). MediaTestRunner never opens a Spatial window.
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(libs.androidx.test.core)
}

// WP7 MiDaS build gate: stage + SHA-256 verify the pinned model before the
// Android preBuild. With the model already staged and verified the Python
// script is a fast no-op; weights themselves are never committed.
val prepareDepthModel by tasks.registering(Exec::class) {
    group = "build setup"
    description = "Stage and verify the pinned MiDaS Small FP16 model into app/build/generated/depth-assets."
    workingDir(rootProject.projectDir)
    commandLine(listOf("python3", "tools/prepare_model.py") + if (gradle.startParameter.isOffline) listOf("--offline") else emptyList<String>())
}
val prepareZipDepth by tasks.registering(Exec::class) {
    group = "build setup"
    description = "Export or verify the pinned ZipDepth Base LiteRT asset."
    workingDir(rootProject.projectDir)
    commandLine(listOf("python3", "tools/prepare_zipdepth.py") + if (gradle.startParameter.isOffline) listOf("--offline") else emptyList<String>())
}
tasks.named("preBuild").configure { dependsOn(prepareDepthModel, prepareZipDepth) }

// Directory the screenshot tests write real-w1/w2-*.png into. The
// recordStoreScreens task points it at store/screens (committed store assets);
// plain testDebugUnitTest runs keep the default under app/build/store-screens so
// the normal unit-test task never mutates tracked store images.
val storeScreensDir: String =
    (project.findProperty("storeScreensDir")?.toString()
        ?: layout.buildDirectory.dir("store-screens").get().asFile.absolutePath)

tasks.withType<Test>().configureEach {
    // Robolectric's interceptors reflect on JDK internals (FileDescriptor etc.)
    // when running on JDK 21; open the modules they touch.
    jvmArgs(
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
        "--add-opens=java.base/java.util=ALL-UNNAMED",
    )
    // Roborazzi only rasterizes when record mode is on; without the Roborazzi
    // Gradle plugin these properties are not set and captureRoboImage() silently
    // no-ops. The screenshot tests always capture (their assertions fail if no
    // PNG is produced).
    systemProperty("roborazzi.test.record", "true")
    if (name == "testDebugUnitTest") {
        systemProperty("store.screens.dir", storeScreensDir)
    }
}

// Convenience entry point: render only the Roborazzi screenshot tests and write
// the PNGs straight into store/screens/. Usage:
//   JAVA_HOME=... ANDROID_HOME=... ./gradlew --offline :app:recordStoreScreens
tasks.register<Test>("recordStoreScreens") {
    group = "store"
    description = "Render the real W1 library / W2 player Compose frames on the JVM into store/screens/real-*.png."
    val unitTest = tasks.named("testDebugUnitTest").get() as Test
    testClassesDirs = unitTest.testClassesDirs
    classpath = unitTest.classpath
    workingDir = project.projectDir
    useJUnit()
    filter {
        includeTestsMatching("io.github.boulea7.openstereo.screenshot.*")
    }
    systemProperty("store.screens.dir", rootProject.file("store/screens").absolutePath)
    jvmArgs("-Xmx2048m", "-Dfile.encoding=UTF-8")
    testLogging {
        events(org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED)
        showStandardStreams = true
    }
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
