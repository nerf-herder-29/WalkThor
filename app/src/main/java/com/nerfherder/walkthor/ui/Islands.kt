package com.nerfherder.walkthor.ui

import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.data.RomLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Islands branching off your Games island: one per console you add, each holding just that
 * system's games (and keeping up as you add more). Y on your games opens the map of them.
 */
object Islands {
    /** The consoles with an island, in the order you added them. */
    val list = MutableStateFlow<List<String>>(emptyList())
    /** The island you're on: a console, or null for all your games. */
    val current = MutableStateFlow<String?>(null)
    private var loaded = false
    private fun prefs(c: Context) = c.getSharedPreferences("islands", Context.MODE_PRIVATE)
    fun load(c: Context) {
        if (loaded) return
        loaded = true
        list.value = prefs(c).getString("list", "").orEmpty().split(',').filter { it.isNotBlank() }
    }
    private fun save(c: Context) { prefs(c).edit().putString("list", list.value.joinToString(",")).apply() }
    fun add(c: Context, system: String) { if (system !in list.value) { list.value = list.value + system; save(c) } }
    fun remove(c: Context, system: String) {
        list.value = list.value - system
        if (current.value == system) current.value = null
        save(c)
    }
    fun name(system: String?) = if (system == null) "Games" else RomLibrary.system(system)?.name ?: system
}

private sealed class Spot(val key: String) {
    object Games : Spot("games")
    object Apps : Spot("apps")
    object Add : Spot("add")
    class Console(val system: String) : Spot(system)
}

/**
 * The map: your Games island in the middle, your console islands branching off it on dotted
 * paths, Apps beside it, and a place to add another. The D-pad or stick moves between them, A goes
 * there, X takes away a console island, and B or Y closes the map.
 */
@Composable
fun IslandMap(
    counts: Map<String, Int>,
    onGo: (String?) -> Unit,
    onApps: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onClose: () -> Unit,
) {
    val accent = frontAccent()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val islands by Islands.list.collectAsState()
    val here by Islands.current.collectAsState()
    val spots = remember(islands) { listOf<Spot>(Spot.Games) + islands.map { Spot.Console(it) } + Spot.Add + Spot.Apps }
    var on by remember(spots) { mutableIntStateOf(spots.indexOfFirst { (it as? Spot.Console)?.system == here }.takeIf { it >= 0 } ?: 0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler { onClose() }
    fun pick(s: Spot) = when (s) {
        Spot.Games -> onGo(null)
        Spot.Apps -> onApps()
        Spot.Add -> onAdd()
        is Spot.Console -> onGo(s.system)
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xF2000000))
            .focusRequester(focus)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
    ) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val center = Offset(w * 0.46f, h * 0.48f)
        val rx = w * 0.32f
        val ry = h * 0.35f
        // Where each spot sits: Games in the middle, Apps out to the right, the rest round Games.
        val around = spots.filter { it is Spot.Console || it == Spot.Add }
        val place: Map<String, Offset> = remember(spots, w, h) {
            val m = HashMap<String, Offset>()
            m[Spot.Games.key] = center
            m[Spot.Apps.key] = Offset(w * 0.89f, h * 0.48f)
            val n = around.size
            around.forEachIndexed { i, s ->
                // Spread round the top, the left and the bottom (the right is Apps').
                val a = Math.toRadians((300.0 - 240.0 * (i + 0.5) / n)).toFloat()
                m[s.key] = Offset(center.x + cos(a) * rx, center.y + sin(a) * ry)
            }
            m
        }
        fun move(dx: Float, dy: Float) {
            val from = place[spots[on].key] ?: return
            var best = -1; var bestScore = Float.MAX_VALUE
            spots.forEachIndexed { i, s ->
                if (i == on) return@forEachIndexed
                val p = place[s.key] ?: return@forEachIndexed
                val vx = p.x - from.x; val vy = p.y - from.y
                val d = hypot(vx, vy)
                val along = (vx * dx + vy * dy) / d
                if (along < 0.35f) return@forEachIndexed
                val score = d * (2f - along)
                if (score < bestScore) { bestScore = score; best = i }
            }
            if (best >= 0) { on = best; com.nerfherder.walkthor.data.UiSounds.play(ctx, com.nerfherder.walkthor.data.UiSounds.Kind.MOVE) }
        }
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                val down = k.action == KeyEvent.ACTION_DOWN
                when (k.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) move(-1f, 0f); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) move(1f, 0f); true }
                    KeyEvent.KEYCODE_DPAD_UP -> { if (down) move(0f, -1f); true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) move(0f, 1f); true }
                    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (down && k.repeatCount == 0) pick(spots[on]); true }
                    KeyEvent.KEYCODE_BUTTON_X -> { if (down && k.repeatCount == 0) (spots[on] as? Spot.Console)?.let { onRemove(it.system) }; true }
                    KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BACK -> { if (k.action == KeyEvent.ACTION_UP) onClose(); true }
                    else -> false
                }
            }.focusable(),
        ) {
            // The dotted paths out from Games.
            Canvas(Modifier.fillMaxSize()) {
                spots.forEach { s ->
                    if (s == Spot.Games) return@forEach
                    val p = place[s.key] ?: return@forEach
                    val mid = Offset((center.x + p.x) / 2f, (center.y + p.y) / 2f - 30.dp.toPx())
                    val path = androidx.compose.ui.graphics.Path().apply { moveTo(center.x, center.y); quadraticTo(mid.x, mid.y, p.x, p.y) }
                    drawPath(
                        path, Color(0xFF5D5868),
                        style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 7.dp.toPx()))),
                    )
                }
            }
            spots.forEachIndexed { i, s ->
                val p = place[s.key] ?: return@forEachIndexed
                val chosen = i == on
                val size = when (s) { Spot.Games -> 125.dp; Spot.Apps -> 80.dp; Spot.Add -> 64.dp; else -> 90.dp }
                val sizePx = with(density) { size.toPx() }
                val colW = size + 100.dp
                val colWPx = with(density) { colW.toPx() }
                Column(
                    Modifier.offset { IntOffset((p.x - colWPx / 2).toInt(), (p.y - sizePx / 2).toInt()) }.width(colW)
                        .pointerInput(s.key) { detectTapGestures { on = i; pick(s) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                        when (s) {
                            Spot.Add -> Canvas(Modifier.fillMaxSize()) {
                                drawCircle(Color(0xFF55505A), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
                                val c = this.center; val r = size.toPx() / 6
                                drawLine(Color(0xFF8A847A), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 3.dp.toPx(), StrokeCap.Round)
                                drawLine(Color(0xFF8A847A), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 3.dp.toPx(), StrokeCap.Round)
                            }
                            else -> MiniCloud(
                                when (s) { is Spot.Console -> SystemColors.color(s.system); Spot.Apps -> SystemColors.ANDROID; else -> Color(0xFF8F7BE0) },
                                many = s == Spot.Games,
                                rainbow = s == Spot.Games,
                            )
                        }
                        if (chosen) Canvas(Modifier.fillMaxSize()) {
                            drawCircle(accent, radius = this.size.minDimension / 2f + 8.dp.toPx(), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
                        }
                    }
                    val label = when (s) { Spot.Games -> "All games"; Spot.Apps -> "Apps"; Spot.Add -> "Add island"; is Spot.Console -> Islands.name(s.system) }
                    Text(
                        label, color = if (chosen) Color.White else Color(0xFFB8B1A6), fontSize = if (s == Spot.Games) 15.sp else 12.sp,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 14.sp,
                        modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                    )
                    (s as? Spot.Console)?.let { counts[it.system] }?.let {
                        Text("$it games", color = Color(0xFF6D665E), fontSize = 10.sp)
                    }
                }
            }
            Text(
                "A go  ·  X remove an island  ·  B or Y close",
                color = Color(0xFF6D665E), fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
            )
        }
    }
}

