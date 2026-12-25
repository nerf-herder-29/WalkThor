package com.nerfherder.walkthor.ui

import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt


/** How your games are laid out on the games screen (Settings › Screen › Games screen). */
enum class GamesLayout(val label: String, val detail: String) {
    BUBBLES("Bubbles", "A cloud of round bubbles, the one you’re on big in the middle"),
    SHELF("Shelf", "Cases standing on a shelf, the one you’re on turned to face you: left and right"),
    GRID("Grid", "Rows of square covers that scroll sideways"),
    LIST("List", "A list with each game’s icon, name, system and time played: up and down"),
    WHEEL("Wheel", "A dial of round pictures, the one at the pointer named beside it: up and down");

    companion object {
        val current = MutableStateFlow(BUBBLES)
        private fun prefs(c: Context) = c.getSharedPreferences("games_layout", Context.MODE_PRIVATE)
        fun load(c: Context) {
            current.value = runCatching { valueOf(prefs(c).getString("layout", null) ?: "BUBBLES") }.getOrDefault(BUBBLES)
            gridSize.value = runCatching { LayoutSize.valueOf(prefs(c).getString("grid_size", null) ?: "MEDIUM") }.getOrDefault(LayoutSize.MEDIUM)
            bubbleSize.value = runCatching { LayoutSize.valueOf(prefs(c).getString("bubble_size", null) ?: "MEDIUM") }.getOrDefault(LayoutSize.MEDIUM)
        }

        /** How big the grid's squares are (so how many rows), and the bubbles. */
        val gridSize = MutableStateFlow(LayoutSize.MEDIUM)
        val bubbleSize = MutableStateFlow(LayoutSize.MEDIUM)
        fun setGridSize(c: Context, v: LayoutSize) { gridSize.value = v; prefs(c).edit().putString("grid_size", v.name).apply() }
        fun setBubbleSize(c: Context, v: LayoutSize) { bubbleSize.value = v; prefs(c).edit().putString("bubble_size", v.name).apply() }

        /** One size bigger or smaller for this layout's bubbles or squares (a pinch). */
        fun stepSize(c: Context, layout: GamesLayout, bigger: Boolean) {
            val sizes = LayoutSize.entries
            val now = if (layout == GRID) gridSize.value else bubbleSize.value
            val next = sizes.getOrNull(now.ordinal + if (bigger) 1 else -1) ?: return
            if (layout == GRID) setGridSize(c, next) else setBubbleSize(c, next)
            com.nerfherder.walkthor.data.Haptics.play(c, com.nerfherder.walkthor.data.Haptics.Kind.PICK)
            val text = if (layout == GRID) "Grid size: ${next.label} · " + when (next) {
                LayoutSize.SMALL -> "four rows"; LayoutSize.MEDIUM -> "three rows"; LayoutSize.LARGE -> "two rows"
            } else "Bubble size: ${next.label}"
            sizeNote.value = text to android.os.SystemClock.uptimeMillis()
        }

        /** The grid's rows: fewer, bigger squares the larger it's set. */
        fun gridRows(): Int = minOf(fitRows, when (gridSize.value) { LayoutSize.SMALL -> 4; LayoutSize.MEDIUM -> 3; LayoutSize.LARGE -> 2 })

        /** How many rows fit just now (fewer while searching, with the keyboard up). */
        @Volatile var fitRows = 4
        fun set(c: Context, l: GamesLayout) {
            current.value = l
            prefs(c).edit().putString("layout", l.name).apply()
        }

        /** Where the D-pad goes from [selected] in [layout] ([dx], [dy]): null off the edge. */
        fun step(layout: GamesLayout, selected: Int, count: Int, dx: Int, dy: Int): Int? {
            val to = when (layout) {
                GamesLayout.BUBBLES -> return null
                GamesLayout.SHELF -> if (dy != 0) return null else selected + dx
                GamesLayout.GRID -> {
                    // Filled down each column, then across: left and right go a column at a time
                    // (off the right of the last one: over to apps), up and down within it.
                    val rows = gridRows()
                    if (dx != 0) {
                        val to = selected + dx * rows
                        val lastCol = (count - 1) / rows
                        val col = selected / rows + dx
                        if (col !in 0..lastCol) return null
                        // Into a last column that's short: its bottom one.
                        if (to >= count) count - 1 else to
                    } else {
                        val row = selected % rows + dy
                        if (row !in 0 until rows) return null else selected + dy
                    }
                }
                GamesLayout.LIST, GamesLayout.WHEEL -> if (dx != 0) return null else selected + dy
            }
            return to.takeIf { it in 0 until count }
        }
    }
}

/** A size for the grid's squares or the bubbles. */
enum class LayoutSize(val label: String, val scale: Float) { SMALL("Small", 0.8f), MEDIUM("Medium", 1f), LARGE("Large", 1.25f) }

/** Facts about game [i] for the layouts that show words: its name, system and time played. */
class GameFacts(
    val title: (Int) -> String,
    val system: (Int) -> String,
    val played: (Int) -> String?,
    /** The system's colour, for the outline the bubbles have too. */
    val color: (Int) -> Color? = { null },
    /** Whether the outline carries the system's name (games); apps have a plain ring, as in the bubbles. */
    val named: Boolean = true,
    /** Whether it's a folder (drawn as a stack). */
    val stack: (Int) -> Boolean = { false },
)

