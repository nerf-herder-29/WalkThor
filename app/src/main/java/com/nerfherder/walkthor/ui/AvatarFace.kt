package com.nerfherder.walkthor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nerfherder.walkthor.data.Avatar
import com.nerfherder.walkthor.data.Avatars
import kotlin.math.cos
import kotlin.math.sin

/**
 * How it's holding itself, for its motion (see LiveAvatar): [turn] -1 (to its right, your left)
 * to 1, [tilt] -1 (looking up) to 1 (down), [blink] 0 open to 1 shut, [breath] 0 to 1, [smile] 0 to 1,
 * [bob] up (negative) or down. Standing (see drawBody): [wave] an arm up (0 to 1), waving as [swing] goes -1 to 1;
 * [shrug] 0 to 1; [sleep] 0 awake, through heavy lids, to 1 asleep.
 */
data class AvatarPose(val turn: Float = 0f, val blink: Float = 0f, val breath: Float = 0f, val smile: Float = 0f, val bob: Float = 0f, val tilt: Float = 0f, val energy: Float = 1f,
    val wave: Float = 0f, val swing: Float = 0f, val shrug: Float = 0f, val sleep: Float = 0f)

/** The battery, for your avatar: [level] 0 (empty) to 1 (full), and whether it's [charging]. */
data class AvatarPower(val level: Float, val charging: Boolean)

/** The ring's colour for a battery [level]: green when full, through yellow, to red as it runs out. */
fun powerColor(level: Float): Color = Color.hsv(120f * level.coerceIn(0f, 1f), 0.72f, 0.95f)

/** The battery as it is now, kept up to date while shown (null where it can't be read). */
@Composable
fun rememberAvatarPower(): AvatarPower? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var power by remember { mutableStateOf<AvatarPower?>(null) }
    androidx.compose.runtime.DisposableEffect(context) {
        fun read(i: android.content.Intent?) {
            i ?: return
            val l = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val s = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (l < 0 || s <= 0) return
            power = AvatarPower(l.toFloat() / s, i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0)
        }
        val watch = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, i: android.content.Intent?) = read(i)
        }
        read(runCatching { context.registerReceiver(watch, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) }.getOrNull())
        onDispose { runCatching { context.unregisterReceiver(watch) } }
    }
    return power
}

/**
 * Your avatar as a head-and-shoulders portrait in a circle on [background] (your stick light
 * colour unless told otherwise), drawn from its parts (see AvatarFigure). With
 * [ring], a thin ring around it ([ringColor]: white, or the battery's colour on a LiveAvatar).
 */
@Composable
fun AvatarFace(
    avatar: Avatar, size: Dp, modifier: Modifier = Modifier, background: Color = lightsAccent(), ring: Boolean = false, pose: AvatarPose = AvatarPose(),
    ringColor: Color = Color.White.copy(alpha = 0.75f),
) {
    // (With a ring: the ring inside the same size, so it's never squeezed out of round.)
    // (Squeezed for room, it shrinks as a circle, never out of round.)
    val round = modifier.sizeIn(maxWidth = size, maxHeight = size).aspectRatio(1f)
    if (!ring) Canvas(round) { drawAvatar(avatar, background, pose) }
    else Box(round.border((size.value / 60f).coerceIn(1f, 3f).dp, ringColor, CircleShape).padding((size.value / 28f).coerceIn(1.5f, 6f).dp)) {
        Canvas(Modifier.fillMaxSize()) { drawAvatar(avatar, background, pose) }
    }
}

/** A colour lighter (p > 0) or darker (p < 0). */
private fun Color.shade(p: Float): Color {
    fun f(v: Float) = if (p < 0) v * (1 + p) else v + (1 - v) * p
    return Color(f(red).coerceIn(0f, 1f), f(green).coerceIn(0f, 1f), f(blue).coerceIn(0f, 1f), alpha)
}

private inline fun path(block: Path.() -> Unit) = Path().apply(block)

