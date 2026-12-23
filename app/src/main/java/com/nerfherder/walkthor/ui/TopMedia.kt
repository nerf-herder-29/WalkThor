package com.nerfherder.walkthor.ui

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** What a system's games came on: drawn on the top screen with the game's cover printed on it. */
enum class Media { DISC, CART, CARD }

private val DISCS = setOf(
    "psx", "ps2", "ps3", "gc", "wii", "wiiu", "dreamcast", "saturn", "saturnjp", "segacd", "megacdjp", "pcenginecd", "tgcd",
    "neogeocd", "3do", "xbox", "xbox360", "psp", "amigacd32", "cdtv", "pcfx", "cdimage", "cdi", "jaguarcd", "naomi", "naomi2",
    // PC games: a disc in a box, as they used to come.
    "windows", "pc", "dos",
)
private val CARDS = setOf("nds", "3ds", "n3ds", "switch", "switch2", "psvita", "pcengine", "supergrafx", "wonderswan", "wonderswancolor")
private val CARTS = setOf(
    "nes", "famicom", "snes", "sfc", "n64", "gb", "gbc", "gba", "sgb", "genesis", "megadrive", "megadrivejp", "mastersystem",
    "gamegear", "sega32x", "atari2600", "atari5200", "atari7800", "atarijaguar", "lynx", "ngp", "ngpc", "virtualboy", "sg1000",
    "colecovision", "intellivision", "vectrex", "pokemini", "supervision", "megaduck", "satellaview", "sufami", "fds", "n64dd",
    "neogeo", "odyssey2", "videopac", "channelf", "arduboy",
)

fun mediaFor(system: String): Media? = when (system) {
    in DISCS -> Media.DISC
    in CARDS -> Media.CARD
    in CARTS -> Media.CART
    else -> null
}

/** The game's cover, or a made-up one. */
@Composable
internal fun CoverArt(cover: Uri?, title: String, modifier: Modifier) {
    if (cover != null) {
        AsyncImage(
            // A soft dark stand-in until it's loaded, then it fades in (no pop).
            model = coil.request.ImageRequest.Builder(LocalContext.current).data(cover).crossfade(260).build(),
            placeholder = androidx.compose.ui.graphics.painter.ColorPainter(Color(0xFF1E1C22)),
            contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier,
        )
    } else {
        PlaceholderArt(title, modifier, showTitle = true)
    }
}

/**
 * The game's case, in 3D: a steelbook, dark brushed metal with its cover printed into it and the
 * system's name pressed in along the bottom, turned towards the middle of the screen so its spine
 * shows down the left, and a light that sweeps across it now and then ([t] in seconds; [shine] 0
 * keeps it still).
 */
