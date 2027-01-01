package io.github.sbxdev3d.cimaise.ui

import android.text.format.DateFormat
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.BuildConfig
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.AutoBackupState
import io.github.sbxdev3d.cimaise.data.CROSSFADES
import io.github.sbxdev3d.cimaise.data.Measuring
import io.github.sbxdev3d.cimaise.data.SoundSettings
import io.github.sbxdev3d.cimaise.data.ThemeChoice
import io.github.sbxdev3d.cimaise.data.VOLUME_CUTS
import io.github.sbxdev3d.cimaise.data.VolumeSettings
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    onTheme: (ThemeChoice) -> Unit,
    onExhibition: () -> Unit,
    minSeconds: Int,
    onMinSeconds: (Int) -> Unit,
    sound: SoundSettings,
    onSound: (SoundSettings) -> Unit,
    measuring: Measuring,
    onMeasure: () -> Unit,
    keepMood: Boolean,
    onKeepMood: (Boolean) -> Unit,
    hearing: Measuring,
    onHear: () -> Unit,
    volume: VolumeSettings,
    onVolume: (VolumeSettings) -> Unit,
    phoneSteps: Int,
    onEqualiser: () -> Unit,
    folders: List<String>,
    onFolders: () -> Unit,
    albumCount: Int,
    onScan: () -> Unit,
    onSaveBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    autoBackup: AutoBackupState?,
    onBackupFolder: () -> Unit,
    onStopAutoBackup: () -> Unit,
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
                ThemeChoice.System to stringResource(R.string.theme_system),
                ThemeChoice.Light to stringResource(R.string.theme_light),
                ThemeChoice.Dark to stringResource(R.string.theme_dark),
            ),
            theme,
            onTheme,
        )
        LineRow(onClick = onExhibition) {
            Column(Modifier.padding(vertical = 10.dp)) {
                OneLine(stringResource(R.string.exhibition))
                Explanation(stringResource(R.string.exhibition_detail))
            }
        }
        SectionTitle(R.string.sound, Modifier.padding(top = 28.dp))
        LineRow(onClick = onEqualiser) {
            OneLine(stringResource(R.string.equaliser), Modifier.weight(1f))
            SmallLine(stringResource(if (sound.hasEqualiser) R.string.on else R.string.off))
        }
        SwitchRow(R.string.same_volume, R.string.same_volume_detail, sound.sameVolume) {
            onSound(sound.copy(sameVolume = it))
        }
        if (sound.sameVolume && measuring.total > 0) {
            MeasuringRow(R.string.measured, R.string.measured_detail, measuring, onMeasure)
        }
        Choices(
            R.string.crossfade,
            CROSSFADES.map { it to if (it == 0) stringResource(R.string.off) else stringResource(R.string.seconds, it) },
            sound.crossfadeSeconds,
            { onSound(sound.copy(crossfadeSeconds = it)) },
            detail = R.string.crossfade_detail,
        )
        Choices(
            R.string.volume_levels,
            VOLUME_CUTS.map { cuts ->
                val levels = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(phoneSteps * cuts)
                cuts to if (cuts == 1) stringResource(R.string.volume_levels_phone, levels) else levels
            },
            volume.cuts,
            { onVolume(volume.copy(cuts = it)) },
            detail = R.string.volume_levels_detail,
        )
        if (volume.cuts > 1) {
            SwitchRow(R.string.volume_background, R.string.volume_background_detail, volume.inBackground) {
                onVolume(volume.copy(inBackground = it))
            }
        }
        Choices(
            R.string.hide_short,
            listOf(
                0 to stringResource(R.string.hide_none),
                30 to stringResource(R.string.hide_30),
                60 to stringResource(R.string.hide_60),
            ),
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
        SwitchRow(R.string.keep_mood, R.string.keep_mood_detail, keepMood, onKeepMood)
        if (hearing.total > 0) MeasuringRow(R.string.listened_to, R.string.listened_to_detail, hearing, onHear)
        SectionTitle(R.string.backup, Modifier.padding(top = 28.dp))
        SmallLine(
            stringResource(R.string.backup_content),
            Modifier.padding(horizontal = ScreenMargin, vertical = 4.dp),
        )
        LineRow(onClick = onSaveBackup) { OneLine(stringResource(R.string.backup_save)) }
        LineRow(onClick = onRestoreBackup) { OneLine(stringResource(R.string.backup_restore)) }
        SwitchRow(R.string.auto_backup, R.string.auto_backup_detail, autoBackup != null) {
            if (it) onBackupFolder() else onStopAutoBackup()
        }
        if (autoBackup != null) {
            LineRow(onClick = onBackupFolder) {
                OneLine(stringResource(R.string.backup_folder))
                SmallLine(autoBackup.folderName, Modifier.weight(1f), textAlign = TextAlign.End)
            }
            val text = if (autoBackup.hasFailed) {
                stringResource(R.string.auto_backup_failed)
            } else {
                val date = DateFormat.getMediumDateFormat(LocalContext.current).format(Date(autoBackup.savedAt))
                stringResource(R.string.last_backup, date)
            }
            Explanation(text, Modifier.padding(horizontal = ScreenMargin, vertical = 10.dp))
        }
        About()
    }
}

private const val GITHUB_PAGE = "github.com/SBXdev3D"

@Composable
private fun About() {
    SectionTitle(R.string.about, Modifier.padding(top = 28.dp))
    LineRow {
        OneLine(stringResource(R.string.version), Modifier.weight(1f))
        SmallLine(BuildConfig.VERSION_NAME)
    }
    LineRow {
        OneLine(stringResource(R.string.build_date), Modifier.weight(1f))
        val day = LocalDate.parse(BuildConfig.BUILD_DATE).atStartOfDay(ZoneId.systemDefault())
        SmallLine(DateFormat.getMediumDateFormat(LocalContext.current).format(Date.from(day.toInstant())))
    }
    val browser = LocalUriHandler.current
    LineRow(
        onClick = {
            try {
                browser.openUri("https://$GITHUB_PAGE")
            } catch (_: IllegalArgumentException) {
                // No browser on this phone. The address can still be read.
            }
        },
    ) {
        OneLine(stringResource(R.string.by, "SBXDev"), Modifier.weight(1f))
        SmallLine(GITHUB_PAGE)
    }
}

/** A setting that is on or off, with a check mark when it is on. */
@Composable
private fun SwitchRow(@StringRes title: Int, @StringRes detail: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = ScreenMargin, vertical = 10.dp)
            .heightIn(min = 40.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Explanation(stringResource(detail))
        }
        if (on) Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(22.dp))
    }
}

@Composable
private fun MeasuringRow(@StringRes title: Int, @StringRes detail: Int, measuring: Measuring, onClick: () -> Unit) {
    val isDone = measuring.done == measuring.total
    LineRow(onClick = if (isDone) null else onClick) {
        Column(
            Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
        ) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (!isDone) {
                Explanation(stringResource(if (measuring.isRunning) R.string.measured_stop else detail))
            }
        }
        SmallLine("${measuring.done} / ${measuring.total}")
    }
}

@Composable
internal fun Explanation(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
internal fun <T> Choices(
    @StringRes title: Int,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    @StringRes detail: Int? = null,
) {
    SectionTitle(title, Modifier.padding(top = 28.dp))
    if (detail != null) Explanation(stringResource(detail), Modifier.padding(horizontal = ScreenMargin, vertical = 4.dp))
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
                OneLine(label)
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