/** How a folder's stack fans out behind its top picture. */
enum class StackKind { FAN, SIDE, ROUND }

/**
 * A folder: two more pictures' edges behind this one, in [color], so it reads as a little stack
 * (fanned for covers, stepped to the left for a list row, offset discs for round ones).
 */
fun Modifier.stackBehind(on: Boolean, color: Color?, corner: androidx.compose.ui.unit.Dp, kind: StackKind = StackKind.FAN): Modifier =
    if (!on) this else drawBehind {
        val c = color ?: Color(0xFFE8A33A)
        val fill = Color(0xFF1A181E)
        val st = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx())
        val r = androidx.compose.ui.geometry.CornerRadius(corner.toPx() + 6.dp.toPx())
        fun card(dx: Float, dy: Float, deg: Float, a: Float) {
            translate(dx, dy) {
                rotate(deg, pivot = center) {
                    drawRoundRect(fill.copy(alpha = a), cornerRadius = r)
                    drawRoundRect(c.copy(alpha = a), cornerRadius = r, style = st)
                }
            }
        }
        when (kind) {
            StackKind.FAN -> scale(0.96f, pivot = center) { card(6.dp.toPx(), 3.dp.toPx(), 5f, 0.8f); card(-5.dp.toPx(), 2.dp.toPx(), -4f, 0.9f) }
            StackKind.SIDE -> { card(-12.dp.toPx(), 0f, 0f, 0.6f); card(-6.dp.toPx(), 0f, 0f, 0.85f) }
            StackKind.ROUND -> {
                val rad = size.minDimension / 2f
                listOf(Triple(11.dp.toPx(), -7.dp.toPx(), 0.55f), Triple(5.5.dp.toPx(), -3.5.dp.toPx(), 0.8f)).forEach { (dx, dy, a) ->
                    drawCircle(fill.copy(alpha = a), rad, center + androidx.compose.ui.geometry.Offset(dx, dy))
                    drawCircle(c.copy(alpha = a), rad, center + androidx.compose.ui.geometry.Offset(dx, dy), style = st)
                }
            }
        }
    }

/**
 * A game's picture, made to [shape]'s corners, with no outline and nothing written on it (its
 * system is on the floor line). When [selected], your accent just outside.
 */
@Composable
internal fun SystemFrame(
    color: Color?,
    label: String?,
    corner: androidx.compose.ui.unit.Dp,
    selected: Boolean,
    ring: Color,
    modifier: Modifier = Modifier,
    stroke: androidx.compose.ui.unit.Dp = 2.5.dp,
    /** Raised off the surface (the one you're on): a deeper edge and a softer, wider shadow. */
    lifted: Boolean = selected,
    /** Which piece this is ("games#3"), for the finish chosen in Settings (see Finish). */
    spot: String? = null,
    /** One you're not on: dimmed (inside its finish, which isn't). */
    dim: Boolean = false,
    content: @Composable () -> Unit,
) {
    val look = LocalFinish.current
    val finish = look?.takeIf { spot != null }
    Box(
        modifier.drawWithContent {
            if (finish != null) { if (finish.light) finishShadow(size.width, size.height); finishUnder(finish, false, corner.toPx(), lifted) }
            else {
            // Its thickness: a darker edge showing just below, like a tile seen from a little above.
            val edge = (if (lifted) 4.dp else 3.dp).toPx()
            drawRoundRect(
                Color(0xFF16141C),
                topLeft = androidx.compose.ui.geometry.Offset(0f, edge),
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx()),
            )
            }
            drawContent()
            if (finish != null) finishOver(finish, spot, false, corner.toPx(), lifted)
            if (selected) {
                val w = stroke.toPx()
                val o = 5.dp.toPx() + w / 2f
                drawRoundRect(
                    ring, topLeft = androidx.compose.ui.geometry.Offset(-o, -o),
                    size = androidx.compose.ui.geometry.Size(size.width + 2 * o, size.height + 2 * o),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx() + o),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w),
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize().quietDim(dim && look != null, look).clip(RoundedCornerShape(corner))) {
            content()
        }
    }
}

/** A case's name up its spine, over a little shade so it reads on any art. [top]: room kept at the top (an app's icon). */
@Composable
private fun SpineWords(title: String, high: androidx.compose.ui.unit.Dp, top: androidx.compose.ui.unit.Dp, small: Boolean, dark: Float) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.10f), 1f to Color.Black.copy(alpha = 0.52f)))
            // (Rounded a little: lit down its left side, in shade down its right.)
            drawRect(Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.30f), 0.14f to Color.White.copy(alpha = 0.03f), 0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)))
            if (dark > 0f) drawRect(Color.Black.copy(alpha = dark))
        },
        contentAlignment = Alignment.Center,
    ) {
        val pad = if (small) 8.dp else 14.dp
        Text(
            title, color = Color.White, fontSize = if (small) 11.sp else 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.85f), blurRadius = 6f)),
            // Reading up from the bottom.
            modifier = Modifier.offset(y = top / 2).requiredWidth((high - pad * 2 - top).coerceAtLeast(10.dp)).graphicsLayer { rotationZ = -90f },
        )
    }
}

