package com.example.gallerypoc.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Generates the Phase 1 Baseline Profile for app startup and timeline scrolling. */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true,
    ) {
        startActivityAndWait()
        device.wait(
            Until.hasObject(By.res(TIMELINE_GRID_RESOURCE_ID)),
            TIMELINE_TIMEOUT_MS,
        )
        device.waitForIdle()
    }

    @Test
    fun timelineScroll() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = false,
    ) {
        startActivityAndWait()
        val grid = device.wait(
            Until.findObject(By.res(TIMELINE_GRID_RESOURCE_ID)),
            TIMELINE_TIMEOUT_MS,
        )
        if (grid != null) {
            grid.setGestureMargin(device.displayWidth / 5)
            grid.fling(Direction.DOWN)
            grid.fling(Direction.DOWN)
            grid.fling(Direction.DOWN)
            grid.fling(Direction.UP)
        } else {
            device.swipe(
                device.displayWidth / 2,
                device.displayHeight * 3 / 4,
                device.displayWidth / 2,
                device.displayHeight / 4,
                16,
            )
        }
        device.waitForIdle()
    }
}