/** Its head and shoulders in a circle, 200 across, scaled to fit. */
private fun DrawScope.drawAvatar(a: Avatar, bg: Color, pose: AvatarPose) {
    val s = size.minDimension / 200f
    withTransform({ scale(s, s, pivot = Offset.Zero) }) {
        val circle = path { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, 200f, 200f)) }
        clipPath(circle) {
            // Behind it: your colour (or its backdrop), and its shadow on that.
            backdrop(a.backdrop, bg)
            // (A tall hat: a little further away, so it's all there.)
            val k = if (a.extra in TALL_EXTRAS) 0.84f else 0.98f
            val down = 165f - 194f * k
            if (a.effect == 6) aura(Offset(100f + pose.turn * 4f, down + 134f * k), pose.breath)
            softOval(Color.Black.copy(alpha = 0.3f), Offset(112f, down + 158f * k), 74f, 70f)
            withTransform({ translate(100f, down); scale(k, k, pivot = Offset.Zero) }) { figure(a, bg, pose, legs = false) }
            // From the store: a buddy at its shoulder, and an effect around it.
            if (a.buddy != 0) buddy(a.buddy, bg, pose.breath)
            if (a.effect in 1..5) effect(a.effect, 100f + pose.turn * 4f, down + 66f * k, pose.breath)
        }
    }
}

/** A warm glow behind its head (from the store), breathing with it. */
private fun DrawScope.aura(at: Offset, breath: Float) {
    softOval(Color(0xFFFFD36A).copy(alpha = 0.75f + 0.2f * breath), at, 96f, 98f)
    drawOval(Color(0xFFFFF1B8).copy(alpha = 0.55f), Offset(at.x - 74f, at.y - 82f), Size(148f, 160f), style = Stroke(2.5f))
}

/** A soft-edged oval (a shadow or a glow): its colour fading out to the edge. */
private fun DrawScope.softOval(c: Color, center: Offset, rx: Float, ry: Float) {
    if (rx <= 0f || ry <= 0f) return
    withTransform({ scale(1f, ry / rx, pivot = center) }) {
        drawCircle(Brush.radialGradient(0f to c, 0.55f to c.copy(alpha = c.alpha * 0.6f), 1f to Color.Transparent, center = center, radius = rx), rx, center)
    }
}

/**
 * Your avatar, alive: it breathes, blinks now and then, and rests turned a little ([rest]) toward
 * what's beside it. Where it's following you ([place] given), it glances the way you press the
 * D-pad (left, right, up or down), or back or ahead when [place] changes by touch, and settles;
 * while [cheer] is on it smiles, with a little hop as it starts. [grin] counting up: a grin and a
 * hop (a face at random). [hopOnChange]: a hop whenever a part changes. [sway]: it turns slowly
 * side to side, like a figure on a stand. With the top screen's movement off, it holds still.
 * With [battery] on, it shows the battery: the ring goes from green through yellow to red as it
 * runs down (glowing gently while charging), and it slowly tires, heavier eyes, a sagging head,
 * shallower breaths, perking up again once it's plugged in. [power]: a battery to show instead
 * of the real one.
 */
