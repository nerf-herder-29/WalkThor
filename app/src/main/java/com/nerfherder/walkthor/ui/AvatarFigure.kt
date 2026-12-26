package com.nerfherder.walkthor.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import com.nerfherder.walkthor.data.Avatar
import com.nerfherder.walkthor.data.Avatars
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// Your avatar as a glossy little figure, finished like the discs and covers beside it: each part
// catches the light from the upper left, with a crisp bright edge round the other side. One drawing
// for all of it: head to toe on the top screen and in the builder, head and shoulders in a circle.
//
// It's drawn with x = 0 down its middle and its soles at y = 400; its hair comes up to about 62.

private inline fun path(block: Path.() -> Unit) = Path().apply(block)
private fun Path.quad(x1: Float, y1: Float, x2: Float, y2: Float) = quadraticBezierTo(x1, y1, x2, y2)
private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k

/** A colour lighter (p > 0) or darker (p < 0). */
private fun Color.lit(p: Float): Color {
    fun f(v: Float) = (if (p < 0) v * (1 + p) else v + (1 - v) * p).coerceIn(0f, 1f)
    return Color(f(red), f(green), f(blue), alpha)
}

/** How a part takes the light: how bright where it's hit, how it falls away, and how dark at the edge. */
private class Finish3(val hot: Float, val at: Float, val warm: Float, val mid: Float, val cool: Float, val edge: Float)
private val CLOTH = Finish3(0.52f, 0.16f, 0.16f, 0.52f, -0.24f, -0.78f)
private val SKIN = Finish3(0.55f, 0.18f, 0.22f, 0.52f, -0.04f, -0.46f)
private val HAIR = Finish3(0.42f, 0.2f, 0.06f, 0.55f, -0.22f, -0.68f)
private val WHITE = Finish3(0.9f, 0.2f, 0.4f, 0.6f, -0.1f, -0.42f)

private fun glossOf(c: Color, r: Rect, f: Finish3, cx: Float = 0.34f, cy: Float = 0.18f) = Brush.radialGradient(
    0f to c.lit(f.hot), f.at to c.lit(f.warm), f.mid to c.lit(f.cool), 1f to c.lit(f.edge),
    center = Offset(r.left + r.width * cx, r.top + r.height * cy), radius = ((r.width + r.height) * 0.5f).coerceAtLeast(1f),
)

private fun DrawScope.part(p: Path, c: Color, f: Finish3 = CLOTH) = drawPath(p, glossOf(c, p.getBounds(), f))
private fun DrawScope.ball(c: Color, r: Float, at: Offset, f: Finish3 = SKIN) = drawCircle(glossOf(c, Rect(at, r), f), r, at)
private fun DrawScope.oval(c: Color, at: Offset, rx: Float, ry: Float, f: Finish3) =
    drawOval(glossOf(c, Rect(at.x - rx, at.y - ry, at.x + rx, at.y + ry), f), Offset(at.x - rx, at.y - ry), Size(rx * 2, ry * 2))
private fun DrawScope.line(c: Color, w: Float, p: Path) = drawPath(p, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
private fun DrawScope.shine(a: Float, w: Float, p: Path) = line(Color.White.copy(alpha = a), w, p)

private val GOLD = Color(0xFFF2C230)
private val INK = Color(0xFF1B1310)
private val FUR = Color(0xFFF4F1EC)

/** A sleeve: tapering from the shoulder, by the elbow, to the wrist. */
private fun sleeve(a: Offset, b: Offset, c: Offset, from: Float, to: Float): Path {
    val n = 16
    val left = ArrayList<Offset>(n + 1); val right = ArrayList<Offset>(n + 1)
    for (i in 0..n) {
        val t = i / n.toFloat(); val u = 1 - t
        val x = u * u * a.x + 2 * u * t * b.x + t * t * c.x; val y = u * u * a.y + 2 * u * t * b.y + t * t * c.y
        val dx = 2 * u * (b.x - a.x) + 2 * t * (c.x - b.x); val dy = 2 * u * (b.y - a.y) + 2 * t * (c.y - b.y)
        val l = hypot(dx, dy).coerceAtLeast(0.01f); val w = mix(from, to, t) / 2
        left += Offset(x - dy / l * w, y + dx / l * w); right += Offset(x + dy / l * w, y - dx / l * w)
    }
    return path {
        moveTo(left[0].x, left[0].y); left.drop(1).forEach { lineTo(it.x, it.y) }
        right.asReversed().forEach { lineTo(it.x, it.y) }; close()
        addOval(Rect(a, from / 2))
    }
}

/** A face's outline: half its width and height, and how [square] it is (0: an oval). */
private class HeadShape(val w: Float, val h: Float, val square: Float) {
    val outline = path {
        val c = 0.56f + 0.34f * square
        moveTo(-w, 0f); cubicTo(-w, h * c, -w * c, h, 0f, h); cubicTo(w * c, h, w, h * c, w, 0f)
        cubicTo(w, -h * c, w * c, -h, 0f, -h); cubicTo(-w * c, -h, -w, -h * c, -w, 0f); close()
    }
}
private val HEADS = listOf(HeadShape(53f, 55f, 0f), HeadShape(57f, 53f, 0.14f), HeadShape(49f, 60f, 0.04f), HeadShape(54f, 54f, 0.62f))

/** Hats that sit down over the hair: it's hidden above their brim. */
private val HATS = setOf(4, 5, 9, 12, 20)
/** The ones that stand up tall. */
internal val TALL_EXTRAS = setOf(8, 16, 17)

/**
 * The figure. [legs]: from the waist down too. The bright edge round it is its own outline, moved
 * over a little and taken away from itself (so it follows whatever it's wearing).
 */
internal fun DrawScope.figure(a: Avatar, bg: Color, pose: AvatarPose, legs: Boolean, edge: Boolean = true) {
    // (Worked out once, then used for the figure and for its edge.)
    val picture = android.graphics.Picture()
    val on = androidx.compose.ui.graphics.Canvas(picture.beginRecording(WIDE, HIGH))
    draw(this, layoutDirection, on, Size(WIDE.toFloat(), HIGH.toFloat())) { withTransform({ translate(MID, OVER) }) { parts(a, bg, pose, legs) } }
    picture.endRecording()
    val c = drawContext.canvas
    withTransform({ translate(-MID, -OVER) }) {
        val all = Rect(0f, 0f, WIDE.toFloat(), HIGH.toFloat())
        c.nativeCanvas.drawPicture(picture)
        // (Not in the header: too small for it to be anything but a smudge.)
        if (!edge) return@withTransform
        c.saveLayer(all, Paint().apply { alpha = 0.78f; colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcIn) })
        c.nativeCanvas.drawPicture(picture)
        c.saveLayer(all, Paint().apply { blendMode = BlendMode.DstOut })
        c.save(); c.translate(-1.5f, 1.8f); c.nativeCanvas.drawPicture(picture); c.restore()
        c.restore()
        c.restore()
    }
}
private const val WIDE = 520; private const val HIGH = 520
private const val MID = 260f; private const val OVER = 90f

