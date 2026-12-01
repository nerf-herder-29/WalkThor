package com.nerfherder.walkthor.ui

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
    SHELF("Shelf", "A row of covers on a glossy shelf: left and right flick through"),
    GRID("Grid", "A grid of covers, five across"),
    LIST("List", "A list with each game’s icon, name, system and time played: up and down"),
    WHEEL("Wheel", "Names round a wheel, with the game’s picture beside it: up and down");

    companion object {
        val current = MutableStateFlow(BUBBLES)
        private fun prefs(c: Context) = c.getSharedPreferences("games_layout", Context.MODE_PRIVATE)
        fun load(c: Context) {
            current.value = runCatching { valueOf(prefs(c).getString("layout", null) ?: "BUBBLES") }.getOrDefault(BUBBLES)
        }
        fun set(c: Context, l: GamesLayout) {
            current.value = l
            prefs(c).edit().putString("layout", l.name).apply()
        }

        /** Where the D-pad goes from [selected] in [layout] ([dx], [dy]): null off the edge. */
        fun step(layout: GamesLayout, selected: Int, count: Int, dx: Int, dy: Int): Int? {
            val to = when (layout) {
                GamesLayout.BUBBLES -> return null
                GamesLayout.SHELF -> if (dy != 0) return null else selected + dx
                GamesLayout.GRID -> if (dx != 0) {
                    // Along the row only (off the right of the last one: over to apps).
                    val col = selected % GRID_COLS
                    if (col + dx !in 0 until GRID_COLS) return null else selected + dx
                } else selected + dy * GRID_COLS
                GamesLayout.LIST, GamesLayout.WHEEL -> if (dx != 0) return null else selected + dy
            }
            return to.takeIf { it in 0 until count }
        }
    }
}

const val GRID_COLS = 5

