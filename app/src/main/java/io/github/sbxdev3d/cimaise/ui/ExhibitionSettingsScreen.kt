package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.ExhibitionSettings

@Composable
fun ExhibitionSettingsScreen(
    settings: ExhibitionSettings,
    onChange: (ExhibitionSettings) -> Unit,
    onStart: () -> Unit,
    onScreenSaver: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        ScreenHeader(stringResource(R.string.exhibition), onBack)
        Explanation(
            stringResource(R.string.exhibition_detail),
            Modifier.padding(start = ScreenMargin, end = ScreenMargin, top = 12.dp),
        )
        TextAction(
            R.drawable.ic_play,
            stringResource(R.string.exhibition_start),
            onStart,
            Modifier.padding(start = ScreenMargin, end = ScreenMargin, top = 12.dp),
        )
        SectionTitle(R.string.while_charging, Modifier.padding(top = 20.dp))
        LineRow(onClick = onScreenSaver) {
            Column(Modifier.padding(vertical = 10.dp)) {
                OneLine(stringResource(R.string.screen_saver))
                Explanation(stringResource(R.string.screen_saver_detail))
            }
        }
        Choices(
            R.string.nothing_plays,
            listOf(true to stringResource(R.string.show_wall), false to stringResource(R.string.show_one)),
            settings.wall,
            { onChange(settings.copy(wall = it)) },
        )
        Choices(
            R.string.clock,
            listOf(true to stringResource(R.string.clock_shown), false to stringResource(R.string.clock_hidden)),
            settings.clock,
            { onChange(settings.copy(clock = it)) },
        )
    }
}
