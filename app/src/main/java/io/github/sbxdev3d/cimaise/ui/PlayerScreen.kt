package io.github.sbxdev3d.cimaise.ui

import android.os.Build
import android.os.SystemClock
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Lyrics
import io.github.sbxdev3d.cimaise.data.SPEEDS
import io.github.sbxdev3d.cimaise.data.formatDuration
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.PlayerState
import io.github.sbxdev3d.cimaise.playback.Sleep
import io.github.sbxdev3d.cimaise.playback.albumId
import io.github.sbxdev3d.cimaise.playback.artist
import io.github.sbxdev3d.cimaise.playback.keepsPlace
import io.github.sbxdev3d.cimaise.playback.minutesLeft
import io.github.sbxdev3d.cimaise.playback.title
import io.github.sbxdev3d.cimaise.playback.trackDurationMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.NumberFormat

private val MiniCover = 44.dp

/** How far the player is open, and where its cover starts and ends. */
@Stable
class PlayerSheetState(open: Boolean) {

    /** Where the player is, or is heading to. */
    var isOpen by mutableStateOf(open)
        private set

    /** 0 is the mini player, 1 the full screen. */
    var progress by mutableFloatStateOf(if (open) 1f else 0f)
        private set

    val isVisible by derivedStateOf { isOpen || progress > 0f }

    var miniCover by mutableStateOf(Rect.Zero)
    var fullCover by mutableStateOf(Rect.Zero)

    /** Of the open player, in pixels. */
    var height by mutableFloatStateOf(1f)

    /** The cover that moves is loaded, and has taken the place of the one in the mini player. */
    var coverIsMoving by mutableStateOf(false)

    private val mutex = MutatorMutex()

    /** Finishes opening or closing. [velocity] is in screen heights per second, positive upwards. */
    suspend fun settle(open: Boolean, velocity: Float = 0f) {
        isOpen = open
        mutex.mutate {
            animate(
                initialValue = progress,
                targetValue = if (open) 1f else 0f,
                initialVelocity = velocity,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.0005f),
            ) { value, _ -> progress = value.coerceIn(0f, 1f) }
        }
    }

    /** Stops where it is, under the finger. */
    suspend fun grab() = mutex.mutate(MutatePriority.UserInput) { }

    fun dragBy(fraction: Float) {
        progress = (progress + fraction).coerceIn(0f, 1f)
    }

    suspend fun close() {
        isOpen = false
        mutex.mutate { progress = 0f }
    }

    /** Opens at once, where there is no mini player to grow out of. */
    suspend fun show() {
        isOpen = true
        mutex.mutate { progress = 1f }
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState =
    rememberSaveable(saver = Saver({ it.isOpen }, { PlayerSheetState(it) })) { PlayerSheetState(open = false) }

/** Always visible above the navigation while something is in the playlist. */
@Composable
fun MiniPlayer(state: PlayerState, player: PlayerConnection, sheet: PlayerSheetState, onClick: () -> Unit) {
    val item = state.current ?: return
    DisposableEffect(sheet) {
        onDispose { sheet.miniCover = Rect.Zero }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.open_player), onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(start = ScreenMargin, end = 12.dp),
    ) {
        Cover(
            item.albumId,
            Modifier
                .size(MiniCover)
                .onGloballyPositioned { sheet.miniCover = it.boundsInRoot() }
                .graphicsLayer { alpha = if (sheet.coverIsMoving) 0f else 1f },
        )
        Column(Modifier.weight(1f)) {
            OneLine(item.title)
            SmallLine(item.artist)
        }
        LeftToRight {
            Row {
                PlayPause(state, player)
                ActionIcon(R.drawable.ic_next, stringResource(R.string.next_track), onClick = player::next)
            }
        }
    }
}

/** Playback goes from left to right in every language, also where the text goes the other way. */
@Composable
private fun LeftToRight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

