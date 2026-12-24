package io.github.sbxdev3d.cimaise.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Records what the app runs in everyday use, so that Android compiles it when the app is installed. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(target, includeInStartupProfile = true) {
        allowMusic()
        openHome()
    }

    @Test
    fun everydayUse() = rule.collect(target) {
        allowMusic()
        openHome()
        openTab("Albums")
        scrollList()
        openTab("Bands")
        scrollList()
        playFirstAlbum()
        openAndClosePlayer()
        openTab("Playlist")
    }
}
