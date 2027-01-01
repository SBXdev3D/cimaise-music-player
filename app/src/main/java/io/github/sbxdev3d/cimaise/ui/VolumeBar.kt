package io.github.sbxdev3d.cimaise.ui

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Settings
import io.github.sbxdev3d.cimaise.playback.Volume
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val STAYS_MS = 3_000L

class VolumeBarState {
    var isShown by mutableStateOf(false)
    var isHeld by mutableStateOf(false)

    /** Changes each time the bar has to stay a little longer. */
    var asked by mutableIntStateOf(0)
        private set

    fun show() {
        isShown = true
        asked++
    }
}

/** The phone's volume buttons take Cimaise's own steps while it is on the screen. */
class VolumeKeys(private val context: Context, private val settings: Settings, private val volume: Volume) {
    val bar = VolumeBarState()

    /** False when the button is left to Android. */
    fun handle(keyCode: Int, isDown: Boolean): Boolean {
        if (!isForMusic(keyCode)) return false
        if (isDown) {
            volume.step(up = keyCode == KeyEvent.KEYCODE_VOLUME_UP)
            bar.show()
        }
        return true
    }

    /** False during a call, whose volume the buttons then change. */
    private fun isForMusic(keyCode: Int): Boolean =
        (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            settings.volume.value.cuts > 1 &&
            context.getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL
}

/** The volume in Cimaise's own steps, over the top of the screen for a moment after a volume button is pressed. */
@Composable
fun VolumeBar(bar: VolumeBarState, volume: Volume, modifier: Modifier = Modifier) {
    val state by volume.state.collectAsStateWithLifecycle()
    val reading = LocalAccessibilityManager.current
    LaunchedEffect(bar.asked, bar.isHeld) {
        if (!bar.isShown || bar.isHeld) return@LaunchedEffect
        // Longer for those who have asked Android for more time.
        delay(reading?.calculateRecommendedTimeoutMillis(STAYS_MS, containsControls = true) ?: STAYS_MS)
        bar.isShown = false
    }
    AnimatedVisibility(bar.isShown, modifier, enter = fadeIn(), exit = fadeOut()) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(start = ScreenMargin, end = ScreenMargin, top = 12.dp, bottom = 12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_volume), contentDescription = null)
                    LineSlider(
                        state.level.toFloat(),
                        0f..state.max.toFloat(),
                        stringResource(R.string.volume),
                        "${state.level} / ${state.max}",
                        onChange = {
                            bar.isHeld = true
                            // A finger moves by less than a step at a time.
                            if (it.roundToInt() != state.level) volume.set(it.roundToInt())
                        },
                        modifier = Modifier.weight(1f),
                        onDone = { bar.isHeld = false },
                    )
                    SmallLine(
                        "${state.level}",
                        Modifier
                            .widthIn(min = 28.dp)
                            .clearAndSetSemantics { },
                        textAlign = TextAlign.End,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