private fun DrawScope.parts(a: Avatar, bg: Color, pose: AvatarPose, legs: Boolean) = withTransform({ translate(0f, pose.bob) }) {
    val sk = Color(Avatars.SKIN[a.skin])
    val hair = Color(Avatars.HAIR_COLORS[a.hairColor])
    val shirt = Color(Avatars.SHIRTS[a.shirt])
    val extra = Color(Avatars.EXTRA_COLORS[a.extraColor])
    val tux = a.outfit == 6
    val denim = Color(0xFF3B5B8C); val cream = Color(0xFFF1E9D8); val black = Color(0xFF2A2A32)
    val top = if (tux) black else shirt
    val sleeveC = when (a.outfit) { 5 -> cream; 6 -> black; else -> shirt }
    val pants = when (a.outfit) { 6 -> Color(0xFF26262E); 4 -> denim; else -> Color(0xFF3A4568) }
    val shoes = if (tux) Color(0xFF34343E) else Color(0xFFE9E6DF)
    val b = pose.breath.coerceIn(0f, 1f)
    val shrug = pose.shrug.coerceIn(0f, 1f); val wave = pose.wave.coerceIn(0f, 1f)

    // ---- legs and trainers ----
    if (legs) for (d in listOf(-1f, 1f)) {
        part(path {
            moveTo(d * 2, 294f); lineTo(d * 39, 292f); cubicTo(d * 41, 334f, d * 39, 360f, d * 36, 380f); quad(d * 19, 388f, d * 7, 380f)
            cubicTo(d * 6, 350f, d * 5, 330f, d * 2, 314f); close()
        }, pants)
        part(path {
            moveTo(d * 5, 400f); cubicTo(d * 2, 381f, d * 12, 368f, d * 25, 368f); cubicTo(d * 43, 369f, d * 52, 384f, d * 50, 400f); quad(d * 26, 404f, d * 5, 400f); close()
        }, shoes, if (tux) CLOTH else WHITE)
        if (!tux) {
            drawPath(path { moveTo(d * 4.4f, 394f); quad(d * 26, 398f, d * 50.4f, 394f); lineTo(d * 50, 401f); quad(d * 26, 405f, d * 5, 401f); close() }, Color(0xFF8F8C84))
            for (k in 0..1) drawLine(Color(0xFF9A968C), Offset(d * (16f - k), 371f + k * 6), Offset(d * (33f + k), 371f + k * 6), 2.4f, cap = StrokeCap.Round)
        }
    }

    // ---- the hood, behind ----
    if (a.outfit == 2) oval(shirt.lit(-0.35f), Offset(0f, 197f), 50f, 19f, CLOTH)

    // ---- long hair, down its back ----
    val s = HEADS[a.shape]
    if (a.hair == 2) part(path {
        val k = s.w / 56f
        moveTo(-60f * k, 150f); cubicTo(-70f * k, 90f, 70f * k, 90f, 60f * k, 150f); lineTo(64f * k, 226f); quad(0f, 240f, -64f * k, 226f); close()
    }, hair.lit(-0.4f), HAIR)

    // ---- arms and hands ----
    val lift = -b * 1.4f
    for (d in listOf(-1f, 1f)) {
        val up = if (d > 0f) wave else 0f
        val from = Offset(d * 46f, 216f + lift - 5f * shrug)
        val by = Offset(d * mix(mix(72f, 88f, shrug), 97f, up), mix(mix(255f, 268f, shrug), 250f, up) + lift)
        val at = Offset(d * mix(mix(59f, 97f, shrug), 90f + 8f * pose.swing, up), mix(mix(294f, 238f, shrug), 190f + 3f * abs(pose.swing), up) + lift)
        val dx = at.x - by.x; val dy = at.y - by.y; val l = hypot(dx, dy).coerceAtLeast(1f)
        val hand = Offset(at.x + dx / l * 7f, at.y + dy / l * 7f)
        ball(sk, 14.5f, hand)
        val raised = maxOf(up, shrug)
        ball(sk, 6.6f, hand + Offset(-d * mix(11f, 12.5f, raised), mix(-1f, 3f, raised)))
        val arm = sleeve(from, by, at, 34f, 25f)
        part(arm, sleeveC)
        if (a.outfit == 1) clipPath(arm) { var y = 212f; while (y < 306f) { drawRect(Color.White.copy(alpha = 0.55f), Offset(-140f, y), Size(280f, 6f)); y += 15f } }
        if (a.outfit == 3) clipPath(arm) { val m = Offset(mix(from.x, by.x, 0.62f), mix(from.y, by.y, 0.55f)); drawLine(Color.White.copy(alpha = 0.9f), m + Offset(-26f, 0f), m + Offset(26f, 0f), 6f) }
        if (d < 0f && shrug < 0.3f) shine(0.22f, 4.5f, path { moveTo(mix(from.x, by.x, 0.35f) - 8f, from.y + 4f); quad(mix(from.x, by.x, 0.8f) - 8f, mix(from.y, by.y, 0.6f), mix(from.x, by.x, 0.86f) - 6f, mix(from.y, by.y, 0.8f)) })
    }

    // ---- the body, in its shirt or outfit ----
    val y0 = 190f + lift
    val torso = path {
        moveTo(-18f, y0); cubicTo(-48f, y0 + 1, -58f, y0 + 15, -56f, y0 + 38); cubicTo(-54f, y0 + 68, -54f, 285f, -50f, 305f)
        quad(0f, 319f, 50f, 305f); cubicTo(54f, 285f, 54f, y0 + 68, 56f, y0 + 38); cubicTo(58f, y0 + 15, 48f, y0 + 1, 18f, y0); close()
    }
    part(torso, top)
    clipPath(torso) { wears(a.outfit, shirt, y0, denim, cream) }
    if (a.outfit !in listOf(4, 5, 6)) shine(0.24f, 6f, path { moveTo(-41f, y0 + 24); quad(-46f, y0 + 46, -44f, y0 + 68) })
    if (tux) {
        val red = Color(0xFFC0262C)
        for (d in listOf(-1f, 1f)) part(path { moveTo(0f, y0 + 15); lineTo(d * 15, y0 + 6); quad(d * 19, y0 + 15, d * 15, y0 + 24); close() }, red)
        ball(red, 4.4f, Offset(0f, y0 + 15), CLOTH)
    }
    // A gold star on the chest.
    if (a.extra == 11) part(star(Offset(27f, y0 + 40), 13f), GOLD)
    // A scarf, round the neck, one end hanging.
    if (a.extra == 7) {
        part(path { moveTo(20f, y0 + 18); lineTo(25f, y0 + 62); lineTo(43f, y0 + 58); lineTo(38f, y0 + 14); close() }, extra.lit(-0.2f))
        part(path { moveTo(-47f, y0 - 1); quad(0f, y0 + 26, 47f, y0 - 1); lineTo(52f, y0 + 14); quad(0f, y0 + 46, -52f, y0 + 14); close() }, extra)
        drawPath(path { moveTo(-44f, y0 + 9); quad(0f, y0 + 36, 44f, y0 + 9) }, Color.White.copy(alpha = 0.4f), style = Stroke(2.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
    }

    // ---- the head ----
    val tired = 1f - pose.energy.coerceIn(0f, 1f); val sleep = pose.sleep.coerceIn(0f, 1f)
    val turn = pose.turn.coerceIn(-1f, 1f); val tilt = pose.tilt.coerceIn(-1f, 1f)
    val hy = 194f - s.h - b * 1.8f + tired * 4f + sleep * 5f + tilt * 2f + shrug * 2f
    withTransform({ translate(turn * 4f, hy) }) { head(a, s, bg, pose, sk, hair, extra) }
}

/** What's on the body (already clipped to it). [y]: the top of its shoulders. */
private fun DrawScope.wears(kind: Int, shirt: Color, y: Float, denim: Color, cream: Color) {
    val dark = shirt.lit(-0.7f).copy(alpha = 0.6f)
    when (kind) {
        1 -> { var k = y + 14; while (k < 320f) { drawRect(Color.White.copy(alpha = 0.55f), Offset(-70f, k), Size(140f, 6f)); k += 15f } }
        2 -> {
            drawPath(path { moveTo(-60f, 294f); quad(0f, 309f, 60f, 294f); lineTo(60f, 330f); lineTo(-60f, 330f); close() }, dark)
            drawPath(path { moveTo(-26f, y + 69); lineTo(26f, y + 69); lineTo(34f, y + 97); quad(0f, y + 104, -34f, y + 97); close() }, dark)
            part(path { moveTo(-44f, y + 6); quad(0f, y + 44, 44f, y + 6); quad(0f, y + 25, -44f, y + 6); close() }, shirt.lit(0.06f))
            for (d in listOf(-1f, 1f)) drawLine(Color(0xFFEEF3F4), Offset(d * 9, y + 25), Offset(d * 10, y + 48 + d), 3.6f, cap = StrokeCap.Round)
        }
        3 -> {
            line(Color.White, 7f, path { moveTo(-24f, y); lineTo(0f, y + 30); lineTo(24f, y) })
            line(Color.White, 10f, path { moveTo(-16f, y + 48); lineTo(16f, y + 48); lineTo(-3f, y + 92) })
            drawRect(Color.White.copy(alpha = 0.85f), Offset(-70f, 296f), Size(140f, 5f))
        }
        4 -> {
            for (d in listOf(-1f, 1f)) drawLine(denim.lit(0.08f), Offset(d * 27, y + 40), Offset(d * 37, y - 4), 12f)
            part(path { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-35f, y + 34, 35f, 330f), CornerRadius(7f))); addRect(Rect(-70f, 280f, 70f, 330f)) }, denim)
            for (d in listOf(-1f, 1f)) ball(GOLD, 4.6f, Offset(d * 26, y + 42), CLOTH)
            drawPath(path { moveTo(-17f, y + 58); lineTo(17f, y + 58); lineTo(17f, y + 76); quad(0f, y + 86, -17f, y + 76); close() }, Color(0xFFE8C77A).copy(alpha = 0.8f), style = Stroke(1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3.4f))))
        }
        5 -> {
            for (k in 0 until 5) ball(Color(0xFFDCD3C0), 3f, Offset(0f, y + 26 + k * 17), WHITE)
            drawLine(shirt.lit(-0.6f).copy(alpha = 0.7f), Offset(0f, y + 14), Offset(0f, 330f), 1.6f)
            line(cream, 6f, path { moveTo(-42f, y + 38); lineTo(-36f, y + 57); lineTo(-30f, y + 44); lineTo(-24f, y + 57); lineTo(-18f, y + 38) })
            drawPath(path { moveTo(-60f, 294f); quad(0f, 309f, 60f, 294f); lineTo(60f, 330f); lineTo(-60f, 330f); close() }, cream.lit(-0.12f))
        }
        6 -> {
            drawPath(path { moveTo(-21f, y); lineTo(0f, y + 86); lineTo(21f, y); close() }, Color(0xFFF7F6F2))
            for (d in listOf(-1f, 1f)) part(path { moveTo(d * 20, y - 2); lineTo(0f, y + 86); lineTo(d * 9, y + 92); lineTo(d * 42, y + 26); lineTo(d * 30, y - 2); close() }, Color(0xFF474752))
            for (k in 0..1) drawCircle(Color(0xFF15151A), 2.8f, Offset(0f, y + 40 + k * 16))
        }
        else -> {
            drawPath(path { moveTo(-60f, 296f); quad(0f, 311f, 60f, 296f); lineTo(60f, 330f); lineTo(-60f, 330f); close() }, dark.copy(alpha = 0.45f))
            line(shirt.lit(-0.5f).copy(alpha = 0.7f), 5f, path { moveTo(-24f, y + 1); quad(0f, y + 20, 24f, y + 1) })
        }
    }
}

