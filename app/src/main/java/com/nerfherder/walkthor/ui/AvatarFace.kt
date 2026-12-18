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
import androidx.compose.runtime.Composable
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
 * Your avatar as a head-and-shoulders portrait in a circle on [background] (your stick light
 * colour unless told otherwise), drawn from its parts. With [ring], a thin white ring around it.
 */
@Composable
fun AvatarFace(avatar: Avatar, size: Dp, modifier: Modifier = Modifier, background: Color = frontAccent(), ring: Boolean = false) {
    // (With a ring: the ring inside the same size, so it's never squeezed out of round.)
    // (Squeezed for room, it shrinks as a circle, never out of round.)
    val round = modifier.sizeIn(maxWidth = size, maxHeight = size).aspectRatio(1f)
    if (!ring) Canvas(round) { drawAvatar(avatar, background) }
    else Box(round.border((size.value / 60f).coerceIn(1f, 3f).dp, Color.White.copy(alpha = 0.75f), CircleShape).padding((size.value / 28f).coerceIn(1.5f, 6f).dp)) {
        Canvas(Modifier.fillMaxSize()) { drawAvatar(avatar, background) }
    }
}

/** A colour lighter (p > 0) or darker (p < 0). */
private fun Color.shade(p: Float): Color {
    fun f(v: Float) = if (p < 0) v * (1 + p) else v + (1 - v) * p
    return Color(f(red).coerceIn(0f, 1f), f(green).coerceIn(0f, 1f), f(blue).coerceIn(0f, 1f), alpha)
}

private inline fun path(block: Path.() -> Unit) = Path().apply(block)

/** Draws it in a 200 × 200 space, scaled to fit. */
private fun DrawScope.drawAvatar(a: Avatar, bg: Color) {
    val s = size.minDimension / 200f
    withTransform({ scale(s, s, pivot = Offset.Zero) }) {
        val circle = path { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, 200f, 200f)) }
        clipPath(circle) { portrait(a, bg) }
    }
}

