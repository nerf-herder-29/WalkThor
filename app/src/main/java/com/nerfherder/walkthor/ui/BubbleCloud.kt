package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Where each bubble sits in the cloud: a honeycomb that winds out from the middle, ring by ring
 * (the first one in the middle, the next six around it, and so on), so the cloud fills the
 * screen in every direction. Positions are in "steps" (one step is the gap between neighbours).
 */
object BubbleLayout {
    private val cache = HashMap<Int, List<Offset>>()

    private fun spiral(count: Int): List<Offset> = synchronized(cache) {
        cache.getOrPut(count) {
            val out = ArrayList<Offset>(count)
            fun add(q: Int, r: Int) { if (out.size < count) out += Offset(q + r / 2f, r * 0.866f) }
            add(0, 0)
            // The six directions around a honeycomb cell, in axial coordinates.
            val dirs = listOf(1 to 0, 1 to -1, 0 to -1, -1 to 0, -1 to 1, 0 to 1)
            var ring = 1
            while (out.size < count) {
                var q = -ring
                var r = ring // start bottom-left of the ring, then walk its six sides
                for ((dq, dr) in dirs) {
                    repeat(ring) {
                        add(q, r)
                        q += dq; r += dr
                    }
                }
                ring++
            }
            out
        }
    }

    fun position(i: Int, count: Int): Offset = spiral(count.coerceAtLeast(1)).getOrElse(i) { Offset.Zero }

    /**
     * The bubble next to [from] in a direction ([dx], [dy] each -1, 0 or 1): the closest one
     * that lies within 60° of it. Null at the edge.
     */
    fun neighbor(from: Int, count: Int, dx: Int, dy: Int): Int? {
        if (count == 0) return null
        val p = position(from, count)
        val want = atan2(dy.toFloat(), dx.toFloat())
        var best: Int? = null
        var bestD = Float.MAX_VALUE
        for (j in 0 until count) {
            if (j == from) continue
            val q = position(j, count)
            val vx = q.x - p.x
            val vy = q.y - p.y
            val d = hypot(vx, vy)
            if (d > 2.6f) continue
            var diff = abs(atan2(vy, vx) - want)
            if (diff > Math.PI) diff = (2 * Math.PI).toFloat() - diff
            if (diff > Math.PI / 3 + 0.01) continue
            val score = d + diff * 0.6f
            if (score < bestD) { bestD = score; best = j }
        }
        return best
    }
}

/**
 * Your games (or apps) as a cloud of round bubbles, like a watch's app cloud: the one in the
 * middle is big, and they grow smaller and dimmer toward the edges. Drag to drift through it
 * (it settles on the bubble nearest the middle), tap a bubble to choose it and tap it again to
 * open it; the D-pad moves between neighbours (the caller's keys do that, with [BubbleLayout]).
 */