private fun star(at: Offset, r: Float) = path {
    for (i in 0 until 10) {
        val q = if (i % 2 == 0) r else r * 0.43f
        val g = Math.toRadians(-90.0 + i * 36.0)
        val x = at.x + q * cos(g).toFloat(); val y = at.y + q * sin(g).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** The head, its middle at (0, 0). */
private fun DrawScope.head(a: Avatar, s: HeadShape, bg: Color, pose: AvatarPose, sk: Color, hair: Color, extra: Color) {
    val w = s.w; val h = s.h
    // Hair and hats are drawn for a head 56 by 59, and stretched to this one.
    val kx = w / 56f; val ky = h / 59f
    fun DrawScope.fitted(block: DrawScope.() -> Unit) = withTransform({ scale(kx, ky, pivot = Offset.Zero) }) { block() }
    val covered = a.extra in HATS

    // Its shadow on the shoulders, hair hanging behind, ears.
    drawOval(Color.Black.copy(alpha = 0.3f), Offset(-w * 0.62f, h * 0.84f), Size(w * 1.24f, h * 0.3f))
    if (a.hair == 2) fitted {
        for (d in listOf(-1f, 1f)) part(path {
            moveTo(d * 40f, -44f); cubicTo(d * 66f, -30f, d * 67f, 24f, d * 66f, 56f); cubicTo(d * 66f, 80f, d * 58f, 98f, d * 44f, 104f)
            cubicTo(d * 46f, 86f, d * 40f, 66f, d * 34f, 44f); close()
        }, hair.lit(-0.08f), HAIR)
    }
    if (a.hair == 3 && !covered) fitted { ball(hair, 21f, Offset(0f, -90f), HAIR) }
    if (a.hair == 4 && !covered) fitted {
        for (i in 0..10) { val g = Math.toRadians(172.0 + i * 19.6); ball(hair, 18f, Offset(54f * cos(g).toFloat(), -18f + 52f * sin(g).toFloat()), HAIR) }
    }
    if (a.hair != 2 && a.extra != 3) for (d in listOf(-1f, 1f)) { ball(sk, 9.5f, Offset(d * (w - 0.5f), 9f)); drawCircle(sk.lit(-0.4f).copy(alpha = 0.45f), 4.4f, Offset(d * (w + 1.5f), 9.5f)) }
    part(s.outline, sk, SKIN)

    face(a, s, pose, sk, hair)

    // ---- hair ----
    val over: DrawScope.() -> Unit = { fitted { hairFront(a.hair, hair) } }
    if (covered) clipRect(-200f, -h * 0.62f, 200f, 200f) { over() } else over()
    if (!covered && a.hair in listOf(0, 1, 2, 3, 6)) fitted { shine(0.22f, 6.5f, path { moveTo(-33f, -57f); quad(-8f, -75f, 22f, -67f) }) }
    if (a.hair == 7 && !covered) fitted { shine(0.4f, 7f, path { moveTo(-30f, -38f); quad(-14f, -50f, 6f, -50f) }) }

    extras(a.extra, extra, s, bg, pose)
}

private fun DrawScope.hairFront(kind: Int, c: Color) {
    when (kind) {
        0 -> part(path {
            moveTo(-59f, 3f); cubicTo(-65f, -57f, -40f, -83f, 0f, -83f); cubicTo(40f, -83f, 65f, -57f, 59f, 3f)
            cubicTo(55f, -10f, 53f, -24f, 47f, -33f); cubicTo(30f, -41f, 10f, -37f, -6f, -36f); cubicTo(-26f, -35f, -42f, -34f, -47f, -28f); cubicTo(-52f, -18f, -55f, -8f, -59f, 3f); close()
        }, c, HAIR)
        1 -> part(path {
            moveTo(-60f, 11f); cubicTo(-65f, -55f, -38f, -85f, 4f, -83f); cubicTo(44f, -85f, 62f, -49f, 59f, 9f)
            cubicTo(54f, -3f, 52f, -15f, 47f, -23f); cubicTo(18f, -17f, -14f, -23f, -30f, -39f); cubicTo(-34f, -19f, -52f, -13f, -60f, 11f); close()
        }, c, HAIR)
        2 -> part(path {
            moveTo(-62f, 24f); cubicTo(-68f, -57f, -40f, -83f, 0f, -83f); cubicTo(40f, -83f, 68f, -57f, 62f, 24f)
            cubicTo(57f, 2f, 55f, -18f, 47f, -30f); cubicTo(30f, -32f, 10f, -46f, 4f, -58f); cubicTo(-4f, -40f, -34f, -34f, -48f, -28f); cubicTo(-54f, -16f, -57f, 4f, -62f, 24f); close()
        }, c, HAIR)
        3 -> part(path {
            moveTo(-58f, -2f); cubicTo(-63f, -56f, -40f, -80f, 0f, -80f); cubicTo(40f, -80f, 63f, -56f, 58f, -2f)
            cubicTo(54f, -22f, 42f, -42f, 0f, -43f); cubicTo(-42f, -42f, -54f, -22f, -58f, -2f); close()
        }, c, HAIR)
        4 -> { for (i in 0..5) ball(c, 14.5f, Offset(-42f + i * 16.8f, -46f - (i % 2) * 8f), HAIR); for (d in listOf(-1f, 1f)) ball(c, 12f, Offset(d * 53f, -22f), HAIR) }
        5 -> drawPath(path {
            moveTo(-56f, -8f); cubicTo(-60f, -48f, -34f, -63f, 0f, -63f); cubicTo(34f, -63f, 60f, -48f, 56f, -8f)
            cubicTo(50f, -26f, 36f, -37f, 0f, -37f); cubicTo(-36f, -37f, -50f, -26f, -56f, -8f); close()
        }, glossOf(c, Rect(-56f, -63f, 56f, -8f), HAIR), alpha = 0.82f)
        6 -> {
            val spikes = path {
                moveTo(-58f, 2f); lineTo(-66f, -32f); lineTo(-55f, -38f); lineTo(-62f, -66f); lineTo(-40f, -64f); lineTo(-34f, -92f); lineTo(-13f, -76f); lineTo(4f, -101f); lineTo(18f, -78f)
                lineTo(38f, -91f); lineTo(42f, -64f); lineTo(63f, -65f); lineTo(55f, -38f); lineTo(66f, -31f); lineTo(58f, 2f); quad(54f, -18f, 45f, -30f)
                lineTo(31f, -20f); lineTo(19f, -34f); lineTo(5f, -19f); lineTo(-9f, -34f); lineTo(-24f, -21f); lineTo(-37f, -33f); quad(-52f, -20f, -58f, 2f); close()
            }
            val g = glossOf(c, spikes.getBounds(), HAIR)
            drawPath(spikes, g); drawPath(spikes, g, style = Stroke(5f, join = StrokeJoin.Round))
        }
    }
}

/** Eyes, brows, nose, mouth and beard. Turning, they slide across; looking up or down, they move too. */
private fun DrawScope.face(a: Avatar, s: HeadShape, pose: AvatarPose, sk: Color, hair: Color) {
    val w = s.w; val h = s.h
    val turn = pose.turn.coerceIn(-1f, 1f); val tilt = pose.tilt.coerceIn(-1f, 1f)
    val smile = pose.smile.coerceIn(0f, 1f); val sleep = pose.sleep.coerceIn(0f, 1f)
    val tired = 1f - pose.energy.coerceIn(0f, 1f)
    val worry = ((0.5f - pose.energy) * 2f).coerceIn(0f, 1f)
    val fx = turn * 10f; val fy = tilt * 5f
    val gap = w * 0.39f; val ey = h * 0.17f + fy
    val lip = Color(0xFF8D4238)

    // Cheeks, and freckles.
    for (d in listOf(-1f, 1f)) drawOval(Color(0xFFEE7F6C).copy(alpha = 0.2f + 0.14f * smile), Offset(fx + d * (gap + 11f) - 9f, ey + h * 0.27f - 5.5f), Size(18f, 11f))
    if (a.freckles) for (d in listOf(-1f, 1f)) for ((x, y) in listOf(0f to 0f, 7f to 3f, 3f to 7f, 12f to 0f, -5f to 5f)) drawCircle(sk.lit(-0.42f).copy(alpha = 0.6f), 1.5f, Offset(fx + d * (gap - 2f + x), ey + h * 0.21f + y))

    // Eyes.
    val iris = Color(Avatars.EYE_COLORS[a.eyeColor]).lit(0.26f)
    val open = (1f - pose.blink.coerceIn(0f, 1f)) * (1f - tired * 0.5f) * (1f - sleep)
    for (d in listOf(-1f, 1f)) {
        val x = fx + d * gap * (1f - abs(turn) * 0.1f)
        if (worry > 0f) drawOval(sk.lit(-0.5f).copy(alpha = worry * 0.35f), Offset(x - 9f, ey + 7f), Size(18f, 6f))
        if (a.eyes == 2 && sleep < 0.8f) line(INK, 3.8f, path { moveTo(x - 8.5f, ey + 3.5f); quad(x, ey - 8f, x + 8.5f, ey + 3.5f) })
        else if (open < 0.2f) line(INK, 3.4f, path { moveTo(x - 8f, ey); quad(x, ey + 7f, x + 8f, ey) })
        else {
            val rx = when (a.eyes) { 3 -> 7.8f; 1 -> 7f; else -> 6.6f }
            val ry = when (a.eyes) { 3 -> 10.4f; 1 -> 5.6f; else -> 8.7f } * open
            val eye = path { addOval(Rect(x - rx, ey - ry, x + rx, ey + ry)) }
            drawPath(eye, INK)
            clipPath(eye) {
                val ix = x + turn * 1.6f; val iy = ey + tilt * 1.8f + 0.5f
                drawOval(iris, Offset(ix - rx * 0.73f, iy - 6.3f), Size(rx * 1.46f, 12.6f))
                drawOval(Color(0xFF120C0A), Offset(ix - rx * 0.44f, iy - 4f), Size(rx * 0.88f, 8f))
                drawCircle(Color.White, 2.5f, Offset(ix + 2.2f, iy - 3.6f))
            }
            // (A heavy lid: narrow eyes, or getting sleepy.)
            if (a.eyes == 1 || open < 0.75f) line(INK, 3f, path { moveTo(x - rx - 1.6f, ey - ry + 1.4f); quad(x, ey - ry - 1f, x + rx + 1.6f, ey - ry + 1.4f) })
        }
        // Brow.
        val by = ey - 17.5f - smile * 2f + sleep * 2f - (if (a.eyes == 3) 2f else 0f)
        val thick = when (a.brows) { 0 -> 2.8f; 1 -> 5f; else -> 3.8f }
        val arch = when (a.brows) { 2 -> -9f; 3 -> 0.5f; else -> -4.5f }
        val peak = if (a.brows == 2) d * 3f else 0f
        line(hair.lit(-0.25f), thick, path { moveTo(x - d * 9f, by + 1.5f - worry * 5f); quad(x + peak, by + arch - worry, x + d * 9.5f, by + 1f + worry * 3f) })
    }

    // Nose.
    val nx = fx * 1.25f; val ny = ey + h * 0.2f
    when (a.nose) {
        1 -> { drawPath(path { moveTo(nx - 2.4f, ny - 13f); quad(nx - 6f, ny + 1f, nx - 5f, ny + 3f); quad(nx, ny + 7f, nx + 5f, ny + 3f); quad(nx + 5f, ny, nx + 2.4f, ny - 13f); close() }, sk.lit(-0.2f)); drawOval(sk.lit(0.35f).copy(alpha = 0.7f), Offset(nx - 2.6f, ny - 3f), Size(3.6f, 4f)) }
        2 -> ball(sk.lit(-0.12f), 7.6f, Offset(nx, ny + 0.5f))
        3 -> { oval(sk.lit(-0.16f), Offset(nx, ny), 5f, 4.2f, SKIN); for (d in listOf(-1f, 1f)) drawCircle(sk.lit(-0.5f), 0.9f, Offset(nx + d * 2f, ny + 2.2f)) }
        else -> drawOval(sk.lit(-0.22f), Offset(nx - 4.2f, ny - 3f), Size(8.4f, 6f))
    }

    // Beard, under the mouth.
    val mx = fx; val my = ey + h * 0.385f
    val beard = path {
        moveTo(-w - 2f, h * 0.02f); cubicTo(-w * 0.86f, h * 0.3f, mx - w * 0.6f, ny + 8f, mx - w * 0.36f, ny + 8f); quad(mx, ny + 3f, mx + w * 0.36f, ny + 8f)
        cubicTo(mx + w * 0.6f, ny + 8f, w * 0.86f, h * 0.3f, w + 2f, h * 0.02f); lineTo(w + 4f, h + 6f); lineTo(-w - 4f, h + 6f); close()
    }
    val stache = path { moveTo(mx - 18f, my - 1f); cubicTo(mx - 12f, my - 10f, mx - 4f, my - 9f, mx, my - 6f); cubicTo(mx + 4f, my - 9f, mx + 12f, my - 10f, mx + 18f, my - 1f); quad(mx, my - 1f, mx - 18f, my - 1f); close() }
    when (a.beard) {
        1 -> clipPath(s.outline) { drawPath(beard, hair.copy(alpha = 0.26f)) }
        2 -> part(stache, hair, HAIR)
        3 -> clipPath(s.outline) { part(beard, hair, HAIR) }
        4 -> { clipPath(s.outline) { oval(hair, Offset(mx, my + 13f), 15f, 14f, HAIR) }; part(stache, hair, HAIR) }
    }

    // Mouth.
    val shape = when {
        smile > 0.6f -> 4
        sleep > 0.8f && (a.mouth == 1 || a.mouth == 4) -> 0
        pose.energy < 0.2f && smile < 0.3f -> 2
        pose.energy < 0.45f && (a.mouth == 1 || a.mouth == 4) -> 0
        else -> a.mouth
    }
    if (a.beard == 3 || a.beard == 4) drawOval(sk.lit(-0.08f), Offset(mx - 15f, my - 4f), Size(30f, if (shape == 4 || shape == 1) 19f else 13f))
    when (shape) {
        1 -> {
            val m = path { moveTo(mx - 14f, my - 1f); quad(mx, my + 2f, mx + 14f, my - 1f); quad(mx + 11f, my + 10f, mx, my + 10f); quad(mx - 11f, my + 10f, mx - 14f, my - 1f); close() }
            drawPath(m, Color.White); line(lip, 2.4f, m)
        }
        2 -> line(lip, 3.4f, path { moveTo(mx - 8f, my + 3f); lineTo(mx + 8f, my + 3f) })
        3 -> line(lip, 3.4f, path { moveTo(mx - 9f, my + 4f); quad(mx + 3f, my + 7f, mx + 11f, my - 1.5f) })
        4 -> {
            val m = path { moveTo(mx - 14f, my - 1f); quad(mx, my + 2f, mx + 14f, my - 1f); quad(mx + 11f, my + 14f, mx, my + 14f); quad(mx - 11f, my + 14f, mx - 14f, my - 1f); close() }
            drawPath(m, Color(0xFF6F2A2D)); clipPath(m) { drawOval(Color(0xFFE0746F), Offset(mx - 8f, my + 7f), Size(16f, 11f)) }
        }
        else -> line(lip, 3.4f, path { moveTo(mx - 10f, my + 1f); quad(mx, my + 9f, mx + 10f, my) })
    }
}

private fun DrawScope.extras(kind: Int, c: Color, s: HeadShape, bg: Color, pose: AvatarPose) {
    val w = s.w; val h = s.h; val kx = w / 56f; val ky = h / 59f
    val turn = pose.turn.coerceIn(-1f, 1f)
    val fx = turn * 10f; val gap = w * 0.39f; val ey = h * 0.17f + pose.tilt.coerceIn(-1f, 1f) * 5f
    /** The dome of something pulled down over the hair, [high] up, its edge at [low]. */
    fun dome(high: Float, low: Float, bow: Float) = path {
        moveTo(-60f, low); cubicTo(-65f, low - (low - high) * 0.72f, -38f, high, 0f, high); cubicTo(38f, high, 65f, low - (low - high) * 0.72f, 60f, low); quad(0f, low - bow, -60f, low); close()
    }
    when (kind) {
        1, 2, 10 -> { // Glasses, round glasses, shades: over the eyes.
            val rim = if (kind == 10) Color(0xFF17171C) else c
            for (d in listOf(-1f, 1f)) {
                val x = fx + d * gap
                val lens = path { if (kind == 2) addOval(Rect(Offset(x, ey), 14.5f)) else addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(x - 16f, ey - 12f, x + 16f, ey + 11f), CornerRadius(if (kind == 10) 9f else 7f))) }
                if (kind == 10) part(lens, rim) else drawPath(lens, Color.White.copy(alpha = 0.1f))
                drawPath(lens, rim.lit(if (kind == 10) 0f else 0.06f), style = Stroke(3.6f))
                drawLine(Color.White.copy(alpha = if (kind == 10) 0.55f else 0.4f), Offset(x - 9f, ey - 2f), Offset(x - 2f, ey - 8f), 2.4f, cap = StrokeCap.Round)
                drawLine(rim, Offset(x + d * 15f, ey - 3f), Offset(d * w, ey - 5f), 3.4f)
            }
            line(rim, 3.6f, path { moveTo(fx - gap + 14f, ey - 2f); quad(fx, ey - 6f, fx + gap - 14f, ey - 2f) })
        }
        3 -> { // Headphones, with a light on the side in your lights' colour.
            withTransform({ scale(kx, ky, pivot = Offset.Zero) }) {
                val band = path { moveTo(-61f, 1f); cubicTo(-68f, -107f, 68f, -107f, 61f, 1f) }
                line(c.lit(0.04f), 9.5f, band); shine(0.3f, 2.4f, path { moveTo(-50f, -46f); cubicTo(-38f, -76f, -10f, -84f, 14f, -80f) })
            }
            for (d in listOf(-1f, 1f)) part(path { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(d * (w + 6) - 11.5f, -h * 0.2f, d * (w + 6) + 11.5f, -h * 0.2f + 43f), CornerRadius(11.5f))) }, c)
            drawRoundRect(bg.lit(0.3f), Offset(w + 9.5f, -h * 0.2f + 10f), Size(4.4f, 23f), CornerRadius(2.2f))
        }
        7, 11 -> {} // (A scarf, a star: on the body.)
        18 -> { // A halo, floating.
            drawOval(Brush.radialGradient(listOf(Color(0xFFFFE28A).copy(alpha = 0.5f), Color.Transparent), center = Offset(0f, -h - 38f), radius = 46f), Offset(-46f, -h - 58f), Size(92f, 40f))
            drawOval(GOLD, Offset(-33f, -h - 47f), Size(66f, 18f), style = Stroke(6f)); drawOval(Color(0xFFFFF3C4), Offset(-33f, -h - 48f), Size(66f, 18f), style = Stroke(1.8f))
        }
        19 -> { // A retro visor, sunset to sea, with scan lines.
            val vx = fx * 0.6f
            val visor = path { moveTo(vx - w - 3f, ey - 12f); quad(vx, ey - 19f, vx + w + 3f, ey - 12f); lineTo(vx + w + 1f, ey + 10f); quad(vx, ey + 17f, vx - w - 1f, ey + 10f); close() }
            drawPath(visor, Brush.horizontalGradient(listOf(Color(0xFFFF3FA4), Color(0xFFB04FFF), Color(0xFF29D3F2)), startX = vx - w, endX = vx + w))
            clipPath(visor) { var y = ey - 18f; while (y < ey + 18f) { drawLine(Color.Black.copy(alpha = 0.18f), Offset(-90f, y), Offset(90f, y), 1.5f); y += 4f } }
            shine(0.6f, 3f, path { moveTo(vx - w + 9f, ey - 8f); quad(vx - 10f, ey - 14f, vx + 10f, ey - 12f) })
            drawPath(visor, Color(0xFF1D1D22), style = Stroke(3f))
        }
        else -> withTransform({ scale(kx, ky, pivot = Offset.Zero) }) {
            when (kind) {
                4 -> { // Cap.
                    part(dome(-88f, -27f, 16f), c); drawCircle(c.lit(-0.2f), 5f, Offset(0f, -88f))
                    for (d in listOf(-1f, 1f)) line(c.lit(-0.45f).copy(alpha = 0.6f), 1.6f, path { moveTo(0f, -88f); quad(d * 28f, -74f, d * 30f, -34f) })
// Its peak, out over the forehead, with its shadow under it.
                    drawPath(path { moveTo(-52f, -24f); quad(fx, -34f, 52f, -24f); quad(fx, -2f, -52f, -24f); close() }, Color.Black.copy(alpha = 0.28f))
                    val peak = path { moveTo(-53f + fx * 0.5f, -31f); cubicTo(-34f + fx, -44f, 34f + fx, -44f, 53f + fx * 0.5f, -31f); cubicTo(60f + fx, -22f, 40f + fx, -12f, fx, -11f); cubicTo(-40f + fx, -12f, -60f + fx, -22f, -53f + fx * 0.5f, -31f); close() }
                    part(peak, c.lit(-0.3f)); line(c.lit(0.3f).copy(alpha = 0.8f), 2.2f, path { moveTo(-51f + fx * 0.5f, -31f); cubicTo(-34f + fx, -43f, 34f + fx, -43f, 51f + fx * 0.5f, -31f) })
                    ball(Color(0xFFF4F1EC), 10.5f, Offset(fx * 0.8f, -58f), WHITE)
                    shine(0.32f, 6f, path { moveTo(-40f, -56f); quad(-28f, -76f, -6f, -79f) })
                }
                5 -> { // Beanie, with a bobble.
                    ball(c.lit(0.25f), 12f, Offset(0f, -99f), CLOTH); part(dome(-94f, -30f, 10f), c)
                    val cuff = path { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-63f, -48f, 63f, -24f), CornerRadius(12f))) }
                    part(cuff, c.lit(-0.1f)); clipPath(cuff) { for (i in -5..5) drawLine(c.lit(-0.55f).copy(alpha = 0.45f), Offset(i * 11.5f, -48f), Offset(i * 11.5f, -24f), 2f) }
                    shine(0.3f, 6f, path { moveTo(-40f, -60f); quad(-28f, -81f, -6f, -85f) })
                }
                6 -> { // Crown.
                    val crown = path { moveTo(-37f, -64f); lineTo(-43f, -102f); lineTo(-20f, -83f); lineTo(0f, -110f); lineTo(20f, -83f); lineTo(43f, -102f); lineTo(37f, -64f); quad(0f, -56f, -37f, -64f); close() }
                    part(crown, GOLD); drawPath(crown, Color(0xFFB8860B), style = Stroke(1.8f, join = StrokeJoin.Round))
                    for ((x, y) in listOf(-43f to -102f, 0f to -110f, 43f to -102f)) ball(GOLD, 4.6f, Offset(x, y), CLOTH)
                    ball(Color(0xFFD94F8C), 5.4f, Offset(0f, -77f), CLOTH); ball(Color(0xFF3F6FD8), 4f, Offset(-23f, -75f), CLOTH); ball(Color(0xFF1FA34A), 4f, Offset(23f, -75f), CLOTH)
                    shine(0.5f, 3f, path { moveTo(-33f, -72f); lineTo(-36f, -88f) })
                }
                8 -> { // Party hat, a little to one side.
                    val cone = path { moveTo(-28f, -66f); lineTo(8f, -132f); lineTo(34f, -68f); quad(4f, -58f, -28f, -66f); close() }
                    part(cone, c); clipPath(cone) { for (k in 0..2) line(GOLD, 5f, path { moveTo(-40f, -80f - k * 19f); quad(4f, -70f - k * 19f, 44f, -84f - k * 19f) }) }
                    ball(GOLD, 8f, Offset(8f, -134f), CLOTH)
                }
                9 -> { // Night cap, flopping over.
                    part(path { moveTo(-60f, -34f); cubicTo(-60f, -82f, -22f, -104f, 16f, -98f); cubicTo(58f, -92f, 82f, -58f, 82f, -20f); cubicTo(70f, -36f, 64f, -40f, 60f, -34f); close() }, c)
                    part(path { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-64f, -46f, 64f, -26f), CornerRadius(10f))) }, Color(0xFFDADAE4), WHITE); ball(Color(0xFFDADAE4), 11f, Offset(82f, -14f), WHITE)
                    shine(0.3f, 6f, path { moveTo(-42f, -60f); quad(-28f, -84f, 0f, -88f) })
                }
                12 -> { // Bandana, tied at the side, with dots.
                    for ((x, y, g) in listOf(Triple(24f, -8f, -0.3f), Triple(12f, 8f, -0.4f))) part(path { moveTo(58f, -34f); lineTo(58f + x, -34f + 22f + y * 0.6f); lineTo(58f + x - 12f, -34f + 30f + y); close() }, c.lit(g + 0.1f))
                    val cloth = dome(-86f, -26f, 20f)
                    part(cloth, c); clipPath(cloth) { for (row in 0..5) for (col in 0..8) drawCircle(Color.White.copy(alpha = 0.6f), 2.6f, Offset(-60f + col * 16f + (row % 2) * 8f, -80f + row * 12f)) }
                    ball(c.lit(-0.1f), 7.5f, Offset(59f, -33f), CLOTH)
                }
                13 -> { // A bow.
                    for (d in listOf(-1f, 1f)) part(path { moveTo(34f, -68f); lineTo(34f + d * 25f, -86f); quad(34f + d * 34f, -68f, 34f + d * 25f, -50f); close() }, c)
                    ball(c.lit(-0.08f), 7.5f, Offset(34f, -68f), CLOTH)
                }
                14 -> { // Flowers, all the way round.
                    val main = if (c.red + c.green + c.blue < 0.4f) GOLD else c
                    val petals = listOf(main, Color(0xFFF7F3EA), Color(0xFFF29BB8))
                    for (i in 0 until 9) {
                        val g = Math.toRadians(196.0 + i * 18.5); val x = 59f * cos(g).toFloat(); val y = -22f + 46f * sin(g).toFloat()
                        drawOval(Color(0xFF3F8A3A), Offset(x + 3f, y - 4f), Size(13f, 7f))
                        for (k in 0 until 5) { val q = Math.toRadians(k * 72.0 + i * 20.0); ball(petals[i % 3], 5.6f, Offset(x + 6f * cos(q).toFloat(), y + 6f * sin(q).toFloat()), CLOTH) }
                        drawCircle(Color(0xFFF39800), 3.4f, Offset(x, y))
                    }
                }
                15 -> { // A sweatband.
                    val band = path { moveTo(-60f, -36f); quad(0f, -54f, 60f, -36f); lineTo(59f, -20f); quad(0f, -38f, -59f, -20f); close() }
                    part(band, c); line(Color.White.copy(alpha = 0.85f), 3f, path { moveTo(-59f, -28f); quad(0f, -46f, 59f, -28f) })
                }
                16 -> { // A wizard's hat.
                    val cone = path { moveTo(-46f, -56f); cubicTo(-32f, -92f, -16f, -122f, 10f, -136f); cubicTo(26f, -142f, 46f, -134f, 52f, -118f); cubicTo(36f, -124f, 28f, -116f, 32f, -100f); quad(38f, -76f, 46f, -56f); quad(0f, -44f, -46f, -56f); close() }
                    oval(c.lit(-0.12f), Offset(0f, -50f), 82f, 14f, CLOTH); part(cone, c)
                    clipPath(cone) { line(GOLD, 8f, path { moveTo(-60f, -66f); quad(0f, -52f, 60f, -66f) }) }
                    for ((x, y, r) in listOf(Triple(-12f, -84f, 7f), Triple(14f, -98f, 5.4f), Triple(2f, -118f, 4.4f))) drawPath(star(Offset(x, y), r), GOLD)
                }
                17 -> { // Bunny ears, on a band.
                    for (d in listOf(-1f, 1f)) withTransform({ rotate(d * 12f, pivot = Offset(d * 24f, -66f)) }) {
                        oval(c, Offset(d * 24f, -98f), 13f, 37f, CLOTH); drawOval(Color(0xFFF29BB8), Offset(d * 24f - 6f, -122f), Size(12f, 48f))
                    }
                    line(c.lit(-0.1f), 7f, path { moveTo(-60f, -20f); cubicTo(-62f, -98f, 62f, -98f, 60f, -20f) })
                }
                20 -> { // A Santa hat.
                    part(path { moveTo(-60f, -36f); cubicTo(-58f, -84f, -20f, -106f, 20f, -98f); cubicTo(56f, -90f, 78f, -58f, 76f, -26f); cubicTo(66f, -40f, 62f, -40f, 58f, -36f); close() }, Color(0xFFD12A2A))
                    part(path { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-65f, -48f, 65f, -27f), CornerRadius(10.5f))); for (i in 0..9) addOval(Rect(Offset(-60f + i * 13.3f, -47f + (i % 2) * 2f), 6.5f)) }, FUR.lit(-0.06f), WHITE)
                    ball(FUR.lit(-0.06f), 12f, Offset(77f, -18f), WHITE)
                    shine(0.3f, 6f, path { moveTo(-42f, -60f); quad(-28f, -84f, 0f, -88f) })
                }
            }
        }
    }
}

