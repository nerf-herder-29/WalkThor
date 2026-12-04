package com.nerfherder.walkthor.ui

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Each system's own cartridge or game card, true to the real thing: its shape, its plastic's
 * colour, its grip ridges, and its label (the game's cover) where the real label sits. No logos
 * or names. Measured in rough millimetres, so each keeps its real proportions.
 */
private enum class CartKind { NES, SNES, N64, GB, GBC, GBA, GENESIS, GAMEGEAR, ATARI, SWITCH, SWITCH2, DS, N3DS, VITA, HUCARD }

private fun kindFor(system: String, card: Boolean): CartKind = when (system) {
    "nes", "famicom", "fds" -> CartKind.NES
    "snes", "sfc", "satellaview", "sufami" -> CartKind.SNES
    "n64", "n64dd", "atarijaguar" -> CartKind.N64
    "gb", "sgb", "megaduck", "pokemini", "supervision" -> CartKind.GB
    "gbc", "virtualboy" -> CartKind.GBC
    "gba" -> CartKind.GBA
    "genesis", "megadrive", "megadrivejp", "sega32x", "mastersystem", "sg1000", "neogeo" -> CartKind.GENESIS
    "gamegear", "ngp", "ngpc", "lynx", "wonderswan", "wonderswancolor" -> CartKind.GAMEGEAR
    "atari2600", "atari5200", "atari7800", "colecovision", "intellivision", "odyssey2", "videopac", "channelf", "vectrex", "arduboy" -> CartKind.ATARI
    "switch" -> CartKind.SWITCH
    "switch2" -> CartKind.SWITCH2
    "nds" -> CartKind.DS
    "3ds", "n3ds" -> CartKind.N3DS
    "psvita" -> CartKind.VITA
    "pcengine", "supergrafx" -> CartKind.HUCARD
    else -> if (card) CartKind.SWITCH else CartKind.NES
}

private class CartLook(
    val w: Float, val h: Float,
    val base: Color, val dark: Color, val light: Color,
    /** The outline, in the cart's units. */
    val body: Path.() -> Unit,
    /** Grip ridges and other moulding: (rect, light?) in units. */
    val marks: List<Pair<Rect, Boolean>>,
    val label: Rect, val labelRadius: Float,
)

private fun rows(x: Float, y: Float, w: Float, n: Int, gap: Float, light: Boolean = false) =
    (0 until n).map { Rect(Offset(x, y + it * gap), Size(w, gap * 0.45f)) to light }
private fun cols(x: Float, y: Float, h: Float, n: Int, gap: Float, w: Float = gap * 0.45f, light: Boolean = false) =
    (0 until n).map { Rect(Offset(x + it * gap, y), Size(w, h)) to light }
private fun c(v: Long) = Color(v)

private fun lookFor(kind: CartKind): CartLook = when (kind) {
    CartKind.NES -> CartLook(120f, 133f, c(0xFF8E8D8F), c(0xFF6D6C6E), c(0xFFA9A8AA),
        { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, 120f, 133f, CornerRadius(4f))) },
        listOf(Rect(0f, 0f, 120f, 10f) to true) + rows(8f, 104f, 104f, 6, 4.4f),
        Rect(12f, 14f, 108f, 98f), 2f)
    CartKind.SNES -> CartLook(135f, 108f, c(0xFFC4C2C8), c(0xFFA3A1A8), c(0xFFD8D6DC),
        { moveTo(14f, 0f); lineTo(121f, 0f); quadraticBezierTo(135f, 0f, 135f, 14f); lineTo(135f, 108f); lineTo(0f, 108f); lineTo(0f, 14f); quadraticBezierTo(0f, 0f, 14f, 0f); close() },
        listOf(Rect(0f, 80f, 14f, 108f) to false, Rect(121f, 80f, 135f, 108f) to false) + rows(4f, 84f, 6f, 5, 4.4f, true) + rows(125f, 84f, 6f, 5, 4.4f, true),
        Rect(18f, 10f, 117f, 86f), 3f)
    CartKind.N64 -> CartLook(116f, 80f, c(0xFF4A4A4E), c(0xFF333337), c(0xFF5D5D62),
        { moveTo(6f, 0f); lineTo(110f, 0f); lineTo(116f, 12f); lineTo(116f, 80f); lineTo(0f, 80f); lineTo(0f, 12f); close() },
        cols(8f, 1.5f, 8f, 20, 5.2f, 2.4f),
        Rect(12f, 16f, 104f, 74f), 3f)
    CartKind.GB, CartKind.GBC -> {
        val gbc = kind == CartKind.GBC
        CartLook(57f, 65f,
            if (gbc) c(0xFF2E2D33) else c(0xFFA9A8AD), if (gbc) c(0xFF1F1E23) else c(0xFF8B8A8F), if (gbc) c(0xFF45434B) else c(0xFFC0BFC4),
            { moveTo(3f, 0f); lineTo(50f, 0f); lineTo(57f, 7f); lineTo(57f, 65f); lineTo(0f, 65f); lineTo(0f, 3f); quadraticBezierTo(0f, 0f, 3f, 0f); close() },
            rows(6f, 3f, 40f, 3, 2.6f, gbc),
            Rect(6f, 13f, 51f, 57f), 2f)
    }
    CartKind.GBA -> CartLook(57f, 35f, c(0xFF7F7D86), c(0xFF65636B), c(0xFF94929B),
        { moveTo(4f, 0f); lineTo(22f, 0f); quadraticBezierTo(28.5f, 4f, 35f, 0f); lineTo(53f, 0f); quadraticBezierTo(57f, 0f, 57f, 4f); lineTo(57f, 35f); lineTo(0f, 35f); lineTo(0f, 4f); quadraticBezierTo(0f, 0f, 4f, 0f); close() },
        emptyList(),
        Rect(5f, 6f, 52f, 32f), 2f)
    CartKind.GENESIS -> CartLook(96f, 112f, c(0xFF202022), c(0xFF121214), c(0xFF333336),
        { moveTo(10f, 0f); lineTo(86f, 0f); quadraticBezierTo(96f, 0f, 96f, 10f); lineTo(96f, 112f); lineTo(0f, 112f); lineTo(0f, 10f); quadraticBezierTo(0f, 0f, 10f, 0f); close() },
        rows(10f, 4f, 76f, 4, 3.6f, true),
        Rect(10f, 22f, 86f, 102f), 3f)
    CartKind.GAMEGEAR -> CartLook(68f, 58f, c(0xFF232326), c(0xFF141416), c(0xFF36363A),
        { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, 68f, 58f, CornerRadius(5f))) },
        rows(6f, 4f, 56f, 3, 3f, true),
        Rect(7f, 14f, 61f, 52f), 2f)
    CartKind.ATARI -> CartLook(86f, 100f, c(0xFF1C1B1D), c(0xFF0F0E10), c(0xFF2D2B2E),
        { moveTo(0f, 22f); lineTo(10f, 0f); lineTo(76f, 0f); lineTo(86f, 22f); lineTo(86f, 100f); lineTo(0f, 100f); close() },
        cols(14f, 3f, 16f, 10, 6f, 3f, true),
        Rect(8f, 28f, 78f, 80f), 2f)
    CartKind.SWITCH, CartKind.SWITCH2 -> {
        val two = kind == CartKind.SWITCH2
        CartLook(42f, 60f,
            if (two) c(0xFFC8102E) else c(0xFF3A3A3E), if (two) c(0xFF8F0B20) else c(0xFF2A2A2D), if (two) c(0xFFE23A50) else c(0xFF4D4D52),
            { moveTo(3f, 0f); lineTo(34f, 0f); lineTo(42f, 8f); lineTo(42f, 57f); quadraticBezierTo(42f, 60f, 39f, 60f); lineTo(3f, 60f); quadraticBezierTo(0f, 60f, 0f, 57f); lineTo(0f, 3f); quadraticBezierTo(0f, 0f, 3f, 0f); close() },
            cols(6f, 1.6f, 3.6f, 8, 3.2f, 1.6f),
            Rect(4f, 8f, 38f, 56f), 2f)
    }
    CartKind.DS, CartKind.N3DS -> {
        val three = kind == CartKind.N3DS
        CartLook(35f, 33f,
            if (three) c(0xFFDCDBDF) else c(0xFFB9B8BD), if (three) c(0xFFBEBDC2) else c(0xFF9B9AA0), if (three) c(0xFFEDECF0) else c(0xFFCFCED3),
            { moveTo(2f, 0f); lineTo(30f, 0f); lineTo(35f, 5f); lineTo(35f, 31f); quadraticBezierTo(35f, 33f, 33f, 33f); lineTo(2f, 33f); quadraticBezierTo(0f, 33f, 0f, 31f); lineTo(0f, 2f); quadraticBezierTo(0f, 0f, 2f, 0f); close() },
            rows(4f, 27f, 27f, 2, 2.4f),
            Rect(3f, 3f, 31f, 25f), 1.5f)
    }
    CartKind.VITA -> CartLook(22f, 15f, c(0xFF2A2A2E), c(0xFF1C1C1F), c(0xFF3C3C41),
        { moveTo(1.5f, 0f); lineTo(18f, 0f); lineTo(22f, 4f); lineTo(22f, 13.5f); quadraticBezierTo(22f, 15f, 20.5f, 15f); lineTo(1.5f, 15f); quadraticBezierTo(0f, 15f, 0f, 13.5f); lineTo(0f, 1.5f); quadraticBezierTo(0f, 0f, 1.5f, 0f); close() },
        emptyList(),
        Rect(2f, 2f, 18f, 13f), 1f)
    CartKind.HUCARD -> CartLook(54f, 85f, c(0xFFC9C9CC), c(0xFFA8A8AC), c(0xFFDEDEE1),
        { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, 54f, 85f, CornerRadius(3f))) },
        cols(6f, 74f, 8f, 8, 5.4f, 3f),
        Rect(5f, 5f, 49f, 66f), 2f)
}