/** A plain spine or case in [color] (a folder, an app, or a game without a picture). */
@Composable
internal fun PlainCase(color: Color, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) = Box(
    Modifier.fillMaxSize().background(Brush.verticalGradient(0f to androidx.compose.ui.graphics.lerp(color, Color.Black, 0.30f), 1f to androidx.compose.ui.graphics.lerp(color, Color.Black, 0.72f))),
    content = content,
)

/**
 * The games in one of the layouts other than the bubbles. Touch picks a game (or, the one you're
 * on, plays it); a long press opens its options. While a game is starting ([launching] 0–1),
 * the rest fade and its disc or cartridge rises off the top of the screen (or drops off the
 * bottom, [liftDown]), as in the bubbles.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameLayout(
    layout: GamesLayout,
    /** Which screen this is ("games" or "apps"), for the Lit background's light. */
    spotKey: String = "games",
    count: Int,
    selected: Int,
    facts: GameFacts,
    onSelect: (Int) -> Unit,
    onActivate: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
    ring: Color,
    launching: Float?,
    liftDown: Boolean,
    launchPiece: (@Composable (t: Float) -> Unit)?,
    modifier: Modifier = Modifier,
    /** On the Shelf: what a case's spine looks like, under its name (otherwise [item], cut to it), and room for something at its top. */
    spine: (@Composable (index: Int) -> Unit)? = null,
    spineTop: androidx.compose.ui.unit.Dp = 0.dp,
    item: @Composable (index: Int) -> Unit,
) {
    fun ramp(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    val fadeOut = launching?.let { ramp(it, 0f, 0.176f) } ?: 0f
    LitChosen(spotKey, selected, if (count > 0) facts.color(selected.coerceIn(0, count - 1)) else null)
    val finish = LocalFinish.current
    fun away(i: Int) = i != selected && launching == null
    val cascade = LocalCascade.current
    val liftPx = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.toPx() }
    fun Modifier.tap(i: Int, light: Boolean = true) = (if (light) litSpot(spotKey, i) else this)
        // (With a finish, the picture dims inside it: see SystemFrame.)
        .quietDim(away(i) && finish == null)
        .cascadePiece(cascade, spotKey, i, liftPx)
        .combinedClickable(
        interactionSource = MutableInteractionSource(), indication = null,
        onLongClick = { onLongPress(i) },
    ) { if (i == selected) onActivate(i) else onSelect(i) }

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        // Short (searching, with the keyboard below): tighter spacing, no reflections.
        val compact = maxHeight < 360.dp
        val w = maxWidth
        val h = maxHeight
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - fadeOut }) {
            when (layout) {
                GamesLayout.SHELF -> {
                    val pos by animateFloatAsState(selected.toFloat(), spring(0.9f, 260f), label = "shelf")
                    val coverH = h * (if (compact) 0.62f else 0.55f)
                    val coverW = coverH / 1.4f
                    val spineW = if (compact) 30.dp else 44.dp
                    val floorY = if (compact) 14.dp + coverH else h * 0.75f
                    // Room either side of the one that's out, and between the ones that aren't.
                    val air = if (compact) 9.dp else 14.dp
                    val gap = 3.dp
                    // How far round each is: 0 its spine, 1 facing you. A quarter turn, so what shows of it is part spine, part front.
                    fun facing(i: Int) = (1f - abs(i - pos)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                    fun turn(i: Int) = facing(i) * (Math.PI / 2).toFloat()
                    fun wide(i: Int) = coverW * kotlin.math.sin(turn(i)) + spineW * cos(turn(i))
                    val at = pos.toInt().coerceIn(0, (count - 1).coerceAtLeast(0))
                    val lo = (at - 9).coerceAtLeast(0)
                    val hi = (at + 10).coerceAtMost(count - 1)
                    val left = HashMap<Int, androidx.compose.ui.unit.Dp>()
                    var x = 0.dp
                    for (i in lo..hi) { val a = air * facing(i); left[i] = x + a; x += wide(i) + gap + a * 2 }
                    fun middle(i: Int) = left.getValue(i) + wide(i) / 2
                    val t = (pos - at).coerceIn(0f, 1f)
                    // (The one you're on in the middle; between two, on its way from one to the other.)
                    val shift = if (count == 0) 0.dp else w / 2 - (if (at < hi) middle(at) * (1f - t) + middle(at + 1) * t else middle(at))
                    // The shelf's edge, and its front falling away below.
                    Box(
                        Modifier.offset(y = floorY).fillMaxWidth().height(if (compact) 26.dp else 58.dp).drawBehind {
                            drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.07f), 1f to Color.Transparent))
                            drawRect(
                                Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.10f), 0.5f to Color.White.copy(alpha = 0.42f), 1f to Color.White.copy(alpha = 0.10f)),
                                size = androidx.compose.ui.geometry.Size(this.size.width, 2.5.dp.toPx()),
                            )
                        },
                    )
                    // The one that's out drawn last.
                    for (i in (lo..hi).sortedByDescending { abs(it - pos) }) androidx.compose.runtime.key(i) {
                        val o = facing(i)
                        val a = turn(i)
                        // (Not all quite the same height, as on a real shelf; always the same for each game.)
                        val tall = 0.90f + 0.02f * (abs(facts.title(i).hashCode()) % 5)
                        val high = coverH * (tall + (1f - tall) * o)
                        Box(
                            Modifier.offset(left.getValue(i) + shift, floorY - high).size(wide(i), high).tap(i)
                                .then(if (o > 0.6f) Modifier.stackBehind(facts.stack(i), facts.color(i), 5.dp) else Modifier),
                        ) {
                            if (o < 0.999f) SystemFrame(
                                facts.color(i), null, 3.dp, false, ring,
                                Modifier.width(spineW).fillMaxHeight().graphicsLayer { transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f); scaleX = cos(a) },
                                lifted = false, spot = "$spotKey#$i", dim = away(i),
                            ) {
                                (spine ?: item)(i)
                                SpineWords(facts.title(i), high, spineTop, compact, dark = 0.5f * o)
                            }
                            if (o > 0.001f) SystemFrame(
                                facts.color(i), null, 5.dp, false, ring,
                                Modifier.align(Alignment.CenterEnd).wrapContentWidth(Alignment.End, unbounded = true).width(coverW).fillMaxHeight()
                                    .graphicsLayer { transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f); scaleX = kotlin.math.sin(a) },
                                lifted = i == selected, spot = "$spotKey#$i",
                            ) {
                                item(i)
                                // The case's fold down its left edge, and in shadow while it's still turning.
                                Box(Modifier.fillMaxSize().drawBehind {
                                    drawRect(Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.30f), 0.6f to Color.White.copy(alpha = 0.04f), 1f to Color.Black.copy(alpha = 0.30f), endX = 9.dp.toPx()), size = androidx.compose.ui.geometry.Size(9.dp.toPx(), this.size.height))
                                    if (o < 1f) drawRect(Color.Black.copy(alpha = 0.6f * (1f - o)))
                                })
                            }
                        }
                    }
                }
                GamesLayout.GRID -> {
                    val size by GamesLayout.gridSize.collectAsState()
                    // As many rows as the setting asks, or as fit (searching leaves less room).
                    val padTop = if (compact) 14.dp else 65.dp
                    val padBottom = if (compact) 54.dp else 94.dp
                    // (Squares down to 60dp, with the 14dp gaps four rows use, so Small keeps its four rows on the
                    // Thor's bottom screen, 470dp tall; searching, with the keyboard up, still drops to what fits.)
                    val least = if (compact) 72.dp else 60.dp
                    val fit = ((h - padTop - padBottom + 14.dp) / (least + 14.dp)).toInt().coerceIn(1, 4)
                    GamesLayout.fitRows = fit
                    val rows = remember(size, fit) { GamesLayout.gridRows() }
                    val state = rememberLazyGridState()
                    LaunchedEffect(selected, rows) {
                        // Keep a column of room to the left of the one you're on.
                        val col = selected / rows
                        state.animateScrollToItem(((col - 1).coerceAtLeast(0)) * rows)
                    }
                    LazyHorizontalGrid(
                        GridCells.Fixed(rows), state = state,
                        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = padTop, bottom = padBottom),
                        horizontalArrangement = Arrangement.spacedBy(if (rows >= 4) 14.dp else 18.dp),
                        verticalArrangement = Arrangement.spacedBy(if (rows >= 4) 14.dp else 18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count) { i ->
                            val isSel = i == selected
                            val lift by animateFloatAsState(if (isSel) 1.05f else 1f, label = "lift")
                            // Squares with gently rounded corners, in the bubbles' outline.
                            SystemFrame(
                                facts.color(i), null, 8.dp, false, ring,
                                Modifier.fillMaxHeight().aspectRatio(1f).graphicsLayer { scaleX = lift; scaleY = lift }
                                    .tap(i).stackBehind(facts.stack(i), facts.color(i), 8.dp),
                                lifted = isSel, spot = "$spotKey#$i", dim = away(i),
                            ) { item(i) }
                        }
                    }
                    // The one you're on: its name (and time played) along the bottom.
                    // (Its name is on the floor line along the bottom, for every layout: FloorLine.)
                }
                GamesLayout.LIST -> {
                    val state = rememberLazyListState()
                    LaunchedEffect(selected) { state.animateScrollToItem((selected - 3).coerceAtLeast(0)) }
                    LazyColumn(
                        state = state,
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = if (compact) 10.dp else 60.dp, bottom = if (compact) 12.dp else 64.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count) { i ->
                            val isSel = i == selected
                            Row(
                                Modifier.fillMaxWidth().height(62.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSel) Color(0xFF1C1A20).copy(alpha = if (finish != null) 0.72f else 1f) else Color.Transparent)
                                    .then(if (isSel) Modifier.finishRow(finish, "$spotKey#$i", 14.dp) else Modifier)
                                    .tap(i).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SystemFrame(facts.color(i), null, 9.dp, false, ring, Modifier.size(50.dp).stackBehind(facts.stack(i), facts.color(i), 9.dp, StackKind.SIDE), stroke = 2.dp, lifted = false, spot = "$spotKey#$i", dim = away(i)) { item(i) }
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f).quietWords(away(i) && finish != null)) {
                                    Text(
                                        facts.title(i), color = if (isSel) Color.White else Color(0xFFCFC8BD),
                                        fontSize = 17.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    // The system's name in its colour, softened (as inside the pictures elsewhere).
                                    Text(
                                        facts.system(i).uppercase(),
                                        style = SystemNameStyle.let { st -> facts.color(i)?.let { st.copy(color = SystemColors.readable(it).copy(alpha = 0.85f)) } ?: st },
                                        maxLines = 1, modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                facts.played(i)?.let { Text(it, color = Color(0xFF6D665E), fontSize = 12.sp, maxLines = 1) }
                            }
                        }
                    }
                }
                GamesLayout.WHEEL -> {
                    // A dark dial half off the left edge, round pictures round its rim. Turning it
                    // brings the next one to the pointer (three o'clock), named beside it.
                    val pos by animateFloatAsState(selected.toFloat(), spring(0.86f, 260f), label = "wheel")
                    val big = if (compact) 78.dp else 104.dp
                    val small = if (compact) 46.dp else 62.dp
                    // (Small enough that the lowest picture clears the rule over the name.)
                    val radius = (h * (if (compact) 0.40f else 0.355f)).coerceAtMost(w * 0.40f)
                    val cx = w * 0.06f
                    // (Higher than the middle: the name's along the bottom left, under it.)
                    val cy = if (compact) (h + 24.dp) / 2f else (h - 32.dp) / 2f
                    val step = if (compact) 30f else 24f // degrees between pictures round the rim
                    val extra = if (compact) 14f else 9f
                    // The dial itself: a dark disc that fades softly into the surface at its edge (no hard rim).
                    Box(
                        Modifier.offset(cx - radius - 70.dp, cy - radius - 70.dp).size((radius + 70.dp) * 2f)
                            .drawBehind {
                                val r = size.minDimension / 2f
                                drawCircle(
                                    Brush.radialGradient(
                                        // A touch lighter than the surface (even the Lit one), so it still reads as a dial.
                                        0f to Color(0xFF1A181F).copy(alpha = 0.95f), 0.6f to Color(0xFF222028).copy(alpha = 0.92f),
                                        0.78f to Color(0xFF28262E).copy(alpha = 0.8f), 0.9f to Color(0xFF25232B).copy(alpha = 0.35f),
                                        1f to Color.Transparent, center = center, radius = r,
                                    ),
                                    radius = r,
                                )
                                // A faint rim just outside the pictures, brightest by the pointer and fading
                                // away round the dial, so its shape reads without a hard edge.
                                val rim = (radius + big / 2f + 16.dp).toPx()
                                drawCircle(
                                    Brush.radialGradient(
                                        0f to Color.White.copy(alpha = 0.16f), 1f to Color.Transparent,
                                        center = center + androidx.compose.ui.geometry.Offset(rim, 0f), radius = rim * 1.1f,
                                    ),
                                    radius = rim, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()),
                                )
                                // The top screen's light, falling across the dial's top.
                                if (finish?.light == true) {
                                    val from = center + androidx.compose.ui.geometry.Offset(rim * 0.55f, -rim * 0.95f)
                                    drawCircle(
                                        Brush.radialGradient(0f to Color.White.copy(alpha = 0.06f), 1f to Color.Transparent, center = from, radius = rim),
                                        radius = rim,
                                    )
                                }
                            },
                    )
                    // Where the light and the brackets stay: the pointer. The dial turns beneath it, so the
                    // light doesn't travel round with the pictures; the next one turns into it.
                    if (selected in 0 until count) Box(
                        Modifier.offset(cx + radius - big / 2f, cy - big / 2f).size(big).litSpot(spotKey, selected),
                    )
                    val lo = (pos - 8).roundToInt().coerceAtLeast(0)
                    val hi = (pos + 8).roundToInt().coerceAtMost(count - 1)
                    for (i in lo..hi) {
                        val d = i - pos
                        // Extra room either side of the one at the pointer, so its neighbours don't crowd it.
                        val deg = d * step + kotlin.math.sign(d) * extra * abs(d).coerceAtMost(1f)
                        val angle = Math.toRadians(deg.toDouble())
                        if (abs(deg) > 100f) continue
                        val near = (1f - abs(d)).coerceIn(0f, 1f)
                        val scale = (small + (big - small) * near) / big
                        val x = cx + radius * cos(angle).toFloat()
                        val y = cy + radius * kotlin.math.sin(angle).toFloat()
                        // (Gone before they'd reach the header or the name.)
                        val alpha = (1f - 0.14f * (abs(d) - 1f).coerceAtLeast(0f)).coerceIn(0.15f, 1f) * (if (compact) 1f else ((78f - abs(deg)) / 16f).coerceIn(0f, 1f))
                        SystemFrame(
                            facts.color(i), null, big / 2f, false, ring,
                            Modifier.offset(x - big / 2f, y - big / 2f).size(big)
                                .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                                // (Inside its tap, so the stack's back layers lift and fade with it between games and apps.)
                                .tap(i, light = false)
                                .stackBehind(facts.stack(i), facts.color(i), 0.dp, StackKind.ROUND),
                            lifted = i == selected, spot = "$spotKey#$i", dim = away(i),
                        ) { item(i) }
                    }
                    // The pointer, and the name of the one at it.
                    if (selected in 0 until count) {
                        val tip = cx + radius + big / 2f + 14.dp
                        Box(Modifier.offset(tip, cy - 1.5.dp).size(26.dp, 3.dp).background(Color.White, RoundedCornerShape(2.dp)))
                        // (Its name is on the floor line along the bottom now, as in the other layouts.)
                        if (false) Column(
                            // The first line's middle level with the pointer, whether or not there's a line below.
                            Modifier.offset(tip + 40.dp, cy - 14.dp).width(w - tip - 40.dp - 18.dp),
                        ) {
                            Text(
                                facts.title(selected), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraLight,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 30.sp,
                                style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, 
                                    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                                        androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
                                    ),
                                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                            Text(
                                (listOfNotNull(facts.system(selected).takeIf { facts.named && it.isNotBlank() }, facts.played(selected)?.let { "$it played" }).joinToString(" · ")).uppercase(),
                                color = ring, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
                GamesLayout.BUBBLES -> Unit
            }
        }
        // Starting a game: its disc or cartridge grows in the middle, then lifts off.
        if (launching != null && launchPiece != null) {
            val grow = ramp(launching, 0f, 0.152f)
            val rise = ramp(launching, 0.128f, 0.328f).let { it * it * it }
            Box(
                Modifier.align(Alignment.Center).size(h * 0.5f)
                    .graphicsLayer {
                        val s = 0.7f + 0.5f * (1f - (1f - grow) * (1f - grow) * (1f - grow))
                        scaleX = s; scaleY = s
                        alpha = grow.coerceAtLeast(0.01f)
                        val travel = size.height + h.toPx() / 2f
                        translationY = if (liftDown) travel * rise else -travel * rise
                    },
                contentAlignment = Alignment.Center,
            ) { launchPiece(launching) }
        }
    }
}


