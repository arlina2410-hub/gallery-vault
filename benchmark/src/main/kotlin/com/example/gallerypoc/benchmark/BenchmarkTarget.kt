package com.example.gallerypoc.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/** Package under test; must match `applicationId` in app/build.gradle.kts. */
const val TARGET_PACKAGE: String = "com.example.gallerypoc"

/** Matches `TIMELINE_GRID_TEST_TAG` exposed by LibraryScreen semantics. */
const val TIMELINE_GRID_RESOURCE_ID: String = "timeline_grid"

/** Scrolls the timeline grid a few viewports; the synchronous wait keeps frame sampling aligned. */
internal fun MacrobenchmarkScope.scrollTimeline() {
    val grid: UiObject2? = device.wait(
        Until.findObject(By.res(TIMELINE_GRID_RESOURCE_ID)),
        TIMELINE_TIMEOUT_MS,
    )
    if (grid == null) {
        // Fall back to a vertical swipe on the screen when the Compose tag is not exposed.
        device.swipe(
            device.displayWidth / 2,
            device.displayHeight * 3 / 4,
            device.displayWidth / 2,
            device.displayHeight / 4,
            16,
        )
        device.waitForIdle()
        return
    }
    grid.setGestureMargin(device.displayWidth / 5)
    grid.fling(Direction.DOWN)
    grid.fling(Direction.DOWN)
    grid.fling(Direction.DOWN)
    grid.fling(Direction.UP)
    device.waitForIdle()
}

const val TIMELINE_TIMEOUT_MS: Long = 10_000L