private fun DrawScope.portrait(a: Avatar, bg: Color) {
    val sk = Color(Avatars.SKIN[a.skin])
    val skDark = sk.shade(-0.18f)
    val skLight = sk.shade(0.12f)
    val hair = Color(Avatars.HAIR_COLORS[a.hairColor])
    val hairDark = hair.shade(-0.25f)
    val shirt = Color(Avatars.SHIRTS[a.shirt])
    val extraC = Color(Avatars.EXTRA_COLORS[a.extraColor])
    val ink = Color(0xFF2A1D17)
    val cx = 100f
    val cy = 96f
    val (rx, ry) = when (a.shape) { 1 -> 55f to 58f; 2 -> 47f to 66f; 3 -> 53f to 60f; else -> 50f to 62f }
    val top = cy - ry
    val hairBrush = Brush.verticalGradient(listOf(hair.shade(0.15f), hairDark), startY = top - 20f, endY = cy + ry + 40f)

    // Background: your colour, deepening towards the edge.
    drawRect(Brush.radialGradient(listOf(bg, bg.shade(-0.55f)), center = Offset(100f, 70f), radius = 150f), size = Size(200f, 200f))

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
    drawPath(path { moveTo(18f, 210f); quadraticBezierTo(22f, 160f, 70f, 150f); lineTo(130f, 150f); quadraticBezierTo(178f, 160f, 182f, 210f); close() },
        Brush.verticalGradient(listOf(shirt.shade(0.1f), shirt.shade(-0.35f)), startY = 150f, endY = 210f))
    drawPath(path { moveTo(84f, cy + ry - 14); lineTo(84f, 152f); quadraticBezierTo(100f, 162f, 116f, 152f); lineTo(116f, cy + ry - 14); close() }, skDark)

    // Ears.
    drawOval(sk, Offset(cx - rx + 2 - 9, cy + 6 - 13), Size(18f, 26f))
    drawOval(sk, Offset(cx + rx - 2 - 9, cy + 6 - 13), Size(18f, 26f))

    // Head.
    val skinBrush = Brush.radialGradient(listOf(skLight, sk, skDark), center = Offset(cx - 8, cy - 14), radius = ry * 1.25f)
    if (a.shape == 3) drawPath(path {
        moveTo(cx - rx, cy - ry + 18); quadraticBezierTo(cx - rx, cy - ry, cx, cy - ry); quadraticBezierTo(cx + rx, cy - ry, cx + rx, cy - ry + 18)
        lineTo(cx + rx - 2, cy + ry - 28); quadraticBezierTo(cx + rx - 8, cy + ry, cx, cy + ry); quadraticBezierTo(cx - rx + 8, cy + ry, cx - rx + 2, cy + ry - 28); close()
    }, skinBrush)
    else drawOval(skinBrush, Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))

    // Cheeks, freckles.
    val blush = Color(0x33E07070)
    drawOval(blush, Offset(cx - 26 - 10, cy + 18 - 6), Size(20f, 12f))
    drawOval(blush, Offset(cx + 26 - 10, cy + 18 - 6), Size(20f, 12f))
    if (a.freckles) listOf(-30f to 10f, -24f to 14f, -34f to 16f, 24f to 10f, 30f to 14f, 34f to 9f).forEach { (x, y) ->
        drawCircle(sk.shade(-0.4f), 1.3f, Offset(cx + x, cy + y))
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
    val ey = cy + 2
    val ex = 21f
    val eyeC = Color(Avatars.EYE_COLORS[a.eyeColor])
    for (d in listOf(-1f, 1f)) {
        val x = cx + d * ex
        if (a.eyes == 2) {
            drawPath(path { moveTo(x - 9, ey + 2); quadraticBezierTo(x, ey - 7, x + 9, ey + 2) }, ink, style = Stroke(3.2f, cap = StrokeCap.Round))
        } else {
            val h = when (a.eyes) { 1 -> 5f; 3 -> 9f; else -> 7.5f }
            drawOval(Color(0xFFFBF8F4), Offset(x - 10, ey - h), Size(20f, h * 2))
            drawCircle(eyeC, h - 0.5f, Offset(x, ey))
            drawCircle(Color(0xFF120C0A), (h - 0.5f) * 0.5f, Offset(x, ey))
            drawCircle(Color.White, 1.8f, Offset(x + 2.4f, ey - 2.4f))
            drawPath(path { moveTo(x - 11, ey - h + 1); quadraticBezierTo(x, ey - h - 5, x + 11, ey - h + 1) }, ink, style = Stroke(2.6f, cap = StrokeCap.Round))
        }
    }

    // Brows.
    val by = ey - 17
    for (d in listOf(-1f, 1f)) {
        val x = cx + d * ex
        val w = if (a.brows == 1) 4.8f else 2.8f
        val arch = when (a.brows) { 2 -> -6f; 3 -> 1.5f; else -> -2.5f }
        drawPath(path { moveTo(x - d * 11, by + 3); quadraticBezierTo(x - d * 2, by + arch, x + d * 11, by + 1) }, hairDark, style = Stroke(w, cap = StrokeCap.Round))
    }

    // Nose, and a soft shadow under it.
    val noseC = sk.shade(-0.3f)
    when (a.nose) {
        1 -> drawPath(path { moveTo(cx - 2, cy + 4); quadraticBezierTo(cx - 6, cy + 20, cx - 5, cy + 22); quadraticBezierTo(cx, cy + 26, cx + 5, cy + 22) }, noseC, style = Stroke(2.2f, cap = StrokeCap.Round))
        2 -> drawOval(sk.shade(-0.12f), Offset(cx - 7, cy + 15), Size(14f, 10f))
        3 -> drawCircle(sk.shade(-0.1f), 4.5f, Offset(cx, cy + 20))
        else -> drawPath(path { moveTo(cx - 4, cy + 20); quadraticBezierTo(cx, cy + 24, cx + 4, cy + 20) }, noseC, style = Stroke(2.2f, cap = StrokeCap.Round))
    }
    drawOval(sk.shade(-0.25f).copy(alpha = 0.35f), Offset(cx - 8, cy + 27 - 2.4f), Size(16f, 4.8f))

    // Mouth.
    val my = cy + 36
    val lip = Color(0xFF8A3A3A)
    when (a.mouth) {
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
        else -> drawPath(path { moveTo(cx - 12, my); quadraticBezierTo(cx, my + 9, cx + 12, my) }, lip, style = Stroke(3f, cap = StrokeCap.Round))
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
    }
}