@Composable
fun GameCase(cover: Uri?, title: String, system: String, modifier: Modifier = Modifier, t: () -> Float = { 0f }, shine: Float = 1f) {
    val turn = 26f
    // The spine's width, as a share of the front's.
    val spine = 0.12f
    val metal = Brush.linearGradient(
        0f to Color(0xFF3B3842), 0.4f to Color(0xFF1A181E), 0.6f to Color(0xFF2C2A32), 1f to Color(0xFF121014),
    )
    BoxWithConstraints(modifier.aspectRatio(0.7f * (1f + spine))) {
        val frontW = maxWidth / (1f + spine)
        val spineW = frontW * spine
        // Both turn about the edge they share, so they meet as one box.
        Box(
            Modifier.align(Alignment.CenterStart).width(spineW).fillMaxHeight()
                .graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                    rotationY = turn - 90f
                    cameraDistance = 9f * density
                }
                .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF0E0D11), Color(0xFF2A2830)))),
        )
        val shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp, topStart = 4.dp, bottomStart = 4.dp)
        Box(
            Modifier.align(Alignment.CenterStart).padding(start = spineW).width(frontW).fillMaxHeight()
                .graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    rotationY = turn
                    cameraDistance = 9f * density
                }
                .shadow(30.dp, shape)
                .clip(shape)
                .background(metal),
        ) {
            // The cover, printed into the metal: the steel shows through it.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.62f }) {
                // No cover: the stand-in without its name (it's beside the case, and the system's
                // name goes along the bottom).
                if (cover == null) PlaceholderArt(title, Modifier.fillMaxSize(), showTitle = false)
                else CoverArt(cover, title, Modifier.fillMaxSize())
            }
            Canvas(Modifier.fillMaxSize()) {
                // Brushed steel: fine upright lines.
                val step = 2.5.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(Color.White.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8.dp.toPx())
                    x += step
                }
                // The metal's sheen: bright at the near edge, a second glint further across.
                drawRect(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.22f), 0.28f to Color.Transparent, 0.62f to Color.Transparent,
                        0.78f to Color.White.copy(alpha = 0.10f), 0.9f to Color.Transparent,
                        start = Offset.Zero, end = Offset(size.width, size.height * 0.45f),
                    ),
                )
                // Darker towards the far edge, as it turns away.
                drawRect(Brush.horizontalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.25f)))
                // The light across the case: every 7 seconds.
                if (shine <= 0f) return@Canvas
                val p = (t() % 7f) / 1.4f
                if (p > 1f) return@Canvas
                val lx = -size.width * 0.6f + p * size.width * 2.2f
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.24f * shine), 1f to Color.Transparent,
                        start = Offset(lx - size.width * 0.25f, 0f), end = Offset(lx + size.width * 0.25f, size.height * 0.3f),
                    ),
                )
            }
            // The system's name, pressed into the metal.
            Text(
                SystemColors.label(system).uppercase(), color = Color(0xFFCFC8BD).copy(alpha = 0.85f),
                fontSize = 8.sp, letterSpacing = 3.sp, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            )
        }
    }
}

/**
 * A disc with the cover printed on it, turned [angle] degrees, made like a real one: a thin clear
 * edge with a silver rim round the printed label, and in the middle the shiny data ring, the clear
 * hub with its raised stacking ring, and the hole.
 */
@Composable
fun GameDisc(cover: Uri?, title: String, size: Dp, angle: Float, modifier: Modifier = Modifier) {
    Box(modifier.size(size).graphicsLayer { rotationZ = angle }.shadow(24.dp, CircleShape).clip(CircleShape)) {
        // The silver underside shows at the clear edge and through the middle.
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        Color(0xFFB8BCC8), Color(0xFFE9ECF2), Color(0xFF9EA3B0), Color(0xFFD9E4F0),
                        Color(0xFFB8BCC8), Color(0xFFF0E6D8), Color(0xFFA9AEBB), Color(0xFFB8BCC8),
                    ),
                    center = c,
                ),
                center = c,
            )
        }
        // The printed label: the cover, inside the clear edge, with a hole cut for the middle.
        Box(
            Modifier.fillMaxSize().padding(size * 0.018f).clip(CircleShape)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawCircle(Color.Black, radius = this.size.width / 2 * 0.37f, blendMode = BlendMode.Clear)
                },
        ) {
            // No cover: the stand-in without its name (a name running off the round edge looks wrong).
            if (cover == null) PlaceholderArt(title, Modifier.fillMaxSize(), showTitle = false)
            else CoverArt(cover, title, Modifier.fillMaxSize())
        }
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val r = this.size.width / 2
            val px = 1.dp.toPx()
            // A faint rainbow sheen over the whole face.
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent, Color.Transparent,
                        Color(0x30B4DCFF), Color.Transparent, Color(0x22FFD9B4), Color.Transparent,
                    ),
                    center = c,
                ),
                radius = r, center = c,
            )
            // The outline: the clear edge's rim, dark outside and catching the light inside.
            drawCircle(Color.Black.copy(alpha = 0.55f), radius = r - px * 0.75f, center = c, style = Stroke(px * 1.5f))
            drawCircle(Color.White.copy(alpha = 0.5f), radius = r - px * 2.2f, center = c, style = Stroke(px))
            // Where the label ends, a fine line.
            drawCircle(Color.Black.copy(alpha = 0.35f), radius = r * 0.982f, center = c, style = Stroke(px))
            drawCircle(Color.Black.copy(alpha = 0.35f), radius = r * 0.37f * 0.982f, center = c, style = Stroke(px))
            // The middle: the mirror band, the clear hub with its stacking ring, then the hole.
            drawCircle(Color.Black.copy(alpha = 0.18f), radius = r * 0.27f, center = c, style = Stroke(px))
            drawCircle(Color(0x99DADDE6), radius = r * 0.24f, center = c)
            drawCircle(Color.White.copy(alpha = 0.55f), radius = r * 0.195f, center = c, style = Stroke(px * 2.5f))
            drawCircle(Color.Black.copy(alpha = 0.25f), radius = r * 0.17f, center = c, style = Stroke(px))
            drawCircle(Color(0xFF0C0B0E), radius = r * 0.085f, center = c)
            drawCircle(Color.Black.copy(alpha = 0.5f), radius = r * 0.085f, center = c, style = Stroke(px * 1.5f))
        }
    }
}