/** The full-screen player. It slides up from the bottom while the cover grows out of the mini player. */
@Composable
fun PlayerSheet(
    state: PlayerState,
    player: PlayerConnection,
    sheet: PlayerSheetState,
    isFavourite: Boolean,
    /** Null when the track cannot be one. */
    onFavourite: (() -> Unit)?,
    trackLyrics: StateFlow<TrackLyrics?>,
    /** Stays on from one track to the next, also past those without lyrics. */
    lyricsOn: Boolean,
    onLyrics: (Boolean) -> Unit,
    /** Where the phone is folded, when it stands on a table. */
    table: Halves?,
    onPlaylist: () -> Unit,
) {
    val item = state.current
    LaunchedEffect(sheet.isVisible) {
        if (!sheet.isVisible) onLyrics(false)
    }
    LaunchedEffect(state.connected, item == null) {
        if (state.connected && item == null) sheet.close()
    }
    if (item == null || !sheet.isVisible) return

    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.settle(open = false) } }
    TopBackHandler(enabled = sheet.isOpen, onBack = close)

    var coverAlone by rememberSaveable { mutableStateOf(false) }

    val lyrics = lyricsOf(item, trackLyrics)
    val lyricsShown = lyricsOn && lyrics != null
    val turned by animateFloatAsState(if (lyricsShown) 1f else 0f)
    // While the player closes, the cover is back before it moves away.
    val lyricsAlpha = { turned * ((sheet.progress - 0.85f) / 0.15f).coerceIn(0f, 1f) }
    // On a table, a wide window has room for both.
    var beside by remember { mutableStateOf(false) }

    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    val title = stringResource(R.string.player)
    val line = MaterialTheme.colorScheme.outlineVariant

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { sheet.height = it.height.toFloat().coerceAtLeast(1f) },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                // Must come before the layer that moves, or the finger would be measured against a moving screen.
                .draggable(
                    rememberDraggableState { sheet.dragBy(-it / sheet.height) },
                    Orientation.Vertical,
                    onDragStarted = { sheet.grab() },
                    onDragStopped = { velocity ->
                        val open = if (velocity > flick) false else velocity < -flick || sheet.progress > 0.85f
                        sheet.settle(open, -velocity / sheet.height)
                    },
                )
                .graphicsLayer { translationY = (1f - sheet.progress) * size.height }
                .background(MaterialTheme.colorScheme.background)
                .drawBehind {
                    if (sheet.progress < 1f) drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                }
                // Behind the cover alone, the player must not be read out.
                .then(
                    if (coverAlone) Modifier.clearAndSetSemantics { } else Modifier.semantics { paneTitle = title },
                ),
        ) {
            PlayerContent(
                item,
                state,
                player,
                isFavourite,
                onFavourite,
                close,
                onPlaylist,
                lyricsShown = lyricsShown.takeIf { lyrics != null },
                onLyrics = { onLyrics(!lyricsOn) },
                onShowCover = { coverAlone = true },
                onCover = { sheet.fullCover = it },
                table = table,
                onBeside = { beside = it },
            ) {
                if (lyrics != null && (lyricsShown || turned > 0f)) {
                    LyricsView(
                        lyrics,
                        state,
                        player,
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = lyricsAlpha() },
                    )
                }
            }
        }
        MovingCover(item.albumId, sheet, { if (beside) 1f else 1f - lyricsAlpha() }, Modifier.align(AbsoluteAlignment.TopLeft))
        CoverAlone(item.albumId, coverAlone, from = sheet.fullCover, onClose = { coverAlone = false })
    }
}

/**
 * Receives Back before the screens underneath. The last to register is the first to be asked, and those screens, which
 * move between the layouts of a foldable phone, register at the very end of the first pass.
 */
@Composable
internal fun TopBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    var othersReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { othersReady = true }
    if (othersReady) BackHandler(enabled, onBack)
}

/** Null while they are read, or when the track has none. */
@Composable
private fun lyricsOf(item: MediaItem, trackLyrics: StateFlow<TrackLyrics?>): Lyrics? {
    val read by trackLyrics.collectAsStateWithLifecycle()
    return read?.takeIf { it.mediaId == item.mediaId }?.lyrics
}

/** The player as the right page of an open foldable phone. The lyrics and the playlist have the left one. */
@Composable
fun PlayerPage(
    state: PlayerState,
    player: PlayerConnection,
    isFavourite: Boolean,
    onFavourite: (() -> Unit)?,
    trackLyrics: StateFlow<TrackLyrics?>,
    lyricsOn: Boolean,
    onLyrics: (Boolean) -> Unit,
) {
    val item = state.current ?: return
    PlayerContent(
        item,
        state,
        player,
        isFavourite,
        onFavourite,
        onClose = null,
        onPlaylist = null,
        lyricsShown = lyricsOn.takeIf { lyricsOf(item, trackLyrics) != null },
        onLyrics = { onLyrics(!lyricsOn) },
        // It already takes the width of the page.
        onShowCover = null,
        onCover = { },
        cover = { Cover(item.albumId, Modifier.fillMaxSize()) },
    )
}

