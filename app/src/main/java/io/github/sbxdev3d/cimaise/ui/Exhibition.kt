package io.github.sbxdev3d.cimaise.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.ExhibitionSettings
import io.github.sbxdev3d.cimaise.data.Hanging
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.WallPlan
import io.github.sbxdev3d.cimaise.data.drift
import io.github.sbxdev3d.cimaise.data.formatDuration
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.PlayerState
import io.github.sbxdev3d.cimaise.playback.albumArt
import io.github.sbxdev3d.cimaise.playback.albumId
import io.github.sbxdev3d.cimaise.playback.artist
import io.github.sbxdev3d.cimaise.playback.title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt

/** A track that is paused gives its place to the collection after this. */
private const val PAUSED_MS = 60_000L

/** One cover at a time, and a picture that was touched on the wall. */
private const val ONE_MS = 30_000L
private const val CONTROLS_MS = 6_000L

/** The wall is still most of the time: a screen that always moves makes the phone warm. */
private const val REST_MS = 20_000L
private const val GLIDE_MS = 6_000
private const val SLIDE_MS = 1_600

/** With fewer covers, the same ones would hang side by side. */
private const val MIN_WALL = 8
private const val MAX_WALL = 100

@Immutable
private class Room(val wall: Color, val mount: Color, val bevel: Color, val wood: Color, val steel: Color, val edge: Color)

private val Day = Room(Color(0xFFEFF0F1), Color.White, Color(0xFFDADDDF), Color(0xFF24282C), Color(0xFFB4B9BD), Color.Transparent)
private val Night =
    Room(Color(0xFF14171A), Color(0xFF21262A), Color(0xFF343A3F), Color(0xFF050607), Color(0xFF4A5157), Color(0xFF2A2F34))

/** One picture with its label. [album] is null when it belongs to the track being played. */
private class Shown(
    val albumId: Long,
    val order: Int,
    val band: String,
    val title: String,
    val lines: List<String>,
    val album: Album? = null,
    /** Where it hung on the wall when it was touched. */
    val from: Rect? = null,
)

private enum class Scene { Empty, One, Wall }

/**
 * The covers hung like pictures: the one being played or, when nothing plays, those of the collection. Fills the whole
 * screen. [onBack] is null for the screen saver, where Android takes care of it.
 */