/** Facts about game [i] for the layouts that show words: its name, system and time played. */
class GameFacts(val title: (Int) -> String, val system: (Int) -> String, val played: (Int) -> String?)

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
    item: @Composable (index: Int) -> Unit,
) {
    fun ramp(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    val fadeOut = launching?.let { ramp(it, 0f, 0.176f) } ?: 0f
    fun Modifier.tap(i: Int) = combinedClickable(
        interactionSource = MutableInteractionSource(), indication = null,
        onLongClick = { onLongPress(i) },
    ) { if (i == selected) onActivate(i) else onSelect(i) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - fadeOut }) {
            when (layout) {
                GamesLayout.SHELF -> {
                    val pos by animateFloatAsState(selected.toFloat(), spring(0.86f, 300f), label = "shelf")
                    val coverW = h * 0.36f
                    val coverH = coverW * 1.4f
                    val floorY = 64.dp + coverH
                    val lo = (pos - 5).roundToInt().coerceAtLeast(0)
                    val hi = (pos + 5).roundToInt().coerceAtMost(count - 1)
                    // The floor's line.
                    Box(
                        Modifier.offset(y = floorY + 4.dp).fillMaxWidth().height(1.5.dp)
                            .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.15f), Color.Transparent))),
                    )
                    // Back to front: the one you're on drawn last.
                    for (i in (lo..hi).sortedByDescending { abs(it - pos) }) {
                        val d = i - pos
                        val near = d.coerceIn(-1f, 1f)
                        val x = w / 2 + coverW * 0.78f * near + coverW * 0.46f * (d - near) - coverW / 2
                        val turn = -48f * near
                        val scale = 1f - 0.22f * abs(near)
                        val fade = (1f - 0.12f * (abs(d) - 1f).coerceAtLeast(0f)).coerceIn(0.2f, 1f)
                        val isSel = i == selected
                        // Both turn about the bottom edge; the reflection flips there, so it hangs below the floor.
                        fun Modifier.place(mirror: Boolean) = offset(x, if (mirror) floorY + 6.dp - coverH else floorY - coverH)
                            .size(coverW, coverH)
                            .graphicsLayer {
                                rotationY = turn
                                scaleX = scale; scaleY = if (mirror) -scale else scale
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                                cameraDistance = 12f * density
                                alpha = if (mirror) 0.3f * fade else fade
                                if (mirror) compositingStrategy = CompositingStrategy.Offscreen
                            }
                        // Its reflection in the floor, fading out.
                        Box(
                            Modifier.place(true).clip(RoundedCornerShape(10.dp))
                                .drawWithContent {
                                    drawContent()
                                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black), blendMode = BlendMode.DstIn)
                                },
                        ) { item(i) }
                        Box(
                            Modifier.place(false)
                                .shadow(if (isSel) 30.dp else 16.dp, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .then(if (isSel) Modifier.border(4.dp, ring, RoundedCornerShape(10.dp)) else Modifier)
                                .tap(i),
                        ) { item(i) }
                    }
                    if (selected in 0 until count) NamePlate(
                        facts.title(selected), facts.system(selected),
                        Modifier.align(Alignment.TopCenter).offset(y = floorY + coverH * 0.36f),
                    )
                }
                GamesLayout.GRID -> {
                    val state = rememberLazyGridState()
                    LaunchedEffect(selected) {
                        val row = selected / GRID_COLS
                        state.animateScrollToItem(((row - 1).coerceAtLeast(0)) * GRID_COLS)
                    }
                    LazyVerticalGrid(
                        GridCells.Fixed(GRID_COLS), state = state,
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count) { i ->
                            val isSel = i == selected
                            val lift by animateFloatAsState(if (isSel) 1.05f else 1f, label = "lift")
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer { scaleX = lift; scaleY = lift }) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(0.75f)
                                        .shadow(if (isSel) 22.dp else 10.dp, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(if (isSel) Modifier.border(4.dp, ring, RoundedCornerShape(12.dp)) else Modifier)
                                        .tap(i),
                                ) { item(i) }
                                Text(
                                    facts.title(i), color = if (isSel) Color.White else Color(0xFF8A847A),
                                    fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }
                GamesLayout.LIST -> {
                    val state = rememberLazyListState()
                    LaunchedEffect(selected) { state.animateScrollToItem((selected - 3).coerceAtLeast(0)) }
                    LazyColumn(
                        state = state,
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 54.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count) { i ->
                            val isSel = i == selected
                            Row(
                                Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(14.dp))
                                    .background(if (isSel) Color(0xFF1C1A20) else Color.Transparent)
                                    .drawWithContent {
                                        drawContent()
                                        if (isSel) drawRect(ring, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height))
                                    }
                                    .tap(i).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) { item(i) }
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        facts.title(i), color = if (isSel) Color.White else Color(0xFFCFC8BD),
                                        fontSize = 17.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(facts.system(i), color = Color(0xFF8A847A), fontSize = 12.sp, maxLines = 1)
                                }
                                facts.played(i)?.let { Text(it, color = Color(0xFF6D665E), fontSize = 12.sp, maxLines = 1) }
                            }
                        }
                    }
                }
                GamesLayout.WHEEL -> {
                    val pos by animateFloatAsState(selected.toFloat(), spring(0.86f, 300f), label = "wheel")
                    // The game you're on, its picture on the left, fading into the wheel.
                    if (selected in 0 until count) Box(
                        Modifier.offset(x = 18.dp, y = 52.dp).size(w * 0.46f, h - 70.dp)
                            .clip(RoundedCornerShape(22.dp)).tap(selected),
                    ) {
                        item(selected)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
                        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                            Text(facts.system(selected), color = Color(0xFFCFC8BD), fontSize = 13.sp)
                            facts.played(selected)?.let { Text("$it played", color = Color(0xFF8A847A), fontSize = 12.sp) }
                        }
                    }
                    val cx = w * 0.74f
                    val cy = h * 0.52f
                    val rowH = 50.dp
                    val lo = (pos - 6).roundToInt().coerceAtLeast(0)
                    val hi = (pos + 6).roundToInt().coerceAtMost(count - 1)
                    // The ring round the one you're on.
                    Box(
                        Modifier.offset(cx - w * 0.22f, cy - 30.dp).size(w * 0.44f, 60.dp)
                            .border(3.dp, ring, RoundedCornerShape(30.dp)),
                    )
                    for (i in lo..hi) {
                        val d = i - pos
                        val angle = d * 0.2f
                        val y = cy + rowH * d * 1.15f - 30.dp
                        val bend = w * 0.12f * (1f - cos(angle.coerceIn(-1.4f, 1.4f)))
                        val near = (1f - abs(d)).coerceIn(0f, 1f)
                        val alpha = (1f - 0.17f * abs(d)).coerceIn(0f, 1f)
                        if (alpha <= 0f) continue
                        Box(
                            Modifier.offset(cx - w * 0.22f + bend, y).size(w * 0.44f, 60.dp)
                                .graphicsLayer { this.alpha = alpha }.tap(i),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                facts.title(i).uppercase(), color = Color.White.copy(alpha = 0.6f + 0.4f * near),
                                fontSize = (17 + 9 * near).sp, fontWeight = if (near > 0.5f) FontWeight.Bold else FontWeight.SemiBold,
                                letterSpacing = 0.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 18.dp),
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

