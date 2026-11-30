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
 * Islands below your Games island: one per console you add, each holding just that system's
 * games (and keeping up as you add more). Down off the bottom of a cloud goes to the next one; Y
 * zooms out over them all.
 */
object Islands {
    /** The consoles with an island, in the order you added them. */
    val list = MutableStateFlow<List<String>>(emptyList())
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
        save(c)
    }
    fun name(system: String?) = if (system == null) "Games" else RomLibrary.system(system)?.name ?: system
}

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