@Composable
fun LiveAvatar(
    avatar: Avatar,
    size: Dp,
    modifier: Modifier = Modifier,
    ring: Boolean = false,
    rest: Float = 0f,
    place: Int? = null,
    cheer: Boolean = false,
    grin: Int = 0,
    hopOnChange: Boolean = false,
    sway: Boolean = false,
    battery: Boolean = true,
    power: AvatarPower? = null,
    body: Boolean = false,
    /** What it's doing, standing on the top screen (see StandingAvatar), on top of all that. */
    acts: AvatarActs? = null,
) {
    val motion by Frontend.topMotion.collectAsState()
    val live = if (battery && power == null) rememberAvatarPower() else null
    val now = if (battery) power ?: live else null
    // Plugged in, it perks up (slowly, as it tires slowly).
    val energy by androidx.compose.animation.core.animateFloatAsState(
        when { now == null || now.charging -> 1f; else -> now.level }, tween(1500), label = "energy",
    )
    val ringBase = now?.let { powerColor(it.level) } ?: Color.White.copy(alpha = 0.75f)
    if (!motion) {
        if (body) AvatarBody(avatar, size, modifier, pose = AvatarPose(turn = rest, energy = energy, sleep = acts?.sleep?.value ?: 0f), panel = acts == null)
        else AvatarFace(avatar, size, modifier, ring = ring, pose = AvatarPose(turn = rest, energy = energy), ringColor = ringBase)
        return
    }
    val life = rememberInfiniteTransition(label = "avatar")
    val breath by life.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val swayTurn by life.animateFloat(-0.5f, 0.5f, infiniteRepeatable(tween(2250, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    // (On its stand it nods a little too, slower than it turns.)
    val swayTilt by life.animateFloat(-0.35f, 0.35f, infiniteRepeatable(tween(3300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "nod")
    val blink = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2_600, 6_000))
            // (Slower blinks as it tires.)
            val slow = (1f - energy) * 160f
            blink.animateTo(1f, tween(70 + slow.toInt())); blink.animateTo(0f, tween(90 + (slow * 1.5f).toInt()))
            // Now and then, twice.
            if (Random.nextInt(5) == 0) { delay(140); blink.animateTo(1f, tween(70)); blink.animateTo(0f, tween(90)) }
        }
    }
    val turn = remember { Animatable(rest) }
    val tilt = remember { Animatable(0f) }
    // Following you: a glance the way you pressed the D-pad (left, right, up or down), then back.
    if (place != null) {
        val pad by KeyPresses.pad.collectAsState()
        LaunchedEffect(pad) {
            val (dir, at) = pad ?: return@LaunchedEffect
            if (android.os.SystemClock.uptimeMillis() - at > 400) return@LaunchedEffect
            val (dx, dy) = dir
            launch { turn.animateTo(if (dx != 0) dx * 0.55f else rest, tween(240, easing = FastOutSlowInEasing)) }
            tilt.animateTo(dy * 0.8f, tween(240, easing = FastOutSlowInEasing))
            delay(700)
            launch { turn.animateTo(rest, tween(520, easing = FastOutSlowInEasing)) }
            tilt.animateTo(0f, tween(520, easing = FastOutSlowInEasing))
        }
    }
    var lastPlace by remember { mutableStateOf(place) }
    LaunchedEffect(place) {
        val was = lastPlace
        lastPlace = place
        if (place == null || was == null || place == was) return@LaunchedEffect
        // (A D-pad press just now: that glance already has it.)
        if (KeyPresses.pad.value?.let { android.os.SystemClock.uptimeMillis() - it.second < 400 } == true) return@LaunchedEffect
        // A glance the way you went, then back to resting.
        turn.animateTo(if (place > was) 0.55f else -0.55f, tween(240, easing = FastOutSlowInEasing))
        delay(700)
        turn.animateTo(rest, tween(520, easing = FastOutSlowInEasing))
    }
    val smile = remember { Animatable(0f) }
    val bob = remember { Animatable(0f) }
    suspend fun hop() {
        bob.animateTo(-10f, tween(140, easing = FastOutSlowInEasing))
        bob.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 500f))
    }
    LaunchedEffect(cheer) {
        if (cheer) { launch { smile.animateTo(1f, tween(220)) }; hop() } else smile.animateTo(0f, tween(400))
    }
    LaunchedEffect(grin) {
        if (grin == 0) return@LaunchedEffect
        launch { smile.animateTo(1f, tween(160)) }
        hop()
        delay(900)
        if (!cheer) smile.animateTo(0f, tween(400))
    }
    var lastFace by remember { mutableStateOf(avatar) }
    LaunchedEffect(avatar) {
        val was = lastFace
        lastFace = avatar
        if (hopOnChange && was != avatar) hop()
    }
    val livePose = AvatarPose(
            turn = if (sway) swayTurn else turn.value, tilt = if (sway) swayTilt else tilt.value + (acts?.look?.value ?: 0f), blink = blink.value,
            // (Shallower breaths as it tires.)
            breath = breath * (0.35f + 0.65f * energy),
            smile = maxOf(smile.value, acts?.smile?.value ?: 0f), bob = bob.value + (acts?.bob?.value ?: 0f), energy = energy,
            wave = acts?.wave?.value ?: 0f, swing = acts?.swing?.value ?: 0f, shrug = acts?.shrug?.value ?: 0f, sleep = acts?.sleep?.value ?: 0f,
        )
    if (body) AvatarBody(avatar, size, modifier, pose = livePose, panel = acts == null)
    else AvatarFace(
        avatar, size, modifier, ring = ring, pose = livePose,
        // Charging: the ring glows a little brighter and back with each breath.
        ringColor = if (now?.charging == true) ringBase.copy(alpha = 0.55f + 0.45f * breath) else ringBase,
    )
}

// ---------------- The avatar store's items ----------------

