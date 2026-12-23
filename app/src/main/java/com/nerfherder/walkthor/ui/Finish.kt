package com.nerfherder.walkthor.ui

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nerfherder.walkthor.data.look
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * How your games and apps are finished, with Game art's look; each can be on or off, in any
 * layout: lit from above by the top screen, in the colour of the one you're on, or as polished
 * glass and metal. Everything's drawn over the pieces as they are and stays still.
 */
object Finish {
    /** The top screen's light falls on the bottom one, in the game's colour. */
    val light = MutableStateFlow(true)
    /** Everything but the one you're on takes its colour. */
    val oneColor = MutableStateFlow(false)
    /** Glass with a metal edge. */
    val polished = MutableStateFlow(false)
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("finish", Context.MODE_PRIVATE)
    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        light.value = p.getBoolean("light", true); oneColor.value = p.getBoolean("one", false); polished.value = p.getBoolean("polished", false)
    }
    fun set(c: Context, which: MutableStateFlow<Boolean>, on: Boolean) {
        load(c)
        which.value = on
        prefs(c).edit().putBoolean(when (which) { light -> "light"; oneColor -> "one"; else -> "polished" }, on).apply()
    }
}

/** The finish on this screen's pieces, and the colour it's in (read as it's drawn, so it can change without redoing the screen). */
internal class FinishLook(val light: Boolean, val one: Boolean, val polished: Boolean, val height: Float, val color: () -> Color) {
    private var made: Pair<Int, RenderEffect?>? = null

    /** What the ones you're not on are drawn through: their colour drained, or all in the one colour. */
    fun others(): RenderEffect? {
        if (!one) return QuietLook.drained
        if (android.os.Build.VERSION.SDK_INT < 31) return null
        val c = color()
        val key = c.toArgb()
        made?.takeIf { it.first == key }?.let { return it.second }
        return runCatching {
            android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(oneColorMatrix(c))).asComposeRenderEffect()
        }.getOrNull().also { made = key to it }
    }

    /** How strongly the light reaches something [y] pixels down the screen: less towards the bottom. */
    fun reach(y: Float) = (1.08f - y / height.coerceAtLeast(1f)).coerceIn(0.14f, 1f)
}

/** Black through [c] to nearly white, by how bright a picture is. */
internal fun oneColorMatrix(c: Color): FloatArray {
    fun row(v: Float) = (v * 1.12f + 0.08f).let { floatArrayOf(0.30f * it, 0.59f * it, 0.11f * it, 0f, 0f) }
    return row(c.red) + row(c.green) + row(c.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
}

internal val LocalFinish = compositionLocalOf<FinishLook?> { null }
/** The top screen's tilt, for the sheen on a polished disc. */
internal val LocalTilt = compositionLocalOf<Tilt?> { null }

/** The finish chosen in Settings, in [color]; null with none of them on (or another look). */
@Composable
internal fun rememberFinish(color: Color): FinishLook? {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Finish.load(context) }
    val light by Finish.light.collectAsState()
    val one by Finish.oneColor.collectAsState()
    val polished by Finish.polished.collectAsState()
    val quiet = quietLook()
    val now = rememberUpdatedState(color)
    val height = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx() }
    return remember(quiet, light, one, polished, height) {
        if (!quiet || !(light || one || polished)) null else FinishLook(light, one, polished, height) { now.value }
    }
}

/** The colour of the game you're on (its art's), for the bottom screen; the one before it until the next is up. */
@Composable
internal fun gameColor(): Color {
    val spot by Frontend.spotlight.collectAsState()
    val s = spot ?: return frontAccent()
    return rememberArtColor(s.hero ?: s.cover, s.folder?.let { Color(it.color) } ?: SystemColors.color(s.rom.look))
}

/** The light from the top screen, spilling over the bottom one's top edge. */
@Composable
internal fun LightPool() {
    val f = LocalFinish.current?.takeIf { it.light } ?: return
    Box(Modifier.fillMaxSize().drawBehind {
        val c = f.color()
        val at = Offset(size.width * 0.42f, -size.height * 0.02f)
        val r = size.width * 0.72f
        scale(1f, 0.62f, pivot = at) {
            drawCircle(
                Brush.radialGradient(0f to c.copy(alpha = 0.46f), 0.35f to c.copy(alpha = 0.21f), 1f to Color.Transparent, center = at, radius = r),
                radius = r, center = at,
            )
        }
    })
}

