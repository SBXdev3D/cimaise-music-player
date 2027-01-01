package io.github.sbxdev3d.cimaise.ui

import android.service.dreams.DreamService
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.albumsLastPlayed
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The [Exhibition] as Android's screen saver, which it starts by itself while the phone charges. */
class ExhibitionDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private val app get() = application as CimaiseApp
    private val library = MutableStateFlow<Library?>(null)
    private var player: PlayerConnection? = null
    private val volumeKeys by lazy { VolumeKeys(this, app.settings, app.volume) }

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        window.fillCutout()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        val player = PlayerConnection(this).also { player = it }
        lifecycleScope.launch { library.value = app.readLibrary() }
        window.decorView.setViewTreeLifecycleOwner(this)
        window.decorView.setViewTreeSavedStateRegistryOwner(this)
        val lastPlayed = app.plays.albumsLastPlayed()
        setContentView(
            ComposeView(this).apply {
                setContent {
                    val theme by app.settings.theme.collectAsStateWithLifecycle()
                    val state by player.state.collectAsStateWithLifecycle()
                    val library by library.collectAsStateWithLifecycle()
                    val listens by lastPlayed.collectAsStateWithLifecycle(emptyMap())
                    val settings by app.settings.exhibition.collectAsStateWithLifecycle()
                    val dark = theme.isDark()
                    CimaiseTheme(dark) {
                        Box {
                            Exhibition(state, player, library, listens, settings, dark, onBack = null)
                            VolumeBar(volumeKeys.bar, app.volume)
                        }
                    }
                }
            },
        )
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        registry.currentState = Lifecycle.State.RESUMED
    }

    override fun onDreamingStopped() {
        registry.currentState = Lifecycle.State.CREATED
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        player?.release()
        player = null
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        volumeKeys.handle(event.keyCode, event.action == KeyEvent.ACTION_DOWN) || super.dispatchKeyEvent(event)
}
