package io.github.sbxdev3d.cimaise.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeChoice { System, Light, Dark }

/** From the most covers on screen to the fewest. */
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

    fun copy() = SettingsCopy(theme.value, coverSize.value, minSeconds.value, excludedFolders.value)

    fun restore(copy: SettingsCopy) {
        setTheme(copy.theme)
        setCoverSize(copy.coverSize)
        setMinSeconds(copy.minSeconds)
        setExcludedFolders(copy.excludedFolders)
    }

    private fun setExcludedFolders(excluded: Set<String>) {
        prefs.edit { putStringSet(EXCLUDED_FOLDERS, excluded) }
        _excludedFolders.value = excluded
    }

    private companion object {
        const val THEME = "theme"
        const val COVER_SIZE = "cover_size"
        const val EXCLUDED_FOLDERS = "excluded_folders"
        const val MIN_SECONDS = "min_seconds"
    }
}
