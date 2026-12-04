package io.github.boulea7.openstereo

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/**
 * Instrumented test runner for the OpenStereo device suites (WP4 migration).
 *
 * It keeps the PICO Spatial window registration out of the decoder-only test
 * process: the custom Application is the plain [Application] (the production
 * `OpenApplication` would call `launch(...)` and register Spatial windows).
 *
 * Run on a Space Pro / emulator with:
 *   adb shell am instrument -w io.github.boulea7.openstereo.test/ \
 *     io.github.boulea7.openstereo.MediaTestRunner
 */
class MediaTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, Application::class.java.name, context)
}