/** The lyrics as the left page. [otherwise] takes their place for tracks that have none. */
@Composable
fun LyricsPage(
    state: PlayerState,
    player: PlayerConnection,
    trackLyrics: StateFlow<TrackLyrics?>,
    onClose: () -> Unit,
    otherwise: @Composable () -> Unit,
) {
    val lyrics = state.current?.let { lyricsOf(it, trackLyrics) }
    if (lyrics == null) return otherwise()
    TopBackHandler(onBack = onClose)
    Column {
        ScreenHeader(stringResource(R.string.lyrics)) {
            ActionIcon(R.drawable.ic_close, stringResource(R.string.close), onClick = onClose)
        }
        LyricsView(
            lyrics,
            state,
            player,
            Modifier
                .fillMaxSize()
                .padding(start = ScreenMargin, end = ScreenMargin, top = 12.dp),
        )
    }
}

/** The cover and nothing else. It grows out of its place in the player, given by [from]. */
@Composable
private fun CoverAlone(albumId: Long, shown: Boolean, from: Rect, onClose: () -> Unit) {
    val grown by animateFloatAsState(if (shown) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow))
    TopBackHandler(enabled = shown, onBack = onClose)
    HideSystemBars(shown)
    if (!shown && grown == 0f) return

    val name = stringResource(R.string.cover)
    val ground = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(ground, alpha = grown.coerceIn(0f, 1f)) }
            // While it closes, a tap already belongs to the player again.
            .then(
                if (shown) {
                    Modifier
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = stringResource(R.string.close_cover),
                            onClick = onClose,
                        )
                        .semantics { contentDescription = name }
                } else {
                    Modifier
                },
            ),
    ) {
        Cover(
            albumId,
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!from.isEmpty) {
                        val scale = lerp(from.width / size.minDimension, 1f, grown)
                        scaleX = scale
                        scaleY = scale
                        translationX = lerp(from.center.x - size.width / 2, 0f, grown)
                        translationY = lerp(from.center.y - size.height / 2, 0f, grown)
                    }
                },
            shape = RectangleShape,
            whole = true,
        )
    }
}

/** They come back for a moment with a swipe from the edge. */
@Composable
internal fun HideSystemBars(hidden: Boolean) {
    val window = LocalActivity.current?.window ?: return
    if (!hidden) return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        val before = window.fillCutout()
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            if (before != null) window.fillCutout(before)
        }
    }
}

/** Without this, a full screen has a black band beside the camera. Returns how it was. */
internal fun Window.fillCutout(mode: Int? = null): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    val before = attributes.layoutInDisplayCutoutMode
    attributes = attributes.apply {
        layoutInDisplayCutoutMode = mode ?: WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    return before
}

@Composable
private fun MovingCover(albumId: Long, sheet: PlayerSheetState, opacity: () -> Float, modifier: Modifier = Modifier) {
    val full = sheet.fullCover
    if (full.isEmpty) return
    DisposableEffect(sheet) {
        onDispose { sheet.coverIsMoving = false }
    }
    Cover(
        albumId,
        modifier
            .size(with(LocalDensity.current) { full.width.toDp() })
            .graphicsLayer {
                alpha = if (sheet.coverIsMoving) opacity() else 0f
                // Without a mini player, it only slides with the rest.
                val mini = sheet.miniCover.takeUnless { it.isEmpty } ?: full.translate(0f, sheet.height)
                val scale = lerp(mini.width / full.width, 1f, sheet.progress)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationX = lerp(mini.left, full.left, sheet.progress)
                translationY = lerp(mini.top, full.top, sheet.progress)
            },
        onShown = { sheet.coverIsMoving = true },
    )
}

/**
 * The place of the cover is kept for [lyrics], and reported through [onCover]. In the player that slides, the cover
 * itself is drawn on top, by [MovingCover]; elsewhere it is [cover].
 */
