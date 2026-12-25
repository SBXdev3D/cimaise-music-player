package io.github.sbxdev3d.cimaise.playback

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.MainActivity
import io.github.sbxdev3d.cimaise.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val PAUSE = "io.github.sbxdev3d.cimaise.widget.PAUSE"
private const val NEXT = "io.github.sbxdev3d.cimaise.widget.NEXT"

/** Null when the player could not be reached. */
private suspend fun ListenableFuture<MediaController>.await(context: Context): MediaController? =
    suspendCancellableCoroutine { waiting ->
        addListener(
            { if (!isCancelled) waiting.resume(runCatching { get() }.getOrNull()) },
            ContextCompat.getMainExecutor(context),
        )
    }

/** The cover, names, and Play and Next buttons on the home screen. */
class PlayerWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PAUSE -> withPlayer(context) { it.pause() }
            NEXT -> withPlayer(context) { it.seekToNextMediaItem() }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) = withPlayer(context) {}

    /** Reaches the player, which brings back the last playlist when it was closed, then shows its state. */
    private fun withPlayer(context: Context, action: (Player) -> Unit) {
        val app = context.applicationContext as CimaiseApp
        val pending = goAsync()
        app.scope.launch(Dispatchers.Main) {
            try {
                withTimeoutOrNull(GIVE_UP_MS) {
                    val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
                    val connection = MediaController.Builder(app, token).buildAsync()
                    try {
                        val player = connection.await(app) ?: return@withTimeoutOrNull
                        withTimeoutOrNull(RESTORE_MS) { while (player.mediaItemCount == 0) delay(50) }
                        action(player)
                        show(app, player.currentMediaItem, player.isOn)
                    } finally {
                        MediaController.releaseFuture(connection)
                    }
                }
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        private const val GIVE_UP_MS = 8_000L
        private const val RESTORE_MS = 3_000L
        private const val COVER_PX = 256

        /** Whether the button is to say Pause. Stays true while a track loads. */
        val Player.isOn: Boolean
            get() = playWhenReady &&
                (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

        suspend fun show(context: Context, item: MediaItem?, isOn: Boolean) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val name = ComponentName(context, PlayerWidget::class.java)
            if (manager.getAppWidgetIds(name).isEmpty()) return
            val cover = item?.let { cover(context, it) }
            manager.updateAppWidget(name, views(context, item, cover, isOn))
        }

        private suspend fun cover(context: Context, item: MediaItem): Bitmap? = withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context)
                .data(albumArt(item.albumId))
                .size(COVER_PX)
                // Another app draws it.
                .allowHardware(false)
                .build()
            SingletonImageLoader.get(context).execute(request).image?.toBitmap()
        }

        internal fun views(context: Context, item: MediaItem?, cover: Bitmap?, isOn: Boolean) =
            RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.widget_title, item?.title ?: context.getString(R.string.app_name))
                setTextViewText(R.id.widget_artist, item?.artist.orEmpty())
                setViewVisibility(R.id.widget_artist, if (item == null) View.GONE else View.VISIBLE)
                if (cover == null) {
                    setImageViewResource(R.id.widget_cover, R.drawable.widget_no_cover)
                } else {
                    setImageViewBitmap(R.id.widget_cover, cover)
                }
                val buttons = if (item == null) View.GONE else View.VISIBLE
                setViewVisibility(R.id.widget_play, buttons)
                setViewVisibility(R.id.widget_next, buttons)
                setImageViewResource(R.id.widget_play, if (isOn) R.drawable.ic_pause else R.drawable.ic_play)
                setContentDescription(R.id.widget_play, context.getString(if (isOn) R.string.pause else R.string.play))
                setOnClickPendingIntent(android.R.id.background, open(context))
                setOnClickPendingIntent(R.id.widget_play, if (isOn) send(context, PAUSE) else play(context))
                setOnClickPendingIntent(R.id.widget_next, send(context, NEXT))
            }

        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        private fun open(context: Context) =
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), FLAGS)

        private fun send(context: Context, action: String) =
            PendingIntent.getBroadcast(context, 0, Intent(context, PlayerWidget::class.java).setAction(action), FLAGS)

        /** The same way as a headphone button, which also works when the app is closed. */
        private fun play(context: Context) = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ResumeReceiver::class.java)
                .setAction(Intent.ACTION_MEDIA_BUTTON)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)),
            FLAGS,
        )
    }
}
