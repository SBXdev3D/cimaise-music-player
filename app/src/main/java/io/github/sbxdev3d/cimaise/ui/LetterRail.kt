package io.github.sbxdev3d.cimaise.ui

import android.icu.text.AlphabeticIndex
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import java.util.Locale

/** A letter, and the place in the list of the first name that starts with it. */
data class Letter(val label: String, val index: Int)

/** Shorter lists are quicker to scroll by hand. */
private const val LONG_LIST = 40
private const val FEWEST_LETTERS = 4

/** The letters of [names], which are in alphabetical order. Empty when the list is short. */
@Composable
fun rememberLetters(names: List<String>): List<Letter> {
    val locale = LocalConfiguration.current.locales[0]
    return remember(names, locale) {
        if (names.size < LONG_LIST) return@remember emptyList()
        lettersOf(names, locale).takeIf { it.size >= FEWEST_LETTERS }.orEmpty()
    }
}

/** Android knows how each language groups its names: Chinese ones go by their pinyin, for example. */
private fun lettersOf(names: List<String>, locale: Locale): List<Letter> {
    val buckets = AlphabeticIndex<Unit>(locale).addLabels(Locale.ENGLISH).buildImmutableIndex()
    val letters = mutableListOf<Letter>()
    var start = 0
    while (start < names.size) {
        val bucket = buckets.getBucketIndex(names[start])
        val info = buckets.getBucket(bucket)
        val label = if (info.labelType == AlphabeticIndex.Bucket.LabelType.NORMAL) info.label else "#"
        if (letters.none { it.label == label }) letters += Letter(label, start)
        // The names are sorted, so the next letter is found without going through them all.
        var low = start + 1
        var high = names.size
        while (low < high) {
            val middle = (low + high) / 2
            if (buckets.getBucketIndex(names[middle]) > bucket) high = middle else low = middle + 1
        }
        start = low
    }
    return letters
}

/** Letters down the right side. Sliding a finger along them scrolls the list. */
@Composable
fun LetterRail(letters: List<Letter>, scrollTo: suspend (index: Int) -> Unit, modifier: Modifier = Modifier) {
    if (letters.isEmpty()) return
    val current by rememberUpdatedState(letters)
    var held by remember { mutableStateOf<Letter?>(null) }
    LaunchedEffect(held) { held?.let { scrollTo(it.index) } }

    // Screen readers have the search and their own ways to scroll.
    Box(modifier.fillMaxHeight().clearAndSetSemantics { }) {
        held?.let {
            val shape = RoundedCornerShape(8.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(end = 40.dp)
                    .size(72.dp)
                    .background(MaterialTheme.colorScheme.background, shape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
            ) { Text(it.label, style = MaterialTheme.typography.headlineLarge) }
        }
        BoxWithConstraints(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(ScreenMargin)
                .pointerInput(Unit) {
                    fun letterAt(y: Float) =
                        current[(y / size.height * current.size).toInt().coerceIn(current.indices)]
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        held = letterAt(down.position.y)
                        try {
                            verticalDrag(down.id) {
                                held = letterAt(it.position.y)
                                it.consume()
                            }
                        } finally {
                            held = null
                        }
                    }
                },
        ) {
            val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
            // When there is no room for every letter, some are left out, but the finger still finds them.
            val step = (letters.size / (maxHeight / lineHeight).coerceAtLeast(1f)).toInt() + 1
            Column(Modifier.fillMaxHeight()) {
                letters.chunked(step).forEach { group ->
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(group.size.toFloat())
                            .width(ScreenMargin),
                    ) {
                        Text(
                            group.first().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
