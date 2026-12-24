package io.github.sbxdev3d.cimaise.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.ThemeChoice

@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    onTheme: (ThemeChoice) -> Unit,
    minSeconds: Int,
    onMinSeconds: (Int) -> Unit,
    folders: List<String>,
    onFolders: () -> Unit,
    albumCount: Int,
    onScan: () -> Unit,
    onSaveBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        ScreenHeader(stringResource(R.string.settings), onBack)
        Choices(
            R.string.theme,
            listOf(
                ThemeChoice.System to R.string.theme_system,
                ThemeChoice.Light to R.string.theme_light,
                ThemeChoice.Dark to R.string.theme_dark,
            ),
            theme,
            onTheme,
        )
        Choices(
            R.string.hide_short,
            listOf(0 to R.string.hide_none, 30 to R.string.hide_30, 60 to R.string.hide_60),
            minSeconds,
            onMinSeconds,
        )
        SectionTitle(R.string.library, Modifier.padding(top = 28.dp))
        LineRow(onClick = onFolders) {
            OneLine(stringResource(R.string.folders))
            SmallLine(
                folders.map { folderName(it) }.joinToString().ifEmpty { stringResource(R.string.no_folder) },
                Modifier.weight(1f),
                textAlign = TextAlign.End,
            )
        }
        LineRow(onClick = onScan) {
            OneLine(stringResource(R.string.scan_again), Modifier.weight(1f))
            SmallLine(pluralStringResource(R.plurals.album_count, albumCount, albumCount))
        }
        SectionTitle(R.string.backup, Modifier.padding(top = 28.dp))
        SmallLine(
            stringResource(R.string.backup_content),
            Modifier.padding(horizontal = ScreenMargin, vertical = 4.dp),
        )
        LineRow(onClick = onSaveBackup) { OneLine(stringResource(R.string.backup_save)) }
        LineRow(onClick = onRestoreBackup) { OneLine(stringResource(R.string.backup_restore)) }
    }
}

@Composable
private fun <T> Choices(@StringRes title: Int, options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    SectionTitle(title, Modifier.padding(top = 28.dp))
    Column(Modifier.selectableGroup()) {
        options.forEach { (value, label) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(value == selected, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = ScreenMargin)
                    .heightIn(min = 56.dp),
            ) {
                OneLine(stringResource(label))
                if (value == selected) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(22.dp))
                }
            }
            HorizontalDivider(
                Modifier.padding(horizontal = ScreenMargin),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}