/** The same light along the bottom edge of the top screen, where the two meet, and behind the game's piece ([at], [size] across). */
@Composable
internal fun LightSeam() {
    val f = LocalFinish.current?.takeIf { it.light } ?: return
    Box(Modifier.fillMaxSize().drawBehind {
        val c = f.color()
        val at = Offset(size.width * 0.448f, size.height * 1.01f)
        val r = size.width * 0.42f
        scale(1f, 0.36f, pivot = at) {
            drawCircle(Brush.radialGradient(0f to c.copy(alpha = 0.42f), 0.4f to c.copy(alpha = 0.15f), 1f to Color.Transparent, center = at, radius = r), radius = r, center = at)
        }
    })
}

/** The one colour over a picture that's behind everything (null: as it is). */
@Composable
internal fun backdropTint(color: Color): androidx.compose.ui.graphics.ColorFilter? {
    val one by Finish.oneColor.collectAsState()
    return if (!one) null else remember(color) { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(oneColorMatrix(color))) }
}

// ---- on each piece ----

private val Metal = listOf(Color(0xFF9CA1AD), Color(0xFF30333B), Color(0xFFB2B7C3), Color(0xFF24262D))

/** The shadow of something [w] by [h] in the middle of this box, falling away from the light above. */
internal fun DrawScope.finishShadow(w: Float, h: Float, strength: Float = 1f) {
    if (w < 1f || h < 1f || strength <= 0f) return
    val c = Offset(center.x, center.y + h * 0.42f)
    val r = w * 0.62f
    scale(1f, (h / w).coerceIn(0.4f, 1.1f) * 0.62f, pivot = c) {
        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.85f * strength), 0.6f to Color.Black.copy(alpha = 0.5f * strength), 1f to Color.Transparent, center = c, radius = r), radius = r, center = c)
    }
}

/** Under a piece ([round], or with [corner]s): its edge showing just below ([on]: the one you're on). */
internal fun DrawScope.finishUnder(f: FinishLook, round: Boolean, corner: Float, on: Boolean) {
    val drop = (if (on) 4.dp else 3.dp).toPx()
    val dim = if (on) 1f else 0.55f
    val edge: Brush = if (f.polished) Brush.horizontalGradient(
        0f to lerp(Color.Black, Metal[0], dim), 0.38f to lerp(Color.Black, Metal[1], dim), 0.62f to lerp(Color.Black, Metal[2], dim), 1f to lerp(Color.Black, Metal[3], dim),
    ) else androidx.compose.ui.graphics.SolidColor(Color(0xFF16141C))
    if (round) drawCircle(edge, radius = size.minDimension / 2f, center = center + Offset(0f, drop))
    else drawRoundRect(edge, topLeft = Offset(0f, drop), size = size, cornerRadius = CornerRadius(corner))
}

/** Over piece [id]: the light along its top and the shade beneath, or the glass and its rim. */
internal fun DrawScope.finishOver(f: FinishLook, id: String?, round: Boolean, corner: Float, on: Boolean) {
    if (!f.light && !f.polished) return
    Lit.moved.intValue
    val me = id?.let { Lit.rects[it] }
    val k = if (me == null) 0.6f else f.reach(me.center.y)
    val rad = if (round) size.minDimension / 2f else corner
    val cr = CornerRadius(rad)
    fun fill(b: Brush) = drawRoundRect(b, cornerRadius = cr)
    fun rim(b: Brush, w: Float) = drawRoundRect(
        b, topLeft = Offset(w / 2f, w / 2f), size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius((rad - w / 2f).coerceAtLeast(0f)), style = Stroke(w),
    )
    if (f.light) {
        val c = f.color()
        fill(Brush.verticalGradient(0.42f to Color.Transparent, 1f to Color.Black.copy(alpha = if (on) 0.34f else 0.55f)))
        // The side of it that faces the light: from the left of the screen it comes from the right.
        val side = me?.let { r -> ((r.center.x - f.height * 0.48f) / f.height).coerceIn(-0.6f, 0.6f) } ?: 0f
        val from = Offset(size.width * (0.5f - side * 0.5f), 0f)
        fill(Brush.radialGradient(0f to lerp(c, Color.White, 0.25f).copy(alpha = 0.62f * k), 1f to Color.Transparent, center = from, radius = maxOf(size.minDimension * 0.62f, 1f)))
        rim(Brush.verticalGradient(0f to lerp(c, Color.White, 0.65f).copy(alpha = 0.95f * k), 0.45f to Color.Transparent), 1.6.dp.toPx())
    }
    if (f.polished) {
        // (Lit from above as well, the light does some of the work.)
        val g = (if (on) 1f else 0.6f) * (if (f.light) 0.78f else 1f)
        // The curve of the glass: a bright cap that stops at a soft line.
        val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), cr)) }
        clipPath(shape) {
            val w = size.width * 1.24f; val h = size.height * (if (round) 0.98f else 0.80f)
            drawOval(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.36f * g), 1f to Color.White.copy(alpha = 0.05f * g), startY = 0f, endY = h * 0.5f),
                topLeft = Offset((size.width - w) / 2f, -h * 0.52f), size = Size(w, h),
            )
        }
        if (round) fill(Brush.radialGradient(0.68f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f), radius = maxOf(size.minDimension / 2f, 1f)))
        rim(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.95f * g), 0.3f to Color.White.copy(alpha = 0.30f * g), 1f to Color.White.copy(alpha = 0.22f * g)), (if (on) 1.8.dp else 1.2.dp).toPx())
    }
}

