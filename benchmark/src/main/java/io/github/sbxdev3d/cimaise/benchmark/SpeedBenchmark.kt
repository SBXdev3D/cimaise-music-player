package io.github.sbxdev3d.cimaise.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compares the app without and with its Baseline Profile. The full display is the first one with music. */
@RunWith(AndroidJUnit4::class)
class SpeedBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun startWithoutProfile() = start(CompilationMode.None())

    @Test
    fun startWithProfile() = start(CompilationMode.Partial())

    @Test
    fun scrollAlbums() = scroll("Albums")

    @Test
    fun scrollBands() = scroll("Bands")

    private fun start(mode: CompilationMode) = rule.measureRepeated(
        packageName = target,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = 10,
        setupBlock = {
            allowMusic()
            pressHome()
        },
    ) { openHome() }

    private fun scroll(tab: String) = rule.measureRepeated(
        packageName = target,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            allowMusic()
            openHome()
            openTab(tab)
        },
    ) { scrollList() }
}
