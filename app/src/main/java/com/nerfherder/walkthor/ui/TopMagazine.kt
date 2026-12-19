package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * Where you are ([position] of [total]), big and thin at the bottom left; nothing when unknown.
 * Moving on, the number rolls like an odometer: up when you go forward, down when you go back.
 */
@Composable
internal fun BoxScope.PlaceNumber(position: Int, total: Int, modifier: Modifier = Modifier) {
    if (position <= 0 || total <= 0) return
    // Both bottoms sit a fixed distance under their own baselines (more than either's descent),
    // so lining up their bottoms lines up their baselines, even while the number rolls (when it
    // has no baseline of its own to line up by).
    Row(modifier.align(Alignment.BottomStart).padding(start = 55.dp, bottom = 33.dp), verticalAlignment = Alignment.Bottom) {
        androidx.compose.animation.AnimatedContent(
            targetState = position,
            transitionSpec = {
                val up = targetState > initialState
                val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(260, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                val fade = androidx.compose.animation.core.tween<Float>(200)
                (
                    androidx.compose.animation.slideInVertically(spec) { h -> if (up) h else -h } + androidx.compose.animation.fadeIn(fade) togetherWith
                        androidx.compose.animation.slideOutVertically(spec) { h -> if (up) -h else h } + androidx.compose.animation.fadeOut(fade)
                ).using(androidx.compose.animation.SizeTransform(clip = true))
            },
            modifier = Modifier.clipToBounds(),
            label = "place",
        ) { n ->
            Text(
                n.toString().padStart(2, '0'),
                color = Color.White.copy(alpha = 0.85f), fontFamily = DisplayFont, fontWeight = FontWeight.ExtraLight, fontSize = 44.sp,
                letterSpacing = (-0.8).sp, maxLines = 1,
                modifier = Modifier.paddingFromBaseline(bottom = 12.dp),
            )
        }
        Text(
            " / $total", color = Color.White.copy(alpha = 0.35f), fontSize = 18.sp, fontWeight = FontWeight.Light, maxLines = 1,
            modifier = Modifier.paddingFromBaseline(bottom = 12.dp),
        )
    }
}

/**
 * The bold part of a name landing a beat after the thin part (once per [key]): 0 to 1. Straight
 * to 1 with the top screen's movement off.
 */
@Composable
internal fun rememberBoldLanding(key: Any?): Float {
    val motion by Frontend.topMotion.collectAsState()
    val a = remember(key) { androidx.compose.animation.core.Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(key, motion) {
        if (!motion) { a.snapTo(1f); return@LaunchedEffect }
        kotlinx.coroutines.delay(240)
        a.animateTo(1f, androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    return a.value
}

/** Presses of the face buttons, for the glyphs that show them. */
internal object KeyPresses {
    val last = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Long>?>(null)
    /**
     * A press, from wherever it arrives first (WalkThor's service sees every one; either screen's
     * window sees those sent to it). The same press noted twice counts once.
     */
    fun note(event: android.view.KeyEvent) {
        if (event.action != android.view.KeyEvent.ACTION_DOWN || event.repeatCount != 0) return
        val at = event.eventTime
        if (at == lastAt) return
        lastAt = at
        note(event.keyCode)
    }
    @Volatile private var lastAt = -1L

    /** The last D-pad press: (dx, dy) and when, for your avatar to look that way. */
    val pad = kotlinx.coroutines.flow.MutableStateFlow<Pair<Pair<Int, Int>, Long>?>(null)

    fun note(keyCode: Int) {
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            android.view.KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            else -> null
        }?.let { pad.value = it to android.os.SystemClock.uptimeMillis() }
        val name = when (keyCode) {
            android.view.KeyEvent.KEYCODE_BUTTON_A -> "A"
            android.view.KeyEvent.KEYCODE_BUTTON_B -> "B"
            android.view.KeyEvent.KEYCODE_BUTTON_X -> "X"
            android.view.KeyEvent.KEYCODE_BUTTON_Y -> "Y"
            android.view.KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
            android.view.KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
            android.view.KeyEvent.KEYCODE_BUTTON_SELECT -> "SEL"
            android.view.KeyEvent.KEYCODE_BUTTON_START -> "START"
            android.view.KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN -> "▲▼"
            else -> return
        }
        last.value = name to android.os.SystemClock.uptimeMillis()
    }
}

/** 1 the moment [key] is pressed, easing back to 0 (about a quarter of a second). */
@Composable
internal fun rememberKeyPress(key: String): Float {
    val last by KeyPresses.last.collectAsState()
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(last) {
        val (k, at) = last ?: return@LaunchedEffect
        if (k != key || android.os.SystemClock.uptimeMillis() - at > 400) return@LaunchedEffect
        a.animateTo(1f, androidx.compose.animation.core.tween(70))
        a.animateTo(0f, androidx.compose.animation.core.tween(260))
    }
    return a.value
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

/**
 * A screen that needs every press while it's open (the avatar editor): WalkThor's windows hand
 * presses here first. (With a game running, WalkThor's dialogs don't take the controller from it,
 * so a dialog's own key handling never hears them.)
 */
internal object KeyGrab {
    @Volatile var handler: ((android.view.KeyEvent) -> Boolean)? = null
}

/**
 * A button's name in a small outlined box (L1, R1, SEL, START, L3), as on the Games and Apps
 * header. Pressing that button: it dips and fills with your accent for a moment, as the round
 * glyphs do. [key] is the button it shows ("HOLD SEL" is SEL).
 */
@Composable
internal fun PressGlyph(label: String, key: String = label, modifier: Modifier = Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 7.sp, dim: Float = 0.45f) {
    val press = rememberKeyPress(key)
    val accent = frontAccent()
    val shape = RoundedCornerShape(4.dp)
    Text(
        label,
        color = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = dim), Color.Black, press),
        fontSize = fontSize, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, maxLines = 1, softWrap = false,
        modifier = modifier
            .graphicsLayer { val k = 1f - 0.12f * press; scaleX = k; scaleY = k }
            .background(accent.copy(alpha = 0.9f * press), shape)
            .border(1.dp, androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = dim * 0.55f), accent, press), shape)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

/**
 * Lays out [count] things in a line, right-aligned, keeping as many as fit: when there isn't room
 * for all, the ones least needed go first ([keep]: their order of importance, most needed first).
 * Nothing is squeezed or pushed off the edge.
 */
@Composable
internal fun FitRow(count: Int, keep: List<Int>, modifier: Modifier = Modifier, gap: androidx.compose.ui.unit.Dp = 2.dp, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val placeables = measurables.map { it.measure(androidx.compose.ui.unit.Constraints(maxHeight = constraints.maxHeight)) }
        val shown = BooleanArray(placeables.size)
        var used = 0
        for (i in keep) {
            if (i !in placeables.indices) continue
            val w = placeables[i].width + if (used > 0) gapPx else 0
            if (used + w <= constraints.maxWidth) { shown[i] = true; used += w }
        }
        val height = placeables.filterIndexed { i, _ -> shown[i] }.maxOfOrNull { it.height } ?: 0
        val width = constraints.maxWidth.takeIf { it != androidx.compose.ui.unit.Constraints.Infinity } ?: used
        layout(width, height) {
            var x = width - used
            placeables.forEachIndexed { i, p ->
                if (!shown[i]) return@forEachIndexed
                p.placeRelative(x, (height - p.height) / 2)
                x += p.width + gapPx
            }
        }
    }
}

/** A small round button glyph (as on the search keyboard) that shows its press: for a badge. */
@Composable
internal fun RoundGlyph(key: String, size: androidx.compose.ui.unit.Dp = 13.dp) {
    val press = rememberKeyPress(key)
    val accent = frontAccent()
    Box(
        Modifier.size(size)
            .graphicsLayer { val q = 1f - 0.14f * press; scaleX = q; scaleY = q }
            .background(androidx.compose.ui.graphics.lerp(Color(0xFF16161A), accent, press), androidx.compose.foundation.shape.CircleShape)
            .border(1.dp, androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.5f), accent, press), androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            key, color = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.8f), Color.Black, press), fontSize = 7.sp, fontWeight = FontWeight.SemiBold,
            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, 
                lineHeight = 7.sp,
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
            ),
        )
    }
}