/** The note that shows for a moment at the top after a pinch changes the size. */
internal val sizeNote = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Long>?>(null)

/**
 * Two fingers pinched apart or together on the games or apps screen: Bubbles or Grid one size
 * bigger or smaller (saved, as in Settings). One finger is left alone, for scrolling and tapping.
 */
fun Modifier.pinchToResize(layout: GamesLayout, context: Context): Modifier =
    if (layout != GamesLayout.BUBBLES && layout != GamesLayout.GRID) this
    else pointerInput(layout) {
        awaitEachGesture {
            // How far the fingers have spread (or closed) since the last step, from every finger
            // on the screen (so it doesn't matter which touched first, or if a third joins).
            var zoom = 1f
            var pinching = false
            while (true) {
                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val down = ev.changes.count { it.pressed }
                if (down == 0) break
                if (down < 2) {
                    // Back to one finger after a pinch: that finger stays the pinch's (no scroll or tap).
                    if (pinching) ev.changes.forEach { it.consume() }
                    continue
                }
                pinching = true
                zoom *= ev.calculateZoom().takeIf { it.isFinite() && it > 0f } ?: 1f
                if (zoom > 1.18f || zoom < 0.85f) {
                    GamesLayout.stepSize(context, layout, bigger = zoom > 1f)
                    zoom = 1f
                }
                ev.changes.forEach { it.consume() }
            }
        }
    }