@Composable
fun BubbleCloud(
    /** Which screen this is ("games" or "apps"), for the Lit background's light. */
    spotKey: String = "games",
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    onActivate: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
    ring: Color,
    modifier: Modifier = Modifier,
    step: Dp = 84.dp,
    baseSize: Dp = 72.dp,
    /** The colour of the ring around each bubble (its system's), or null for none. */
    ringColor: (Int) -> Color? = { null },
    /** The words written along the bottom of the ring ("SWITCH"), on the bigger bubbles. */
    ringLabel: (Int) -> String? = { null },
    /** 0–1 while the chosen bubble is launching (the ripple), else null. */
    launching: Float? = null,
    /**
     * The game's disc, cartridge or card ([launching] 0–1): with this, launching turns the chosen
     * bubble into it, which then lifts off the top of the screen (on its way to the top screen),
     * the others fading, instead of the ripple. (Null: no picture of it; the bubble itself goes up.)
     */
    liftOff: Boolean = false,
    /** With [liftOff]: down off the bottom of the screen instead (for a game on the bottom screen). */
    liftDown: Boolean = false,
    launchPiece: (@Composable (t: Float) -> Unit)? = null,
    /** Shown just under the chosen bubble (its name, after resting on it), or null. */
    plate: (@Composable () -> Unit)? = null,
    item: @Composable (index: Int) -> Unit,
) {
    val density = LocalDensity.current
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val labelFont = remember { com.nerfherder.walkthor.WalkThorFont.get(appContext, 700) }
    val stepPx = with(density) { step.toPx() }
    val scope = rememberCoroutineScope()
    // Where the middle of the screen is, in the cloud (in steps).
    val camera = remember { Animatable(BubbleLayout.position(selected.coerceAtLeast(0), count), Offset.VectorConverter) }
    var dragging by remember { mutableStateOf(false) }
    val latestSelected by rememberUpdatedState(selected)
    val latestCount by rememberUpdatedState(count)
    // The right stick looks around the cloud without changing the highlighted bubble: the view
    // drifts while it's held, and glides back to the highlighted one a moment after you let go.
    val look by CloudLook.stick.collectAsState()
    var looking by remember { mutableStateOf(false) }
    val reach = remember(count) {
        (0 until count).maxOfOrNull { BubbleLayout.position(it, count).let { p -> hypot(p.x, p.y) } }?.plus(1f) ?: 1f
    }
    LaunchedEffect(look == Offset.Zero) {
        if (look != Offset.Zero) {
            looking = true
            var last = androidx.compose.runtime.withFrameNanos { it }
            while (true) {
                val now = androidx.compose.runtime.withFrameNanos { it }
                val dt = (now - last) / 1e9f
                last = now
                val s = CloudLook.stick.value
                if (s == Offset.Zero) break
                // Up to about seven bubbles a second at full tilt, gentler near the middle of the stick.
                val speed = 7f * dt
                var next = camera.value + Offset(s.x * abs(s.x), s.y * abs(s.y)) * speed
                val r = hypot(next.x, next.y)
                if (r > reach) next = next * (reach / r)
                camera.snapTo(next)
            }
        } else if (looking) {
            kotlinx.coroutines.delay(1500)
            looking = false
            if (count > 0 && !dragging) camera.animateTo(
                BubbleLayout.position(latestSelected.coerceIn(0, count - 1), count),
                spring(dampingRatio = 0.85f, stiffness = 60f),
            )
        }
    }
    LaunchedEffect(selected, count) {
        if (count == 0 || dragging) return@LaunchedEffect
        looking = false
        camera.animateTo(
            BubbleLayout.position(selected.coerceIn(0, count - 1), count),
            // A smooth glide that keeps up with the controller (held moves carry on without a stutter).
            spring(dampingRatio = 0.88f, stiffness = 260f),
        )
    }
    LitChosen(spotKey, selected, if (count > 0) ringColor(selected.coerceIn(0, count - 1)) else null)
    val lit = LocalLit.current
    val cascade = LocalCascade.current
    val liftPx = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.toPx() }
    val tracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }

    /** How far from the middle a bubble shows, how big and how bright, from its real distance. */
    fun shown(d: Float): Float = d + 0.45f * exp(-d / 1.4f) * if (d > 0.01f) 1f else 0f
    fun scaleAt(shownD: Float): Float = 0.42f + 1.28f * exp(-shownD / 1.08f)
    fun alphaAt(shownD: Float): Float = (1.15f - shownD / 3.9f).coerceIn(0.1f, 1f)

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // True black (the Thor's screens are OLED) with a faint grid of dots that drifts
            // with the cloud, at half its speed, so moving through it is easy to feel.
            .then(if (CloudSwap.inWorld.value) Modifier else Modifier.background(Color.Black))
            .drawBehind {
                // Between two islands, the space draws the dots itself.
                if (CloudSwap.inWorld.value) return@drawBehind
                val gap = 17.dp.toPx()
                val dot = 0.8.dp.toPx()
                val c = camera.value
                val ox = ((-c.x * stepPx * 0.5f) % gap + gap) % gap
                val oy = ((-c.y * stepPx * 0.5f) % gap + gap) % gap
                val color = Color.White.copy(alpha = 0.10f)
                var y = oy - gap
                while (y < size.height + gap) {
                    var x = ox - gap
                    while (x < size.width + gap) { drawCircle(color, dot, Offset(x, y)); x += gap }
                    y += gap
                }
            }
            .pointerInput(count) {
                // Past the cloud's left or right edge, a drag carries on to the other island.
                val minX = (0 until count).minOfOrNull { BubbleLayout.position(it, count).x } ?: 0f
                val maxX = (0 until count).maxOfOrNull { BubbleLayout.position(it, count).x } ?: 0f
                var over = 0f
                detectDragGestures(
                    onDragStart = { dragging = true; tracker.resetTracking(); over = 0f },
                    onDragEnd = {
                        if (over != 0f) {
                            val v = tracker.calculateVelocity()
                            over = 0f
                            dragging = false
                            CloudSwap.onOverscrollEnd?.invoke(v.x)
                            scope.launch {
                                camera.animateTo(BubbleLayout.position(latestSelected.coerceIn(0, (latestCount - 1).coerceAtLeast(0)), latestCount), spring(0.8f, 110f))
                            }
                            return@detectDragGestures
                        }
                        // A flick coasts on, slowing down, then settles on the bubble nearest the middle.
                        val v = tracker.calculateVelocity()
                        scope.launch {
                            // However the coast ends (another move can cut it short), it's no longer a drag:
                            // otherwise the controller's moves would stop moving the view.
                            try {
                                camera.animateDecay(
                                    Offset(-v.x / stepPx, -v.y / stepPx),
                                    androidx.compose.animation.core.exponentialDecay(frictionMultiplier = 1.6f),
                                )
                            } finally { dragging = false }
                            val c = camera.value
                            val nearest = (0 until latestCount).minByOrNull { j ->
                                val p = BubbleLayout.position(j, latestCount); hypot(p.x - c.x, p.y - c.y)
                            }
                            if (nearest != null) {
                                if (nearest == latestSelected) {
                                    camera.animateTo(BubbleLayout.position(nearest, latestCount), spring(0.8f, 110f))
                                }
                                onSelect(nearest)
                            }
                        }
                    },
                    onDragCancel = {
                        // Cut short (a second finger came down to pinch): settle back where you were.
                        dragging = false
                        if (over != 0f) { over = 0f; CloudSwap.onOverscrollEnd?.invoke(0f) }
                        scope.launch {
                            camera.animateTo(BubbleLayout.position(latestSelected.coerceIn(0, (latestCount - 1).coerceAtLeast(0)), latestCount), spring(0.8f, 110f))
                        }
                    },
                ) { change, drag ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    var next = camera.value - Offset(drag.x / stepPx, drag.y / stepPx)
                    val handOff = CloudSwap.onOverscroll
                    if (handOff != null) {
                        val edge = 0.8f
                        if (over != 0f) {
                            // Already past the edge: sideways drags move between the islands, until
                            // they come back to it.
                            val was = over
                            over -= drag.x
                            if (kotlin.math.sign(over) != kotlin.math.sign(was)) over = 0f
                            next = Offset(if (was > 0f) maxX + edge else minX - edge, next.y)
                            handOff(over)
                        } else {
                            val beyond = when {
                                next.x > maxX + edge -> next.x - (maxX + edge)
                                next.x < minX - edge -> next.x - (minX - edge)
                                else -> 0f
                            }
                            if (beyond != 0f) {
                                over = beyond * stepPx
                                next = Offset(next.x.coerceIn(minX - edge, maxX + edge), next.y)
                                handOff(over)
                            }
                        }
                    }
                    scope.launch { camera.snapTo(next) }
                }
            },
    ) {
        val cx = constraints.maxWidth / 2f
        val cy = constraints.maxHeight / 2f
        val basePx = with(density) { baseSize.toPx() }
        val c = camera.value
        var liftBy = 0f
        var selX = cx
        var selBottom = cy
        val edgeIn = with(density) { 30.dp.toPx() }
        val edgeSpan = with(density) { 90.dp.toPx() }
        for (i in 0 until count) {
            val p = BubbleLayout.position(i, count)
            val vx = p.x - c.x
            val vy = p.y - c.y
            val d = hypot(vx, vy)
            // Far off the screen: not drawn at all.
            if (d > 6.5f) continue
            val sd = shown(d)
            val k = if (d > 0.001f) sd / d else 1f
            val x = cx + vx * k * stepPx
            val y = cy + vy * k * stepPx
            var s = scaleAt(sd)
            val isSel = i == selected
            var fade = 1f
            var push = 0f
            var swap = 0f
            if (launching != null && liftOff) {
                fun ramp(a: Float, b: Float) = ((launching - a) / (b - a)).coerceIn(0f, 1f)
                if (isSel) {
                    // Turns into the disc or cartridge and grows, then lifts off the top edge.
                    // Straight to the disc or cartridge: no bubble, ring or crossfade left behind.
                    if (launchPiece != null) swap = 1f
                    val g = ramp(0f, 0.152f)
                    s *= 1f + 0.5f * (1f - (1f - g) * (1f - g) * (1f - g))
                    val rise = ramp(0.128f, 0.328f).let { it * it * it }
                    push = -1f // marks it as rising (see below)
                    fade = 1f
                    liftBy = if (liftDown) -((constraints.maxHeight - y) + basePx * s / 2f + 24f * density.density) * rise
                    else (y + basePx * s / 2f + 24f * density.density) * rise
                } else {
                    val g = ramp(0f, 0.176f)
                    fade = 1f - g * g * (3 - 2 * g)
                }
            } else if (launching != null) {
                if (isSel) {
                    // The chosen one pulses, then shrinks away.
                    s *= 1f + 0.15f * kotlin.math.sin(((launching / 0.3f).coerceIn(0f, 1f) * Math.PI).toFloat()) -
                        0.9f * ((launching - 0.3f) / 0.45f).coerceIn(0f, 1f)
                } else {
                    // The others are pushed out by the ripple and fade.
                    val g = ((launching - 0.05f) / 0.6f).coerceIn(0f, 1f)
                    push = g * g * (3 - 2 * g) * 1.9f
                    fade = 1f - g
                }
            }
            // Going between Games and Apps: scattering out (outer rings first), or flying in
            // from the edges (outer rings first, the middle last).
            val sc = CloudSwap.scatter.floatValue
            if (sc != 0f) {
                val dn = (d / 4f).coerceAtMost(1f)
                val e = if (sc > 0f) ((sc - (1f - dn) * 0.3f) / 0.7f).coerceIn(0f, 1f).let { it * it }
                else ((-sc - dn * 0.3f) / 0.7f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) }
                push += e * 7f
                fade *= 1f - e
                s *= 1f - 0.35f * e
            }
            // The middle bubble has no "outward": it goes up.
            if (push < 0f) push = 0f
            val px = if (d > 0.001f) vx / d * push * stepPx else 0f
            val py = (if (d > 0.001f) vy / d * push * stepPx else -push * stepPx) - liftBy
            liftBy = 0f
            // Fading out towards the screen's edges, so nothing looks cut off.
            val half = basePx * s / 2f
            val bxPos = x + px
            val byPos = y + py
            val toEdge = minOf(bxPos - half, constraints.maxWidth - bxPos - half, byPos - half, constraints.maxHeight - byPos - half)
            val edgeFade = if (launching != null) 1f else ((toEdge + edgeIn) / edgeSpan).coerceIn(0.15f, 1f)
            if (isSel) { selX = bxPos; selBottom = byPos + half }
            val sysColor = ringColor(i)
            val label = if (s >= 0.8f) ringLabel(i) else null
            Box(
                Modifier
                    .offset {
                        // Still: they used to bob a little, which read as jitter.
                        IntOffset((x + px - basePx / 2).toInt(), (y + py - basePx / 2).toInt())
                    }
                    .size(baseSize)
                    .graphicsLayer {
                        scaleX = s.coerceAtLeast(0.01f); scaleY = s.coerceAtLeast(0.01f)
                        alpha = alphaAt(sd) * fade * edgeFade
                    }
                    .litShadow(lifted = isSel)
                    .litSpot(spotKey, i)
                    .cascadePiece(cascade, spotKey, i, liftPx)
                    // Its thickness: a darker edge just below, so it reads as a disc, not a sticker.
                    .drawBehind {
                        val rr = size.minDimension / 2f
                        drawCircle(
                            androidx.compose.ui.graphics.lerp(sysColor ?: Color(0xFF3A3640), Color.Black, 0.62f),
                            radius = rr, center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f + (if (isSel) 4.dp else 3.dp).toPx()),
                        )
                    }
                    .pointerInput(i) {
                        detectTapGestures(
                            onTap = { if (i == latestSelected) onActivate(i) else onSelect(i) },
                            onLongPress = { onSelect(i); onLongPress(i) },
                        )
                    },
            ) {
                // The picture, inside the system's ring with a little black between.
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(if (sysColor != null) 6.dp else 0.dp)
                        .graphicsLayer { alpha = 1f - swap }
                        .clip(CircleShape)
                        .litGloss(lit, spotKey, i, round = true),
                ) {
                    item(i)
                    // Depth: a soft light at the top, shade underneath, so it reads as an object
                    // (with Lit, the gloss turns toward the light instead).
                    if (!lit) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        drawCircle(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(Color.White.copy(alpha = 0.30f), Color.Transparent),
                                center = androidx.compose.ui.geometry.Offset(size.width * 0.32f, size.height * 0.24f), radius = r * 0.8f,
                            ),
                        )
                        drawCircle(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent),
                                center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 1.2f), radius = r * 1.2f,
                            ),
                        )
                    }
                }
                if (swap > 0f && launchPiece != null && launching != null) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = swap }, contentAlignment = androidx.compose.ui.Alignment.Center) { launchPiece(launching) }
                }
                if ((sysColor != null || isSel) && swap < 1f) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - swap }) {
                        val w = 2.5.dp.toPx()
                        val r = size.minDimension / 2f
                        if (sysColor != null) {
                            val rr = r - w / 2f
                            val box = androidx.compose.ui.geometry.Rect(center.x - rr, center.y - rr, center.x + rr, center.y + rr)
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            // A bevel on the ring: light along the top, darker along the bottom.
                            val bevel = androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.5f), 0.4f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f),
                                startY = center.y - rr, endY = center.y + rr,
                            )
                            if (label == null) {
                                drawCircle(sysColor, radius = rr, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                                drawCircle(bevel, radius = rr, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.55f))
                            } else {
                                // An open arc, like a gauge: a gap at the bottom where the system's name sits.
                                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    // The system's colour, lifted a little so darker ones read on black.
                                    color = androidx.compose.ui.graphics.lerp(sysColor, Color.White, 0.3f).toArgb()
                                    textSize = 6.5.dp.toPx()
                                    // Space Grotesk, as everywhere else in WalkThor.
                                    typeface = labelFont
                                    letterSpacing = 0.12f
                                }
                                val textW = paint.measureText(label)
                                val gap = Math.toDegrees(((textW + 7.dp.toPx()) / rr).toDouble()).toFloat().coerceIn(30f, 150f)
                                drawArc(
                                    sysColor, startAngle = 90f + gap / 2f, sweepAngle = 360f - gap, useCenter = false,
                                    topLeft = box.topLeft, size = box.size, style = stroke,
                                )
                                drawArc(
                                    bevel, startAngle = 90f + gap / 2f, sweepAngle = 360f - gap, useCenter = false,
                                    topLeft = box.topLeft, size = box.size, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.55f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                                )
                                drawIntoCanvas { canvas ->
                                    // Along the bottom of the ring, reading upright.
                                    val path = android.graphics.Path().apply {
                                        addArc(box.left, box.top, box.right, box.bottom, 90f + gap / 2f, -gap)
                                    }
                                    val length = android.graphics.PathMeasure(path, false).length
                                    val start = ((length - textW) / 2f).coerceAtLeast(0f)
                                    canvas.nativeCanvas.drawTextOnPath(label, path, start, paint.textSize * 0.36f, paint)
                                }
                            }
                        }
                        // (The chosen one's corner brackets, in your accent, are drawn over the cloud: SelectionRing.)
                    }
                }
            }
        }
        // The corners fall away to black.
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawRect(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f),
                    center = center, radius = size.maxDimension * 0.72f,
                ),
            )
        }
        // The chosen one's name plate, just under it.
        if (plate != null && launching == null) {
            Box(
                Modifier.fillMaxWidth().offset { IntOffset((selX - cx).toInt(), (selBottom + 16.dp.toPx()).toInt()) },
                contentAlignment = androidx.compose.ui.Alignment.TopCenter,
            ) { plate() }
        }
        // The launch ripple: rings in the game's system colour, spreading from the middle.
        if (launching != null && !liftOff) {
            val rc = ringColor(selected) ?: ring
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                for (k in 0 until 3) {
                    val t = launching - k * 0.12f
                    if (t <= 0f) continue
                    val r = 20.dp.toPx() + t * size.maxDimension * 0.9f
                    val a = (1f - t / 0.9f).coerceIn(0f, 1f) * 0.8f
                    drawCircle(rc.copy(alpha = a), radius = r, center = androidx.compose.ui.geometry.Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                }
            }
        }
    }
}

