package com.nerfherder.walkthor.ui

import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow

// Both screens as one picture: the top one is 960 by 540, the bottom one 620 by 540 centred
// under it, with a gap between them about as tall as 24.
private const val WHOLE_H = 1104f / 540f
private const val WHOLE_W = 960f / 540f
private const val LOWER_AT = 564f / 540f
/** Wider than this, a picture would lose too much to fill both screens: each shows it in full instead. */
private const val WIDEST = 2f

/** Fills both screens with one picture (or, for a very wide one, this screen with all of it). */
private object WholeScale : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        if (srcSize.width <= 0f || srcSize.height <= 0f) return ScaleFactor(1f, 1f)
        val k = if (srcSize.width / srcSize.height > WIDEST) maxOf(dstSize.width / srcSize.width, dstSize.height / srcSize.height)
        else maxOf(dstSize.height * WHOLE_W / srcSize.width, dstSize.height * WHOLE_H / srcSize.height)
        return ScaleFactor(k, k)
    }
}

/** Which part of that picture this screen is the window onto. */
private class WholePart(val top: Boolean) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset {
        val x = (space.width - size.width) / 2
        val whole = space.height * WHOLE_H
        // (Not tall enough for both: this screen has it to itself, in the middle.)
        if (size.height < whole - 2f) return IntOffset(x, (space.height - size.height) / 2)
        val y = -(size.height - whole) / 2f - if (top) 0f else space.height * LOWER_AT
        return IntOffset(x, y.toInt())
    }
}

/**
 * A game's art behind the games ([top]: on the top screen, else the bottom one), as one picture
 * running down both screens. [alpha] is read as it's drawn. [onWhole]: told whether it does run
 * across both (very wide pictures don't).
 */
@Composable
internal fun ArtLayer(picture: Any, top: Boolean, tilt: Tilt?, modifier: Modifier = Modifier, onWhole: (Boolean) -> Unit = {}, tint: androidx.compose.ui.graphics.ColorFilter? = null, alpha: () -> Float) {
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).build(),
        contentDescription = null,
        contentScale = WholeScale,
        alignment = remember(top) { WholePart(top) },
        colorFilter = tint,
        onSuccess = { s ->
            val d = s.result.drawable
            if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) onWhole(d.intrinsicWidth.toFloat() / d.intrinsicHeight <= WIDEST)
        },
        modifier = modifier.fillMaxSize().graphicsLayer {
            this.alpha = alpha()
            clip = true
            if (tilt != null) {
                heroMotion(this, 0f, 1f, tilt)
                // Grows away from where the screens meet, and moves by the same amount on both, so
                // the picture still lines up there.
                transformOrigin = TransformOrigin(0.5f, if (top) 1f else 0f)
                translationX = tilt.x.floatValue * 0.025f * size.height * WHOLE_W
                translationY = 0f
            }
        },
    )
}

/**
 * The art behind the disc on the top screen: sharp and in full colour, filling this screen on its
 * own (made to fill both, it was twice the size and soft). What's in the middle of it sits a
 * little to the left, clear of the words. [strength] is read as it's drawn.
 */
@Composable
internal fun SharpArt(picture: Any, tilt: Tilt?, tint: androidx.compose.ui.graphics.ColorFilter? = null, strength: () -> Float) {
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).allowRgb565(false).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = androidx.compose.ui.BiasAlignment(0.2f, -0.1f),
        colorFilter = tint,
        modifier = Modifier.fillMaxSize().graphicsLayer {
            alpha = strength()
            clip = true
            if (tilt != null) heroMotion(this, 0f, 1f, tilt)
        },
    )
}

/**
 * Starting a game, its art comes up from dim to full brightness on both screens; coming back from
 * one, it dims back down behind your games.
 */
internal object Lights {
    /** When you last came back from a game (uptime), or 0. */
    val backAt = MutableStateFlow(0L)
    fun cameBack() { backAt.value = android.os.SystemClock.uptimeMillis() }