/**
 * A buddy from the store, sitting there: finished as your avatar is. About 40 across, its middle
 * at ([x], [y]) and its feet at [y] + 18.
 */
internal fun DrawScope.buddyAt(kind: Int, bg: Color, x: Float, y: Float) = withTransform({ translate(x, y) }) {
    val eye = Color(0xFF16121A)
    val floor = 18f
    drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), center = Offset(1f, floor), radius = 22f), Offset(-21f, floor - 4f), Size(44f, 8f))
    fun eyes(at: Float, gap: Float, r: Float) { for (d in listOf(-1f, 1f)) { drawOval(eye, Offset(d * gap - r, at - r * 1.25f), Size(r * 2, r * 2.5f)); drawCircle(Color.White, r * 0.42f, Offset(d * gap + r * 0.35f, at - r * 0.5f)) } }
    fun rim(p: Path) = clipPath(p) { drawPath(p, Color.White.copy(alpha = 0.75f), style = Stroke(1.1f)) }
    when (kind) {
        1 -> { // Slime.
            val p = path { moveTo(-21f, 13f); cubicTo(-23f, -8f, -12f, -21f, 0f, -21f); cubicTo(12f, -21f, 23f, -8f, 21f, 13f); quad(20f, floor + 1, 11f, floor); quad(0f, floor + 2, -11f, floor); quad(-20f, floor + 1, -21f, 13f); close() }
            part(p, Color(0xFF4FCB60)); rim(p); shine(0.55f, 3.4f, path { moveTo(-13f, -4f); quad(-11f, -13f, -4f, -15.5f) })
            eyes(1f, 7f, 2.6f); line(eye, 1.5f, path { moveTo(-2.6f, 6f); quad(0f, 8.4f, 2.6f, 6f) })
        }
        2 -> { // Duck.
            val yl = Color(0xFFF5C832); val body = path { moveTo(-19f, 2f); quad(-22f, -4f, -16f, -3f); cubicTo(-6f, 3f, 20f, -4f, 18f, 9f); cubicTo(16f, floor + 1, -14f, floor + 2, -19f, 2f); close() }
            part(body, yl); rim(body); val head = path { addOval(Rect(Offset(5f, -9f), 11.5f)) }; part(head, yl); rim(head)
            part(path { moveTo(12f, -9f); quad(22f, -9f, 23f, -5.5f); quad(18f, -2f, 11f, -3f); close() }, Color(0xFFF08A24))
            line(yl.lit(-0.35f), 1.8f, path { moveTo(-10f, 6f); quad(-2f, 13f, 7f, 6f) })
            drawOval(eye, Offset(6f, -14.6f), Size(4f, 5.2f)); drawCircle(Color.White, 0.9f, Offset(8.8f, -13.2f))
        }
        3 -> { // Cat.
            val o = Color(0xFFEE8B3C)
            line(o.lit(-0.2f), 4.6f, path { moveTo(12f, 14f); cubicTo(24f, 15f, 23f, 3f, 18f, 1f) })
            val body = path { moveTo(-10f, floor); cubicTo(-14f, 4f, -8f, -2f, 0f, -2f); cubicTo(8f, -2f, 14f, 4f, 10f, floor); close() }; part(body, o); rim(body)
            for (d in listOf(-1f, 1f)) { part(path { moveTo(d * 14f, -9f); lineTo(d * 13.5f, -26f); lineTo(d * 2f, -18f); close() }, o); drawPath(path { moveTo(d * 11.5f, -14f); lineTo(d * 11.5f, -21f); lineTo(d * 6.5f, -17.5f); close() }, Color(0xFFF2A3A0)); oval(o.lit(0.3f), Offset(d * 5.4f, floor - 1.5f), 4.6f, 3f, CLOTH) }
            val head = path { addOval(Rect(-15.5f, -21f, 15.5f, 5f)) }; part(head, o); rim(head)
            for (k in -1..1) line(o.lit(-0.4f), 1.6f, path { moveTo(k * 3.6f, -19.5f); lineTo(k * 3f, -15.5f) })
            eyes(-8f, 6.4f, 2.4f); drawPath(path { moveTo(-1.8f, -3.6f); lineTo(1.8f, -3.6f); lineTo(0f, -1.6f); close() }, Color(0xFFD9566E))
            for (d in listOf(-1f, 1f)) for (k in 0..1) drawLine(Color.White.copy(alpha = 0.75f), Offset(d * 7f, -2.4f + k * 2f), Offset(d * 18f, -4f + k * 4.4f), 0.8f)
        }
        4 -> { // Ghost.
            val p = path { moveTo(-15.5f, floor); lineTo(-15.5f, -5f); cubicTo(-15.5f, -29f, 15.5f, -29f, 15.5f, -5f); lineTo(15.5f, floor); quad(10.3f, 11f, 5.2f, floor); quad(0f, 11f, -5.2f, floor); quad(-10.3f, 11f, -15.5f, floor); close() }
            part(p, Color(0xFFDDE0EE), WHITE); rim(p); eyes(-7f, 5.4f, 2.8f); drawOval(eye, Offset(-2.2f, 0f), Size(4.4f, 5f))
            for (d in listOf(-1f, 1f)) drawOval(Color(0xFFF29BB8).copy(alpha = 0.7f), Offset(d * 9.6f - 2.8f, -2.6f), Size(5.6f, 3.4f))
        }
        5 -> { // Robot, its eyes and the light on its aerial in your colour.
            val m = Color(0xFFA4ABB8); val glow = bg.lit(0.3f)
            drawLine(m.lit(-0.3f), Offset(0f, -20f), Offset(0f, -27f), 2f); ball(glow, 3.6f, Offset(0f, -29f), CLOTH)
            fun box(l: Float, t: Float, r: Float, b: Float, k: Float) = path { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(l, t, r, b), CornerRadius(k))) }
            for (d in listOf(-1f, 1f)) { part(box(d * 6f - 4f, 12f, d * 6f + 4f, floor, 2.4f), m.lit(-0.35f)); ball(m.lit(-0.2f), 3.4f, Offset(d * 14.5f, 6f), CLOTH) }
            val body = box(-11.5f, 0f, 11.5f, 14f, 4f); part(body, m); rim(body); val head = box(-16f, -20f, 16f, 1f, 7f); part(head, m); rim(head)
            part(box(-12.5f, -15.5f, 12.5f, -3f, 5f), Color(0xFF1A1D24)); for (d in listOf(-1f, 1f)) drawPath(box(d * 5.6f - 2.6f, -12.6f, d * 5.6f + 2.6f, -6f, 2f), glow)
            for (k in 0..2) drawCircle(m.lit(-0.5f), 1.1f, Offset(-4f + k * 4f, 7f))
        }
        6 -> { // Dragon, little and purple.
            val pu = Color(0xFF7E4FD0)
            line(pu.lit(-0.1f), 5.4f, path { moveTo(9f, 14f); cubicTo(22f, 17f, 25f, 8f, 20f, 3f) }); part(path { moveTo(24.5f, 4f); lineTo(20f, -5f); lineTo(15.5f, 4.5f); close() }, Color(0xFFF2B84B))
            for (d in listOf(-1f, 1f)) part(path { moveTo(d * 7f, 4f); lineTo(d * 23f, -6f); quad(d * 21f, 2f, d * 20f, 6f); quad(d * 15f, 4f, d * 8f, 10f); close() }, pu.lit(-0.25f))
            val body = path { moveTo(-11f, floor); cubicTo(-15f, 4f, -8f, -2f, 0f, -2f); cubicTo(8f, -2f, 15f, 4f, 11f, floor); close() }; part(body, pu); rim(body); oval(Color(0xFFE7D5A6), Offset(0f, 11f), 6.4f, 7f, CLOTH)
            for (d in listOf(-1f, 1f)) { part(path { moveTo(d * 5f, -18f); quad(d * 9f, -28f, d * 14f, -28f); quad(d * 14f, -20f, d * 11f, -14f); close() }, Color(0xFFF2E2B0)); oval(pu.lit(0.15f), Offset(d * 6.4f, floor - 1.4f), 5f, 3f, CLOTH) }
            val head = path { addOval(Rect(-15f, -21f, 15f, 4f)) }; part(head, pu); rim(head); oval(pu.lit(0.25f), Offset(0f, -2.6f), 9f, 5.6f, CLOTH)
            for (d in listOf(-1f, 1f)) drawCircle(pu.lit(-0.6f), 1.1f, Offset(d * 3f, -3.6f)); eyes(-11f, 6.6f, 2.5f)
        }
    }
}
