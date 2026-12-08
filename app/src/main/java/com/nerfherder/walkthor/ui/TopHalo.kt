package com.nerfherder.walkthor.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Dp

/**
 * The top screens' halo (Apps, Settings, Updates): on true black, a soft glow of [color] centred
 * at ([x], [y]) in this box, [rx] across and [ry] tall, like the bottom screen's light with Lit.
 * [strength]: the middle's opacity. It may spill past this box's edges.
 */
fun Modifier.topHalo(color: Color, x: Dp, y: Dp, rx: Dp, ry: Dp, strength: Float): Modifier = drawBehind {
    val c = Offset(x.toPx(), y.toPx())
    val r = rx.toPx()
    scale(1f, ry.toPx() / r, pivot = c) {
        drawCircle(
            Brush.radialGradient(
                0f to color.copy(alpha = strength), 0.6f to color.copy(alpha = strength * 0.26f), 1f to Color.Transparent,
                center = c, radius = r,
            ),
            radius = r, center = c,
        )
    }
}

/** The colour an app's icon is mostly (its most colourful pixels count most); grey for a plain one. */
fun iconTint(icon: ImageBitmap?): Color {
    icon ?: return Color(0xFF8A8F99)
    return runCatching {
        val px = icon.toPixelMap()
        var r = 0f; var g = 0f; var b = 0f; var weight = 0f
        val stepX = (icon.width / 24).coerceAtLeast(1)
        val stepY = (icon.height / 24).coerceAtLeast(1)
        for (y in 0 until icon.height step stepY) for (x in 0 until icon.width step stepX) {
            val p = px[x, y]
            if (p.alpha < 0.5f) continue
            val hi = maxOf(p.red, p.green, p.blue); val lo = minOf(p.red, p.green, p.blue)
            val w = 0.05f + (hi - lo) * (hi - lo) * 4f
            r += p.red * w; g += p.green * w; b += p.blue * w; weight += w
        }
        if (weight <= 0f) Color(0xFF8A8F99) else Color(r / weight, g / weight, b / weight)
    }.getOrDefault(Color(0xFF8A8F99))
}