    private fun ramp(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    /** How far up they are, [t] of the way through a launch. */
    fun during(t: Float, top: Boolean) = ramp(t, 0.02f, 0.42f) * if (top) 1f else 1f - ramp(t, 0.84f, 1f)
}

/** The art at full brightness, over the dim one, while the lights are up (see [Lights]). */
@Composable
internal fun BoxScope.LightsUp(picture: Any?, top: Boolean) {
    picture ?: return
    val launching by Frontend.launching.collectAsState()
    val back by Lights.backAt.collectAsState()
    fun fresh(at: Long) = at != 0L && android.os.SystemClock.uptimeMillis() - at < 2_500
    // (From the first frame, so a screen opening as you come back opens lit.)
    val after = remember { Animatable(if (fresh(back)) 1f else 0f) }
    LaunchedEffect(back) {
        if (!fresh(back)) { after.snapTo(0f); return@LaunchedEffect }
        after.snapTo(1f)
        after.animateTo(0f, tween(1_100, delayMillis = 250, easing = FastOutSlowInEasing))
    }
    if (launching == null && after.value == 0f) return
    val amount = { launching?.let { Lights.during(it, top) } ?: after.value }
    // (All of the picture on each screen, rather than its part of the one that runs across both.)
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).build(),
        contentDescription = null, contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize().graphicsLayer { alpha = amount() },
    )
    // Softly darker round the outside (not where the screens meet).
    Box(
        Modifier.matchParentSize().graphicsLayer { alpha = amount() }.background(
            if (top) Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.4f to Color.Transparent)
            else Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)),
        ),
    )
    // The texture over it, white so it shows on the bright art (and all the way down: there are no words here).
    FineTexture(top, Color.White, Modifier.graphicsLayer { alpha = amount() }, words = false)
}

/**
 * Left alone for a minute on your games or apps: a very large clock cut out of the art of the game
 * you were on, up top, and next to nothing on the bottom screen. A touch or any button brings it all back
 * (and does nothing else).
 */
object AtRest {
    val on = MutableStateFlow(false)
    val wanted = MutableStateFlow(true)
    private fun prefs(c: Context) = c.getSharedPreferences("at_rest", Context.MODE_PRIVATE)
    fun load(c: Context) { wanted.value = prefs(c).getBoolean("on", true) }
    fun set(c: Context, v: Boolean) { prefs(c).edit().putBoolean("on", v).apply(); wanted.value = v; if (!v) on.value = false }

    @Volatile private var wokeAt = 0L
    /** Something was pressed or touched. */
    fun poke() { if (on.value) { wokeAt = android.os.SystemClock.uptimeMillis(); on.value = false } }
    /** Whether a press or touch that began at [downTime] is the one that brought things back (so it does only that). */
    fun woke(downTime: Long) = wokeAt != 0L && downTime in (wokeAt - 1_000)..(wokeAt + 30)
}

@Composable
internal fun BoxScope.AtRestTop() {
    val on by AtRest.on.collectAsState()
    AnimatedVisibility(on, Modifier.matchParentSize(), enter = fadeIn(tween(1_400)), exit = fadeOut(tween(260))) {
        val spot by Frontend.spotlight.collectAsState()
        AtRestClock(spot?.let { it.hero ?: it.cover })
    }
}