/**
 * Starting a game, on the top screen ([t] 0 to 1): a disc slides out of its case, moves to the
 * middle and spins up, or a cartridge or card drops into its slot; then light floods out and the
 * screen goes dark for the game.
 */
@Composable
fun MediaLaunch(media: Media, cover: Uri?, title: String, system: String, t: Float, picture: Uri? = null) {
    fun ramp(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    fun ease(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f * ramp(0f, 0.2f)))) {
        val h = maxHeight
        val w = maxWidth
        when (media) {
            Media.DISC -> {
                val d = h * 0.56f
                // Out of the case to the right, then to the middle, growing and spinning faster and faster.
                val out = ease(ramp(0.05f, 0.35f))
                val mid = ease(ramp(0.35f, 0.6f))
                val x = (w * -0.12f) + (w * 0.2f) * out + (w * -0.08f) * mid
                val scale = 1f + 0.25f * mid
                val angle = 1500f * t * t * t + 60f * t
                val discMod = Modifier.align(Alignment.Center).graphicsLayer {
                    translationX = x.toPx(); scaleX = scale; scaleY = scale; alpha = ramp(0.02f, 0.12f)
                }
                // The real disc, when there's a picture of it; otherwise one with the cover printed on.
                if (picture != null) RealMedia(picture, Modifier.size(d).then(discMod).graphicsLayer { rotationZ = angle })
                else GameDisc(cover, title, d, angle, discMod)
                val caseAlpha = ramp(0f, 0.12f) * (1f - ramp(0.3f, 0.45f))
                if (caseAlpha > 0f) GameCase(
                    cover, title, system,
                    Modifier.align(Alignment.Center).height(h * 0.66f).graphicsLayer {
                        translationX = (w * -0.12f).toPx(); alpha = caseAlpha
                    },
                    shine = 0f,
                )
            }
            Media.CART, Media.CARD -> {
                val card = media == Media.CARD
                val width = if (card) w * 0.16f else w * 0.3f
                // The slot, then the cartridge drops in from above and is pushed home.
                Box(
                    Modifier.align(Alignment.Center).padding(top = h * 0.42f).width(width * 1.25f).height(h * 0.05f)
                        .graphicsLayer { alpha = ramp(0f, 0.15f) }
                        .clip(RoundedCornerShape(50)).background(Color(0xFF050407)),
                )
                val drop = ease(ramp(0.05f, 0.4f))
                val push = ease(ramp(0.48f, 0.62f))
                val cartMod = Modifier.align(Alignment.Center).graphicsLayer {
                    translationY = ((h * -0.75f) * (1f - drop) + (h * 0.08f) * push).toPx()
                    alpha = ramp(0.03f, 0.1f)
                }
                if (picture != null) RealMedia(picture, Modifier.width(width * 1.1f).height(h * 0.5f).then(cartMod))
                else GameCart(cover, title, width, card, cartMod, system)
            }
        }
        // Light floods out from the middle, then the screen goes dark for the game.
        Canvas(Modifier.fillMaxSize()) {
            val glow = ramp(0.55f, 0.82f)
            if (glow > 0f) {
                drawRect(
                    Brush.radialGradient(
                        0f to Color(0xFFFFE2B8).copy(alpha = 0.95f * glow),
                        (0.15f + 0.6f * glow) to Color(0xFFFFC68A).copy(alpha = 0.5f * glow),
                        1f to Color.Transparent,
                        center = Offset(size.width / 2, size.height / 2), radius = size.width * (0.2f + 0.6f * glow),
                    ),
                )
            }
            val dark = ramp(0.84f, 1f)
            if (dark > 0f) drawRect(Color.Black.copy(alpha = dark))
        }
    }
}