/** The pinch note: the new size, for a moment, at the top. */
@Composable
fun SizeNote(modifier: Modifier = Modifier) {
    val note by sizeNote.collectAsState()
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) {
        val n = note ?: return@LaunchedEffect
        // Only just after the pinch: not again each time a screen with the note comes up
        // (switching between games and apps showed the last one again).
        val left = 1_400L - (android.os.SystemClock.uptimeMillis() - n.second)
        if (left <= 0) return@LaunchedEffect
        shown = n.first
        kotlinx.coroutines.delay(left)
        shown = null
    }
    val a by animateFloatAsState(if (shown != null) 1f else 0f, label = "note")
    var last by remember { mutableStateOf("") }
    shown?.let { last = it }
    if (a > 0f) Box(
        modifier.graphicsLayer { alpha = a }
            .background(Color.Black, RoundedCornerShape(50))
            .border(1.dp, Color(0xFF333333), RoundedCornerShape(50))
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) { Text(last, color = Color.White, fontSize = 15.sp, maxLines = 1) }
}

/** The shape of the corner brackets round the one you're on, for [SelectionRing]. */
sealed class RingShape {
    object Circle : RingShape()
    /** A frame's corner and its outline's width, as in [SystemFrame]. */
    class Frame(val corner: androidx.compose.ui.unit.Dp, val stroke: androidx.compose.ui.unit.Dp) : RingShape()