/** A little cluster of bubbles in [color] (or many colours, for all your games). */
@Composable
private fun MiniCloud(color: Color, many: Boolean, rainbow: Boolean) {
    val palette = listOf(Color(0xFFE0662A), Color(0xFF7A2AD0), Color(0xFF2A6AD0), Color(0xFF3D8A2A), Color(0xFFB06A1E), Color(0xFF1A7A8A), Color(0xFFC0392B))
    Canvas(Modifier.fillMaxSize()) {
        val n = if (many) 11 else 7
        val unit = size.minDimension / 11f
        for (i in 0 until n) {
            val a = i * 2.4f
            val d = kotlin.math.sqrt(i.toFloat()) * unit * 1.75f
            val r = unit * (1.05f - 0.12f * kotlin.math.sqrt(i.toFloat())).coerceAtLeast(0.5f)
            val c = Offset(center.x + cos(a) * d, center.y + sin(a) * d * 0.9f)
            val base = if (rainbow) palette[i % palette.size] else color
            drawCircle(Color.Black, r + 2.5f, c)
            drawCircle(Brush.linearGradient(listOf(lerpColor(base, Color.White, 0.35f), base, lerpColor(base, Color.Black, 0.6f)), c - Offset(r, r), c + Offset(r, r)), r, c)
            drawCircle(if (rainbow) palette[(i + 3) % palette.size] else lerpColor(color, Color.White, 0.2f), r + 2.5f, c, style = Stroke(1.5f))
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

/**
 * Adding a console island: the systems you have games for, with how many, and which already have
 * an island. Up and down move, A adds, B goes back.
 */
@Composable
fun AddIsland(counts: Map<String, Int>, onAdd: (String) -> Unit, onClose: () -> Unit) {
    val accent = frontAccent()
    val islands by Islands.list.collectAsState()
    val systems = remember(counts) { counts.keys.sortedBy { Islands.name(it).lowercase() } }
    var on by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler { onClose() }
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B0A0D)).padding(horizontal = 24.dp, vertical = 22.dp)
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                val down = k.action == KeyEvent.ACTION_DOWN
                when (k.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> { if (down && systems.isNotEmpty()) on = (on - 1).coerceAtLeast(0); true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { if (down && systems.isNotEmpty()) on = (on + 1).coerceAtMost(systems.lastIndex); true }
                    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (down && k.repeatCount == 0) systems.getOrNull(on)?.takeIf { it !in islands }?.let(onAdd); true
                    }
                    KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (k.action == KeyEvent.ACTION_UP) onClose(); true }
                    else -> false
                }
            }.focusable(),
    ) {
        Text("Add a console island", color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("Your systems with games", color = Color(0xFF8A847A), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        Column(Modifier.weight(1f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            systems.forEachIndexed { i, sys ->
                val chosen = i == on
                val added = sys in islands
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (chosen) accent.copy(alpha = 0.12f) else Color.Transparent)
                        .pointerInput(sys) { detectTapGestures { on = i; if (!added) onAdd(sys) } }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(SystemColors.color(sys)))
                    Text(
                        Islands.name(sys), color = if (added) Color(0xFF6D665E) else Color.White, fontSize = 15.sp,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.padding(start = 14.dp).weight(1f),
                    )
                    Text("${counts[sys] ?: 0} games" + if (added) " · added" else "", color = Color(0xFF8A847A), fontSize = 12.sp)
                }
            }
        }
        Text("A add  ·  B back", color = Color(0xFF6D665E), fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
    }
}
