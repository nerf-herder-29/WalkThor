package com.nerfherder.walkthor.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.data.AvatarUnlocks
import com.nerfherder.walkthor.data.Avatars
import kotlin.math.cos
import kotlin.math.sin

/**
 * A new extra for your avatar, on the top screen: your avatar wearing it with a hop and a burst
 * of confetti, its name in thin and bold, and what earned it. A wears it, B leaves it for later
 * (it's in Settings › General › Your avatar › Extras either way). One at a time, in the order
 * they were earned; never while you're building your avatar.
 */
@Composable
fun AvatarUnlockCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Avatars.load(context); AvatarUnlocks.load(context) }
    val queue by AvatarUnlocks.toCelebrate.collectAsState()
    val editing by Avatars.editing.collectAsState()
    val me by Avatars.current.collectAsState()
    val next = queue.firstOrNull()
    val showing = next != null && !editing
    var shownItem = remember { arrayOfNulls<Pair<AvatarUnlocks.Unlock, String>>(1) }
    if (next != null) shownItem[0] = next
    fun wear() {
        val (u, _) = next ?: return
        Avatars.save(context, me.copy(extra = u.extra))
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
        AvatarUnlocks.celebrated()
    }
    fun later() { AvatarUnlocks.celebrated() }
    // While it's up, it has the controller: A wears it, B is later.
    val onKey by rememberUpdatedState<(android.view.KeyEvent) -> Boolean> { k ->
        when (k.keyCode) {
            android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER -> {
                if (k.action == android.view.KeyEvent.ACTION_UP) wear(); true
            }
            android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_BACK -> {
                if (k.action == android.view.KeyEvent.ACTION_UP) later(); true
            }
            else -> false
        }
    }
    if (showing) DisposableEffect(next) {
        val grab: (android.view.KeyEvent) -> Boolean = { onKey(it) }
        KeyGrab.handler = grab
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.LAUNCH)
        onDispose { if (KeyGrab.handler === grab) KeyGrab.handler = null }
    }
    AnimatedVisibility(showing, enter = fadeIn(tween(320)), exit = fadeOut(tween(260))) {
        val (u, why) = shownItem[0] ?: return@AnimatedVisibility
        val accent = frontAccent()
        // The confetti bursts out once, then drifts down a little.
        val burst = remember(u) { Animatable(0f) }
        LaunchedEffect(u) { burst.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NEW FOR YOUR AVATAR", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
                Box(Modifier.padding(top = 18.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(300.dp)) {
                        val colors = listOf(Color(0xFFF2C230), accent, Color(0xFFD94F8C), Color(0xFF7A4FD6))
                        val b = burst.value
                        for (i in 0 until 26) {
                            val a = i / 26f * 2 * Math.PI.toFloat() + i * 0.37f
                            val d = (70f + (i % 4) * 22f) * b * density
                            val c = Offset(center.x + cos(a) * d, center.y + sin(a) * d + b * b * 18f * density)
                            val s = (3f + (i % 3) * 1.5f) * density
                            rotate(i * 37f + b * 120f, c) {
                                drawRect(colors[i % colors.size].copy(alpha = (1.4f - b).coerceIn(0f, 1f)), Offset(c.x - s, c.y - s / 2), androidx.compose.ui.geometry.Size(s * 2, s))
                            }
                        }
                    }
                    LiveAvatar(me.copy(extra = u.extra), 160.dp, ring = true, battery = false, rest = 0.15f, cheer = true)
                }
                Text(
                    thinBold("The ${u.title}"), color = Color.White, fontFamily = DisplayFont, fontSize = 48.sp, letterSpacing = (-1).sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(why, color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    Box(Modifier.clickable { wear() }) { Hint("A", "Wear it") }
                    Box(Modifier.clickable { later() }) { Hint("B", "Later") }
                }
            }
        }
    }
}