/**
 * A cartridge ([card] false) or game card for [system], its label the cover. Fits within
 * [width] across (and no taller than the old shapes were for that width).
 */
@Composable
fun GameCart(cover: Uri?, title: String, width: Dp, card: Boolean, modifier: Modifier = Modifier, system: String = "") {
    val kind = kindFor(system, card)
    if (kind == CartKind.SWITCH || kind == CartKind.SWITCH2) return GameCard(cover, title, width, kind == CartKind.SWITCH2, modifier)
    val look = lookFor(kind)
    // Fits the box the old shapes used: width across, width / 1.55 high for a cart, / 0.8 for a card.
    val boxH = if (card) width / 0.8f else width / 1.55f
    val unit = minOf(width / look.w, boxH / look.h)
    val shape = GenericShape { size, _ ->
        val s = size.width / look.w
        val p = Path().apply(look.body)
        addPath(p.apply { transform(androidx.compose.ui.graphics.Matrix().apply { scale(s, s) }) })
    }
    Box(modifier.size(unit * look.w, unit * look.h).shadow(18.dp, shape).clip(shape)) {
        Canvas(Modifier.fillMaxSize()) {
            scale(size.width / look.w, pivot = Offset.Zero) {
                drawRect(Brush.verticalGradient(listOf(look.light, look.base, look.base, look.dark), 0f, look.h), size = Size(look.w, look.h))
                for ((r, lit) in look.marks) {
                    drawRoundRect(if (lit) look.light else look.dark, r.topLeft, r.size, CornerRadius(minOf(r.width, r.height) * 0.4f))
                }
            }
        }
        val l = look.label
        CoverArt(
            cover, title,
            Modifier.offset(unit * l.left, unit * l.top).size(unit * l.width, unit * l.height).clip(RoundedCornerShape(unit * look.labelRadius)),
        )
        // The plastic's sheen.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.linearGradient(0f to Color.White.copy(alpha = 0.16f), 0.4f to Color.Transparent, start = Offset.Zero, end = Offset(size.width, size.height)))
        }
    }
}