    companion object {
        /** The brackets for [layout]. */
        fun of(layout: GamesLayout): RingShape? = when (layout) {
            GamesLayout.BUBBLES -> Circle
            GamesLayout.GRID -> Frame(8.dp, 2.5.dp)
            GamesLayout.SHELF -> Frame(5.dp, 3.dp)
            GamesLayout.LIST -> Frame(14.dp, 0.dp)
            GamesLayout.WHEEL -> Circle
        }
    }
}

/**
 * Corner brackets, like a camera's focus, round [r] (a rounded box with corner [corner]; a circle
 * when [round]): [out] outside it. Four arcs on the diagonals for a circle.
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.cornerBrackets(
    r: androidx.compose.ui.geometry.Rect, color: Color, out: Float, corner: Float, round: Boolean = false, width: Float? = null, armLength: Float? = null,
) {
    val w = width ?: 3.dp.toPx()
    val st = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    if (round) {
        val rad = minOf(r.width, r.height) / 2f + out + w / 2f
        val tl = androidx.compose.ui.geometry.Offset(r.center.x - rad, r.center.y - rad)
        val sz = androidx.compose.ui.geometry.Size(rad * 2f, rad * 2f)
        for (k in 0 until 4) drawArc(color, 45f + 90f * k - 22f, 44f, false, tl, sz, style = st)
        return
    }
    val l = r.left - out - w / 2f; val t = r.top - out - w / 2f
    val rr = r.right + out + w / 2f; val b = r.bottom + out + w / 2f
    val cr = (corner + out + w / 2f).coerceAtMost(minOf(rr - l, b - t) / 2f)
    val arm = armLength?.let { cr + it } ?: (minOf(rr - l, b - t) * 0.26f).coerceIn(cr + 6.dp.toPx(), cr + 26.dp.toPx())
    val path = androidx.compose.ui.graphics.Path()
    val d = cr * 2f
    fun box(x: Float, y: Float) = androidx.compose.ui.geometry.Rect(x, y, x + d, y + d)
    // Each corner a true quarter circle, the same curve as the frame inside it.
    path.moveTo(l, t + arm); path.lineTo(l, t + cr); path.arcTo(box(l, t), 180f, 90f, false); path.lineTo(l + arm, t)
    path.moveTo(rr - arm, t); path.lineTo(rr - cr, t); path.arcTo(box(rr - d, t), 270f, 90f, false); path.lineTo(rr, t + arm)
    path.moveTo(rr, b - arm); path.lineTo(rr, b - cr); path.arcTo(box(rr - d, b - d), 0f, 90f, false); path.lineTo(rr - arm, b)
    path.moveTo(l + arm, b); path.lineTo(l + cr, b); path.arcTo(box(l, b - d), 90f, 90f, false); path.lineTo(l, b - arm)
    drawPath(path, color, style = st)
}

/**
 * Corner brackets in your accent (the stick lights' colour) round the game or app you're on. They
 * ride along with it as it scrolls, and pinch in onto each new one as you move, rather than
 * sliding across the screen.
 */