/** The list's row you're on: the light along its top edge, or a polished one. */
internal fun Modifier.finishRow(f: FinishLook?, id: String, corner: Dp): Modifier = if (f == null || (!f.light && !f.polished)) this else drawWithContent {
    drawContent()
    Lit.moved.intValue
    val k = Lit.rects[id]?.let { f.reach(it.center.y) } ?: 0.7f
    val w = 1.4.dp.toPx()
    val c = if (f.polished) Color.White else lerp(f.color(), Color.White, 0.5f)
    if (f.light) drawRoundRect(Brush.verticalGradient(0f to f.color().copy(alpha = 0.22f * k), 0.8f to Color.Transparent), cornerRadius = CornerRadius(corner.toPx()))
    drawRoundRect(
        Brush.verticalGradient(0f to c.copy(alpha = 0.8f * k), 0.6f to c.copy(alpha = if (f.polished) 0.14f else 0f), 1f to c.copy(alpha = if (f.polished) 0.18f else 0f)),
        topLeft = Offset(w / 2f, w / 2f), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(corner.toPx()), style = Stroke(w),
    )
}

/**
 * The game's disc, cartridge or card (or an app's icon) on the top screen: lit from behind and
 * above, or polished, with a real edge, and a rainbow on a disc that turns as you tilt the Thor.
 * (Only where there's picture: a cartridge's own shape is kept.)
 */
@Composable
internal fun Modifier.topFinish(disc: Boolean, shape: androidx.compose.ui.graphics.Shape? = if (disc) androidx.compose.foundation.shape.CircleShape else null): Modifier {
    val f = LocalFinish.current ?: return this
    if (!f.light && !f.polished) return this
    val tilt = LocalTilt.current
    return this
        .drawBehind {
            // (Its own shadow, as the layer below keeps to its edges.)
            drawCircle(Brush.radialGradient(0.55f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent, center = center + Offset(0f, 10.dp.toPx()), radius = maxOf(size.maxDimension * 0.62f, 1f)), size.maxDimension * 0.62f, center + Offset(0f, 10.dp.toPx()))
            if (f.polished && disc) {
                val r = size.minDimension / 2f
                drawCircle(Brush.linearGradient(0f to Color(0xFFE9EDF5), 0.4f to Color(0xFF565B66), 0.62f to Color(0xFFC9CED8), 1f to Color(0xFF3A3E48)), r, center + Offset(3.dp.toPx(), 5.dp.toPx()))
            }
        }
        // (Kept to its own shape, so what falls round it doesn't show as a square.)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; if (shape != null) { this.shape = shape; clip = true } }
        .drawWithContent {
            drawContent()
            val r = size.minDimension / 2f
            if (f.polished) {
                if (disc) rotate(20f + (tilt?.x?.floatValue ?: 0f) * 70f + (tilt?.y?.floatValue ?: 0f) * 30f) {
                    val w = r * 0.56f
                    fun a(c: Long, v: Float) = Color(c).copy(alpha = v)
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color.Transparent, 0.03f to a(0xFFFF5A7A, 0.34f), 0.06f to a(0xFFFFC05A, 0.38f), 0.09f to a(0xFF7DFFB0, 0.38f), 0.12f to a(0xFF5AB8FF, 0.38f), 0.15f to a(0xFFB07AFF, 0.34f), 0.19f to Color.Transparent,
                            0.5f to Color.Transparent, 0.54f to a(0xFFFF5A7A, 0.22f), 0.57f to a(0xFFFFD05A, 0.28f), 0.60f to a(0xFF7DFFB0, 0.28f), 0.63f to a(0xFF5AB8FF, 0.28f), 0.66f to a(0xFFB07AFF, 0.22f), 0.7f to Color.Transparent, 1f to Color.Transparent,
                            center = center,
                        ),
                        radius = r * 0.38f + w / 2f, center = center, style = Stroke(w), blendMode = BlendMode.SrcAtop,
                    )
                } else drawRect(
                    Brush.linearGradient(0f to Color.White.copy(alpha = 0.34f), 0.34f to Color.White.copy(alpha = 0.10f), 0.345f to Color.Transparent, 1f to Color.Transparent, start = Offset.Zero, end = Offset(size.width, size.height)),
                    blendMode = BlendMode.SrcAtop,
                )
            }
            if (f.light) {
                val c = lerp(f.color(), Color.White, 0.35f)
                drawRect(Brush.radialGradient(0f to c.copy(alpha = 0.42f), 1f to Color.Transparent, center = Offset(size.width / 2f, 0f), radius = maxOf(size.width * 0.55f, 1f)), blendMode = BlendMode.SrcAtop)
                if (disc) drawCircle(
                    Brush.verticalGradient(0f to lerp(c, Color.White, 0.5f).copy(alpha = 0.95f), 0.42f to Color.Transparent), r - 1.4.dp.toPx(), center, style = Stroke(2.6.dp.toPx()), blendMode = BlendMode.SrcAtop,
                )
            }
        }
}