@Composable
private fun PlayerContent(
    item: MediaItem,
    state: PlayerState,
    player: PlayerConnection,
    isFavourite: Boolean,
    onFavourite: (() -> Unit)?,
    onClose: (() -> Unit)?,
    onPlaylist: (() -> Unit)?,
    /** Null when the track has none. */
    lyricsShown: Boolean?,
    onLyrics: () -> Unit,
    onShowCover: (() -> Unit)?,
    onCover: (Rect) -> Unit,
    table: Halves? = null,
    /** Whether the lyrics are beside the cover rather than in its place. */
    onBeside: (Boolean) -> Unit = { },
    cover: @Composable () -> Unit = { },
    lyrics: @Composable () -> Unit = { },
) {
    // Unlike the position on screen, the position in this box does not change while the player slides.
    var box by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val coverName = stringResource(R.string.cover)
    val showCover = stringResource(R.string.show_cover)
    fun place(hidden: Boolean) = Modifier
        .aspectRatio(1f)
        .then(
            if (hidden || onShowCover == null) {
                Modifier
            } else {
                Modifier
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = showCover,
                        onClick = onShowCover,
                    )
                    .semantics { contentDescription = coverName }
            },
        )
        .onGloballyPositioned { place -> box?.takeIf { it.isAttached }?.let { onCover(it.localBoundingBoxOf(place)) } }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPlaced { box = it }
            .then(if (table == null) Modifier.safeDrawingPadding() else Modifier),
    ) {
        val wide = maxWidth >= 600.dp
        SideEffect { onBeside(table != null && wide) }
        if (table != null) {
            TablePlayer(
                table,
                upper = {
                    if (wide) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally),
                            modifier = Modifier.padding(horizontal = 40.dp, vertical = 24.dp),
                        ) {
                            Box(place(hidden = false)) { cover() }
                            if (lyricsShown == true) Box(Modifier.weight(1f)) { lyrics() }
                        }
                    } else {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = ScreenMargin, vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(place(hidden = lyricsShown == true)) { cover() }
                            Box(Modifier.matchParentSize()) { lyrics() }
                        }
                    }
                },
                lower = {
                    if (wide) {
                        Row(Modifier.padding(start = 40.dp, end = 28.dp, top = 24.dp)) {
                            TrackNames(item, titleLines = 1, Modifier.weight(1f))
                            PlayerTools(state, player, lyricsShown, onLyrics)
                            if (onFavourite != null) FavouriteAction(isFavourite, onFavourite)
                            if (onPlaylist != null) PlaylistAction(onPlaylist)
                        }
                    } else {
                        PlayerHeader(state, player, onClose, onPlaylist, lyricsShown, onLyrics)
                        TrackTitle(item, titleLines = 1, isFavourite, onFavourite)
                    }
                    LeftToRight {
                        SeekBar(state, player, Modifier.padding(horizontal = if (wide) 16.dp else 0.dp))
                        Controls(state, player, Modifier.widthIn(max = 528.dp).padding(bottom = 16.dp))
                    }
                },
            )
        } else if (maxWidth > maxHeight) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = ScreenMargin, vertical = 16.dp),
            ) {
                Box(place(hidden = lyricsShown == true).weight(1f, fill = false)) {
                    cover()
                    lyrics()
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    PlayerHeader(state, player, onClose, onPlaylist, lyricsShown, onLyrics)
                    TrackTitle(item, titleLines = 1, isFavourite, onFavourite)
                    LeftToRight {
                        SeekBar(state, player)
                        Controls(state, player)
                    }
                }
            }
        } else {
            // Short phones give the space to the cover rather than to the gaps.
            val roomy = maxHeight >= 720.dp
            Column {
                PlayerHeader(state, player, onClose, onPlaylist, lyricsShown, onLyrics, Modifier.padding(top = 16.dp))
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .padding(start = ScreenMargin, end = ScreenMargin, top = if (roomy) 48.dp else 12.dp)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(place(hidden = lyricsShown == true)) { cover() }
                    // As wide as the title, also where the cover is not.
                    Box(Modifier.matchParentSize()) { lyrics() }
                }
                TrackTitle(item, titleLines = 2, isFavourite, onFavourite, Modifier.padding(top = if (roomy) 36.dp else 20.dp))
                LeftToRight {
                    SeekBar(state, player, Modifier.padding(top = if (roomy) 18.dp else 4.dp))
                    // The buttons for long recordings take their room from this gap.
                    val gap = if (state.current?.keepsPlace == true) 4.dp else 32.dp
                    Controls(state, player, Modifier.padding(top = if (roomy) gap else 8.dp, bottom = 16.dp))
                }
            }
        }
    }
}

