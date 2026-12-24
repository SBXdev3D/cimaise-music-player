package io.github.sbxdev3d.cimaise.benchmark

import android.Manifest
import android.os.Build
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/** The app under test. It needs music on the phone: with none, the lists are empty and the tests fail. */
val target: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "io.github.sbxdev3d.cimaise"

fun MacrobenchmarkScope.allowMusic() {
    val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    device.executeShellCommand("pm grant $packageName $permission")
}

private fun MacrobenchmarkScope.find(selector: BySelector): UiObject2 =
    checkNotNull(device.wait(Until.findObject(selector), 10_000)) {
        val seen = device.findObjects(By.pkg(packageName)).mapNotNull { runCatching { it.text ?: it.contentDescription }.getOrNull() }
        "Not on screen: $selector. On screen: $seen"
    }

/** Lists are drawn again as they load, and what was found just before is then out of date. */
private fun <T> MacrobenchmarkScope.on(selector: BySelector, action: (UiObject2) -> T): T {
    repeat(4) {
        try {
            return action(find(selector))
        } catch (_: StaleObjectException) {
            device.waitForIdle()
        }
    }
    return action(find(selector))
}

private fun MacrobenchmarkScope.click(selector: BySelector) = on(selector) { it.click() }

/** Waits for the first covers, not only for the first frame. The first heading changes after some listening. */
fun MacrobenchmarkScope.openHome() {
    startActivityAndWait()
    find(By.text(Pattern.compile("Recently added|Favourite albums")))
}

fun MacrobenchmarkScope.openTab(name: String) {
    click(By.text(name))
    device.waitForIdle()
}

fun MacrobenchmarkScope.scrollList() {
    listOf(Direction.DOWN, Direction.DOWN, Direction.DOWN, Direction.UP).forEach { direction ->
        on(By.scrollable(true)) {
            // Away from the edges, where Android takes a swipe for its Back gesture.
            it.setGestureMargin(device.displayWidth / 5)
            it.fling(direction)
        }
        device.waitForIdle()
    }
}

fun MacrobenchmarkScope.playFirstAlbum() {
    openTab("Albums")
    click(By.longClickable(true))
    click(By.text("Play"))
    find(By.desc("Pause"))
}

fun MacrobenchmarkScope.openAndClosePlayer() {
    // The middle of the row, away from its buttons.
    device.waitForIdle()
    val row = on(By.desc("Next track")) { it.visibleCenter.y }
    device.click(device.displayWidth / 2, row)
    click(By.desc("Close player"))
    device.waitForIdle()
}