@Composable
fun SelectionRing(key: String, layout: GamesLayout, visible: Boolean, ring: Color, modifier: Modifier = Modifier) {
    val shape = RingShape.of(layout) ?: return
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Lit.moved.intValue
    val target = Lit.rect(key)?.translate(-origin)
    val id = Lit.chosen[key]
    val pinch = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(id) {
        pinch.snapTo(1f)
        pinch.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 520f))
    }
    val shown by animateFloatAsState(if (visible && target != null) 1f else 0f, androidx.compose.animation.core.tween(160), label = "ring")
    Box(
        modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                val r = target ?: return@drawBehind
                if (shown <= 0f) return@drawBehind
                // A thin white ring just outside it, and a soft pool of white light under it (the list's row is lit itself).
                if (layout == GamesLayout.LIST) return@drawBehind
                val p = pinch.value.coerceIn(0f, 1f)
                val line = 2.2.dp.toPx()
                val out = (4.dp.toPx() + line / 2f) * (1f - 0.8f * p)
                val ink = Color.White.copy(alpha = 0.95f * shown)
                if (shape is RingShape.Frame) drawRoundRect(
                    ink, topLeft = androidx.compose.ui.geometry.Offset(r.left - out, r.top - out),
                    size = androidx.compose.ui.geometry.Size(r.width + 2 * out, r.height + 2 * out),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(shape.corner.toPx() + out), style = androidx.compose.ui.graphics.drawscope.Stroke(line),
                ) else drawCircle(ink, r.width / 2f + out, r.center, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                val w = r.width * (0.82f - 0.12f * p)
                // (Nothing to light while it has no size yet: a gradient can't have no radius.)
                if (w < 2f || shown <= 0f) return@drawBehind
                val h = 16.dp.toPx()
                val at = androidx.compose.ui.geometry.Offset(r.center.x, r.bottom + 7.dp.toPx())
                scale(1f, h / w, pivot = at) {
                    drawCircle(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            0f to Color.White.copy(alpha = 0.30f * shown), 1f to Color.Transparent, center = at, radius = w / 2f,
                        ),
                        radius = w / 2f, center = at,
                    )
                }
            },
    )
}

/** The name of the one you're on, along the bottom: Grid and Shelf. */
@Composable
private fun BottomTitle(title: String, system: String?, played: String?, modifier: Modifier = Modifier) =
    FocusCaption(title, system, played, modifier.padding(start = 26.dp, end = 120.dp, bottom = 14.dp))

