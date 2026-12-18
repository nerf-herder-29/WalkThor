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
 * [bob] up (negative) or down.
 */
data class AvatarPose(val turn: Float = 0f, val blink: Float = 0f, val breath: Float = 0f, val smile: Float = 0f, val bob: Float = 0f, val tilt: Float = 0f)

/**
 * Your avatar as a head-and-shoulders portrait in a circle on [background] (your stick light
 * colour unless told otherwise), drawn from its parts with soft light from the upper left. With
 * [ring], a thin white ring around it.
 */
@Composable
fun AvatarFace(avatar: Avatar, size: Dp, modifier: Modifier = Modifier, background: Color = frontAccent(), ring: Boolean = false, pose: AvatarPose = AvatarPose()) {
    // (With a ring: the ring inside the same size, so it's never squeezed out of round.)
    // (Squeezed for room, it shrinks as a circle, never out of round.)
    val round = modifier.sizeIn(maxWidth = size, maxHeight = size).aspectRatio(1f)
    if (!ring) Canvas(round) { drawAvatar(avatar, background, pose) }
    else Box(round.border((size.value / 60f).coerceIn(1f, 3f).dp, Color.White.copy(alpha = 0.75f), CircleShape).padding((size.value / 28f).coerceIn(1.5f, 6f).dp)) {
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

private fun DrawScope.portrait(a: Avatar, bg: Color, pose: AvatarPose) {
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
    val cy = 96f - pose.breath * 1.5f + pose.bob + tilt * 2f
    val fx = turn * 9f
    /** How far the face's features move up (looking up) or down. */
    val fy = tilt * 6f
    val (rx0, ry) = when (a.shape) { 1 -> 55f to 58f; 2 -> 47f to 66f; 3 -> 53f to 60f; else -> 50f to 62f }
    val rx = rx0 * (1f - kotlin.math.abs(turn) * 0.05f)
    val top = cy - ry
    val hairBrush = Brush.verticalGradient(listOf(hair.shade(0.15f), hairDark), startY = top - 20f, endY = cy + ry + 40f)

    // Background: your colour, deepening towards the edge.
    drawRect(Brush.radialGradient(listOf(bg.shade(0.15f), bg, bg.shade(-0.6f)), center = Offset(80f, 60f), radius = 170f), size = Size(200f, 200f))
    // The head's soft shadow on the background, down and to the right.
    softOval(Color.Black.copy(alpha = 0.3f), Offset(cx + 12, cy + 30), rx + 14, ry + 8)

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
    drawPath(path { moveTo(14f, 214f); quadraticBezierTo(20f, sy + 8, 70f, sy); lineTo(130f, sy); quadraticBezierTo(180f, sy + 8, 186f, 214f); close() },
        Brush.verticalGradient(listOf(shirt.shade(0.2f), shirt.shade(-0.5f)), startY = sy, endY = 214f))
    drawPath(path { moveTo(64f, sy + 2); quadraticBezierTo(100f, sy + 22, 136f, sy + 2) }, shirt.shade(-0.45f).copy(alpha = 0.6f), style = Stroke(5f))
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

    // Eyes.
    val ey = cy + 2 + fy
    val ex = 21f
    val eyeC = Color(Avatars.EYE_COLORS[a.eyeColor])
    for (d in listOf(-1f, 1f)) {
        val x = cx + fx + d * ex * (1f - kotlin.math.abs(turn) * 0.12f)
        val open = 1f - pose.blink.coerceIn(0f, 1f)
        if (a.eyes == 2 || open < 0.16f) {
            // Happy eyes, or shut for a blink.
            if (a.eyes == 2) drawPath(path { moveTo(x - 9, ey + 2); quadraticBezierTo(x, ey - 7, x + 9, ey + 2) }, ink, style = Stroke(3.2f, cap = StrokeCap.Round))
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
        drawPath(path { moveTo(x - d * 11, by + 3); quadraticBezierTo(x - d * 2, by + arch, x + d * 11, by + 1) }, hairDark, style = Stroke(w, cap = StrokeCap.Round))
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
    val mouthShape = if (smile > 0.6f) 1 else a.mouth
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
    }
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
) {
    val motion by Frontend.topMotion.collectAsState()
    if (!motion) { AvatarFace(avatar, size, modifier, ring = ring, pose = AvatarPose(turn = rest)); return }
    val life = rememberInfiniteTransition(label = "avatar")
    val breath by life.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val swayTurn by life.animateFloat(-0.5f, 0.5f, infiniteRepeatable(tween(2250, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    // (On its stand it nods a little too, slower than it turns.)
    val swayTilt by life.animateFloat(-0.35f, 0.35f, infiniteRepeatable(tween(3300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "nod")
    val blink = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2_600, 6_000))
            blink.animateTo(1f, tween(70)); blink.animateTo(0f, tween(90))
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
    AvatarFace(
        avatar, size, modifier, ring = ring,
        pose = AvatarPose(
            turn = if (sway) swayTurn else turn.value, tilt = if (sway) swayTilt else tilt.value, blink = blink.value, breath = breath,
            smile = smile.value, bob = bob.value,
        ),
    )
}