/** What's behind your avatar: your colour (0), or a backdrop from the store. */
private fun DrawScope.backdrop(kind: Int, bg: Color) {
    val all = Size(200f, 200f)
    fun stars(n: Int, seed: Int, c: Color) {
        val r = Random(seed)
        repeat(n) { drawCircle(c.copy(alpha = 0.4f + r.nextFloat() * 0.6f), 0.7f + r.nextFloat() * 1.4f, Offset(r.nextFloat() * 200f, r.nextFloat() * 200f)) }
    }
    when (kind) {
        1 -> { // Stripes, on the diagonal.
            drawRect(Brush.radialGradient(listOf(bg.shade(0.15f), bg, bg.shade(-0.5f)), center = Offset(80f, 60f), radius = 170f), size = all)
            withTransform({ rotate(-35f, Offset(100f, 100f)) }) {
                var x = -120f
                while (x < 320f) { drawRect(Color.White.copy(alpha = 0.13f), Offset(x, -120f), Size(13f, 440f)); x += 30f }
            }
        }
        2 -> { // Stars on deep blue.
            drawRect(Brush.radialGradient(listOf(Color(0xFF26346E), Color(0xFF0E1433), Color(0xFF05070F)), center = Offset(70f, 50f), radius = 190f), size = all)
            stars(46, 7, Color.White)
        }
        3 -> { // Checks.
            drawRect(bg.shade(-0.15f), size = all)
            for (i in 0 until 9) for (j in 0 until 9) if ((i + j) % 2 == 0) drawRect(bg.shade(0.12f), Offset(i * 25f, j * 25f), Size(25f, 25f))
            drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), center = Offset(90f, 80f), radius = 160f), size = all)
        }
        4 -> { // Bubbles.
            drawRect(Brush.radialGradient(listOf(bg.shade(0.2f), bg, bg.shade(-0.55f)), center = Offset(80f, 60f), radius = 170f), size = all)
            val r = Random(11)
            repeat(14) {
                val c = Offset(r.nextFloat() * 200f, r.nextFloat() * 200f); val s = 5f + r.nextFloat() * 16f
                drawCircle(Color.White.copy(alpha = 0.12f), s, c)
                drawCircle(Color.White.copy(alpha = 0.35f), s, c, style = Stroke(1.2f))
                drawCircle(Color.White.copy(alpha = 0.5f), s * 0.22f, Offset(c.x - s * 0.4f, c.y - s * 0.4f))
            }
        }
        5 -> { // Sunset, with the sun going down behind you.
            drawRect(Brush.verticalGradient(listOf(Color(0xFFF7C65A), Color(0xFFF07A5A), Color(0xFFB0478F), Color(0xFF4A2A7A)), startY = 0f, endY = 200f), size = all)
            drawCircle(Color(0xFFFCE38A), 34f, Offset(52f, 112f))
            for (k in 0 until 4) drawRect(Color(0xFFB0478F).copy(alpha = 0.55f), Offset(10f, 118f + k * 7f), Size(84f, 2.5f + k * 0.6f))
        }
        6 -> { // A galaxy: deep violet, clouds of colour and stars.
            drawRect(Brush.radialGradient(listOf(Color(0xFF3A1D6E), Color(0xFF140A2E), Color(0xFF05030C)), center = Offset(110f, 70f), radius = 190f), size = all)
            softOval(Color(0xFFE05BC0).copy(alpha = 0.35f), Offset(150f, 60f), 60f, 26f)
            softOval(Color(0xFF4FA8FF).copy(alpha = 0.3f), Offset(50f, 130f), 54f, 22f)
            stars(60, 23, Color.White)
        }
        else -> drawRect(Brush.radialGradient(listOf(bg.shade(0.15f), bg, bg.shade(-0.6f)), center = Offset(80f, 60f), radius = 170f), size = all)
    }
}

/** A buddy from the store, at your shoulder (bobbing with your breath). */
private fun DrawScope.buddy(kind: Int, bg: Color, breath: Float) {
    val x = 150f; val y = 158f - breath * 2.5f
    // (Drawn at 1.4 times: it's small in the corner of a little face.)
    withTransform({ scale(1.4f, 1.4f, pivot = Offset(x, y + 6f)) }) { buddyAt(kind, bg, x, y) }
}

