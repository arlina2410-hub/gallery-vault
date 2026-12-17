package com.example.gallerypoc.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold start measured through `reportFullyDrawn` (LibraryScreen calls it after the first
 * timeline content frame). Target: `timeToFullDisplayMs` (first thumbnail/content) < 500 ms
 * on a release (benchmark) build with a warm index on the physical phone.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun coldStartupToFirstContent() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.COLD,
        iterations = 10,
        setupBlock = {
            pressHome()
        },
        measureBlock = {
            startActivityAndWait()
            waitForTimelineOrTimeout()
        },
    )

    private fun MacrobenchmarkScope.waitForTimelineOrTimeout() {
        device.wait(
            Until.hasObject(By.res(TIMELINE_GRID_RESOURCE_ID)),
            TIMELINE_TIMEOUT_MS,
        )
        device.waitForIdle()
    }
}
