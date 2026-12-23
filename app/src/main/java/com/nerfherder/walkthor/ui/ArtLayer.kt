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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
internal fun ArtLayer(picture: Any, top: Boolean, tilt: Tilt?, modifier: Modifier = Modifier, onWhole: (Boolean) -> Unit = {}, alpha: () -> Float) {
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).build(),
        contentDescription = null,
        contentScale = WholeScale,
        alignment = remember(top) { WholePart(top) },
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
}

/** A system, for its page on the top screen as you come to it: a few of its games, the most played first. */
data class SystemPage(val key: String, val name: String, val count: Int, val playedMs: Long, val games: List<Piece>) {
    data class Piece(val title: String, val look: String, val cover: Uri?, val media: Uri?)

    /** "15 games, 86 hours played". */
    val line: String get() {
        val h = (playedMs / 3_600_000L).toInt()
        val played = when {
            h >= 2 -> "$h hours played"
            h == 1 -> "1 hour played"
            else -> com.nerfherder.walkthor.data.GamePlays.timeText(playedMs)?.let { "$it played" }
        }
        return listOfNotNull(if (count == 1) "1 game" else "$count games", played).joinToString(", ")
    }

    companion object {
        /** "Nintendo GameCube" as you'd say it: "GameCube" (but "Nintendo 64" stays). */
        fun shortName(name: String): String {
            val maker = listOf("Nintendo ", "Sony ", "Sega ", "Microsoft ").firstOrNull { name.startsWith(it) } ?: return name
            val rest = name.removePrefix(maker)
            return if (rest.length <= 3 || rest.first().isDigit() || rest.startsWith("Entertainment")) name else rest
        }
    }
}

/** Shows a system's page for a moment when the games are arranged by system and you come to another one. */
@Composable
internal fun BoxScope.SystemPages(spot: Spotlight?) {
    val arrange by Frontend.arrange.collectAsState()
    var last by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableStateOf<SystemPage?>(null) }
    var up by remember { mutableStateOf(false) }
    LaunchedEffect(spot?.rom?.id) {
        val now = spot?.page
        val moved = now != null && last != null && now.key != last
        if (now != null) last = now.key
        if (arrange != Arrange.SYSTEM || !moved) { up = false; return@LaunchedEffect }
        page = now; up = true
        kotlinx.coroutines.delay(1_350)
        up = false
    }
    val launching by Frontend.launching.collectAsState()
    AnimatedVisibility(up && launching == null, Modifier.matchParentSize(), enter = fadeIn(tween(160)), exit = fadeOut(tween(420))) {
        page?.let { SystemPageBody(it) }
    }
}

@Composable
internal fun SystemPageBody(p: SystemPage) {
    val color = SystemColors.color(p.key)
    val short = SystemPage.shortName(p.name)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Its colour, glowing up from where the two screens meet.
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.radialGradient(
                listOf(color.copy(alpha = 0.62f), color.copy(alpha = 0.26f), color.copy(alpha = 0f)),
                center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 1.08f), radius = size.width * 0.62f,
            ))
        })
        Column(Modifier.align(Alignment.Center).offset(y = (-34).dp).padding(horizontal = 50.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val size = when { short.length > 26 -> 50.sp; short.length > 15 -> 68.sp; else -> 104.sp }
            Text(
                short, color = Color.White, fontSize = size, lineHeight = size * 1.04f, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(p.line, color = Color.White.copy(alpha = 0.85f), fontSize = 19.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(top = 14.dp))
        }
        // A few of its games, as discs or cartridges, half risen from the bottom edge.
        Row(Modifier.align(Alignment.BottomCenter).offset(y = 74.dp).fillMaxWidth().padding(horizontal = 60.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            p.games.forEachIndexed { i, g ->
                val rise = -14f * (1f - kotlin.math.abs(i - (p.games.size - 1) / 2f) / 2.5f)
                Box(Modifier.offset(y = rise.dp).width(150.dp), contentAlignment = Alignment.Center) {
                    when (val m = mediaFor(g.look)) {
                        null -> Box(Modifier.size(140.dp).clip(RoundedCornerShape(12.dp))) { CoverArt(g.cover, g.title, Modifier.fillMaxSize()) }
                        else -> MediaPiece(m, g.cover, g.title, g.media, if (m == Media.DISC) 148.dp else 132.dp, g.look)
                    }
                }
            }
        }
    }
}

/**
 * Left alone for a minute on your games or apps: a large clock over the art of the game you were
 * on, up top, and next to nothing on the bottom screen. A touch or any button brings it all back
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
internal fun AtRestClock(picture: Any?) {
    val context = LocalContext.current
    val (time, battery) = rememberClock()
    val me by com.nerfherder.walkthor.data.Avatars.current.collectAsState()
    val meShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
    // It moves over a little every minute, so nothing stays lit in the same place for hours.
    val minute = (System.currentTimeMillis() / 60_000L).toInt()
    val dx = ((minute % 7) - 3) * 4; val dy = ((minute / 7) % 5 - 2) * 4
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (picture != null) AsyncImage(
            model = coil.request.ImageRequest.Builder(context).data(picture).build(), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f },
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.8f), 0.75f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
        Column(Modifier.align(Alignment.BottomStart).offset(dx.dp, dy.dp).padding(start = 55.dp, bottom = 40.dp)) {
            // (The digits large, AM or PM small beside them.)
            val digits = time.takeWhile { it.isDigit() || it == ':' || it == '.' }
            val half = time.removePrefix(digits).trim()
            Row(verticalAlignment = Alignment.Bottom) {
                Text(digits.ifEmpty { time }, color = Color.White, fontSize = 150.sp, lineHeight = 150.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.05).em, maxLines = 1)
                if (digits.isNotEmpty() && half.isNotEmpty()) Text(half, color = Color.White.copy(alpha = 0.7f), fontSize = 22.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 12.dp, bottom = 26.dp))
            }
            val date = java.text.SimpleDateFormat("EEEE, MMMM d", java.util.Locale.getDefault()).format(java.util.Date())
            Text(listOfNotNull(date, battery?.let { "$it% battery" }).joinToString(", "), color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp, fontWeight = FontWeight.Light)
        }
        if (meShown) LiveAvatar(me, 76.dp, Modifier.align(Alignment.BottomEnd).offset(dx.dp, dy.dp).padding(end = 55.dp, bottom = 44.dp), ring = true)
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
            if (spot.cover != null) AsyncImage(
                model = coil.request.ImageRequest.Builder(context).data(spot.cover).build(), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(120.dp).clip(CircleShape).graphicsLayer { alpha = 0.4f },
            )
            Text(spot.folder?.name ?: spot.rom.title, color = Color.White.copy(alpha = 0.45f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 20.dp, start = 40.dp, end = 40.dp))
        }
    }
}