/**
 * A description that fits three lines: longer ones scroll up slowly, wait at the end, and start
 * again from the top. The edges fade.
 */
@Composable
fun ScrollingDescription(text: String, modifier: Modifier = Modifier, start: Boolean = false, maxHeight: androidx.compose.ui.unit.Dp = 72.dp) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(text, scroll.maxValue) {
        if (scroll.maxValue <= 0) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(4000)
            val dp = with(density) { scroll.maxValue.toDp().value }
            scroll.animateScrollTo(
                scroll.maxValue,
                androidx.compose.animation.core.tween((dp / 14f * 1000).toInt().coerceAtLeast(800), easing = androidx.compose.animation.core.LinearEasing),
            )
            kotlinx.coroutines.delay(3500)
            scroll.animateScrollTo(0, androidx.compose.animation.core.tween(700))
        }
    }
    Box(
        modifier.heightIn(max = maxHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val top = if (scroll.value > 0) 0.14f else 0f
                drawRect(
                    Brush.verticalGradient(
                        0f to (if (top > 0f) Color.Transparent else Color.Black), top.coerceAtLeast(0.001f) to Color.Black,
                        0.78f to Color.Black, 1f to (if (scroll.value < scroll.maxValue) Color.Transparent else Color.Black),
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        Text(
            // (On the left, in the new look: lighter and left-aligned.)
            text, color = if (start) Color.White.copy(alpha = 0.72f) else Color(0xFFEDE6DA), fontSize = if (start) 15.sp else 16.sp,
            lineHeight = if (start) 23.sp else 24.sp, textAlign = if (start) TextAlign.Start else TextAlign.Center,
            fontWeight = if (start) androidx.compose.ui.text.font.FontWeight.Light else null,
            modifier = Modifier.fillMaxWidth().verticalScroll(scroll, enabled = false),
        )
    }
}

/** A picture of the game's actual disc, cartridge or card (transparent around it). */
@Composable
private fun RealMedia(picture: Uri, modifier: Modifier) {
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).crossfade(260).build(),
        contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier,
    )
}

/**
 * A games's disc, cartridge or card, still: the real one when there's a picture of it, otherwise
 * one made from the cover. [size] is a disc's width, or a cartridge's.
 */
@Composable
fun MediaPiece(media: Media, cover: Uri?, title: String, picture: Uri?, size: Dp, system: String, modifier: Modifier = Modifier) {
    when (media) {
        Media.DISC ->
            if (picture != null) RealMedia(picture, modifier.size(size))
            else GameDisc(cover, title, size, 0f, modifier)
        Media.CART, Media.CARD -> {
            val card = media == Media.CARD
            if (picture != null) RealMedia(picture, modifier.size(size))
            // A card is narrower than the space: centred in it, not pushed to its left.
            else if (card) Box(modifier.size(size, mediaHeight(media, size)), contentAlignment = Alignment.Center) {
                GameCart(cover, title, size * 0.72f, true, Modifier, system)
            }
            else GameCart(cover, title, size, false, modifier, system)
        }
    }
}

/** A disc or cartridge's height for [MediaPiece] at [size]. */
fun mediaHeight(media: Media, size: Dp): Dp = when (media) {
    Media.DISC -> size
    Media.CART -> size / 1.55f
    Media.CARD -> size * 0.72f / 0.8f
}

/**
 * Pressing A on a game (when you choose its screen each time): its disc or cartridge slides out
 * from behind the cover on the top screen and falls, through the gap, onto the middle of the
 * bottom screen, where it waits for up or down. Both screens play their half of this, in seconds:
 */
