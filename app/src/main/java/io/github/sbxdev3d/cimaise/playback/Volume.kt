package io.github.sbxdev3d.cimaise.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.github.sbxdev3d.cimaise.data.Settings
import io.github.sbxdev3d.cimaise.data.decibels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private const val STREAM = AudioManager.STREAM_MUSIC

/** Sent by Android itself, though its name is not public. Media3 relies on it too. */
private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

/** What one step of the phone is taken to be when Android does not tell. */
private const val USUAL_STEP_DB = 3f

/** Below the first step of the phone there is only silence: the small steps share this instead. */
private const val LAST_STEP_DB = 12f

/** [level] goes from 0 to [max]. */
data class VolumeState(val level: Int, val max: Int)

/** A volume as the phone's own step, and the [part] of that step, from 0 to 1, to take away from it. */
data class PhoneVolume(val index: Int, val part: Float)

/** Each step of the phone is cut in [cuts]. */
fun PhoneVolume.level(cuts: Int): Int =
    if (index <= 0) 0 else index * cuts - (part * cuts).roundToInt().coerceIn(0, cuts - 1)

/** The phone is always set to the step above, as Cimaise can only make the sound softer. */
fun phoneVolume(level: Int, cuts: Int): PhoneVolume {
    val index = (level + cuts - 1) / cuts
    return PhoneVolume(index, (index * cuts - level).toFloat() / cuts)
}

/** How much louder step [index] is than the one below, given the loudness that Android tells for both. */
fun stepDb(index: Int, db: Float?, dbBelow: Float?): Float = when {
    index <= 1 -> LAST_STEP_DB
    db == null || dbBelow == null || !(db - dbBelow).isFinite() || db <= dbBelow -> USUAL_STEP_DB
    else -> (db - dbBelow).coerceAtMost(LAST_STEP_DB)
}

/** The volume of the music in smaller steps than the phone's: its own steps, and [gain] for what lies between. */
class Volume(context: Context, private val settings: Settings) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var part = settings.volumePart

    private val _state = MutableStateFlow(VolumeState(0, 1))
    val state: StateFlow<VolumeState> = _state

    /** What the player multiplies its sound by. */
    private val _gain = MutableStateFlow(1f)
    val gain: StateFlow<Float> = _gain

    /** The number of steps that the phone has itself. */
    val phoneSteps: Int get() = audio.getStreamMaxVolume(STREAM)

    private val cuts: Int get() = settings.volume.value.cuts

    init {
        // Something else has changed it: the phone's own bar, headphones, another app.
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = refresh()
            },
            IntentFilter(VOLUME_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Android keeps a volume for each output.
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = refresh()
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = refresh()
            },
            main,
        )
        refresh()
    }

    /** The part taken away stays when the phone's own step changes. */
    fun refresh() {
        val index = audio.getStreamVolume(STREAM)
        val shown = PhoneVolume(index, part).level(cuts)
        // A part of a larger cut, from before the setting was changed, is brought to the nearest one there is now.
        _gain.value = decibels(-phoneVolume(shown, cuts).part * stepDb(index, loudness(index), loudness(index - 1)))
        _state.value = VolumeState(shown, phoneSteps * cuts)
    }

    fun step(up: Boolean) = set(_state.value.level + if (up) 1 else -1)

    fun set(level: Int) {
        val wanted = phoneVolume(level.coerceIn(0, phoneSteps * cuts), cuts)
        val index = audio.getStreamVolume(STREAM)
        if (wanted.index > index) {
            // Softer first, so that the change is never heard as a burst.
            keep(wanted.part)
            refresh()
        }
        if (wanted.index != index) moveTo(wanted.index)
        // Android refuses to go on without a warning when headphones become too loud for the ears.
        keep(if (audio.getStreamVolume(STREAM) < wanted.index) 0f else wanted.part)
        refresh()
    }

    private fun moveTo(index: Int) {
        try {
            audio.setStreamVolume(STREAM, index, 0)
            // Shows that warning, which the listener has to answer.
            if (audio.getStreamVolume(STREAM) < index) {
                audio.adjustStreamVolume(STREAM, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
        } catch (_: SecurityException) {
            // "Do not disturb" does not let the volume change now.
        }
    }

    private fun keep(new: Float) {
        if (new == part) return
        part = new
        settings.volumePart = new
    }

    /** In decibels, of a step of the phone on what the music plays on. Null when unknown. */
    private fun loudness(index: Int): Float? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || index < 0) return null
        return try {
            audio.getStreamVolumeDb(STREAM, index, output())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun output(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) current()?.let { return it }
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        return HEADPHONES.firstOrNull(outputs::contains) ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun current(): Int? {
        val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        return audio.getAudioDevicesForAttributes(music).firstOrNull()?.type
    }

    private companion object {
        /** In the order in which Android prefers them to the speaker. */
        val HEADPHONES = listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}
