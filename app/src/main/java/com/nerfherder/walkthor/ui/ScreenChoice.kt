package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Choosing which screen an app opens on: up (the left stick or the D-pad) sends it to the top
 * screen, down to the bottom one; holding either way makes that the screen for every app. Tapping
 * the top or bottom half does the same (holding it: for every app).
 */
class ScreenChoiceState {
    /** -1 flown off the top, 1 off the bottom, 0 in the middle. */
    val offset = Animatable(0f)
    var done by mutableStateOf(false)
    private var held = 0
    private var downAt = 0L

    /** Takes a press while the choice is up; [pick] (top?, always?) once it's made, [cancel] on B. */
    fun onKey(k: android.view.KeyEvent, scope: CoroutineScope, pick: (Boolean, Boolean) -> Unit, cancel: () -> Unit): Boolean {
        val dir = when (k.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
            android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_BACK -> {
                if (k.action == android.view.KeyEvent.ACTION_UP && !done) cancel()
                return true
            }
            else -> return true // nothing else while choosing
        }
        if (done) return true
        when (k.action) {
            android.view.KeyEvent.ACTION_DOWN -> if (k.repeatCount == 0 || held != dir) {
                held = dir
                downAt = k.eventTime
                scope.launch { offset.animateTo(dir * 0.22f, tween(180, easing = FastOutSlowInEasing)) }
            } else if (k.eventTime - downAt >= HOLD_MS) {
                go(dir, true, scope, pick)
            }
            android.view.KeyEvent.ACTION_UP -> if (held == dir) go(dir, false, scope, pick)
        }
        return true
    }

    fun go(dir: Int, always: Boolean, scope: CoroutineScope, pick: (Boolean, Boolean) -> Unit) {
        if (done) return
        done = true
        scope.launch {
            offset.animateTo(dir * 1f, tween(260, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            pick(dir < 0, always)
        }
    }

    companion object { const val HOLD_MS = 700L }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScreenChoice(app: InstalledApp, state: ScreenChoiceState, pick: (Boolean, Boolean) -> Unit, cancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accent = frontAccent()
    androidx.activity.compose.BackHandler { if (!state.done) cancel() }
    val off = state.offset.value
    val up = (-off).coerceIn(0f, 1f)
    val down = off.coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .drawBehind {
                // The dots, as behind the bubbles.
                val g = 17.dp.toPx()
                val dot = 0.8.dp.toPx()
                val c = Color.White.copy(alpha = 0.07f)
                var y = g / 2
                while (y < size.height) { var x = g / 2; while (x < size.width) { drawCircle(c, dot, androidx.compose.ui.geometry.Offset(x, y)); x += g }; y += g }
            },
    ) {
        // The two halves: tap one (hold it: for every app).
        Column(Modifier.fillMaxSize()) {
            listOf(-1, 1).forEach { dir ->
                Box(
                    Modifier.fillMaxWidth().weight(1f).combinedClickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClick = { state.go(dir, false, scope, pick) },
                        onLongClick = { state.go(dir, true, scope, pick) },
                    ),
                )
            }
        }
        // The top edge glows in your colour; the bottom one quietly, brighter as it's pushed towards.
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(110.dp)
                .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.16f + 0.5f * up), Color.Transparent))),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, (if (down > 0f) accent else Color.White).copy(alpha = if (down > 0f) 0.16f + 0.5f * down else 0.07f)))),
        )
        Text(
            "▲  Top screen", color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 26.dp),
        )
        Text(
            "Bottom screen  ▼", color = if (down > 0f) accent else Color(0xFFA39A8E), fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 46.dp),
        )
        Text(
            "Push up or down  ·  hold to always use that screen  ·  B cancels",
            color = Color(0xFF6D665E), fontSize = 11.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
        )
        // The app, flying off towards the screen you chose.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val travel = maxHeight / 2 + 70.dp
            Column(
                Modifier.align(Alignment.Center).graphicsLayer {
                    translationY = (travel * off).toPx()
                    val s = 1f - 0.25f * kotlin.math.abs(off)
                    scaleX = s; scaleY = s
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(112.dp).border(2.5.dp, accent, CircleShape).padding(6.dp).clip(CircleShape).background(Color(0xFF1E1C22)),
                    contentAlignment = Alignment.Center,
                ) {
                    app.icon?.let { androidx.compose.foundation.Image(it, contentDescription = app.label, modifier = Modifier.fillMaxSize(0.72f)) }
                }
                Text(
                    app.label, color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 12.dp).graphicsLayer { alpha = 1f - kotlin.math.abs(off) * 2f },
                )
            }
        }
    }
}
