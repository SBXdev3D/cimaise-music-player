package io.github.sbxdev3d.cimaise.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.hoursAndMinutes
import io.github.sbxdev3d.cimaise.playback.albumArt
import kotlin.math.abs

val CoverShape = RoundedCornerShape(2.dp)
val ScreenMargin = 24.dp

/**
 * The title already names the album next to it, so the cover itself is silent for screen readers.
 * [whole] shows a picture that is not square without cutting its edges.
 * [onShown] is called once there is something to draw, or nothing more to wait for.
 */
@Composable
fun Cover(
    albumId: Long,
    modifier: Modifier = Modifier,
    shape: Shape = CoverShape,
    whole: Boolean = false,
    onShown: () -> Unit = {},
) {
    val context = LocalContext.current
    val request = remember(context, albumId) {
        val uri = albumArt(albumId)
        ImageRequest.Builder(context)
            .data(uri)
            // A copy already loaded at another size is shown while this one loads.
            .placeholderMemoryCacheKey(uri.toString())
            .build()
    }
    val ink = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = if (whole) ContentScale.Fit else ContentScale.Crop,
        error = remember(ink) { RecordPainter(ink) },
        onLoading = { if (it.painter != null) onShown() },
        onSuccess = { onShown() },
        onError = { onShown() },
        modifier = modifier
            .clip(shape)
            .background(if (whole) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** Stands in for a missing cover: a record in thin lines, at any size. */
private class RecordPainter(private val color: Color) : Painter() {
    override val intrinsicSize: Size get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        val line = Stroke(width = (side / 90).coerceAtLeast(1f))
        drawCircle(color, radius = side * 0.3f, style = line)
        drawCircle(color, radius = side * 0.11f, style = line)
        drawCircle(color, radius = side * 0.02f)
    }
}

@Composable
fun ActionIcon(
    @DrawableRes icon: Int,
    label: String,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    state: String? = null,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .semantics { if (state != null) stateDescription = state },
    ) {
        Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(iconSize), tint = tint)
    }
}

/** Whether going back shows the player again, on the right page of an open foldable phone. */
val LocalBackCloses = staticCompositionLocalOf { false }

@Composable
fun BackAction(onBack: () -> Unit) {
    if (LocalBackCloses.current) {
        ActionIcon(R.drawable.ic_close, stringResource(R.string.close), onClick = onBack)
    } else {
        ActionIcon(R.drawable.ic_back, stringResource(R.string.back), onClick = onBack)
    }
}

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (onBack == null) ScreenMargin else 12.dp, end = 12.dp, top = 16.dp)
            .heightIn(min = 48.dp),
    ) {
        if (onBack != null) BackAction(onBack)
        Text(
            title,
            style = MaterialTheme.typography.headlineLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        actions()
    }
}

@Composable
fun SectionTitle(@StringRes title: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .padding(horizontal = ScreenMargin)
            .semantics { heading() },
    )
}

@Composable
fun AlbumTile(
    album: Album,
    onClick: () -> Unit,
    actions: PlaylistActions,
    modifier: Modifier = Modifier,
    showText: Boolean = true,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuOpen = true },
                onLongClickLabel = stringResource(R.string.more_actions),
            )
            .semantics { if (!showText) contentDescription = "${album.title}, ${album.band}" },
    ) {
        Cover(
            album.id,
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        if (showText) {
            Spacer(Modifier.height(10.dp))
            OneLine(album.title)
            SmallLine(album.band)
        }
        PlaylistMenu(menuOpen, album.tracks, actions, onDismiss = { menuOpen = false })
    }
}

/** A row closed by a fine line, used by every list in the app. */
@Composable
fun LineRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    actions: List<CustomAccessibilityAction> = emptyList(),
    content: @Composable RowScope.() -> Unit,
) {
    val longClickLabel = stringResource(R.string.more_actions)
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier
                            .semantics { if (actions.isNotEmpty()) customActions = actions }
                            .combinedClickable(
                                onClick = onClick,
                                onLongClick = onLongClick,
                                onLongClickLabel = longClickLabel.takeIf { onLongClick != null },
                            )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = ScreenMargin)
                .heightIn(min = 60.dp),
            content = content,
        )
        HorizontalDivider(
            Modifier.padding(horizontal = ScreenMargin),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/** The playing track is shown by its weight. */
@Composable
fun TrackTitle(title: String, isPlaying: Boolean, maxLines: Int = 1) {
    Text(
        title,
        style = if (isPlaying) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun SearchAction(onSearch: () -> Unit) =
    ActionIcon(R.drawable.ic_search, stringResource(R.string.search), onClick = onSearch)

/** "6 h 42 min", "48 min", "< 1 min" */
@Composable
fun formatListening(ms: Long): String {
    val (hours, minutes) = hoursAndMinutes(ms)
    return when {
        hours > 0 -> stringResource(R.string.hours_and_minutes, hours, minutes)
        minutes == 0 && ms > 0 -> stringResource(R.string.under_a_minute)
        else -> stringResource(R.string.minutes, minutes)
    }
}

@Composable
fun OneLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
fun SmallLine(
    text: String,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified,
    maxLines: Int = 1,
) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A plain text button with its icon. */
@Composable
fun TextAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun Message(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = ScreenMargin, vertical = 20.dp),
    )
}

private val Thumb = 13.dp

/** A fine line with a round thumb. */
@Composable
fun LineSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    spoken: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    onDone: () -> Unit = {},
) {
    val ink = MaterialTheme.colorScheme.onBackground
    val line = MaterialTheme.colorScheme.outlineVariant
    val slider = remember(range, steps) { SliderState(value, steps, trackRange = range) }
    SideEffect { slider.value = value }
    Slider(
        state = slider,
        onValueChange = onChange,
        onValueChangeFinished = onDone,
        thumb = {
            Spacer(
                Modifier
                    .size(Thumb)
                    .background(ink, CircleShape),
            )
        },
        track = {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .drawBehind {
                        drawRect(line)
                        // From the middle when both sides of it mean something.
                        val start = size.width * ((0f - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                        val end = size.width * slider.coercedValueAsFraction
                        val left = minOf(start, end).let { if (layoutDirection == LayoutDirection.Rtl) size.width - maxOf(start, end) else it }
                        drawRect(ink, Offset(left, 0f), Size(abs(end - start), size.height))
                    },
            )
        },
        modifier = modifier
            // The line itself starts at the margin: the thumb is centred on its ends.
            .padding(horizontal = ScreenMargin - Thumb / 2)
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = label
                stateDescription = spoken
            },
    )
}