/**
 * The one you're on, along the bottom left: its system and time played in small capitals in your
 * accent (the stick lights' colour), its name in large thin type under them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusCaption(title: String, system: String?, played: String?, modifier: Modifier = Modifier) {
    val accent = frontAccent()
    Column(modifier) {
        val line = listOfNotNull(system?.takeIf { it.isNotBlank() }, played).joinToString(" · ").uppercase()
        if (line.isNotEmpty()) Text(line, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, maxLines = 1)
        // Too long to fit: once you've rested on it (when the top screen brings up its disc or
        // cartridge), it scrolls across, pausing at the start each time round.
        var roll by remember(title) { mutableStateOf(false) }
        LaunchedEffect(title) { kotlinx.coroutines.delay(1_600); roll = true }
        Text(
            title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.4).sp,
            maxLines = 1, overflow = if (roll) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp).then(
                if (roll) Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 2_500, velocity = 36.dp) else Modifier,
            ),
        )
    }
}

/**
 * The floor line: a thin line across the bottom, and under it the one you're on: its name in
 * bold, its system in small capitals in your accent, and on the right how long you've played it
 * and where it is in the list. The same for every layout. A name too long for the line scrolls
 * once you've rested on it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloorLine(title: String, system: String?, right: String?, modifier: Modifier = Modifier, detail: String? = null, place: String? = null) {
    if (quietLook()) {
        // ([detail] under it: its system and how long you've played it; [place] on the right: which of how many.)
        Row(
            modifier.fillMaxWidth()
                .drawBehind {
                    // Whatever's behind fades out just before the rule; all black under it.
                    val at = 18.dp.toPx() / size.height
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, at to Color.Black.copy(alpha = 0.92f), (at + 0.12f).coerceAtMost(1f) to Color.Black, 1f to Color.Black))
                    fineRule(18.dp, 20.dp)
                }
                .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                var roll by remember(title) { mutableStateOf(false) }
                LaunchedEffect(title) { kotlinx.coroutines.delay(1_600); roll = true }
                if (title.isNotEmpty()) Text(
                    title, color = Color.White, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp,
                    maxLines = 1, overflow = if (roll) TextOverflow.Clip else TextOverflow.Ellipsis,
                    modifier = if (roll) Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 2_500, velocity = 36.dp) else Modifier,
                )
                if (!detail.isNullOrEmpty()) Text(detail, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
            if (place != null) Text(place, color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 20.dp))
        }
        return
    }
    val accent = frontAccent()
    // (Black behind it, fading up, so whatever scrolls beneath it doesn't show through.)
    Column(
        modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0xF2000000), 1f to Color.Black))
            .padding(start = 26.dp, end = 26.dp, top = 18.dp, bottom = 12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
        Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
          Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            var roll by remember(title) { mutableStateOf(false) }
            LaunchedEffect(title) { kotlinx.coroutines.delay(1_600); roll = true }
            Text(
                title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp,
                maxLines = 1, overflow = if (roll) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).then(
                    if (roll) Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 2_500, velocity = 36.dp) else Modifier,
                ),
            )
            system?.takeIf { it.isNotBlank() }?.let {
                Text(it.uppercase(), color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 10.dp))
            }
          }
            right?.let { Text(it, color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 14.dp)) }
        }
    }
}

/** What A and X do, small, along the bottom right. */
@Composable
fun QuietHints(modifier: Modifier = Modifier, a: String? = "Play", x: String? = "Options", b: String? = null) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        listOfNotNull(a?.let { "A" to it }, x?.let { "X" to it }, b?.let { "B" to it }).forEach { (k, what) ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                // (It lights up when you press it, as every button prompt does.)
                RoundGlyph(k)
                Text(what, color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp)
            }
        }
    }
}

/**
 * The games and apps you're not on: a touch dimmer, in their own full colours (the one you're on
 * has a white ring: see SelectionRing). In One colour, dimmer, and all in it.
 */
internal fun Modifier.quietDim(on: Boolean, finish: FinishLook? = null): Modifier = if (!on) this else graphicsLayer {
    alpha = if (finish?.one == true) QuietLook.DIM else QuietLook.ALPHA
    (if (finish != null) finish.others() else QuietLook.vivid)?.let { renderEffect = it }
}

/** The words of the ones you're not on, in the list. */
internal fun Modifier.quietWords(on: Boolean): Modifier = if (!on) this else graphicsLayer { alpha = QuietLook.DIM }

object QuietLook {
    /** How much of them shows: enough to read and see their art, with the one you're on clearly ahead. */
    const val ALPHA = 0.92f
    const val DIM = 0.68f
    /** Their colour a touch richer, as they're small on black (Android 12 and up: the Thor's 13). */
    val vivid: androidx.compose.ui.graphics.RenderEffect? by lazy {
        if (android.os.Build.VERSION.SDK_INT < 31) null else runCatching {
            val m = android.graphics.ColorMatrix().apply { setSaturation(1.12f) }
            android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(m)).asComposeRenderEffect()
        }.getOrNull()
    }
}