/** A soft glow in the game's colour, behind its piece on the top screen. Drawn past its edges. [there]: less of it, as its piece leaves. */
@Composable
internal fun Modifier.topGlow(there: () -> Float = { 1f }): Modifier {
    val f = LocalFinish.current?.takeIf { it.light } ?: return this
    // (It comes up as the piece lands.)
    val e = LocalEntrance.current
    val turn = LocalTurn.current
    return drawBehind {
        val a = (turn?.art() ?: e?.piecePlace() ?: 1f) * there()
        if (a <= 0f) return@drawBehind
        val r = maxOf(size.maxDimension * 0.96f, 1f)
        drawCircle(Brush.radialGradient(0f to f.color().copy(alpha = 0.42f * a), 0.5f to f.color().copy(alpha = 0.22f * a), 1f to Color.Transparent, center = center, radius = r), r, center)
    }
}

// ---- glass ----

/** What's up in frosted glass just now: while anything is, what's behind it is blurred. */
internal object Glass {
    val up = mutableIntStateOf(0)
}

/** While this is on screen (with Game art's look), the screen behind it is blurred. */
@Composable
internal fun GlassWhile(on: Boolean = true) {
    val go = on && quietLook()
    DisposableEffect(go) {
        if (go) Glass.up.intValue++
        onDispose { if (go) Glass.up.intValue-- }
    }
}

/** What sits behind the glass: blurs as it comes up, and clears as it goes. */
@Composable
internal fun Modifier.behindGlass(): Modifier {
    val a by animateFloatAsState(if (Glass.up.intValue > 0) 1f else 0f, tween(260), label = "glass")
    return graphicsLayer {
        val r = a * 22.dp.toPx()
        renderEffect = if (r < 0.5f || android.os.Build.VERSION.SDK_INT < 31) null else BlurEffect(r, r, TileMode.Clamp)
    }
}

/** A sheet of frosted glass in [tint], with light along its top edge. */
internal fun Modifier.glass(corner: Dp, tint: Color, dark: Float = 0.30f): Modifier {
    val shape = RoundedCornerShape(corner)
    return clip(shape)
        .background(Color.Black.copy(alpha = dark))
        .background(Brush.linearGradient(listOf(lerp(tint, Color.White, 0.6f).copy(alpha = 0.20f), tint.copy(alpha = 0.09f), lerp(tint, Color.White, 0.4f).copy(alpha = 0.13f))))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.13f))), shape)
}

/** The same for a dialog (its own window, over the blurred screen), or [usual] with another look. */
@Composable
internal fun glassDialog(usual: Color): Color {
    if (!quietLook()) return usual
    GlassWhile()
    return lerp(Color(0xFF17151B), frontAccent(), 0.10f).copy(alpha = 0.90f)
}