@Composable
fun Exhibition(
    state: PlayerState,
    player: PlayerConnection,
    library: Library?,
    /** When each album was last listened to. */
    lastPlayed: Map<Long, Long>,
    settings: ExhibitionSettings,
    dark: Boolean,
    onBack: (() -> Unit)?,
) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    HideSystemBars(true)

    var playingShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.isPlaying) {
        if (!state.isPlaying) delay(PAUSED_MS)
        playingShown = state.isPlaying
    }
    var picked by remember { mutableStateOf<Pair<Album, Rect>?>(null) }
    val item = state.current
    val showsTrack = item != null && (state.isPlaying || playingShown)
    LaunchedEffect(picked, showsTrack) {
        if (picked == null) return@LaunchedEffect
        // Once it plays, it stays where it is.
        if (!showsTrack) delay(ONE_MS)
        picked = null
    }
    if (onBack != null) TopBackHandler { if (picked != null) picked = null else onBack() }

    val collection = rememberCollection(library)
    var turn by rememberSaveable { mutableIntStateOf(0) }
    val touched = picked
    val scene = when {
        showsTrack || touched != null -> Scene.One
        // An empty playlist says nothing before the player has answered.
        !state.connected || collection.isNullOrEmpty() -> Scene.Empty
        settings.wall && collection.size >= MIN_WALL -> Scene.Wall
        else -> Scene.One
    }
    val shown = when {
        scene != Scene.One -> null
        showsTrack -> {
            val album = library?.album(item.albumId)
            val place = album?.tracks?.indexOfFirst { it.id.toString() == item.mediaId } ?: -1
            Shown(
                item.albumId,
                state.index,
                item.artist,
                item.title,
                listOfNotNull(
                    album?.run { if (year > 0) "$title, $year" else title } ?: item.mediaMetadata.albumTitle?.toString(),
                    if (album != null && place >= 0) stringResource(R.string.track_of, place + 1, album.tracks.size) else null,
                ),
            )
        }
        else -> {
            val album = touched?.first ?: collection!![turn.mod(collection.size)]
            Shown(album.id, turn, album.band, album.title, linesOf(album, lastPlayed[album.id]), album, touched?.second)
        }
    }

    val alone = scene == Scene.One && shown?.album != null && touched == null
    LaunchedEffect(alone) {
        while (alone) {
            delay(ONE_MS)
            turn++
        }
    }

    var touches by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(false) }
    val reading = LocalAccessibilityManager.current
    LaunchedEffect(touches) {
        if (touches == 0) return@LaunchedEffect
        // Longer for those who have asked Android for more time.
        delay(reading?.calculateRecommendedTimeoutMillis(CONTROLS_MS, containsControls = true) ?: CONTROLS_MS)
        controls = false
    }

    val position = rememberPosition(state, player, often = controls)
    val progress = {
        if (showsTrack && state.durationMs > 0) (position() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    }

    val minute = rememberMinute()
    val room = if (dark) Night else Day
    val name = stringResource(R.string.exhibition)
    // The pictures go from left to right in every language, as the track does on the rail.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .background(room.wall)
                .semantics { paneTitle = name }
                .then(
                    if (scene == Scene.One) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = stringResource(R.string.show_controls),
                        ) {
                            controls = !controls
                            touches++
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            val width = constraints.maxWidth / LocalDensity.current.density
            val height = constraints.maxHeight / LocalDensity.current.density
            val side = width >= height
            // Everything is drawn for a phone, then made as large as the screen allows.
            val scale = (if (side) minOf(height / 412, width / 800) else minOf(width / 412, height / 820)).coerceIn(0.5f, 3f)
            val density = LocalDensity.current.let { Density(it.density * scale, it.fontScale.coerceAtMost(1.3f)) }
            CompositionLocalProvider(LocalDensity provides density) {
                val places = Places(width / scale, height / scale, side)
                Box(
                    Modifier
                        .fillMaxSize()
                        .offset { drift(minute).let { (x, y) -> IntOffset(x.dp.roundToPx(), y.dp.roundToPx()) } },
                ) {
                    AnimatedContent(
                        scene,
                        transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(900)) },
                        label = "scene",
                    ) { now ->
                        Box(Modifier.fillMaxSize()) {
                            when (now) {
                                Scene.Empty -> {
                                    Rail(places.rail, room)
                                    if (settings.clock) Clock(minute, places.clock)
                                }
                                Scene.Wall -> Wall(places, collection.orEmpty(), room, minute.takeIf { settings.clock }) { album, from ->
                                    picked = album to from
                                }
                                Scene.One -> One(
                                    shown,
                                    places,
                                    room,
                                    progress,
                                    minute.takeIf { settings.clock },
                                    controls = controls || touched != null,
                                ) { of ->
                                    if (of.album != null) {
                                        PlayAlbum {
                                            player.play(of.album.tracks)
                                            controls = true
                                            touches++
                                        }
                                    } else {
                                        Controls(state, player, { position() }) { touches++ }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Where things are, on a screen that is [width] by [height] once scaled. */
private class Places(val width: Float, val height: Float, val side: Boolean) {
    val rail: Dp = when {
        side -> 28 + (height - 412) * 0.35f
        height < 915 -> 84 - (915 - height) * 0.45f
        else -> 84 + (height - 915) * 0.3f
    }.dp
    val cover: Dp = if (side) 262.dp else 292.dp

    /** The top left corner of the frame of a picture that is alone. */
    val x: Dp = if (side) ((width - 648) / 2 + 4).coerceAtLeast(8f).dp else ((width - 348) / 2).dp
    val y: Dp = rail + if (side) 32.dp else 84.dp

    val label: Modifier = if (side) {
        Modifier
            .offset(x + 384.dp, rail + 34.dp)
            .height(320.dp)
    } else {
        Modifier.offset(x, y + 398.dp)
    }
    val clock: Modifier = if (side) {
        Modifier.offset(x + 386.dp, rail + 34.dp)
    } else {
        Modifier.offset(x + 2.dp, (height - 44 - 78).dp)
    }

    /** On a short screen, the clock leaves its place to the buttons. */
    val hasRoom = side || height >= 880
}

@Composable
private fun linesOf(album: Album, lastPlayed: Long?): List<String> {
    val tracks = pluralStringResource(R.plurals.track_count, album.tracks.size, album.tracks.size)
    val locale = LocalConfiguration.current.locales[0]
    return listOf(
        listOfNotNull(album.year.takeIf { it > 0 }?.toString(), tracks, formatListening(album.durationMs)).joinToString(),
        if (lastPlayed == null) {
            stringResource(R.string.album_never_played)
        } else {
            val month = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "LLLLy"), locale).format(Date(lastPlayed))
            stringResource(R.string.last_played, month)
        },
    )
}

/** Albums with a cover, chosen again each time the exhibition starts. Null until they are found. */
@Composable
private fun rememberCollection(library: Library?): List<Album>? {
    val context = LocalContext.current
    // Kept while the phone is turned, or when the music is read again.
    var chosen by rememberSaveable { mutableStateOf<LongArray?>(null) }
    LaunchedEffect(library, chosen == null) {
        val albums = library?.albums?.shuffled() ?: return@LaunchedEffect
        if (chosen != null) return@LaunchedEffect
        chosen = withContext(Dispatchers.IO) {
            albums.asSequence()
                .onEach { ensureActive() }
                .filter { context.hasCover(it.id) }
                .take(MAX_WALL)
                .toList()
                .ifEmpty { albums.take(MAX_WALL) }
        }.map { it.id }.toLongArray().takeIf { it.isNotEmpty() }
    }
    return remember(library, chosen) { chosen?.toList()?.mapNotNull { library?.album(it) } }
}

private fun Context.hasCover(albumId: Long): Boolean = try {
    contentResolver.openInputStream(albumArt(albumId))?.use { true } ?: false
} catch (_: IOException) {
    false
} catch (_: RuntimeException) {
    // Android refuses, or its index is damaged.
    false
}

/** How far the track is. Read again as often as it would move the line on the rail, or each second when it is [often]. */
@Composable
private fun rememberPosition(state: PlayerState, player: PlayerConnection, often: Boolean): () -> Long {
    val position = remember { mutableLongStateOf(player.positionMs) }
    LaunchedEffect(state.isPlaying, state.current?.mediaId, state.durationMs, often) {
        position.longValue = player.positionMs
        while (state.isPlaying) {
            delay(if (often) 500 else (state.durationMs / 500).coerceIn(1_000, 5_000))
            position.longValue = player.positionMs
        }
    }
    return remember { { position.longValue } }
}

/** The minutes since 1970, renewed as each one starts. */
@Composable
private fun rememberMinute(): Long = produceState(System.currentTimeMillis() / 60_000) {
    while (true) {
        delay(60_000 - System.currentTimeMillis() % 60_000 + 20)
        value = System.currentTimeMillis() / 60_000
    }
}.value

@Composable
private fun One(
    shown: Shown?,
    places: Places,
    room: Room,
    progress: () -> Float,
    /** Null when the clock is hidden. */
    minute: Long?,
    controls: Boolean,
    buttons: @Composable (Shown) -> Unit,
) {
    // While it leaves, it still shows what it did.
    val last = remember { arrayOfNulls<Shown>(1) }
    if (shown != null) last[0] = shown
    val now = shown ?: last[0] ?: return

    Rail(places.rail, room, progress)
    AnimatedContent(
        now,
        transitionSpec = {
            val direction = if (targetState.order < initialState.order) -1 else 1
            val slide = tween<IntOffset>(SLIDE_MS, easing = FastOutSlowInEasing)
            slideInHorizontally(slide) { it * direction } togetherWith slideOutHorizontally(slide) { -it * direction }
        },
        contentKey = { it.albumId },
        label = "picture",
    ) { picture ->
        val grown = remember { Animatable(if (picture.from == null) 1f else 0f) }
        LaunchedEffect(Unit) { grown.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        Box(Modifier.fillMaxSize()) {
            Picture(
                picture.albumId,
                places.cover,
                mat = 24.dp,
                wood = 4.dp,
                room,
                cord = places.y - places.rail - RailHeight,
                Modifier
                    .offset(places.x, places.y)
                    .graphicsLayer {
                        val from = picture.from ?: return@graphicsLayer
                        val scale = lerp(from.width / size.width, 1f, grown.value)
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = scale
                        scaleY = scale
                        translationX = (from.left - places.x.toPx()) * (1 - grown.value)
                        translationY = (from.top - places.y.toPx()) * (1 - grown.value)
                    },
            )
        }
    }
    if (minute != null) {
        AnimatedVisibility(!controls || places.hasRoom, places.clock, enter = fadeIn(), exit = fadeOut()) { Clock(minute) }
    }
    Column(places.label.width(264.dp), verticalArrangement = if (places.side) Arrangement.Bottom else Arrangement.Top) {
        AnimatedContent(
            now,
            transitionSpec = {
                val slides = initialState.albumId != targetState.albumId
                fadeIn(tween(500, delayMillis = if (slides) SLIDE_MS - 400 else 200)) togetherWith fadeOut(tween(200))
            },
            contentKey = { Triple(it.albumId, it.title, it.album == null) },
            label = "label",
        ) { Label(it, room) }
        AnimatedVisibility(controls, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { buttons(now) }
    }
}

@Composable
private fun Label(shown: Shown, room: Room) {
    Column(
        Modifier
            .width(264.dp)
            .background(room.mount, CoverShape)
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 15.dp),
    ) {
        val style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
        Text(shown.band, style = style, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            shown.title,
            style = style.copy(
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.015).em,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        shown.lines.forEach {
            Text(
                it,
                style = style.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Controls(state: PlayerState, player: PlayerConnection, position: () -> Long, onUsed: () -> Unit) {
    @Composable
    fun Button(@DrawableRes icon: Int, label: Int, size: Dp, iconSize: Dp, action: () -> Unit) =
        ActionIcon(icon, stringResource(label), size, iconSize) {
            action()
            onUsed()
        }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 14.dp)) {
        Button(R.drawable.ic_previous, R.string.previous_track, 48.dp, 26.dp, player::previous)
        Button(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            if (state.isPlaying) R.string.pause else R.string.play,
            60.dp,
            38.dp,
            player::togglePlay,
        )
        Button(R.drawable.ic_next, R.string.next_track, 48.dp, 26.dp, player::next)
        SmallLine(
            stringResource(R.string.position_of, formatDuration(position()), formatDuration(state.durationMs)),
            Modifier.padding(start = 14.dp),
        )
    }
}

@Composable
private fun PlayAlbum(onClick: () -> Unit) {
    TextAction(
        R.drawable.ic_play,
        stringResource(R.string.play),
        onClick,
        Modifier.padding(start = 16.dp, top = 8.dp),
    )
}

@Composable
private fun Clock(minute: Long, modifier: Modifier = Modifier, small: Boolean = false) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val now = Date(minute * 60_000)
    fun format(parts: String) = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, parts), locale).format(now)
    Column(modifier) {
        val size = if (small) 40.sp else 52.sp
        Text(
            format(if (DateFormat.is24HourFormat(context)) "Hm" else "hm"),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = size,
                lineHeight = size,
                letterSpacing = (-0.035).em,
                // Every digit as wide as the others, so that nothing jumps.
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
        )
        Text(
            format("EEEEdMMMM"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private val RailHeight = 5.dp

/** Goes past the sides, as everything moves a little over time. */
@Composable
private fun Rail(top: Dp, room: Room, progress: () -> Float = { 0f }) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val past = 12.dp.toPx()
                val line = 1.dp.toPx()
                val y = top.toPx()
                val all = Size(size.width + 2 * past, RailHeight.toPx())
                drawRect(room.steel, Offset(-past, y), all)
                drawRect(room.mount, Offset(-past, y + line), Size(all.width, all.height - 2 * line))
                val done = progress()
                if (done > 0) drawRect(ink, Offset(-past, y + line), Size(past + size.width * done, all.height - 2 * line))
            },
    )
}

/** A framed cover, on two cords that go up by [cord] to what it hangs from. */
@Composable
private fun Picture(
    albumId: Long,
    size: Dp,
    mat: Dp,
    wood: Dp,
    room: Room,
    cord: Dp,
    modifier: Modifier = Modifier,
) {
    val hook = if (room === Night) room.steel else room.wood
    Cover(
        albumId,
        modifier
            .drawBehind { drawCords(cord, room.steel, hook) }
            .border(1.dp, room.edge)
            .border(wood, room.wood)
            .padding(wood)
            .background(room.mount)
            // A little deeper below, as framers cut it.
            .padding(start = mat, top = mat, end = mat, bottom = mat * 1.25f)
            .drawBehind {
                val away = 2.5.dp.toPx()
                drawRect(
                    room.bevel,
                    Offset(-away, -away),
                    Size(this.size.width + 2 * away, this.size.height + 2 * away),
                    style = Stroke(1.dp.toPx()),
                )
            }
            .size(size),
        shape = RectangleShape,
    )
}

private fun DrawScope.drawCords(length: Dp, steel: Color, hook: Color) {
    for (part in listOf(0.2f, 0.8f)) {
        val x = (size.width * part).roundToInt().toFloat()
        drawRect(steel, Offset(x, -length.toPx()), Size(1.dp.toPx(), length.toPx()))
        drawRect(hook, Offset(x - 2.dp.toPx(), -length.toPx() - 1.dp.toPx()), Size(5.dp.toPx(), 7.dp.toPx()))
    }
}

@Composable
private fun Wall(places: Places, albums: List<Album>, room: Room, minute: Long?, onPick: (Album, Rect) -> Unit) {
    if (albums.isEmpty()) return
    if (places.side) {
        Row(WallPlan.Side, places, places.rail, albums, 0, WallPlan.margin(places.width), room, minute, onPick)
    } else {
        val upper = (places.rail - 34.dp).coerceIn(50.dp, 84.dp)
        val lower = upper + 380.dp + ((places.height - 820) * 0.2f).coerceIn(0f, 60f).dp
        Row(WallPlan.Upper, places, upper, albums, 0, margin = 48f, room, minute = null, onPick)
        Row(WallPlan.Lower, places, lower, albums, albums.size / 2, margin = 96f, room, minute = null, onPick)
        if (minute != null) Clock(minute, places.clock)
    }
}

/** The pictures on one rail, which move on by one from time to time. */
@Composable
private fun Row(
    plan: WallPlan,
    places: Places,
    rail: Dp,
    albums: List<Album>,
    /** The first album on this rail. */
    first: Int,
    margin: Float,
    room: Room,
    /** Null when there is no clock on this rail. */
    minute: Long?,
    onPick: (Album, Rect) -> Unit,
) {
    // Not from the very start, where there is nothing on the left.
    var place by rememberSaveable { mutableIntStateOf(1) }
    val glide = remember { Animatable(plan.start(place).toFloat()) }
    LaunchedEffect(plan) {
        while (true) {
            delay(REST_MS)
            place++
            glide.animateTo(plan.start(place).toFloat(), tween(GLIDE_MS, easing = FastOutSlowInEasing))
        }
    }
    val pick by rememberUpdatedState(onPick)
    Rail(rail, room)
    Box(Modifier.fillMaxSize()) {
        // Those that are about to come are there before, so that their covers are ready.
        var at = place - 3
        while (plan.start(at) - plan.start(place) + margin < places.width + 340) {
            val hanging = plan.hanging(at)
            val start = plan.start(at)
            val number = first + plan.picture(at)
            key(at) {
                Box(
                    Modifier
                        .offset(y = rail + RailHeight)
                        .offset { IntOffset((start - glide.value + margin).dp.roundToPx(), 0) }
                        .width(hanging.width.dp),
                ) {
                    @Composable
                    fun Hung(index: Int, size: Int, mat: Int, wood: Int, top: Int, cord: Int = top) {
                        val album = albums[(number + index).mod(albums.size)]
                        var bounds by remember { mutableStateOf(Rect.Zero) }
                        Picture(
                            album.id,
                            size.dp,
                            mat.dp,
                            wood.dp,
                            room,
                            cord.dp,
                            Modifier
                                .offset(y = top.dp)
                                .onGloballyPositioned { bounds = it.boundsInRoot() }
                                .semantics { contentDescription = "${album.title}, ${album.band}" }
                                .clickable(interactionSource = null, indication = null) { pick(album, bounds) },
                        )
                    }
                    when (hanging) {
                        Hanging.Large -> Hung(0, 262, 24, 4, top = 27)
                        Hanging.Medium -> {
                            Hung(0, 156, 16, 3, top = 27)
                            if (minute != null) Clock(minute, Modifier.offset(x = 2.dp, y = 281.dp), small = true)
                        }
                        Hanging.MediumLow -> Hung(0, 156, 16, 3, top = 88)
                        Hanging.Small -> Hung(0, 112, 11, 3, top = 54)
                        Hanging.Pair -> {
                            Hung(0, 112, 11, 3, top = 27)
                            Hung(1, 112, 11, 3, top = 197, cord = 27)
                        }
                    }
                }
            }
            at++
        }
    }
}