/** What is looked at above the fold, what is touched below it, on the half that lies on the table. */
@Composable
private fun TablePlayer(fold: Halves, upper: @Composable () -> Unit, lower: @Composable ColumnScope.() -> Unit) {
    val insets = WindowInsets.safeDrawing
    val density = LocalDensity.current
    Column(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(with(density) { fold.first.toDp() })
                .windowInsetsPadding(insets.only(WindowInsetsSides.Top)),
            contentAlignment = Alignment.Center,
        ) {
            upper()
        }
        Spacer(Modifier.height(with(density) { fold.gap.toDp() }))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))
                .padding(vertical = 8.dp),
            content = lower,
        )
    }
}

@Composable
private fun PlayerHeader(
    state: PlayerState,
    player: PlayerConnection,
    onClose: (() -> Unit)?,
    onPlaylist: (() -> Unit)?,
    lyricsShown: Boolean?,
    onLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        if (onClose != null) ActionIcon(R.drawable.ic_down, stringResource(R.string.close_player), onClick = onClose)
        Spacer(Modifier.weight(1f))
        PlayerTools(state, player, lyricsShown, onLyrics)
        if (onPlaylist != null) PlaylistAction(onPlaylist)
    }
}

@Composable
private fun PlayerTools(state: PlayerState, player: PlayerConnection, lyricsShown: Boolean?, onLyrics: () -> Unit) {
    if (lyricsShown != null) {
        ActionIcon(
            R.drawable.ic_lyrics,
            stringResource(R.string.lyrics),
            tint = with(MaterialTheme.colorScheme) { if (lyricsShown) onBackground else onSurfaceVariant },
            state = stringResource(if (lyricsShown) R.string.on else R.string.off),
            onClick = onLyrics,
        )
    }
    SpeedAction(state.speed, player::setSpeed)
    SleepAction(state.sleep, player::setSleep)
}

@Composable
private fun PlaylistAction(onClick: () -> Unit) =
    ActionIcon(R.drawable.ic_playlist, stringResource(R.string.open_playlist), onClick = onClick)

@Composable
private fun FavouriteAction(isFavourite: Boolean, onClick: () -> Unit) = ActionIcon(
    if (isFavourite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
    stringResource(R.string.favourite),
    state = stringResource(if (isFavourite) R.string.on else R.string.off),
    onClick = onClick,
)

/** "1.25×" */
@Composable
private fun SpeedAction(speed: Float, onSpeed: (Float) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getInstance(locale) }
    fun name(speed: Float) = "${number.format(speed)}×"
    val label = stringResource(R.string.speed)
    Box {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clickable(role = Role.Button) { menuOpen = true }
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .padding(horizontal = 8.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = name(speed)
                },
        ) {
            Text(
                name(speed),
                style = MaterialTheme.typography.labelLarge,
                color = with(MaterialTheme.colorScheme) { if (speed == 1f) onSurfaceVariant else onBackground },
            )
        }
        PlainMenu(menuOpen, SPEEDS.map { name(it) to { onSpeed(it) } }, onDismiss = { menuOpen = false })
    }
}

@Composable
private fun SleepAction(sleep: Sleep?, onSleep: (Sleep?) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val left by produceState("", sleep) {
        while (sleep is Sleep.At) {
            val ms = sleep.at - SystemClock.elapsedRealtime()
            value = minutesLeft(ms).toString()
            // Until the number changes.
            delay((ms - 1).mod(60_000L) + 1)
        }
    }
    val state = when (sleep) {
        is Sleep.At -> stringResource(R.string.minutes, left.toIntOrNull() ?: 1)
        Sleep.AtEndOfTrack -> stringResource(R.string.sleep_end)
        null -> stringResource(R.string.off)
    }
    val name = stringResource(R.string.sleep_timer)
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clickable(role = Role.Button) { menuOpen = true }
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp)
                .clearAndSetSemantics {
                    contentDescription = name
                    stateDescription = state
                },
        ) {
            val color = with(MaterialTheme.colorScheme) { if (sleep == null) onSurfaceVariant else onBackground }
            Icon(painterResource(R.drawable.ic_sleep), contentDescription = null, tint = color)
            if (sleep is Sleep.At) Text(state, style = MaterialTheme.typography.labelLarge)
            if (sleep == Sleep.AtEndOfTrack) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp))
            }
        }
        PlainMenu(
            menuOpen,
            buildList {
                listOf(15, 30, 45, 60).forEach { minutes ->
                    add(stringResource(R.string.minutes, minutes) to { onSleep(Sleep.after(minutes)) })
                }
                add(stringResource(R.string.sleep_end) to { onSleep(Sleep.AtEndOfTrack) })
                if (sleep != null) add(stringResource(R.string.sleep_off) to { onSleep(null) })
            },
            onDismiss = { menuOpen = false },
        )
    }
}