/** The right stick, for looking around the bubble cloud (x and y each -1 to 1; zero when centred). */
object CloudLook {
    val stick = kotlinx.coroutines.flow.MutableStateFlow(Offset.Zero)

    /** Takes the right stick from a controller's movement; true if it was one. */
    fun onMotion(e: android.view.MotionEvent): Boolean {
        val joystick = e.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) || e.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD)
        if (!joystick || e.action != android.view.MotionEvent.ACTION_MOVE) return false
        // Most controllers put the right stick on Z / RZ. Only one without those has it on RX / RY
        // (on others RX / RY can be the triggers, which mustn't move the view).
        val hasZ = e.device?.getMotionRange(android.view.MotionEvent.AXIS_RZ) != null
        val v = if (hasZ) Offset(e.getAxisValue(android.view.MotionEvent.AXIS_Z), e.getAxisValue(android.view.MotionEvent.AXIS_RZ))
        else Offset(e.getAxisValue(android.view.MotionEvent.AXIS_RX), e.getAxisValue(android.view.MotionEvent.AXIS_RY))
        val dead = 0.18f
        val out = if (v.getDistance() < dead) Offset.Zero else v
        if (out != stick.value) stick.value = out
        return out != Offset.Zero
    }
}

/**
 * L2 and R2 as presses, for controllers that send them only as how far they're pulled (the
 * Thor's own does): pulled past halfway is a press, let back is a release. A controller that
 * sends real L2 / R2 presses is left alone.
 */
