package io.github.sbxdev3d.cimaise.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeChoice { System, Light, Dark }

/** From the most albums on the screen to the fewest. [List] has a line for each album. */
enum class CoverSize {
    List, Small, Medium, Large;

    /** The next size, back to the first after the last. */
    fun next(): CoverSize = entries[(ordinal + 1) % entries.size]

    /** One step bigger or smaller, for as long as there is one. */
    fun step(bigger: Boolean): CoverSize = entries.getOrElse(ordinal + if (bigger) 1 else -1) { this }

    /** Covers in a row, when [medium] of them fit at the medium size. */
    fun columns(medium: Int): Int = when (this) {
        List -> medium / 2
        Small -> medium * 3 / 2
        Medium -> medium
        Large -> medium / 2
    }
}

/** The settings at one moment. */
data class SettingsCopy(
    val theme: ThemeChoice = ThemeChoice.System,
    val coverSize: CoverSize = CoverSize.Medium,
    val minSeconds: Int = 30,
    val excludedFolders: Set<String> = emptySet(),
    val sound: SoundSettings = SoundSettings(),
    val volume: VolumeSettings = VolumeSettings(),
    val exhibition: ExhibitionSettings = ExhibitionSettings(),
    val keepMood: Boolean = false,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        ThemeChoice.entries.firstOrNull { it.name == prefs.getString(THEME, null) } ?: ThemeChoice.System,
    )
    val theme: StateFlow<ThemeChoice> = _theme

    /** Tracks shorter than this stay out of the library. */
    private val _minSeconds = MutableStateFlow(prefs.getInt(MIN_SECONDS, 30))
    val minSeconds: StateFlow<Int> = _minSeconds

    /** Folders left out of the library, by name. */
    private val _excludedFolders = MutableStateFlow(prefs.getStringSet(EXCLUDED_FOLDERS, null).orEmpty().toSet())
    val excludedFolders: StateFlow<Set<String>> = _excludedFolders

    private val _coverSize = MutableStateFlow(
        CoverSize.entries.firstOrNull { it.name == prefs.getString(COVER_SIZE, null) } ?: CoverSize.Medium,
    )
    val coverSize: StateFlow<CoverSize> = _coverSize

    private val _sound = MutableStateFlow(
        SoundSettings(
            prefs.getBoolean(SAME_VOLUME, false),
            prefs.getInt(CROSSFADE, 0),
            prefs.getString(EQUALISER, null).orEmpty().split(',').mapNotNull { it.toIntOrNull() },
        ).checked(),
    )
    val sound: StateFlow<SoundSettings> = _sound

    private val _volume = MutableStateFlow(
        VolumeSettings(prefs.getInt(VOLUME_CUTS, 4), prefs.getBoolean(VOLUME_IN_BACKGROUND, false)).checked(),
    )
    val volume: StateFlow<VolumeSettings> = _volume

    private val _exhibition = MutableStateFlow(
        ExhibitionSettings(prefs.getBoolean(EXHIBITION_WALL, true), prefs.getBoolean(EXHIBITION_CLOCK, true)),
    )
    val exhibition: StateFlow<ExhibitionSettings> = _exhibition

    /** Whether tracks that sound close follow the end of the playlist. */
    private val _keepMood = MutableStateFlow(prefs.getBoolean(KEEP_MOOD, false))
    val keepMood: StateFlow<Boolean> = _keepMood

    fun setKeepMood(keep: Boolean) {
        prefs.edit { putBoolean(KEEP_MOOD, keep) }
        _keepMood.value = keep
    }

    fun setExhibition(exhibition: ExhibitionSettings) {
        prefs.edit {
            putBoolean(EXHIBITION_WALL, exhibition.wall)
            putBoolean(EXHIBITION_CLOCK, exhibition.clock)
        }
        _exhibition.value = exhibition
    }

    /** How far the volume is below the phone's own step, from 0 to 1. */
    var volumePart: Float
        get() = prefs.getFloat(VOLUME_PART, 0f)
        set(value) = prefs.edit { putFloat(VOLUME_PART, value) }

    fun setVolume(volume: VolumeSettings) {
        prefs.edit {
            putInt(VOLUME_CUTS, volume.cuts)
            putBoolean(VOLUME_IN_BACKGROUND, volume.inBackground)
        }
        _volume.value = volume
    }

    /** Kept, so that a long recording goes on at the same speed the next day. */
    var speed: Float
        get() = prefs.getFloat(SPEED, 1f)
        set(value) = prefs.edit { putFloat(SPEED, value) }

    fun setSound(sound: SoundSettings) {
        prefs.edit {
            putBoolean(SAME_VOLUME, sound.sameVolume)
            putInt(CROSSFADE, sound.crossfadeSeconds)
            putString(EQUALISER, sound.equaliser.joinToString(","))
        }
        _sound.value = sound
    }

    fun setCoverSize(size: CoverSize) {
        prefs.edit { putString(COVER_SIZE, size.name) }
        _coverSize.value = size
    }

    fun setTheme(choice: ThemeChoice) {
        prefs.edit { putString(THEME, choice.name) }
        _theme.value = choice
    }

    fun setMinSeconds(seconds: Int) {
        prefs.edit { putInt(MIN_SECONDS, seconds) }
        _minSeconds.value = seconds
    }

    fun setFolderIncluded(folder: String, included: Boolean) =
        setExcludedFolders(_excludedFolders.value.let { if (included) it - folder else it + folder })

    fun copy() = SettingsCopy(
        theme.value,
        coverSize.value,
        minSeconds.value,
        excludedFolders.value,
        sound.value,
        volume.value,
        exhibition.value,
        keepMood.value,
    )

    fun restore(copy: SettingsCopy) {
        setTheme(copy.theme)
        setCoverSize(copy.coverSize)
        setMinSeconds(copy.minSeconds)
        setExcludedFolders(copy.excludedFolders)
        setSound(copy.sound)
        setVolume(copy.volume)
        setExhibition(copy.exhibition)
        setKeepMood(copy.keepMood)
    }

    private fun setExcludedFolders(excluded: Set<String>) {
        prefs.edit { putStringSet(EXCLUDED_FOLDERS, excluded) }
        _excludedFolders.value = excluded
    }

    private companion object {
        const val THEME = "theme"
        const val COVER_SIZE = "cover_size"
        const val EXCLUDED_FOLDERS = "excluded_folders"
        const val SAME_VOLUME = "same_volume"
        const val CROSSFADE = "crossfade"
        const val EQUALISER = "equaliser"
        const val SPEED = "speed"
        const val VOLUME_CUTS = "volume_cuts"
        const val VOLUME_IN_BACKGROUND = "volume_in_background"
        const val VOLUME_PART = "volume_part"
        const val EXHIBITION_WALL = "exhibition_wall"
        const val EXHIBITION_CLOCK = "exhibition_clock"
        const val KEEP_MOOD = "keep_mood"
        const val MIN_SECONDS = "min_seconds"
    }
}