@Composable
internal fun AtRestClock(picture: Any?, showing: String? = null) {
    val context = LocalContext.current
    val (clock, battery) = rememberClock()
    val time = showing ?: clock
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Avatars.load(context) }
    val meShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
    // It moves over a little every minute, so nothing stays lit in the same place for hours.
    val minute = (System.currentTimeMillis() / 60_000L).toInt()
    val dx = ((minute % 7) - 3) * 4; val dy = ((minute / 7) % 5 - 2) * 4
    // (The digits very large, and AM or PM with the date below.)
    val digits = time.takeWhile { it.isDigit() || it == ':' || it == '.' }.ifEmpty { time }
    val half = time.removePrefix(digits).trim()
    val color = rememberArtColor(picture as? android.net.Uri, Color.White)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val size = with(androidx.compose.ui.platform.LocalDensity.current) { 296.dp.toSp() }
    val written = remember(digits, size, AppFont.family) {
        measurer.measure(digits, androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, fontWeight = FontWeight.ExtraBold, fontSize = size, letterSpacing = (-0.015).em), softWrap = false, maxLines = 1)
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        FineTexture(top = true, TextureInk, Modifier.graphicsLayer { translationX = dx.dp.toPx(); translationY = dy.dp.toPx(); scaleX = 1.05f; scaleY = 1.06f }, strength = TEXTURE, words = false)
        // The game's art, only where the digits are.
        Box(
            Modifier.fillMaxSize().offset(dx.dp, dy.dp)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    if (picture == null) drawRect(Brush.verticalGradient(0f to Color.White, 1f to Color(0xFF8E929B))) else drawContent()
                    // (Dark art's lifted in its own colour, so the time can always be read.)
                    if (picture != null) drawRect(color.copy(alpha = 0.26f), blendMode = androidx.compose.ui.graphics.BlendMode.Screen)
                    val c = drawContext.canvas
                    c.saveLayer(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, this.size), androidx.compose.ui.graphics.Paint().apply { blendMode = androidx.compose.ui.graphics.BlendMode.DstIn })
                    drawText(written, Color.Black, topLeft = androidx.compose.ui.geometry.Offset(46.dp.toPx(), this.size.height * 0.665f - written.firstBaseline))
                    c.restore()
                },
        ) {
            if (picture != null) AsyncImage(
                model = coil.request.ImageRequest.Builder(context).data(picture).allowRgb565(false).build(), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val date = java.text.SimpleDateFormat("EEEE, MMMM d", java.util.Locale.getDefault()).format(java.util.Date())
        Row(Modifier.align(Alignment.BottomStart).offset(dx.dp, dy.dp).padding(start = 57.dp, bottom = 70.dp), verticalAlignment = Alignment.Bottom) {
            if (half.isNotEmpty()) Text(half, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 16.dp))
            Text(listOfNotNull(date, battery?.let { "$it% battery" }).joinToString(", "), color = Color.White.copy(alpha = 0.8f), fontSize = 19.sp, fontWeight = FontWeight.Light)
        }
        // Your avatar, asleep beside it; or, with four digits filling the screen, smaller under the end of them.
        if (meShown) {
            val screen = androidx.compose.ui.platform.LocalConfiguration.current
            val large = screen.screenHeightDp.dp * 0.6f
            val left = screen.screenWidthDp.dp - 46.dp - with(androidx.compose.ui.platform.LocalDensity.current) { written.size.width.toDp() }
            val beside = left > large / 2 + 44.dp
            SleepingAvatar(
                if (beside) large else screen.screenHeightDp.dp * 0.28f,
                Modifier.align(Alignment.BottomEnd).offset(dx.dp, dy.dp).padding(end = if (beside) 26.dp else 48.dp, bottom = 22.dp),
            )
        }
    }
}

@Composable
internal fun BoxScope.AtRestBottom() {
    val on by AtRest.on.collectAsState()
    AnimatedVisibility(on, Modifier.matchParentSize(), enter = fadeIn(tween(1_400)), exit = fadeOut(tween(260))) {
        val spot by Frontend.spotlight.collectAsState()
        AtRestLower(spot)
    }
}

@Composable
internal fun AtRestLower(spot: Spotlight?) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Color.Black), Arrangement.Center, Alignment.CenterHorizontally) {
        if (spot != null) {
            // In the shape your games are in: a bubble, a cover, a square…
            val layout by GamesLayout.current.collectAsState()
            LaunchedEffect(Unit) { GamesLayout.load(context) }
            val shape = when (layout) {
                GamesLayout.BUBBLES, GamesLayout.WHEEL -> CircleShape
                GamesLayout.SHELF -> RoundedCornerShape(8.dp)
                GamesLayout.GRID -> RoundedCornerShape(8.dp)
                GamesLayout.LIST -> RoundedCornerShape(18.dp)
            }
            val at = if (layout == GamesLayout.SHELF) Modifier.size(100.dp, 141.dp) else Modifier.size(120.dp)
            if (spot.cover != null) AsyncImage(
                model = coil.request.ImageRequest.Builder(context).data(spot.cover).build(), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = at.clip(shape).graphicsLayer { alpha = 0.4f },
            )
            Text(spot.folder?.name ?: spot.rom.title, color = Color.White.copy(alpha = 0.45f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 20.dp, start = 40.dp, end = 40.dp))
        }
    }
}
