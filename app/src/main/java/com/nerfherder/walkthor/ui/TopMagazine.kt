package com.nerfherder.walkthor.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The games and apps top screens' "magazine" touches: a hairline rule down the left of the
 * writing, where you are in the list as a big thin number at the bottom left, and the facts in
 * small outlined boxes.
 */

/** A faint hairline down the left of the column of writing (laid out as the column is). */
@Composable
internal fun BoxScope.ColumnRule() {
    Box(
        Modifier.align(Alignment.TopEnd).padding(top = 96.dp, end = 55.dp, bottom = 88.dp).fillMaxWidth(0.36f).fillMaxHeight()
            .drawBehind {
                val x = -24.dp.toPx()
                drawLine(
                    Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.18f), 1f to Color.Transparent),
                    Offset(x, -20.dp.toPx()), Offset(x, size.height + 20.dp.toPx()), 1.dp.toPx(),
                )
            },
    )
}

/** Where you are ([position] of [total]), big and thin at the bottom left; nothing when unknown. */
@Composable
internal fun BoxScope.PlaceNumber(position: Int, total: Int, modifier: Modifier = Modifier) {
    if (position <= 0 || total <= 0) return
    Text(
        buildAnnotatedString {
            append(position.toString().padStart(2, '0'))
            withStyle(SpanStyle(fontSize = 18.sp, color = Color.White.copy(alpha = 0.35f), fontWeight = FontWeight.Light, letterSpacing = 0.sp)) { append(" / $total") }
        },
        color = Color.White.copy(alpha = 0.85f), fontFamily = DisplayFont, fontWeight = FontWeight.ExtraLight, fontSize = 44.sp,
        letterSpacing = (-0.8).sp, maxLines = 1,
        modifier = modifier.align(Alignment.BottomStart).padding(start = 55.dp, bottom = 34.dp),
    )
}

/** Facts in small outlined boxes (label over value); the last one gives way if room runs short. */
@Composable
internal fun FactBoxes(facts: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    if (facts.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        facts.forEachIndexed { i, (label, value) ->
            Column(
                (if (i == facts.lastIndex) Modifier.weight(1f, fill = false) else Modifier)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                // Kept short, so the description above keeps its lines.
                Text(label, color = Color.White.copy(alpha = 0.4f), fontSize = 7.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, maxLines = 1)
                Text(value, color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
        }
    }
}
