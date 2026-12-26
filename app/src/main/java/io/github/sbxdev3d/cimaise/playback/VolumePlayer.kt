package io.github.sbxdev3d.cimaise.playback

import androidx.annotation.OptIn
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The player as Android's media controls see it. With [takesButtons], it says while it plays that its sound comes
 * out elsewhere, as when casting. Android then hands it the volume buttons, also with the screen off, and [volume]
 * gives them their small steps.
 */
@OptIn(UnstableApi::class)
class VolumePlayer(private val player: Player, private val volume: Volume) : ForwardingPlayer(player) {

    private val listeners = CopyOnWriteArraySet<Player.Listener>()

    /** Told to Android, so it only changes in [update]. */
    private var info = local()

    /** The volume that Android knows of. */
    private var told: Int? = null

    var takesButtons = false
        set(value) {
            field = value
            update()
        }

    /** To be called when the volume, or whether the music plays, has changed. */
    fun update() {
        // When paused, the buttons go back to what else the phone is doing.
        val plays = player.playWhenReady &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
        val new = if (takesButtons && plays) {
            DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMaxVolume(volume.state.value.max).build()
        } else {
            local()
        }
        if (new != info) {
            info = new
            tell(Player.EVENT_DEVICE_INFO_CHANGED) { it.onDeviceInfoChanged(new) }
        }
        val level = if (isElsewhere) deviceVolume else null
        if (level != told) {
            told = level
            if (level != null) tell(Player.EVENT_DEVICE_VOLUME_CHANGED) { it.onDeviceVolumeChanged(level, isDeviceMuted) }
        }
    }

    private val isElsewhere get() = info.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE

    private fun local() = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_LOCAL).build()

    private fun tell(event: Int, what: (Player.Listener) -> Unit) {
        val events = Player.Events(FlagSet.Builder().add(event).build())
        listeners.forEach {
            what(it)
            it.onEvents(this, events)
        }
    }

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        listeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        listeners.remove(listener)
    }

    override fun getAvailableCommands(): Player.Commands = if (isElsewhere) {
        super.getAvailableCommands().buildUpon().addAll(*VOLUME_COMMANDS).build()
    } else {
        super.getAvailableCommands()
    }

    override fun isCommandAvailable(command: Int) = availableCommands.contains(command)

    override fun getDeviceInfo() = info

    override fun getDeviceVolume() = volume.state.value.level

    override fun isDeviceMuted() = deviceVolume == 0

    override fun setDeviceVolume(volume: Int, flags: Int) = this.volume.set(volume)

    override fun increaseDeviceVolume(flags: Int) = volume.step(up = true)

    override fun decreaseDeviceVolume(flags: Int) = volume.step(up = false)

    private companion object {
        val VOLUME_COMMANDS = intArrayOf(
            Player.COMMAND_GET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
            Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
        )
    }
}