private fun DrawScope.buddyAt(kind: Int, bg: Color, x: Float, y: Float) {
    softOval(Color.Black.copy(alpha = 0.3f), Offset(x + 3f, y + 20f), 20f, 5f)
    val eye = Color(0xFF16121A)
    fun eyes(dy: Float = 0f, gap: Float = 6f, r: Float = 2.4f) {
        drawCircle(eye, r, Offset(x - gap, y + dy)); drawCircle(eye, r, Offset(x + gap, y + dy))
        drawCircle(Color.White, r * 0.4f, Offset(x - gap + r * 0.35f, y + dy - r * 0.35f)); drawCircle(Color.White, r * 0.4f, Offset(x + gap + r * 0.35f, y + dy - r * 0.35f))
    }
    when (kind) {
        1 -> { // Slime.
            val g = Color(0xFF5BD46A)
            drawPath(path { moveTo(x - 20f, y + 18f); quadraticBezierTo(x - 22f, y - 16f, x, y - 18f); quadraticBezierTo(x + 22f, y - 16f, x + 20f, y + 18f); close() },
                Brush.verticalGradient(listOf(g.shade(0.3f), g.shade(-0.3f)), startY = y - 18f, endY = y + 18f))
            drawOval(Color.White.copy(alpha = 0.5f), Offset(x - 12f, y - 13f), Size(8f, 5f))
            eyes(2f)
        }
        2 -> { // Duck.
            val yl = Color(0xFFF7D046)
            drawOval(yl.shade(-0.1f), Offset(x - 18f, y), Size(36f, 20f))
            drawCircle(Brush.radialGradient(listOf(yl.shade(0.3f), yl.shade(-0.15f)), center = Offset(x - 4f, y - 12f), radius = 18f), 13f, Offset(x, y - 6f))
            drawPath(path { moveTo(x + 8f, y - 6f); lineTo(x + 20f, y - 3f); lineTo(x + 8f, y); close() }, Color(0xFFF08A24))
            drawCircle(eye, 2.2f, Offset(x + 3f, y - 10f))
        }
        3 -> { // Cat.
            val o = Color(0xFFF0954A)
            drawPath(path { moveTo(x - 14f, y - 6f); lineTo(x - 12f, y - 22f); lineTo(x - 2f, y - 12f); close() }, o.shade(-0.1f))
            drawPath(path { moveTo(x + 14f, y - 6f); lineTo(x + 12f, y - 22f); lineTo(x + 2f, y - 12f); close() }, o.shade(-0.1f))
            drawCircle(Brush.radialGradient(listOf(o.shade(0.25f), o.shade(-0.2f)), center = Offset(x - 5f, y - 6f), radius = 22f), 15f, Offset(x, y))
            eyes(-1f, 6f, 2.2f)
            drawPath(path { moveTo(x - 2f, y + 4f); lineTo(x + 2f, y + 4f); lineTo(x, y + 6f); close() }, Color(0xFFD9566E))
            for (d in listOf(-1f, 1f)) for (k in 0..1) drawLine(Color.White.copy(alpha = 0.7f), Offset(x + d * 6f, y + 6f + k * 2f), Offset(x + d * 17f, y + 4f + k * 5f), 0.8f)
        }
        4 -> { // Ghost.
            drawPath(path {
                moveTo(x - 15f, y + 18f); lineTo(x - 15f, y - 4f); quadraticBezierTo(x - 15f, y - 20f, x, y - 20f); quadraticBezierTo(x + 15f, y - 20f, x + 15f, y - 4f); lineTo(x + 15f, y + 18f)
                quadraticBezierTo(x + 10f, y + 12f, x + 5f, y + 18f); quadraticBezierTo(x, y + 12f, x - 5f, y + 18f); quadraticBezierTo(x - 10f, y + 12f, x - 15f, y + 18f); close()
            }, Brush.verticalGradient(listOf(Color.White, Color(0xFFD5D8E6)), startY = y - 20f, endY = y + 18f))
            drawOval(eye, Offset(x - 8f, y - 7f), Size(5f, 7f)); drawOval(eye, Offset(x + 3f, y - 7f), Size(5f, 7f))
            softOval(Color(0xFFF29BB8).copy(alpha = 0.6f), Offset(x - 9f, y + 2f), 3.5f, 2f); softOval(Color(0xFFF29BB8).copy(alpha = 0.6f), Offset(x + 9f, y + 2f), 3.5f, 2f)
        }
        5 -> { // Robot, its eyes and the light on its aerial in your colour.
            val m = Color(0xFFAEB4BE)
            drawLine(m.shade(-0.3f), Offset(x, y - 16f), Offset(x, y - 25f), 2f)
            drawCircle(bg.shade(0.3f), 3.5f, Offset(x, y - 26f))
            drawRoundRect(Brush.verticalGradient(listOf(m.shade(0.25f), m.shade(-0.3f)), startY = y - 16f, endY = y + 16f), Offset(x - 16f, y - 16f), Size(32f, 30f), androidx.compose.ui.geometry.CornerRadius(7f))
            drawRoundRect(Color(0xFF1A1D24), Offset(x - 12f, y - 10f), Size(24f, 12f), androidx.compose.ui.geometry.CornerRadius(4f))
            drawRoundRect(bg.shade(0.35f), Offset(x - 9f, y - 7f), Size(6f, 6f), androidx.compose.ui.geometry.CornerRadius(1.5f))
            drawRoundRect(bg.shade(0.35f), Offset(x + 3f, y - 7f), Size(6f, 6f), androidx.compose.ui.geometry.CornerRadius(1.5f))
            for (k in 0 until 4) drawLine(m.shade(-0.4f), Offset(x - 7f + k * 4.6f, y + 6f), Offset(x - 7f + k * 4.6f, y + 10f), 1.4f)
        }
        6 -> { // Dragon, little and purple, with horns.
            val pu = Color(0xFF8A5BD6)
            drawPath(path { moveTo(x - 10f, y - 10f); lineTo(x - 15f, y - 24f); lineTo(x - 4f, y - 13f); close() }, Color(0xFFF2E2B0))
            drawPath(path { moveTo(x + 10f, y - 10f); lineTo(x + 15f, y - 24f); lineTo(x + 4f, y - 13f); close() }, Color(0xFFF2E2B0))
            drawCircle(Brush.radialGradient(listOf(pu.shade(0.3f), pu.shade(-0.25f)), center = Offset(x - 5f, y - 6f), radius = 22f), 15f, Offset(x, y))
            drawOval(pu.shade(0.2f), Offset(x - 9f, y + 1f), Size(18f, 11f))
            drawCircle(pu.shade(-0.4f), 1.3f, Offset(x - 3f, y + 5f)); drawCircle(pu.shade(-0.4f), 1.3f, Offset(x + 3f, y + 5f))
            eyes(-5f, 6f, 2.3f)
        }
    }
}