object TriggerKeys {
    private val real = HashSet<Int>()
    private val down = HashMap<Int, BooleanArray>()
    @Volatile private var making = false

    /** Every key on its way in: notes controllers that press L2 / R2 for themselves. */
    fun noteKey(e: android.view.KeyEvent) {
        if (!making && (e.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_L2 || e.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_R2)) real += e.deviceId
    }

    /** Turns trigger movement into L2 / R2 presses, handed to [send]. */
    fun onMotion(e: android.view.MotionEvent, send: (android.view.KeyEvent) -> Unit) {
        val joystick = e.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) || e.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD)
        if (!joystick || e.action != android.view.MotionEvent.ACTION_MOVE || e.deviceId in real) return
        val l = maxOf(e.getAxisValue(android.view.MotionEvent.AXIS_LTRIGGER), e.getAxisValue(android.view.MotionEvent.AXIS_BRAKE))
        val r = maxOf(e.getAxisValue(android.view.MotionEvent.AXIS_RTRIGGER), e.getAxisValue(android.view.MotionEvent.AXIS_GAS))
        val state = down.getOrPut(e.deviceId) { BooleanArray(2) }
        fun edge(i: Int, value: Float, code: Int) {
            val now = if (state[i]) value > 0.3f else value > 0.6f
            if (now == state[i]) return
            state[i] = now
            val t = android.os.SystemClock.uptimeMillis()
            val k = android.view.KeyEvent(
                t, t, if (now) android.view.KeyEvent.ACTION_DOWN else android.view.KeyEvent.ACTION_UP, code, 0, 0,
                e.deviceId, 0, 0, android.view.InputDevice.SOURCE_GAMEPAD,
            )
            making = true
            try { send(k) } finally { making = false }
        }
        edge(0, l, android.view.KeyEvent.KEYCODE_BUTTON_L2)
        edge(1, r, android.view.KeyEvent.KEYCODE_BUTTON_R2)
    }
}