@Composable
private fun TrackTitle(
    item: MediaItem,
    titleLines: Int,
    isFavourite: Boolean,
    onFavourite: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // The heart is in line with the end of the seek bar.
    Row(modifier.padding(start = ScreenMargin, end = 12.dp)) {
        TrackNames(item, titleLines, Modifier.weight(1f))
        if (onFavourite != null) FavouriteAction(isFavourite, onFavourite)
    }
}

@Composable
private fun TrackNames(item: MediaItem, titleLines: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            item.title,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
        OneLine(item.artist, Modifier.padding(top = 4.dp))
        SmallLine(item.mediaMetadata.albumTitle?.toString().orEmpty())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(state: PlayerState, player: PlayerConnection, modifier: Modifier = Modifier) {
    val position by rememberPosition(state, player)
    // Follows the finger. The player only moves when it lifts, so the sound does not stutter.
    var dragged by remember(state.index, state.current?.mediaId) { mutableStateOf<Float?>(null) }

    val duration = state.durationMs.coerceAtLeast(1)
    val shown = (dragged?.toLong() ?: position).coerceIn(0, duration)
    val elapsed = formatDuration(shown)
    // The length shown on the album page, which can differ from the player's by a few milliseconds.
    val total = formatDuration(state.current?.trackDurationMs?.takeIf { it > 0 } ?: state.durationMs)
    val label = stringResource(R.string.track_position)
    val spoken = stringResource(R.string.position_of_duration, elapsed, total)
    Column(modifier) {
        LineSlider(
            shown.toFloat(),
            0f..duration.toFloat(),
            label,
            spoken,
            onChange = { dragged = it },
            onDone = {
                dragged?.let { player.seekTo(it.toLong()) }
                dragged = null
            },
        )
        Box {
            // The slider already gives both times to screen readers.
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenMargin)
                    .clearAndSetSemantics { },
            ) {
                SmallLine(elapsed)
                SmallLine(total)
            }
            if (state.current?.keepsPlace == true) {
                Row(Modifier.align(Alignment.TopCenter), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    ActionIcon(R.drawable.ic_back_15, stringResource(R.string.back_15), iconSize = 28.dp, onClick = player::back15)
                    ActionIcon(R.drawable.ic_forward_30, stringResource(R.string.forward_30), iconSize = 28.dp, onClick = player::forward30)
                }
            }
        }
    }
}

/** Read again each time the app comes back to the front, so it is right from the first frame. */
@Composable
internal fun rememberPosition(state: PlayerState, player: PlayerConnection): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(player.positionMs, state.index, state.current?.mediaId, state.isPlaying, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = player.positionMs
                delay(200)
            }
        }
    }
}

@Composable
private fun Controls(state: PlayerState, player: PlayerConnection, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    fun tint(on: Boolean) = if (on) colors.onBackground else colors.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        ActionIcon(
            R.drawable.ic_shuffle,
            stringResource(R.string.shuffle),
            onClick = player::toggleShuffle,
            tint = tint(state.shuffle),
            state = stringResource(if (state.shuffle) R.string.on else R.string.off),
        )
        ActionIcon(
            R.drawable.ic_previous,
            stringResource(R.string.previous_track),
            onClick = player::previous,
            iconSize = 32.dp,
        )
        PlayPause(state, player, size = 72.dp, iconSize = 52.dp)
        ActionIcon(R.drawable.ic_next, stringResource(R.string.next_track), onClick = player::next, iconSize = 32.dp)
        ActionIcon(
            if (state.repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            stringResource(R.string.repeat),
            onClick = player::nextRepeatMode,
            tint = tint(state.repeat != Player.REPEAT_MODE_OFF),
            state = stringResource(
                when (state.repeat) {
                    Player.REPEAT_MODE_ALL -> R.string.repeat_all
                    Player.REPEAT_MODE_ONE -> R.string.repeat_one
                    else -> R.string.off
                },
            ),
        )
    }
}

@Composable
private fun PlayPause(state: PlayerState, player: PlayerConnection, size: Dp = 48.dp, iconSize: Dp = 24.dp) {
    ActionIcon(
        if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
        stringResource(if (state.isPlaying) R.string.pause else R.string.play),
        onClick = player::togglePlay,
        size = size,
        iconSize = iconSize,
    )
}
