package io.github.sbxdev3d.cimaise.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeChoice { System, Light, Dark }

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

    fun setTheme(choice: ThemeChoice) {
        prefs.edit { putString(THEME, choice.name) }
        _theme.value = choice
    }

    fun setMinSeconds(seconds: Int) {
        prefs.edit { putInt(MIN_SECONDS, seconds) }
        _minSeconds.value = seconds
    }

    fun setFolderIncluded(folder: String, included: Boolean) {
        val excluded = _excludedFolders.value.let { if (included) it - folder else it + folder }
        prefs.edit { putStringSet(EXCLUDED_FOLDERS, excluded) }
        _excludedFolders.value = excluded
    }

    private companion object {
        const val THEME = "theme"
        const val EXCLUDED_FOLDERS = "excluded_folders"
        const val MIN_SECONDS = "min_seconds"
    }
}
