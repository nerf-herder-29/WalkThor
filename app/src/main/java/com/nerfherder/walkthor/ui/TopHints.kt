package com.nerfherder.walkthor.ui

import androidx.compose.ui.draw.drawBehind
import android.app.Activity
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow

/** What a button (or two that go together) does. [note]: what holding it does, quieter. */
data class HintKey(val keys: List<String>, val does: String, val note: String? = null) {
    constructor(key: String, does: String, note: String? = null) : this(listOf(key), does, note)
}

/**
 * What the buttons do, with Game art's look: one line along the bottom of the top screen, always
 * there, whatever the bottom screen is showing. Each lights up as you press it (or tap it there).
 */
object TopHints {
    /** What the bottom screen is showing instead of your games, and its buttons; the last one in counts. */
    private val stack = LinkedHashMap<Any, List<HintKey>>()
    val instead = MutableStateFlow<List<HintKey>?>(null)
    fun set(owner: Any, keys: List<HintKey>?) = synchronized(stack) {
        stack.remove(owner)
        if (keys != null) stack[owner] = keys
        instead.value = stack.values.lastOrNull()
    }

    internal fun code(key: String): Int? = when (key) {
        "A" -> KeyEvent.KEYCODE_BUTTON_A
        "B" -> KeyEvent.KEYCODE_BUTTON_B
        "X" -> KeyEvent.KEYCODE_BUTTON_X
        "Y" -> KeyEvent.KEYCODE_BUTTON_Y
        "L1" -> KeyEvent.KEYCODE_BUTTON_L1
        "R1" -> KeyEvent.KEYCODE_BUTTON_R1
        "SELECT" -> KeyEvent.KEYCODE_BUTTON_SELECT
        "START" -> KeyEvent.KEYCODE_BUTTON_START
        "L3" -> KeyEvent.KEYCODE_BUTTON_THUMBL
        else -> null
    }
}

/** While this is on screen (and [keys] isn't null), the top screen's line of buttons is [keys]. */
@Composable
internal fun TopHintsWhile(keys: List<HintKey>?) {
    val owner = remember { Any() }
    DisposableEffect(keys) {
        TopHints.set(owner, keys)
        onDispose { TopHints.set(owner, null) }
    }
}

/** The line of buttons: [usual], unless the bottom screen is showing something with its own. */
@Composable
internal fun BoxScope.TopHintLine(usual: List<HintKey>, modifier: Modifier = Modifier) {
    val instead by TopHints.instead.collectAsState()
    val editing by com.nerfherder.walkthor.data.Avatars.editing.collectAsState()
    val keys = instead ?: usual
    if (editing || keys.isEmpty()) return
    val activity = LocalContext.current as? Activity
    // (Closer together where there's less room, as on the Thor itself, so the last one's never cut off.)
    val tight = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 900
    val pad = if (tight) 3.dp else 8.dp
    Row(
        modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.86f), 1f to Color.Black))
            .drawBehind { fineRule(34.dp, 55.dp) }
            .padding(start = 55.dp - pad, end = 55.dp - pad, top = 42.dp, bottom = 18.dp),
        // A full set runs from edge to edge; a couple sit together on the right.
        horizontalArrangement = if (keys.size >= 5) Arrangement.SpaceBetween else Arrangement.spacedBy(14.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        keys.forEach { h ->
            Row(
                Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                    // Tapped: as if the button had been pressed.
                    val code = h.keys.lastOrNull()?.let { TopHints.code(it) } ?: return@clickable
                    val at = android.os.SystemClock.uptimeMillis()
                    activity?.dispatchKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, code, 0))
                    activity?.dispatchKeyEvent(KeyEvent(at, at + 40, KeyEvent.ACTION_UP, code, 0))
                }.padding(horizontal = pad, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(if (tight) 6.dp else 8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                var pressed = 0f
                h.keys.forEach { k ->
                    val press = rememberKeyPress(if (k == "SELECT") "SEL" else k)
                    pressed = maxOf(pressed, press)
                    TopKey(k, press)
                }
                Text(h.does, color = Color.White.copy(alpha = 0.76f + 0.24f * pressed), fontSize = 14.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
                h.note?.let { Text(it, color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false) }
            }
        }
    }
}

@Composable
private fun TopKey(name: String, press: Float) {
    val accent = frontAccent()
    val round = name.length == 1
    val shape = if (round) CircleShape else RoundedCornerShape(6.dp)
    Box(
        Modifier.height(22.dp).then(if (round) Modifier.width(22.dp) else Modifier)
            .graphicsLayer { val k = 1f + 0.10f * press; scaleX = k; scaleY = k }
            .background(accent.copy(alpha = press), shape)
            .border(1.2.dp, lerp(Color.White.copy(alpha = 0.5f), accent, press), shape)
            .padding(horizontal = if (round) 0.dp else 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name, color = lerp(Color.White, Color.Black, press), fontSize = if (round) 11.sp else 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = AppFont.family,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false), lineHeight = 12.sp,
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both),
            ),
        )
    }
}