/** An effect from the store around your head ([top]: the top of it), moving with your breath. */
private fun DrawScope.effect(kind: Int, cx: Float, top: Float, breath: Float) {
    val spots = listOf(Offset(36f, 58f), Offset(166f, 46f), Offset(170f, 112f), Offset(28f, 122f), Offset(140f, 20f))
    when (kind) {
        1 -> spots.forEachIndexed { i, p -> // Sparkles, twinkling in turn.
            val s = (5f + 4f * sin((breath * Math.PI + i * 1.3).toFloat()).let { kotlin.math.abs(it) })
            drawPath(path { moveTo(p.x, p.y - s); quadraticBezierTo(p.x, p.y, p.x + s, p.y); quadraticBezierTo(p.x, p.y, p.x, p.y + s); quadraticBezierTo(p.x, p.y, p.x - s, p.y); quadraticBezierTo(p.x, p.y, p.x, p.y - s); close() },
                Color.White.copy(alpha = 0.9f))
        }
        2 -> spots.take(4).forEachIndexed { i, p0 -> // Hearts, drifting up.
            val p = Offset(p0.x, p0.y - breath * 6f - (i % 2) * 3f); val s = 6f + (i % 2) * 2f
            drawPath(path {
                moveTo(p.x, p.y + s); cubicTo(p.x - s * 1.6f, p.y, p.x - s * 0.8f, p.y - s * 1.1f, p.x, p.y - s * 0.3f)
                cubicTo(p.x + s * 0.8f, p.y - s * 1.1f, p.x + s * 1.6f, p.y, p.x, p.y + s); close()
            }, Color(0xFFF2557A).copy(alpha = 0.9f))
        }
        3 -> spots.take(4).forEachIndexed { i, p0 -> // Music notes.
            val p = Offset(p0.x, p0.y - breath * 4f * (if (i % 2 == 0) 1 else -1))
            drawOval(Color.White.copy(alpha = 0.9f), Offset(p.x - 5f, p.y + 2f), Size(8f, 6f))
            drawLine(Color.White.copy(alpha = 0.9f), Offset(p.x + 2.6f, p.y + 4f), Offset(p.x + 2.6f, p.y - 11f), 1.8f)
            drawLine(Color.White.copy(alpha = 0.9f), Offset(p.x + 2.6f, p.y - 11f), Offset(p.x + 8f, p.y - 7f), 1.8f)
        }
        4 -> spots.forEachIndexed { i, p -> // Fireflies.
            val a = 0.35f + 0.65f * kotlin.math.abs(sin((breath * Math.PI + i * 0.9).toFloat()))
            softOval(Color(0xFFFFE680).copy(alpha = a * 0.9f), p, 11f, 11f)
            drawCircle(Color(0xFFFFF6C0).copy(alpha = a), 2.6f, p)
        }
        5 -> { // A rain cloud of your own.
            val x = cx + 26f; val y = top - 4f
            for (k in 0 until 3) drawLine(Color(0xFF7FB6F2).copy(alpha = 0.85f), Offset(x - 12f + k * 12f, y + 10f + breath * 4f), Offset(x - 14f + k * 12f, y + 18f + breath * 4f), 2f, cap = StrokeCap.Round)
            val cl = Color(0xFFB9C0CC)
            drawCircle(cl, 9f, Offset(x - 10f, y)); drawCircle(cl.shade(0.1f), 12f, Offset(x + 2f, y - 5f)); drawCircle(cl, 8f, Offset(x + 13f, y + 1f))
            drawRoundRect(cl, Offset(x - 18f, y), Size(38f, 9f), androidx.compose.ui.geometry.CornerRadius(4.5f))
        }
    }
}

