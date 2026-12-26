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
 * colour unless told otherwise), drawn from its parts with soft light from the upper left. With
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

/** Draws it in a 200 × 200 space, scaled to fit. */
private fun DrawScope.drawAvatar(a: Avatar, bg: Color, pose: AvatarPose) {
    val s = size.minDimension / 200f
    withTransform({ scale(s, s, pivot = Offset.Zero) }) {
        val circle = path { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, 200f, 200f)) }
        clipPath(circle) { portrait(a, bg, pose) }
    }
}

/** The portrait; [headOnly]: just the head (and neck), for the whole body (see drawBody). */
private fun DrawScope.portrait(a: Avatar, bg: Color, pose: AvatarPose, headOnly: Boolean = false) {
    val sk = Color(Avatars.SKIN[a.skin])
    val skDark = sk.shade(-0.18f)
    val skLight = sk.shade(0.12f)
    val hair = Color(Avatars.HAIR_COLORS[a.hairColor])
    val hairDark = hair.shade(-0.25f)
    val shirt = Color(Avatars.SHIRTS[a.shirt])
    val extraC = Color(Avatars.EXTRA_COLORS[a.extraColor])
    val ink = Color(0xFF2A1D17)
    val turn = pose.turn.coerceIn(-1f, 1f)
    val smile = pose.smile.coerceIn(0f, 1f)
    // The head moves a little with the turn and the breath; the face's features slide further, so it turns.
    val cx = 100f + turn * 4f
    val tilt = pose.tilt.coerceIn(-1f, 1f)
    /** Worn out (0, full of beans, to 1, the battery all but empty): its head sags and its eyes get heavy. */
    val tired = 1f - pose.energy.coerceIn(0f, 1f)
    val sleep = pose.sleep.coerceIn(0f, 1f)
    val cy = 96f - pose.breath * 1.5f + pose.bob + tilt * 2f + tired * 5f + sleep * 5f + pose.shrug * 2f
    val fx = turn * 9f
    /** How far the face's features move up (looking up) or down (and down a little more, tired). */
    val fy = tilt * 6f + tired * 3f
    /** Worried, as it runs low: brows up in the middle, shadows under the eyes. */
    val worry = ((0.5f - pose.energy) * 2f).coerceIn(0f, 1f)
    val (rx0, ry) = when (a.shape) { 1 -> 55f to 58f; 2 -> 47f to 66f; 3 -> 53f to 60f; else -> 50f to 62f }
    val rx = rx0 * (1f - kotlin.math.abs(turn) * 0.05f)
    val top = cy - ry
    val hairBrush = Brush.verticalGradient(listOf(hair.shade(0.15f), hairDark), startY = top - 20f, endY = cy + ry + 40f)

    // Background: your colour, deepening towards the edge.
    if (!headOnly) backdrop(a.backdrop, bg)
    // An aura (from the store): a warm glow behind the head, breathing with it.
    if (a.effect == 6) {
        softOval(Color(0xFFFFD36A).copy(alpha = 0.75f + 0.2f * pose.breath), Offset(cx, cy - 4), rx + 34, ry + 30)
        drawOval(Color(0xFFFFF1B8).copy(alpha = 0.55f), Offset(cx - rx - 14, cy - ry - 18), Size(2 * rx + 28, 2 * ry + 30), style = Stroke(2.5f))
    }
    // The head's soft shadow on the background, down and to the right.
    if (!headOnly) softOval(Color.Black.copy(alpha = 0.3f), Offset(cx + 12, cy + 30), rx + 14, ry + 8)

    // Hair behind the head.
    when (a.hair) {
        2 -> drawPath(path {
            moveTo(cx - rx - 8, cy - 10); quadraticBezierTo(cx - rx - 14, cy + 70, cx - rx + 4, cy + 92)
            lineTo(cx + rx - 4, cy + 92); quadraticBezierTo(cx + rx + 14, cy + 70, cx + rx + 8, cy - 10); close()
        }, hairBrush)
        3 -> drawCircle(hairBrush, 20f, Offset(cx, top - 8))
        4 -> for (i in 0 until 14) {
            val t = Math.PI * (0.95 + i / 13.0 * 1.1)
            drawCircle(hairBrush, 15f, Offset(cx + cos(t).toFloat() * (rx + 4), cy - 6 + sin(t).toFloat() * (ry + 2)))
        }
    }

    // Shoulders and neck.
    val sy = 150f - pose.breath * 3f
    val body = path { moveTo(14f, 214f); quadraticBezierTo(20f, sy + 8, 70f, sy); lineTo(130f, sy); quadraticBezierTo(180f, sy + 8, 186f, 214f); close() }
    if (!headOnly) {
    drawPath(body, Brush.verticalGradient(listOf(shirt.shade(0.2f), shirt.shade(-0.5f)), startY = sy, endY = 214f))
    drawPath(path { moveTo(64f, sy + 2); quadraticBezierTo(100f, sy + 22, 136f, sy + 2) }, shirt.shade(-0.45f).copy(alpha = 0.6f), style = Stroke(5f))
    }
    // An outfit from the store, over the shirt.
    if (a.outfit != 0 && !headOnly) clipPath(body) { outfit(a.outfit, shirt, sy) }
    drawPath(path { moveTo(84f, cy + ry - 16); lineTo(84f, sy + 2); quadraticBezierTo(100f, sy + 12, 116f, sy + 2); lineTo(116f, cy + ry - 16); close() }, sk.shade(-0.2f))
    // The chin's shadow on the neck.
    softOval(Color.Black.copy(alpha = 0.35f), Offset(cx, cy + ry - 6), 28f, 12f)

    // Ears.
    val earL = 9f * (1f + minOf(0f, turn) * 0.6f)
    val earR = 9f * (1f - maxOf(0f, turn) * 0.6f)
    drawOval(sk.shade(-0.08f), Offset(cx - rx + 2 - turn * 4 - earL, cy + 6 - 13), Size(earL * 2, 26f))
    drawOval(sk.shade(-0.15f), Offset(cx + rx - 2 - turn * 4 - earR, cy + 6 - 13), Size(earR * 2, 26f))

    // Head.
    val skinBrush = Brush.radialGradient(
        0f to sk.shade(0.16f), 0.45f to sk, 0.85f to sk.shade(-0.22f), 1f to sk.shade(-0.38f),
        center = Offset(cx - rx * 0.24f - turn * 10f, cy - ry * 0.36f), radius = ry * 1.45f,
    )
    if (a.shape == 3) drawPath(path {
        moveTo(cx - rx, cy - ry + 18); quadraticBezierTo(cx - rx, cy - ry, cx, cy - ry); quadraticBezierTo(cx + rx, cy - ry, cx + rx, cy - ry + 18)
        lineTo(cx + rx - 2, cy + ry - 28); quadraticBezierTo(cx + rx - 8, cy + ry, cx, cy + ry); quadraticBezierTo(cx - rx + 8, cy + ry, cx - rx + 2, cy + ry - 28); close()
    }, skinBrush)
    else drawOval(skinBrush, Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
    // Light on it: a rim in your colour on the far side, the hair's shadow on the forehead, a sheen.
    val headClip = path { addOval(androidx.compose.ui.geometry.Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }
    clipPath(headClip) {
        drawRect(Brush.horizontalGradient(0.72f to Color.Transparent, 1f to bg.shade(0.6f).copy(alpha = 0.35f), startX = cx - rx, endX = cx + rx), Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
        if (a.hair != 7 && a.hair != 5) softOval(Color.Black.copy(alpha = 0.26f), Offset(cx - 18 + fx, top + 8), 36f, 18f)
        softOval(Color.White.copy(alpha = 0.14f), Offset(cx - 14, cy - 30), 18f, 10f)
    }

    // Cheeks, freckles.
    val blush = Color(0xFFE06B6B).copy(alpha = 0.3f + smile * 0.15f)
    softOval(blush, Offset(cx - 26 + fx, cy + 18 + fy * 0.6f), 12f, 8f)
    softOval(blush, Offset(cx + 26 + fx, cy + 18 + fy * 0.6f), 12f, 8f)
    if (a.freckles) listOf(-30f to 10f, -24f to 14f, -34f to 16f, 24f to 10f, 30f to 14f, 34f to 9f).forEach { (x, y) ->
        drawCircle(sk.shade(-0.4f), 1.3f, Offset(cx + fx + x, cy + y))
    }

    // Stubble, a full beard or a goatee (in the hair's colour).
    when (a.beard) {
        1 -> drawPath(path {
            moveTo(cx - rx + 10, cy + 22); quadraticBezierTo(cx - rx + 16, cy + ry - 2, cx, cy + ry); quadraticBezierTo(cx + rx - 16, cy + ry - 2, cx + rx - 10, cy + 22)
            quadraticBezierTo(cx + 14, cy + 44, cx, cy + 44); quadraticBezierTo(cx - 14, cy + 44, cx - rx + 10, cy + 22); close()
        }, hairDark.copy(alpha = 0.16f))
        3 -> drawPath(path {
            moveTo(cx - rx + 6, cy + 10); quadraticBezierTo(cx - rx + 10, cy + ry + 6, cx, cy + ry + 10); quadraticBezierTo(cx + rx - 10, cy + ry + 6, cx + rx - 6, cy + 10)
            quadraticBezierTo(cx + rx - 12, cy + 30, cx + 16, cy + 30); quadraticBezierTo(cx, cy + 46, cx - 16, cy + 30); quadraticBezierTo(cx - rx + 12, cy + 30, cx - rx + 6, cy + 10); close()
        }, hairBrush)
        4 -> drawPath(path {
            moveTo(cx - 12, cy + 44); quadraticBezierTo(cx, cy + 40, cx + 12, cy + 44); quadraticBezierTo(cx + 10, cy + ry + 6, cx, cy + ry + 8); quadraticBezierTo(cx - 10, cy + ry + 6, cx - 12, cy + 44); close()
        }, hairBrush)
    }

    // Eyes (shadows under them, running low).
    val ey = cy + 2 + fy
    if (worry > 0f) for (d in listOf(-1f, 1f)) softOval(sk.shade(-0.45f).copy(alpha = worry * 0.3f), Offset(cx + fx + d * 21f, ey + 9f), 10f, 4f)
    val ex = 21f
    val eyeC = Color(Avatars.EYE_COLORS[a.eyeColor])
    for (d in listOf(-1f, 1f)) {
        val x = cx + fx + d * ex * (1f - kotlin.math.abs(turn) * 0.12f)
        // (Heavy lids as the battery runs down.)
        val open = (1f - pose.blink.coerceIn(0f, 1f)) * (1f - tired * 0.55f) * (1f - sleep)
        if ((a.eyes == 2 && sleep < 0.8f) || open < 0.16f) {
            // Happy eyes, or shut for a blink.
            if (a.eyes == 2 && sleep < 0.8f) drawPath(path { moveTo(x - 9, ey + 2); quadraticBezierTo(x, ey - 7, x + 9, ey + 2) }, ink, style = Stroke(3.2f, cap = StrokeCap.Round))
            else drawPath(path { moveTo(x - 10, ey); quadraticBezierTo(x, ey + 3, x + 10, ey) }, ink, style = Stroke(2.6f, cap = StrokeCap.Round))
        } else {
            val h = when (a.eyes) { 1 -> 5f; 3 -> 9f; else -> 7.5f } * open
            val look = turn * 3.5f
            val lookY = tilt * 2.5f
            drawOval(Color(0xFFFBF8F4), Offset(x - 10, ey - h), Size(20f, h * 2))
            drawOval(Color.Black.copy(alpha = 0.12f), Offset(x - 10, ey - h), Size(20f, h))
            val r = minOf(h, 7.5f) - 0.5f
            // (The iris stays inside the eye as it looks up or down.)
            val iy = ey + lookY.coerceIn(-(h - r).coerceAtLeast(0f) - 1.5f, (h - r).coerceAtLeast(0f) + 1.5f)
            drawCircle(Brush.radialGradient(listOf(eyeC.shade(0.35f), eyeC.shade(-0.35f)), center = Offset(x + look - r * 0.3f, iy - r * 0.3f), radius = r * 1.4f), r, Offset(x + look, iy))
            drawCircle(Color(0xFF120C0A), r * 0.5f, Offset(x + look, iy))
            drawCircle(Color.White, 2f, Offset(x + look + 2.6f, iy - 2.6f))
            drawCircle(Color.White.copy(alpha = 0.7f), 0.9f, Offset(x + look - 2f, iy + 2.5f))
            drawPath(path { moveTo(x - 11, ey - h + 1); quadraticBezierTo(x, ey - h - 5, x + 11, ey - h + 1) }, ink, style = Stroke(2.6f, cap = StrokeCap.Round))
        }
    }

    // Brows.
    val by = ey - 17 - smile * 2
    for (d in listOf(-1f, 1f)) {
        val x = cx + fx + d * ex
        val w = if (a.brows == 1) 4.8f else 2.8f
        val arch = when (a.brows) { 2 -> -6f; 3 -> 1.5f; else -> -2.5f }
        drawPath(path { moveTo(x - d * 11, by + 3 - worry * 5f); quadraticBezierTo(x - d * 2, by + arch - worry * 2f, x + d * 11, by + 1 + worry * 2f) }, hairDark, style = Stroke(w, cap = StrokeCap.Round))
    }

    // Nose (it moves most with a turn), lit on its tip, and a soft shadow under it.
    val noseC = sk.shade(-0.3f)
    val nx0 = cx
    run {
        val cx = nx0 + fx * 1.3f
        @Suppress("NAME_SHADOWING") val cy = cy + fy * 1.1f
        softOval(sk.shade(-0.3f).copy(alpha = 0.4f), Offset(cx + 5, cy + 15), 3f, 8f)
        drawOval(Color.White.copy(alpha = 0.25f), Offset(cx - 1 - 3.2f, cy + 19 - 2.2f), Size(6.4f, 4.4f))
    when (a.nose) {
        1 -> drawPath(path { moveTo(cx - 2, cy + 4); quadraticBezierTo(cx - 6, cy + 20, cx - 5, cy + 22); quadraticBezierTo(cx, cy + 26, cx + 5, cy + 22) }, noseC, style = Stroke(2.2f, cap = StrokeCap.Round))
        2 -> drawOval(sk.shade(-0.12f), Offset(cx - 7, cy + 15), Size(14f, 10f))
        3 -> drawCircle(sk.shade(-0.1f), 4.5f, Offset(cx, cy + 20))
        else -> drawPath(path { moveTo(cx - 4, cy + 20); quadraticBezierTo(cx, cy + 24, cx + 4, cy + 20) }, noseC, style = Stroke(2.2f, cap = StrokeCap.Round))
    }
    softOval(Color.Black.copy(alpha = 0.15f), Offset(cx, cy + 28), 9f, 3f)
    }

    // Mouth (a bigger smile when it's pleased: smile).
    val my = cy + 36 + fy * 0.9f
    val lip = Color(0xFF8A3A3A)
    // (Running low: no grin, and near empty, a flat line.)
    val mouthShape = when {
        smile > 0.6f -> 1
        sleep > 0.8f && (a.mouth == 1 || a.mouth == 4) -> 0
        pose.energy < 0.2f && smile < 0.3f -> 2
        pose.energy < 0.45f && a.mouth == 1 -> 0
        else -> a.mouth
    }
    val mx0 = cx
    run {
    val cx = mx0 + fx
    when (mouthShape) {
        1 -> {
            drawPath(path { moveTo(cx - 14, my - 2); quadraticBezierTo(cx, my + 14, cx + 14, my - 2); close() }, Color(0xFF6B2626))
            drawPath(path { moveTo(cx - 11, my); quadraticBezierTo(cx, my + 4, cx + 11, my); lineTo(cx + 12, my - 1); lineTo(cx - 12, my - 1); close() }, Color.White)
        }
        2 -> drawPath(path { moveTo(cx - 9, my + 2); quadraticBezierTo(cx, my + 4, cx + 9, my + 2) }, lip, style = Stroke(3f, cap = StrokeCap.Round))
        3 -> drawPath(path { moveTo(cx - 10, my + 3); quadraticBezierTo(cx + 4, my + 5, cx + 12, my - 3) }, lip, style = Stroke(3f, cap = StrokeCap.Round))
        4 -> {
            drawOval(Color(0xFF5A1F1F), Offset(cx - 8, my - 3), Size(16f, 13f))
            drawOval(Color(0xFFD86A6A), Offset(cx - 5, my + 4), Size(10f, 5f))
        }
        else -> {
            val w = 12f + smile * 3f
            drawPath(path { moveTo(cx - w, my); quadraticBezierTo(cx, my + 9 + smile * 5, cx + w, my) }, lip, style = Stroke(3f, cap = StrokeCap.Round))
        }
    }
    }
    if (a.beard == 2) drawPath(path {
        moveTo(cx - 16, my - 4); quadraticBezierTo(cx - 8, my - 12, cx, my - 7); quadraticBezierTo(cx + 8, my - 12, cx + 16, my - 4); quadraticBezierTo(cx, my - 4, cx - 16, my - 4); close()
    }, hairBrush)

    // Hair in front.
    when (a.hair) {
        0 -> drawPath(path {
            moveTo(cx - rx - 2, cy - 6); quadraticBezierTo(cx - rx - 6, top - 10, cx, top - 12); quadraticBezierTo(cx + rx + 6, top - 10, cx + rx + 2, cy - 6)
            quadraticBezierTo(cx + rx - 6, top + 16, cx + 10, top + 14); quadraticBezierTo(cx - 16, top + 22, cx - rx + 6, top + 26); close()
        }, hairBrush)
        1 -> drawPath(path {
            moveTo(cx - rx - 3, cy + 2); quadraticBezierTo(cx - rx - 8, top - 12, cx + 6, top - 12); quadraticBezierTo(cx + rx + 8, top - 8, cx + rx + 2, cy - 2)
            quadraticBezierTo(cx + rx - 2, top + 20, cx + 18, top + 10); quadraticBezierTo(cx - 10, top + 30, cx - rx + 4, cy - 4); close()
        }, hairBrush)
        2 -> drawPath(path {
            moveTo(cx - rx - 6, cy + 10); quadraticBezierTo(cx - rx - 8, top - 12, cx, top - 12); quadraticBezierTo(cx + rx + 8, top - 12, cx + rx + 6, cy + 10)
            quadraticBezierTo(cx + rx - 6, top + 20, cx, top + 14); quadraticBezierTo(cx - rx + 6, top + 20, cx - rx - 6, cy + 10); close()
        }, hairBrush)
        3 -> drawPath(path {
            moveTo(cx - rx - 2, cy - 4); quadraticBezierTo(cx - rx - 4, top - 8, cx, top - 8); quadraticBezierTo(cx + rx + 4, top - 8, cx + rx + 2, cy - 4)
            quadraticBezierTo(cx + rx - 4, top + 12, cx, top + 10); quadraticBezierTo(cx - rx + 4, top + 12, cx - rx - 2, cy - 4); close()
        }, hairBrush)
        4 -> for (i in 0 until 7) drawCircle(hairBrush, 10f, Offset(cx - rx + 12 + i * (2 * rx - 24) / 6, top + 4 + (i % 2) * 4))
        5 -> drawPath(path {
            moveTo(cx - rx + 1, cy - 10); quadraticBezierTo(cx, top - 6, cx + rx - 1, cy - 10); quadraticBezierTo(cx, top + 8, cx - rx + 1, cy - 10); close()
        }, hair.copy(alpha = 0.55f))
        6 -> drawPath(path {
            moveTo(cx - rx - 2, cy - 4)
            val n = 7
            for (i in 0..n) {
                val x = cx - rx + i * (2 * rx) / n
                lineTo(x - (rx / n), top + 6)
                lineTo(x, top - 16 - (if (i % 2 == 0) 6 else 0))
            }
            lineTo(cx + rx + 2, cy - 4); quadraticBezierTo(cx, top + 18, cx - rx - 2, cy - 4); close()
        }, hairBrush)
    }

    // A band of light across the hair.
    if (a.hair in listOf(0, 1, 2, 3, 6)) drawPath(path { moveTo(cx - 30, top + 2); quadraticBezierTo(cx, top - 10, cx + 28, top) }, Color.White.copy(alpha = 0.2f), style = Stroke(5f, cap = StrokeCap.Round))

    // Extras.
    when (a.extra) {
        1, 2 -> {
            for (d in listOf(-1f, 1f)) {
                val x = cx + d * ex
                if (a.extra == 2) {
                    drawCircle(Color.White.copy(alpha = 0.08f), 13f, Offset(x, ey))
                    drawCircle(extraC, 13f, Offset(x, ey), style = Stroke(3f))
                } else {
                    drawRoundRect(Color.White.copy(alpha = 0.08f), Offset(x - 15, ey - 10), Size(30f, 20f), androidx.compose.ui.geometry.CornerRadius(5f))
                    drawRoundRect(extraC, Offset(x - 15, ey - 10), Size(30f, 20f), androidx.compose.ui.geometry.CornerRadius(5f), style = Stroke(3f))
                }
            }
            drawPath(path { moveTo(cx - 6, ey - 1); quadraticBezierTo(cx, ey - 4, cx + 6, ey - 1) }, extraC, style = Stroke(3f))
        }
        3 -> {
            drawPath(path { moveTo(cx - rx - 6, cy + 4); quadraticBezierTo(cx - rx - 8, top - 22, cx, top - 24); quadraticBezierTo(cx + rx + 8, top - 22, cx + rx + 6, cy + 4) }, extraC, style = Stroke(7f))
            drawRoundRect(extraC, Offset(cx - rx - 16, cy - 8), Size(18f, 30f), androidx.compose.ui.geometry.CornerRadius(8f))
            drawRoundRect(extraC, Offset(cx + rx - 2, cy - 8), Size(18f, 30f), androidx.compose.ui.geometry.CornerRadius(8f))
            // A light on the side, in the background's colour (your stick lights).
            drawRoundRect(bg.shade(0.25f), Offset(cx + rx + 1, cy - 2), Size(4f, 18f), androidx.compose.ui.geometry.CornerRadius(2f))
        }
        4 -> {
            drawPath(path { moveTo(cx - rx - 3, cy - 16); quadraticBezierTo(cx - rx, top - 16, cx, top - 18); quadraticBezierTo(cx + rx, top - 16, cx + rx + 3, cy - 16); close() }, extraC)
            drawPath(path { moveTo(cx - rx - 10, cy - 14); quadraticBezierTo(cx, cy - 30, cx + rx + 10, cy - 14); quadraticBezierTo(cx, cy - 6, cx - rx - 10, cy - 14); close() }, extraC.shade(-0.3f))
        }
        5 -> {
            drawPath(path { moveTo(cx - rx - 4, cy - 12); quadraticBezierTo(cx - rx - 2, top - 26, cx, top - 28); quadraticBezierTo(cx + rx + 2, top - 26, cx + rx + 4, cy - 12); close() }, extraC)
            drawRoundRect(extraC.shade(-0.25f), Offset(cx - rx - 5, cy - 22), Size(2 * rx + 10, 14f), androidx.compose.ui.geometry.CornerRadius(7f))
            drawCircle(extraC.shade(0.2f), 8f, Offset(cx, top - 28))
        }
        // ---- earned by playing (AvatarUnlocks) ----
        6 -> { // Crown, gold with three stones.
            val gold = Color(0xFFF2C230)
            drawPath(path {
                moveTo(cx - 34, top - 2); lineTo(cx - 38, top - 34); lineTo(cx - 18, top - 16); lineTo(cx, top - 40)
                lineTo(cx + 18, top - 16); lineTo(cx + 38, top - 34); lineTo(cx + 34, top - 2); close()
            }, Brush.verticalGradient(listOf(gold.shade(0.25f), gold, gold.shade(-0.3f)), startY = top - 40, endY = top))
            drawPath(path {
                moveTo(cx - 34, top - 2); lineTo(cx - 38, top - 34); lineTo(cx - 18, top - 16); lineTo(cx, top - 40)
                lineTo(cx + 18, top - 16); lineTo(cx + 38, top - 34); lineTo(cx + 34, top - 2); close()
            }, Color(0xFFB8860B), style = Stroke(2f))
            drawCircle(Color(0xFFD94F8C), 4f, Offset(cx, top - 14))
            drawCircle(Color(0xFF3F6FD8), 3f, Offset(cx - 22, top - 10))
            drawCircle(Color(0xFF1FA34A), 3f, Offset(cx + 22, top - 10))
            drawPath(path { moveTo(cx - 30, top - 8); quadraticBezierTo(cx, top - 26, cx + 20, top - 24) }, Color.White.copy(alpha = 0.45f), style = Stroke(3f))
        }
        7 -> { // Scarf, round the neck, one end hanging.
            val sy0 = 150f - pose.breath * 3f
            drawPath(path {
                moveTo(cx - 46, sy0 - 2); quadraticBezierTo(cx, sy0 + 22, cx + 46, sy0 - 2)
                lineTo(cx + 50, sy0 + 12); quadraticBezierTo(cx, sy0 + 38, cx - 50, sy0 + 12); close()
            }, Brush.verticalGradient(listOf(extraC.shade(0.15f), extraC.shade(-0.25f)), startY = sy0 - 2, endY = sy0 + 38))
            drawPath(path { moveTo(cx + 22, sy0 + 16); lineTo(cx + 28, sy0 + 52); lineTo(cx + 42, sy0 + 48); lineTo(cx + 36, sy0 + 16); close() }, extraC.shade(-0.3f))
            drawPath(path { moveTo(cx - 40, sy0 + 4); quadraticBezierTo(cx, sy0 + 24, cx + 40, sy0 + 4) }, Color.White.copy(alpha = 0.35f),
                style = Stroke(3f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
        }
        8 -> { // Party hat, a little to one side, with a bobble.
            drawPath(path { moveTo(cx - 24, top + 4); lineTo(cx + 6, top - 52); lineTo(cx + 28, top + 2); close() },
                Brush.linearGradient(listOf(extraC.shade(0.2f), extraC.shade(-0.3f)), start = Offset(cx - 24, top), end = Offset(cx + 28, top - 40)))
            drawLine(Color(0xFFF2C230), Offset(cx - 16, top - 10), Offset(cx + 20, top - 12), 4f)
            drawLine(Color(0xFFF2C230), Offset(cx - 8, top - 28), Offset(cx + 14, top - 30), 4f)
            drawCircle(Color(0xFFF2C230), 7f, Offset(cx + 6, top - 54))
        }
        9 -> { // Night cap, flopping over, with a bobble.
            drawPath(path { moveTo(cx - 50, top + 18); quadraticBezierTo(cx - 40, top - 34, cx + 10, top - 30); quadraticBezierTo(cx + 60, top - 26, cx + 74, top + 26) },
                Brush.verticalGradient(listOf(extraC.shade(0.15f), extraC.shade(-0.3f)), startY = top - 34, endY = top + 26))
            drawRoundRect(Color(0xFFEAEAF2), Offset(cx - 54, top + 10), Size(108f, 14f), androidx.compose.ui.geometry.CornerRadius(7f))
            drawCircle(Color(0xFFEAEAF2), 9f, Offset(cx + 76, top + 30))
        }
        10 -> { // Shades.
            val glass = Color(0xFF101014)
            for (d in listOf(-1f, 1f)) {
                val x = cx + fx + d * ex
                drawRoundRect(glass, Offset(x - 15, ey - 8), Size(30f, 16f), androidx.compose.ui.geometry.CornerRadius(6f))
                drawLine(Color.White.copy(alpha = 0.5f), Offset(x - 10, ey - 4), Offset(x, ey - 4), 2f)
            }
            drawLine(glass, Offset(cx + fx - 6, ey - 2), Offset(cx + fx + 6, ey - 2), 3f)
        }
        11 -> { // A gold star on the shirt.
            val sy0 = 150f - pose.breath * 3f
            val sx = cx + 30; val syy = sy0 + 26
            drawPath(path {
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) 11f else 4.6f
                    val a = Math.toRadians(-90.0 + i * 36.0)
                    val px = sx + r * kotlin.math.cos(a).toFloat(); val py = syy + r * kotlin.math.sin(a).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }, Color(0xFFF2C230))
        }
        12 -> { // Bandana, tied at the back, with white dots.
            val band = path {
                moveTo(cx - rx - 3, cy - 12); quadraticBezierTo(cx - rx, top - 12, cx, top - 14); quadraticBezierTo(cx + rx, top - 12, cx + rx + 3, cy - 12)
                quadraticBezierTo(cx, cy - 26, cx - rx - 3, cy - 12); close()
            }
            drawPath(band, Brush.verticalGradient(listOf(extraC.shade(0.2f), extraC.shade(-0.25f)), startY = top - 14, endY = cy - 12))
            clipPath(band) {
                for (row in 0 until 6) for (col in 0 until 9) {
                    drawCircle(Color.White.copy(alpha = 0.55f), 2f, Offset(cx - rx + col * 13f + (row % 2) * 6.5f, top - 10 + row * 10f))
                }
            }
            val kx = cx + rx + 2; val ky = cy - 18
            drawPath(path { moveTo(kx, ky); lineTo(kx + 18, ky + 12); lineTo(kx + 9, ky + 19); close() }, extraC.shade(-0.2f))
            drawPath(path { moveTo(kx, ky); lineTo(kx + 13, ky + 28); lineTo(kx + 3, ky + 30); close() }, extraC.shade(-0.3f))
            drawCircle(extraC.shade(-0.1f), 6f, Offset(kx, ky))
        }
        13 -> { // A bow, to one side.
            val bx = cx + 30; val byy = top + 6
            for (d in listOf(-1f, 1f)) drawPath(path {
                moveTo(bx, byy); lineTo(bx + d * 22, byy - 14); quadraticBezierTo(bx + d * 29, byy, bx + d * 22, byy + 14); close()
            }, Brush.radialGradient(listOf(extraC.shade(0.3f), extraC.shade(-0.25f)), center = Offset(bx + d * 10, byy - 5), radius = 26f))
            drawRoundRect(extraC.shade(-0.1f), Offset(bx - 5, byy - 7), Size(10f, 14f), androidx.compose.ui.geometry.CornerRadius(4f))
            drawLine(Color.White.copy(alpha = 0.35f), Offset(bx - 18, byy - 8), Offset(bx - 8, byy - 4), 2f)
        }
        14 -> { // A crown of flowers round the top of the head.
            val main = if (extraC.red + extraC.green + extraC.blue < 0.4f) Color(0xFFF2C230) else extraC
            val petals = listOf(main, Color(0xFFF7F3EA), Color(0xFFF29BB8))
            val n = 7
            for (i in 0 until n) {
                val ang = Math.toRadians(200.0 + i * 140.0 / (n - 1))
                val px = cx + (rx + 2) * cos(ang).toFloat(); val py = cy - 14 + (ry - 6) * sin(ang).toFloat()
                // Leaves between.
                drawOval(Color(0xFF3F8A3A), Offset(px + 3, py - 3), Size(10f, 5f))
                val pc = petals[i % petals.size]
                for (k in 0 until 5) {
                    val pa = Math.toRadians(k * 72.0 + i * 20.0)
                    drawCircle(pc, 4.4f, Offset(px + 4.6f * cos(pa).toFloat(), py + 4.6f * sin(pa).toFloat()))
                }
                drawCircle(Color(0xFFF39800), 2.6f, Offset(px, py))
            }
        }
        15 -> { // A sweatband round the forehead, with a stripe.
            val bandTop = path {
                moveTo(cx - rx - 2, cy - 30); quadraticBezierTo(cx, cy - 46, cx + rx + 2, cy - 30); lineTo(cx + rx + 2, cy - 18)
                quadraticBezierTo(cx, cy - 34, cx - rx - 2, cy - 18); close()
            }
            clipPath(path { addOval(androidx.compose.ui.geometry.Rect(cx - rx - 2, cy - ry - 2, cx + rx + 2, cy + ry + 2)) }) {
                drawPath(bandTop, Brush.verticalGradient(listOf(extraC.shade(0.2f), extraC.shade(-0.3f)), startY = cy - 40, endY = cy - 18))
                drawPath(path { moveTo(cx - rx - 2, cy - 24); quadraticBezierTo(cx, cy - 40, cx + rx + 2, cy - 24) }, Color.White.copy(alpha = 0.8f), style = Stroke(2.5f))
            }
        }
        16 -> { // A wizard's hat with a floppy tip and stars.
            drawOval(Brush.verticalGradient(listOf(extraC.shade(0.1f), extraC.shade(-0.45f)), startY = top - 2, endY = top + 14), Offset(cx - rx - 18, top - 2), Size(2 * rx + 36, 16f))
            val cone = path {
                moveTo(cx - 32, top + 4); quadraticBezierTo(cx - 14, top - 20, cx + 4, top - 30)
                quadraticBezierTo(cx + 20, top - 36, cx + 34, top - 24); quadraticBezierTo(cx + 18, top - 20, cx + 30, top + 4); close()
            }
            drawPath(cone, Brush.linearGradient(listOf(extraC.shade(0.25f), extraC.shade(-0.35f)), start = Offset(cx - 30, top - 30), end = Offset(cx + 30, top + 4)))
            drawRect(Color(0xFFF2C230), Offset(cx - 31, top - 3), Size(61f, 5f))
            for ((sx, syy, sr) in listOf(Triple(cx - 10, top - 10, 4f), Triple(cx + 12, top - 16, 3f), Triple(cx + 2, top + -24, 2.4f))) {
                drawPath(path {
                    for (i in 0 until 10) {
                        val r = if (i % 2 == 0) sr else sr * 0.42f
                        val ang = Math.toRadians(-90.0 + i * 36.0)
                        val px = sx + r * cos(ang).toFloat(); val py = syy + r * sin(ang).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }, Color(0xFFF2C230))
            }
        }
        17 -> { // Bunny ears on a band.
            for (d in listOf(-1f, 1f)) {
                val bx = cx + d * 20; val base = top + 6
                withTransform({ rotate(d * 13f, pivot = Offset(bx, base)) }) {
                    drawOval(Brush.verticalGradient(listOf(extraC.shade(0.2f), extraC.shade(-0.2f)), startY = base - 44, endY = base), Offset(bx - 10, base - 44), Size(20f, 50f))
                    drawOval(Color(0xFFF29BB8).copy(alpha = 0.85f), Offset(bx - 5, base - 36), Size(10f, 34f))
                }
            }
            drawPath(path { moveTo(cx - rx + 2, cy - 22); quadraticBezierTo(cx - rx + 6, top - 4, cx, top - 4); quadraticBezierTo(cx + rx - 6, top - 4, cx + rx - 2, cy - 22) },
                extraC.shade(-0.1f), style = Stroke(6f, cap = StrokeCap.Round))
        }
        // ---- earned by playing (AvatarUnlocks) ----
        18 -> { // A halo, glowing, floating over its head.
            softOval(Color(0xFFFFE28A).copy(alpha = 0.55f), Offset(cx, top - 14), 44f, 16f)
            drawOval(Color(0xFFF2C230), Offset(cx - 30, top - 22), Size(60f, 16f), style = Stroke(5f))
            drawOval(Color(0xFFFFF3C4), Offset(cx - 30, top - 22), Size(60f, 16f), style = Stroke(1.5f))
        }
        19 -> { // A retro visor across the eyes, sunset to sea, with scan lines.
            val vx = cx + fx * 0.8f
            val visor = path {
                moveTo(vx - rx - 4, ey - 9); quadraticBezierTo(vx, ey - 15, vx + rx + 4, ey - 9); lineTo(vx + rx + 2, ey + 8)
                quadraticBezierTo(vx, ey + 14, vx - rx - 2, ey + 8); close()
            }
            drawPath(visor, Brush.horizontalGradient(listOf(Color(0xFFFF3FA4), Color(0xFFB04FFF), Color(0xFF29D3F2)), startX = vx - rx, endX = vx + rx))
            clipPath(visor) {
                var y = ey - 14
                while (y < ey + 14) { drawLine(Color.Black.copy(alpha = 0.18f), Offset(vx - rx - 6, y), Offset(vx + rx + 6, y), 1.2f); y += 3.2f }
            }
            drawPath(path { moveTo(vx - rx + 6, ey - 6); quadraticBezierTo(vx - 10, ey - 10, vx + 8, ey - 8) }, Color.White.copy(alpha = 0.55f), style = Stroke(2.2f, cap = StrokeCap.Round))
            drawPath(visor, Color(0xFF1D1D22), style = Stroke(2.5f))
        }
        20 -> { // A Santa hat, flopping over, with white fur and a bobble.
            val red = Color(0xFFD12A2A)
            drawPath(path {
                moveTo(cx - rx - 4, top + 16); quadraticBezierTo(cx - 30, top - 36, cx + 16, top - 30)
                quadraticBezierTo(cx + 56, top - 20, cx + 66, top + 18); lineTo(cx + 44, top + 14); lineTo(cx + rx + 4, top + 16); close()
            }, Brush.verticalGradient(listOf(red.shade(0.2f), red.shade(-0.35f)), startY = top - 34, endY = top + 18))
            val fur = Color(0xFFF4F1EC)
            drawRoundRect(fur, Offset(cx - rx - 8, top + 8), Size(2 * rx + 16, 16f), androidx.compose.ui.geometry.CornerRadius(8f))
            for (i in 0 until 9) drawCircle(fur, 4f, Offset(cx - rx - 4 + i * (2 * rx + 8) / 8, top + 9 + (i % 2) * 2))
            drawCircle(fur, 10f, Offset(cx + 66, top + 22))
            softOval(Color.Black.copy(alpha = 0.12f), Offset(cx + 2, top + 20), rx, 4f)
        }
    }
    // From the store: a buddy at your shoulder, and an effect around you.
    if (a.buddy != 0 && !headOnly) buddy(a.buddy, bg, pose.breath)
    if (a.effect in 1..5) effect(a.effect, cx, top, pose.breath)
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

/** An outfit over the shirt (already clipped to it); [sy]: the top of the shoulders. */
private fun DrawScope.outfit(kind: Int, shirt: Color, sy: Float) {
    when (kind) {
        1 -> { // Striped tee.
            var y = sy + 12f
            while (y < 214f) { drawRect(Color.White.copy(alpha = 0.5f), Offset(0f, y), Size(200f, 5f)); y += 12f }
        }
        2 -> { // Hoodie: the hood round the neck, its strings and the pocket.
            drawPath(path { moveTo(56f, sy - 2); quadraticBezierTo(100f, sy + 36, 144f, sy - 2) }, shirt.shade(0.18f), style = Stroke(16f, cap = StrokeCap.Round))
            drawPath(path { moveTo(62f, sy + 4); quadraticBezierTo(100f, sy + 34, 138f, sy + 4) }, shirt.shade(-0.35f), style = Stroke(2f))
            for (x in listOf(92f, 108f)) {
                drawLine(Color(0xFFF1EEE6), Offset(x, sy + 16f), Offset(x - 1f, sy + 34f), 2.4f, cap = StrokeCap.Round)
                drawCircle(Color(0xFFD9D5CB), 2.6f, Offset(x - 1f, sy + 35f))
            }
            drawRoundRect(shirt.shade(-0.3f), Offset(70f, sy + 46f), Size(60f, 20f), androidx.compose.ui.geometry.CornerRadius(6f), style = Stroke(2f))
        }
        3 -> { // Jersey: a white V collar, a stripe on each sleeve, and a 7.
            drawPath(path { moveTo(78f, sy); lineTo(100f, sy + 20f); lineTo(122f, sy) }, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
            for (x in listOf(40f, 160f)) drawLine(Color.White.copy(alpha = 0.85f), Offset(x - 10f, sy + 14f), Offset(x + 10f, sy + 22f), 4f)
            drawPath(path { moveTo(128f, sy + 14f); lineTo(146f, sy + 14f); lineTo(135f, sy + 40f) }, Color.White, style = Stroke(6f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        4 -> { // Overalls: a denim bib on straps, with gold buttons.
            val denim = Color(0xFF3B5B8C)
            drawRoundRect(Brush.verticalGradient(listOf(denim.shade(0.15f), denim.shade(-0.35f)), startY = sy + 10f, endY = 214f), Offset(68f, sy + 12f), Size(64f, 80f), androidx.compose.ui.geometry.CornerRadius(5f))
            drawLine(denim, Offset(74f, sy + 14f), Offset(66f, sy - 4f), 10f)
            drawLine(denim, Offset(126f, sy + 14f), Offset(134f, sy - 4f), 10f)
            drawCircle(Color(0xFFF2C230), 3.6f, Offset(75f, sy + 18f)); drawCircle(Color(0xFFF2C230), 3.6f, Offset(125f, sy + 18f))
            drawRoundRect(Color(0xFFE8C77A).copy(alpha = 0.7f), Offset(84f, sy + 26f), Size(32f, 16f), androidx.compose.ui.geometry.CornerRadius(3f),
                style = Stroke(1.4f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f, 3f))))
        }
        5 -> { // Varsity jacket: cream sleeves, snaps down the front, a letter on the chest.
            val cream = Color(0xFFF1E9D8)
            drawRect(cream, Offset(0f, sy), Size(54f, 80f)); drawRect(cream, Offset(146f, sy), Size(54f, 80f))
            drawLine(cream.shade(-0.2f), Offset(54f, sy), Offset(54f, 214f), 2f); drawLine(cream.shade(-0.2f), Offset(146f, sy), Offset(146f, 214f), 2f)
            for (k in 0 until 4) drawCircle(Color(0xFFDCD3C0), 2.2f, Offset(100f, sy + 16f + k * 10f))
            drawPath(path { moveTo(60f, sy + 12f); lineTo(65f, sy + 28f); lineTo(70f, sy + 17f); lineTo(75f, sy + 28f); lineTo(80f, sy + 12f) }, cream,
                style = Stroke(5f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        6 -> { // Tux: black jacket, white front, a red bow tie.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2A2A31), Color(0xFF0C0C10)), startY = sy, endY = 214f), Offset(0f, sy - 4f), Size(200f, 80f))
            drawPath(path { moveTo(80f, sy); lineTo(100f, sy + 62f); lineTo(120f, sy); close() }, Color(0xFFF7F6F2))
            drawPath(path { moveTo(80f, sy); lineTo(100f, sy + 62f); lineTo(90f, sy + 62f); lineTo(70f, sy + 6f); close() }, Color(0xFF3A3A44))
            drawPath(path { moveTo(120f, sy); lineTo(100f, sy + 62f); lineTo(110f, sy + 62f); lineTo(130f, sy + 6f); close() }, Color(0xFF3A3A44))
            val bt = Color(0xFFC0262C)
            drawPath(path { moveTo(100f, sy + 12f); lineTo(88f, sy + 5f); lineTo(88f, sy + 19f); close() }, bt)
            drawPath(path { moveTo(100f, sy + 12f); lineTo(112f, sy + 5f); lineTo(112f, sy + 19f); close() }, bt)
            drawCircle(bt.shade(-0.2f), 3.2f, Offset(100f, sy + 12f))
        }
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
fun AvatarBody(avatar: Avatar, height: Dp, modifier: Modifier = Modifier, background: Color = lightsAccent(), pose: AvatarPose = AvatarPose(), panel: Boolean = true, build: AvatarBuild = AvatarBuild()) {
    // (Without the [panel]: just standing there.)
    Canvas(modifier.sizeIn(maxWidth = height / 2, maxHeight = height).aspectRatio(0.5f)) { drawBody(avatar, background, pose, panel, build) }
}

/** Its proportions: its [head]'s size, how [wide] it is, and how long its [torso] and [legs] are (1: as it always was). */
data class AvatarBuild(val head: Float = 1f, val wide: Float = 1f, val torso: Float = 1f, val legs: Float = 1f)

/** Draws it in a 200 × 400 space, scaled to fit. */
private fun DrawScope.drawBody(a: Avatar, bg: Color, pose: AvatarPose, onPanel: Boolean = true, build: AvatarBuild = AvatarBuild()) {
    val s = size.height / 400f
    withTransform({ scale(s, s, pivot = Offset.Zero) }) {
        // The panel behind: arched at the top, darker towards the floor.
        val panel = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(
                androidx.compose.ui.geometry.Rect(10f, 22f, 190f, 394f),
                topLeft = androidx.compose.ui.geometry.CornerRadius(90f), topRight = androidx.compose.ui.geometry.CornerRadius(90f),
                bottomLeft = androidx.compose.ui.geometry.CornerRadius(18f), bottomRight = androidx.compose.ui.geometry.CornerRadius(18f),
            ))
        }
        if (onPanel) clipPath(panel) {
            // (The backdrop at twice the size, so one of it fills the tall panel without a seam.)
            withTransform({ scale(2f, 2f, pivot = Offset(100f, 0f)) }) { backdrop(a.backdrop, bg) }
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)), startY = 260f, endY = 394f), Offset(0f, 260f), Size(200f, 140f))
        }
        softOval(Color.Black.copy(alpha = 0.45f), Offset(100f, 386f), 62f, 9f)
        val shirt = Color(Avatars.SHIRTS[a.shirt])
        val sk = Color(Avatars.SKIN[a.skin])
        val tux = a.outfit == 6
        val top = if (tux) (if (onPanel) Color(0xFF1C1C22) else Color(0xFF34343E)) else shirt
        val sleeve = when (a.outfit) { 5 -> Color(0xFFF1E9D8); 6 -> if (onPanel) Color(0xFF1C1C22) else Color(0xFF34343E); else -> shirt }
        // (On its own, against the dark: a tux a little less black, so it doesn't vanish.)
        val pants = when (a.outfit) { 6 -> if (onPanel) Color(0xFF15151A) else Color(0xFF3A3A46); 4 -> Color(0xFF3B5B8C); else -> Color(0xFF34405E) }
        val shoes = if (tux) (if (onPanel) Color(0xFF111114) else Color(0xFF4A4A56)) else Color(0xFFF4F1EA)
        // Its proportions: its hips and shoulders move with its legs and torso, and all of it still fits its height.
        val hips = 93f * (1f - build.legs)
        val neck = 292f + hips - 112.6f * build.torso
        val crown = neck - 1.1f * build.head * 141f
        val fit = minOf(1f, 361.5f / (386f - crown))
        withTransform({ scale(fit, fit, pivot = Offset(100f, 386f)) }) {
        withTransform({ translate(0f, pose.bob) }) {
            // Legs and trainers.
            val legs = Brush.verticalGradient(listOf(pants.shade(0.15f), pants.shade(-0.4f)), startY = 290f + hips, endY = 370f)
            val wd = build.wide
            for (d in listOf(-1f, 1f)) drawLine(legs, Offset(100f + d * 12f * wd, 292f + hips), Offset(100f + d * 13f * wd, 364f), 22f * wd, cap = StrokeCap.Round)
            for (x in listOf(100f - 16f * wd, 100f + 16f * wd)) {
                drawOval(Brush.verticalGradient(listOf(shoes, shoes.shade(-0.15f)), startY = 368f, endY = 386f), Offset(x - 17f, 367f), Size(34f, 18f))
                drawRoundRect(if (tux) (if (onPanel) Color(0xFF2A2A30) else Color(0xFF5A5A66)) else Color(0xFFC9C3B8), Offset(x - 17f, 380f), Size(34f, 5f), androidx.compose.ui.geometry.CornerRadius(2.5f))
                if (!tux) drawLine(bg.shade(0.15f), Offset(x - 12f, 375f), Offset(x - 2f, 375f), 2.5f)
            }
            // The body, in its shirt (or outfit).
            withTransform({ translate(0f, hips); scale(build.wide, build.torso, pivot = Offset(100f, 292f)) }) {
            val torso = path {
                moveTo(54f, 200f); quadraticBezierTo(56f, 181f, 84f, 178f); lineTo(116f, 178f); quadraticBezierTo(144f, 181f, 146f, 200f)
                lineTo(150f, 292f); quadraticBezierTo(100f, 305f, 50f, 292f); close()
            }
            drawPath(torso, Brush.verticalGradient(listOf(top.shade(0.2f), top.shade(-0.45f)), startY = 178f, endY = 300f))
            clipPath(torso) { bodyOutfit(a.outfit, shirt) }
            drawPath(path { moveTo(66f, 181f); quadraticBezierTo(100f, 204f, 134f, 181f) }, top.shade(-0.45f).copy(alpha = 0.6f), style = Stroke(4f))
            // Arms, hanging, a little forward with each breath; hands.
            val arm = Brush.verticalGradient(listOf(sleeve.shade(0.15f), sleeve.shade(-0.4f)), startY = 185f, endY = 285f)
            val b = pose.breath * 2f
            // (Shrugging, both come up with the hands out; waving, the one on the right goes up beside its head.)
            val shrug = pose.shrug.coerceIn(0f, 1f); val wave = pose.wave.coerceIn(0f, 1f)
            fun mix(p: Float, q: Float, k: Float) = p + (q - p) * k
            for (d in listOf(-1f, 1f)) {
                val up = if (d > 0f) wave else 0f
                // From the shoulder, by the elbow, to the hand (from the middle, for either side).
                val sx = 38f; val sy = 190f - 5f * shrug - 2f * up
                val ex = mix(mix(56f, 66f, shrug), 86f, up); val ey = mix(mix(234f, 266f, shrug), 214f, up)
                val hx = mix(mix(52f, 80f, shrug), 86f + 8f * pose.swing + 120f * (build.head - build.wide).coerceAtLeast(0f), up); val hy = mix(mix(276f - b, 226f, shrug), 142f + 3f * kotlin.math.abs(pose.swing), up)
                drawPath(path { moveTo(100f + d * sx, sy); quadraticBezierTo(100f + d * ex, ey, 100f + d * hx, hy) }, arm, style = Stroke(20f, cap = StrokeCap.Round))
                if (a.outfit == 3) (1f - maxOf(up, shrug) * 2f).let { if (it > 0f) drawLine(Color.White.copy(alpha = 0.85f * it), Offset(100f + d * 49f - 10f, 214f), Offset(100f + d * 49f + 10f, 214f), 4f) }
                // The hand, just past the cuff.
                val dx = hx - ex; val dy = hy - ey; val l = kotlin.math.hypot(dx, dy).coerceAtLeast(1f); val on = 4f + 4f * maxOf(up, shrug)
                val hand = Offset(100f + d * (hx + dx / l * on), hy + dy / l * on)
                // (Round, however wide or tall it is.)
                withTransform({ scale(1f / build.wide, 1f / build.torso, pivot = hand) }) {
                    drawCircle(Brush.radialGradient(listOf(sk.shade(0.15f), sk.shade(-0.15f)), center = hand - Offset(3f, 4f), radius = 14f), 9.5f, hand)
                }
            }
            }
        }
        // The head (and neck), as in the portrait, a little larger.
        withTransform({ translate(0f, neck - 150f); scale(1.1f * build.head, 1.1f * build.head, pivot = Offset(100f, 150f)) }) { portrait(a, bg, pose, headOnly = true) }
        // A tux's bow tie, over the collar.
        if (tux) withTransform({ translate(0f, pose.bob + hips); scale(build.wide, build.torso, pivot = Offset(100f, 292f)) }) {
            val bt = Color(0xFFC0262C)
            drawPath(path { moveTo(100f, 191f); lineTo(87f, 184f); lineTo(87f, 198f); close() }, bt)
            drawPath(path { moveTo(100f, 191f); lineTo(113f, 184f); lineTo(113f, 198f); close() }, bt)
            drawCircle(bt.shade(-0.2f), 3.5f, Offset(100f, 191f))
        }
        }
        // Its buddy at its feet.
        if (a.buddy != 0) withTransform({ scale(1.5f, 1.5f, pivot = Offset(160f, 386f)) }) { buddyAt(a.buddy, bg, 160f, 362f - pose.breath * 2f) }
    }
}

/** An outfit on the whole body (already clipped to it). */
private fun DrawScope.bodyOutfit(kind: Int, shirt: Color) {
    when (kind) {
        1 -> { var y = 188f; while (y < 300f) { drawRect(Color.White.copy(alpha = 0.5f), Offset(0f, y), Size(200f, 5f)); y += 12f } }
        2 -> {
            drawPath(path { moveTo(64f, 180f); quadraticBezierTo(100f, 216f, 136f, 180f) }, shirt.shade(0.18f), style = Stroke(14f, cap = StrokeCap.Round))
            for (x in listOf(94f, 106f)) { drawLine(Color(0xFFF1EEE6), Offset(x, 198f), Offset(x - 1f, 228f), 2.4f, cap = StrokeCap.Round); drawCircle(Color(0xFFD9D5CB), 2.6f, Offset(x - 1f, 229f)) }
            drawRoundRect(shirt.shade(-0.3f), Offset(72f, 250f), Size(56f, 22f), androidx.compose.ui.geometry.CornerRadius(7f), style = Stroke(2f))
        }
        3 -> {
            drawPath(path { moveTo(80f, 178f); lineTo(100f, 200f); lineTo(120f, 178f) }, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
            drawPath(path { moveTo(86f, 216f); lineTo(114f, 216f); lineTo(98f, 258f) }, Color.White, style = Stroke(8f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        4 -> {
            val denim = Color(0xFF3B5B8C)
            drawRoundRect(Brush.verticalGradient(listOf(denim.shade(0.15f), denim.shade(-0.3f)), startY = 206f, endY = 300f), Offset(70f, 206f), Size(60f, 100f), androidx.compose.ui.geometry.CornerRadius(5f))
            drawLine(denim, Offset(75f, 208f), Offset(66f, 180f), 9f); drawLine(denim, Offset(125f, 208f), Offset(134f, 180f), 9f)
            drawCircle(Color(0xFFF2C230), 3.6f, Offset(75f, 212f)); drawCircle(Color(0xFFF2C230), 3.6f, Offset(125f, 212f))
            drawRoundRect(Color(0xFFE8C77A).copy(alpha = 0.7f), Offset(86f, 224f), Size(28f, 18f), androidx.compose.ui.geometry.CornerRadius(3f),
                style = Stroke(1.4f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f, 3f))))
        }
        5 -> {
            val cream = Color(0xFFF1E9D8)
            for (k in 0 until 5) drawCircle(Color(0xFFDCD3C0), 2.4f, Offset(100f, 200f + k * 18f))
            drawPath(path { moveTo(64f, 206f); lineTo(69f, 224f); lineTo(74f, 212f); lineTo(79f, 224f); lineTo(84f, 206f) }, cream,
                style = Stroke(5f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawRect(cream.shade(-0.1f), Offset(0f, 286f), Size(200f, 20f))
        }
        6 -> {
            drawPath(path { moveTo(84f, 178f); lineTo(100f, 252f); lineTo(116f, 178f); close() }, Color(0xFFF7F6F2))
            drawPath(path { moveTo(84f, 178f); lineTo(100f, 252f); lineTo(92f, 256f); lineTo(70f, 184f); close() }, Color(0xFF34343E))
            drawPath(path { moveTo(116f, 178f); lineTo(100f, 252f); lineTo(108f, 256f); lineTo(130f, 184f); close() }, Color(0xFF34343E))
            for (k in 0 until 2) drawCircle(Color(0xFF0C0C10), 2.4f, Offset(100f, 226f + k * 14f))
        }
    }
}
