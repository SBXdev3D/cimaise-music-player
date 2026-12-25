package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.EQ_BANDS
import io.github.sbxdev3d.cimaise.data.EQ_MAX_DB
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Every move is heard at once. */
@Composable
fun EqualiserScreen(gains: List<Int>, onGains: (List<Int>) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        ScreenHeader(stringResource(R.string.equaliser), onBack) {
            if (gains.any { it != 0 }) {
                TextAction(
                    R.drawable.ic_undo,
                    stringResource(R.string.reset),
                    { onGains(gains.map { 0 }) },
                    Modifier.padding(end = 12.dp),
                )
            }
        }
        EQ_BANDS.forEachIndexed { index, hertz ->
            val name = frequency(hertz)
            val level = decibels(gains[index])
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ScreenMargin, end = ScreenMargin, top = 20.dp)
                    // The slider says both.
                    .clearAndSetSemantics { },
            ) {
                OneLine(name)
                SmallLine(level)
            }
            LineSlider(
                gains[index].toFloat(),
                -EQ_MAX_DB.toFloat()..EQ_MAX_DB.toFloat(),
                name,
                level,
                onChange = { value ->
                    val db = value.roundToInt()
                    if (db != gains[index]) onGains(gains.mapIndexed { i, old -> if (i == index) db else old })
                },
                steps = 2 * EQ_MAX_DB - 1,
            )
        }
    }
}

@Composable
private fun frequency(hertz: Int): String {
    val number = NumberFormat.getInstance(LocalConfiguration.current.locales[0])
    return if (hertz < 1000) {
        stringResource(R.string.hertz, number.format(hertz))
    } else {
        stringResource(R.string.kilohertz, number.format(hertz / 1000f))
    }
}

@Composable
private fun decibels(db: Int): String {
    val number = NumberFormat.getInstance(LocalConfiguration.current.locales[0]).format(db)
    return stringResource(R.string.decibels, if (db > 0) "+$number" else number)
}