// ---------------- The whole body (in the avatar builder) ----------------

/**
 * Your avatar from head to toe, [height] tall (half as wide), standing on an arched panel of
 * [background] (or its backdrop from the store): the same head as the portrait, with its shirt
 * (or outfit) and arms, trousers and trainers, its buddy at its feet.
 */
@Composable
fun AvatarBody(avatar: Avatar, height: Dp, modifier: Modifier = Modifier, background: Color = lightsAccent(), pose: AvatarPose = AvatarPose(), panel: Boolean = true) {
    // (Without the [panel]: just standing there.)
    Canvas(modifier.sizeIn(maxWidth = height / 2, maxHeight = height).aspectRatio(0.5f)) { drawBody(avatar, background, pose, panel) }
}

/** Draws it in a 200 × 400 space, scaled to fit: its soles at 386, the top of its hair at about 24. */
private fun DrawScope.drawBody(a: Avatar, bg: Color, pose: AvatarPose, onPanel: Boolean = true) {
    val s = size.height / 400f
    withTransform({ scale(s, s, pivot = Offset.Zero) }) {
        // The panel behind: arched at the top, darker towards the floor.
        if (onPanel) {
            val panel = Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(
                    androidx.compose.ui.geometry.Rect(10f, 22f, 190f, 394f),
                    topLeft = androidx.compose.ui.geometry.CornerRadius(90f), topRight = androidx.compose.ui.geometry.CornerRadius(90f),
                    bottomLeft = androidx.compose.ui.geometry.CornerRadius(18f), bottomRight = androidx.compose.ui.geometry.CornerRadius(18f),
                ))
            }
            clipPath(panel) {
                // (The backdrop at twice the size, so one of it fills the tall panel without a seam.)
                withTransform({ scale(2f, 2f, pivot = Offset(100f, 0f)) }) { backdrop(a.backdrop, bg) }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)), startY = 260f, endY = 394f), Offset(0f, 260f), Size(200f, 140f))
            }
        }
        softOval(Color.Black.copy(alpha = 0.45f), Offset(100f, 386f), 66f, 9f)
        val k = 1.065f; val down = 387f - 402f * k
        if (a.effect == 6) withTransform({ translate(100f, down + 134f * k); scale(0.92f, 0.92f, pivot = Offset.Zero) }) { aura(Offset(pose.turn * 4f, 0f), pose.breath) }
        withTransform({ translate(100f, down); scale(k, k, pivot = Offset.Zero) }) { figure(a, bg, pose, legs = true) }
        // Its effect round its head, and its buddy at its feet.
        if (a.effect in 1..5) withTransform({ translate(0f, 10f) }) { effect(a.effect, 100f + pose.turn * 4f, 22f, pose.breath) }
        if (a.buddy != 0) withTransform({ scale(1.5f, 1.5f, pivot = Offset(160f, 386f)) }) { buddyAt(a.buddy, bg, 160f, 362f - pose.breath * 2f) }
    }
}
