package com.nerfherder.walkthor.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BACK = "⌫"
private const val SPACE = "space"
private const val DONE = "Done"
private val ROWS = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "'"),
    listOf("z", "x", "c", "v", "b", "n", "m", "-", ":", BACK),
    listOf(SPACE, DONE),
)

/**
 * WalkThor's own small keyboard for searching your games, along the bottom of the screen (so the
 * cloud stays in view above it, unlike Android's keyboard). The D-pad or stick moves over the keys
 * and A types; X deletes, Y is a space, and B or Select closes it. Keys can be tapped too.
 */
@Composable
fun MiniKeyboard(
    onType: (String) -> Unit, onBack: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier,
    /** How tall each key is (bigger where there's room, as in Settings' Search). */
    keyHeight: androidx.compose.ui.unit.Dp = 30.dp,
) {
    val big = keyHeight > 34.dp
    val accent = frontAccent()
    // (Game art's look: keys of glass, over the art.)
    val glassy = quietLook()
    var row by remember { mutableIntStateOf(1) }
    var col by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun press(key: String) {
        when (key) {
            BACK -> onBack()
            SPACE -> onType(" ")
            DONE -> onDone()
            else -> onType(key)
        }
    }
    fun move(dr: Int, dc: Int) {
        if (dr != 0) {
            val nr = (row + dr).coerceIn(0, ROWS.lastIndex)
            // Into the last row (space, done) and back: keep roughly the same place across.
            val frac = (col + 0.5f) / ROWS[row].size
            col = (frac * ROWS[nr].size).toInt().coerceIn(0, ROWS[nr].lastIndex)
            row = nr
        }
        if (dc != 0) col = (col + dc).mod(ROWS[row].size)
    }
    Column(
        modifier.fillMaxWidth().then(if (glassy) Modifier.background(Color.Black.copy(alpha = 0.35f)) else Modifier.background(Color(0xFF0E0D11))).padding(horizontal = 10.dp, vertical = 8.dp)
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                val down = k.action == KeyEvent.ACTION_DOWN
                when (k.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> { if (down) move(-1, 0); true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) move(1, 0); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) move(0, -1); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) move(0, 1); true }
                    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (down) press(ROWS[row][col]); true }
                    KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DEL -> { if (down) onBack(); true }
                    KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SPACE -> { if (down) onType(" "); true }
                    KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START -> {
                        if (k.action == KeyEvent.ACTION_UP) onDone(); true
                    }
                    else -> {
                        // A real keyboard types too.
                        val c = k.unicodeChar
                        if (down && c > 0 && !Character.isISOControl(c)) { onType(String(Character.toChars(c)).lowercase()); true } else false
                    }
                }
            }
            .focusable(),
        verticalArrangement = Arrangement.spacedBy(if (big) 7.dp else 5.dp),
    ) {
        ROWS.forEachIndexed { r, keys ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (big) 7.dp else 5.dp)) {
                keys.forEachIndexed { c, key ->
                    val on = r == row && c == col
                    val wide = key == SPACE
                    Box(
                        Modifier.weight(if (wide) 3f else 1f).height(keyHeight).clip(RoundedCornerShape(7.dp))
                            .background(if (on) accent.copy(alpha = 0.22f) else if (glassy) Color.White.copy(alpha = 0.09f) else Color(0xFF1A181E))
                            .border(1.dp, if (on) accent else if (glassy) Color.White.copy(alpha = 0.16f) else Color(0xFF26232A), RoundedCornerShape(7.dp))
                            .pointerInput(key) { detectTapGestures { row = r; col = c; press(key) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            key, color = if (on) Color.White else Color(0xFFCFC8BC),
                            fontSize = if (key.length > 1) (if (big) 15.sp else 12.sp) else (if (big) 18.sp else 14.sp), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
        // Its buttons, as small glyphs (as on the top screen and the header).
        Row(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 1.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("A" to "Type", "X" to "Delete", "Y" to "Space", "B" to "Done").forEach { (k, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val press = rememberKeyPress(k)
                    val accent = frontAccent()
                    Box(
                        Modifier.size(15.dp)
                            .graphicsLayer { val q = 1f - 0.14f * press; scaleX = q; scaleY = q }
                            .background(accent.copy(alpha = 0.9f * press), androidx.compose.foundation.shape.CircleShape)
                            .border(1.dp, androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.4f), accent, press), androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        // (Trimmed to the letter, so it sits in the middle of so small a circle.)
                        Text(
                            k, color = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.7f), Color.Black, press), fontSize = 8.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, 
                                lineHeight = 8.sp,
                                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                                ),
                            ),
                        )
                    }
                    Text(label, color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}