const val DROP_MS = 1800
internal const val DROP_SLIDE = 0.5f
internal const val DROP_OFF_TOP = 1.0f
internal const val DROP_IN = 1.3f
internal const val DROP_LANDED = 1.8f

internal fun dropRamp(x: Float, a: Float, b: Float) = ((x - a) / (b - a)).coerceIn(0f, 1f)
internal fun dropOut(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)

/** Launch timing shared by both screens: the whole launch, before the game starts. */
const val LAUNCH_MS = 2000

private fun spinAt(t: Float): Float { val s = t * LAUNCH_MS / 1000f; return 573f * s * s }

/**
 * On the bottom screen, starting a game ([t] 0 to 1): the chosen bubble becomes the game's disc
 * (spinning up), cartridge or card, filling the bubble's place, before it lifts off the top edge.
 */
@Composable
fun LaunchPiece(media: Media, cover: Uri?, title: String, picture: Uri?, t: Float, system: String = "") {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val d = maxWidth
        when (media) {
            Media.DISC ->
                if (picture != null) RealMedia(picture, Modifier.size(d).graphicsLayer { rotationZ = spinAt(t) })
                else GameDisc(cover, title, d, spinAt(t))
            Media.CART, Media.CARD -> {
                val card = media == Media.CARD
                val wob = ((t - 0.024f) / 0.16f).coerceIn(0f, 1f)
                val rock = 4f * kotlin.math.sin(wob * 2f * Math.PI.toFloat()) * (1f - wob)
                val mod = Modifier.graphicsLayer { rotationZ = rock }
                if (picture != null) RealMedia(picture, Modifier.size(d * 1.1f).then(mod))
                else GameCart(cover, title, if (card) d * 0.8f else d * 1.1f, card, mod, system)
            }
        }
    }
}

/**
 * On the top screen, starting a game ([t] 0 to 1), after it lifted off the bottom screen: the
 * screen dims, the game's disc, cartridge or card (or its cover, for games without one) comes up
 * from the bottom edge to the middle (a disc spinning, slowing to a stop the right way up), gives
 * a little wiggle and stays a moment so you can see it, then the screen goes dark. [lit]: over the
 * game's art at full brightness (see LightsUp) instead of dimming.
 */
@Composable
fun MediaArrive(media: Media?, cover: Uri?, title: String, t: Float, picture: Uri? = null, system: String = "", lit: Boolean = false) {
    fun ramp(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    fun out(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)
    BoxWithConstraints(Modifier.fillMaxSize().background(if (lit) Color.Transparent else Color.Black.copy(alpha = 0.8f * out(ramp(0f, 0.28f))))) {
        val h = maxHeight
        val w = maxWidth
        val q = out(ramp(0.3f, 0.5f))
        if (q > 0f) {
            val size = when (media) {
                Media.DISC -> h * 0.6f
                Media.CART -> w * 0.3f
                Media.CARD -> w * 0.18f
                null -> h * 0.55f
            }
            val settle = ramp(0.5f, 0.65f)
            val rock = 3f * kotlin.math.sin(settle * 2f * Math.PI.toFloat()) * (1f - settle)
            // A disc slows from two turns to a stop, the right way up, as it lands.
            val turns = if (media == Media.DISC) -720f * (1f - ramp(0.3f, 0.5f)).let { it * it } else 0f
            val mod = Modifier.align(Alignment.Center).graphicsLayer {
                translationY = ((h / 2 + size) * (1f - q)).toPx()
                alpha = 1f - ramp(0.8f, 0.95f)
                rotationZ = turns + rock
            }
            when (media) {
                Media.DISC ->
                    if (picture != null) RealMedia(picture, Modifier.size(size).then(mod))
                    else GameDisc(cover, title, size, 0f, mod)
                Media.CART, Media.CARD ->
                    if (picture != null) RealMedia(picture, Modifier.width(size * 1.1f).height(h * 0.5f).then(mod))
                    else GameCart(cover, title, size, media == Media.CARD, mod, system)
                null -> CoverArt(cover, title, Modifier.size(size).then(mod).shadow(24.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)))
            }
        }
        val dark = ramp(0.8f, 1f)
        if (dark > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dark)))
    }
}