/**
 * A game card: a rounded rectangle of matte plastic (charcoal, or red for a Switch 2 card) with
 * a little thickness showing at its edge, the cover as its printed label, a shallow recess at the
 * top that opens into the label, and an arrow pressed in at the bottom. Units are the card's own:
 * 34 across, 53.2 down, plus 0.9 of edge below.
 */
@Composable
private fun GameCard(cover: Uri?, title: String, width: Dp, two: Boolean, modifier: Modifier) {
    val base = if (two) c(0xFFA3141F) else c(0xFF2E2F33)
    val dark = if (two) c(0xFF7A0E17) else c(0xFF1F2023)
    val light = if (two) c(0xFFB8212C) else c(0xFF3C3D42)
    val w = 38f; val h = 53.2f; val edge = 0.9f
    val boxH = width / 0.8f
    val unit = minOf(width / w, boxH / (h + edge))
    fun body(path: Path, dy: Float = 0f) = path.addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, dy, w, h + dy, CornerRadius(2.6f)))
    val shape = GenericShape { size, _ ->
        val s = size.width / w
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w * s, (h + edge) * s, CornerRadius(2.6f * s)))
    }
    Box(modifier.size(width, boxH), contentAlignment = androidx.compose.ui.Alignment.Center) {
    Box(Modifier.size(unit * w, unit * (h + edge)).shadow(16.dp, shape)) {
        Canvas(Modifier.fillMaxSize()) {
            scale(size.width / w, pivot = Offset.Zero) {
                // Its edge, just showing below.
                val under = Path().also { body(it, edge) }
                drawPath(under, dark); drawPath(under, Color.Black.copy(alpha = 0.35f))
                // The face: soft light from above, a touch lighter at the left edge, darker at the right.
                val face = Path().also { body(it) }
                drawPath(face, Brush.verticalGradient(0f to light, 0.12f to base, 0.9f to base, 1f to dark, startY = 0f, endY = h))
                drawPath(face, Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.10f), 0.06f to Color.Transparent, 0.94f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.22f), startX = 0f, endX = w))
                // Where the label sits, a faint shadow.
                drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(2.35f, 3.75f), Size(33.3f, 42.6f), CornerRadius(0.9f))
            }
        }
        CoverArt(
            cover, title,
            Modifier.offset(unit * 2.45f, unit * 3.6f).size(unit * 33.1f, unit * 42.4f).clip(RoundedCornerShape(unit * 0.8f)),
        )
        Canvas(Modifier.fillMaxSize()) {
            scale(size.width / w, pivot = Offset.Zero) {
                // A faint gloss on the label, and its hairline edge (open where the recess meets it).
                drawRoundRect(
                    Brush.linearGradient(0f to Color.White.copy(alpha = 0.16f), 0.35f to Color.White.copy(alpha = 0.02f), 0.36f to Color.Transparent, start = Offset(2.45f, 3.6f), end = Offset(35.55f, 46f)),
                    Offset(2.45f, 3.6f), Size(33.1f, 42.4f), CornerRadius(0.8f),
                )
                val hair = Path().apply {
                    moveTo(13.25f, 3.6f); lineTo(3.25f, 3.6f); quadraticBezierTo(2.45f, 3.6f, 2.45f, 4.4f)
                    lineTo(2.45f, 45.2f); quadraticBezierTo(2.45f, 46f, 3.25f, 46f); lineTo(34.75f, 46f)
                    quadraticBezierTo(35.55f, 46f, 35.55f, 45.2f); lineTo(35.55f, 4.4f); quadraticBezierTo(35.55f, 3.6f, 34.75f, 3.6f); lineTo(24.75f, 3.6f)
                }
                drawPath(hair, Color.White.copy(alpha = 0.18f), style = androidx.compose.ui.graphics.drawscope.Stroke(0.18f))
                // The recess at the top, running down into the label.
                val recess = Path().apply {
                    moveTo(13.25f, 3.7f); lineTo(13.25f, 1.75f); quadraticBezierTo(13.25f, 1.35f, 13.65f, 1.35f)
                    lineTo(24.35f, 1.35f); quadraticBezierTo(24.75f, 1.35f, 24.75f, 1.75f); lineTo(24.75f, 3.7f); close()
                }
                drawPath(recess, base)
                drawPath(recess, Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.5f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0.1f), startY = 1.35f, endY = 3.7f))
                drawLine(Color.Black.copy(alpha = 0.4f), Offset(13.25f, 3.6f), Offset(13.25f, 1.75f), 0.22f)
                drawLine(Color.White.copy(alpha = 0.1f), Offset(24.75f, 3.6f), Offset(24.75f, 1.75f), 0.22f)
                // The arrow, pressed in: shadowed along its top, catching light below.
                val arrow = Path().apply { moveTo(16.4f, 48.1f); lineTo(21.6f, 48.1f); lineTo(19f, 51.2f); close() }
                drawPath(arrow, Color.Black.copy(alpha = 0.32f))
                drawLine(Color.Black.copy(alpha = 0.45f), Offset(16.4f, 48.1f), Offset(21.6f, 48.1f), 0.3f)
                val lit = Path().apply { moveTo(16.55f, 48.4f); lineTo(19f, 51.3f); lineTo(21.45f, 48.4f) }
                drawPath(lit, Color.White.copy(alpha = 0.12f), style = androidx.compose.ui.graphics.drawscope.Stroke(0.22f))
                // The top edge catching the light.
                drawLine(Color.White.copy(alpha = 0.16f), Offset(2.6f, 0.15f), Offset(35.4f, 0.15f), 0.3f)
            }
        }
    }
    }
}
