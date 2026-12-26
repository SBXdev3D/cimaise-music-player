package io.github.sbxdev3d.cimaise.ui

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map

private const val BOOK_MIN_WIDTH_DP = 640f
private const val BOOK_MIN_HEIGHT_DP = 480f

/** Room for two pages side by side. A phone turned on its side is wide enough, but not tall enough. */
fun isBook(widthDp: Float, heightDp: Float) = widthDp >= BOOK_MIN_WIDTH_DP && heightDp >= BOOK_MIN_HEIGHT_DP

/** The part of the window, in pixels, on each side of a fold. [gap] is hidden by the hinge of some phones. */
data class Halves(val first: Int, val gap: Int) {
    companion object {
        /** Folds that are not near the middle, as when the app shares the screen, are ignored. */
        fun of(size: Int, foldStart: Int?, foldEnd: Int?, mirrored: Boolean = false): Halves {
            val middle = Halves(size / 2, 0)
            if (foldStart == null || foldEnd == null) return middle
            val first = if (mirrored) size - foldEnd else foldStart
            val second = size - first - (foldEnd - foldStart)
            return if (minOf(first, second) < size / 3) middle else Halves(first, foldEnd - foldStart)
        }
    }
}

/**
 * How the app shares out its window. [pages] is set when the phone is open like a book, [table] when it stands
 * half open on a table, with the fold across the window. Both can be.
 */
data class Posture(val pages: Halves?, val table: Halves?)

/** For a window with room for [size] pixels. */
@Composable
fun rememberPosture(size: IntSize): Posture {
    val activity = LocalActivity.current
    val fold by remember(activity) { activity?.folds() ?: emptyFlow() }.collectAsStateWithLifecycle(null)
    val density = LocalDensity.current.density
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(fold, size, density, mirrored) {
        val beside = fold?.takeIf { it.orientation == FoldingFeature.Orientation.VERTICAL }?.bounds
        val across = fold?.takeIf {
            it.orientation == FoldingFeature.Orientation.HORIZONTAL && it.state == FoldingFeature.State.HALF_OPENED
        }?.bounds
        Posture(
            pages = if (isBook(size.width / density, size.height / density)) {
                Halves.of(size.width, beside?.left, beside?.right, mirrored)
            } else {
                null
            },
            table = across?.let { Halves.of(size.height, it.top, it.bottom) },
        )
    }
}

private fun Activity.folds(): Flow<FoldingFeature?> =
    WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this)
        .map { info -> info.displayFeatures.firstNotNullOfOrNull { it as? FoldingFeature } }
        .distinctUntilChanged()
