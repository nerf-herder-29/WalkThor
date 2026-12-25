package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.data.VoiceSearch
import kotlin.math.sin

/**
 * Say it, on the games screen: what it's hearing in thin and bold, bars moving with your voice in
 * your accent, and the closest games underneath. Letting go of Select finishes; then up and down
 * choose, A goes to that game, B closes.
 */
@Composable
internal fun BoxScope.VoiceOverlay(
    matches: () -> List<VoiceSearch.Item>,
    pick: Int,
    onClose: () -> Unit,
    /** What to say, before anything's heard. */
    prompt: String = "Say a game’s name",
    /** Things to try, under the choices while it listens. */
    tips: String = "Try: “play my last game” · “something random” · “my favorites” · “GameCube games” · “lights blue” · “brightness 40”",
) {
    val phase by VoiceSearch.phase.collectAsState()
    val heard by VoiceSearch.heard.collectAsState()
    val level by VoiceSearch.level.collectAsState()
    val problem by VoiceSearch.problem.collectAsState()
    val accent = frontAccent()
    val found = remember(heard) { matches() }
    val wave by rememberInfiniteTransition(label = "say").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "say",
    )
    Box(
        Modifier.matchParentSize().background(Color.Black.copy(alpha = if (quietLook()) 0.80f else 0.88f))
            // A tap: done listening (started from the header's Say it); once it's done, closes.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (phase == VoiceSearch.Phase.LISTENING || phase == VoiceSearch.Phase.STARTING) VoiceSearch.finish() else onClose()
            },
    ) {
        // (The same texture as behind it, kept through the dark.)
        FineTexture(top = false, TextureInk, strength = 0.6f * TEXTURE)
        Column(Modifier.fillMaxWidth().padding(top = 64.dp, start = 40.dp, end = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val listening = phase == VoiceSearch.Phase.LISTENING
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (listening) Box(Modifier.size(6.dp).graphicsLayer { alpha = 0.55f + 0.45f * sin(wave) }.background(accent, CircleShape))
                if (listening) Box(Modifier.width(8.dp))
                Text(
                    when (phase) {
                        VoiceSearch.Phase.STARTING -> "GETTING READY"
                        VoiceSearch.Phase.LISTENING -> "LISTENING"
                        else -> if (problem != null) "SAY IT" else "HEARD"
                    },
                    color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                )
            }
            Text(
                if (heard.isBlank()) androidx.compose.ui.text.AnnotatedString(if (problem != null) "" else prompt) else saidThinBold(heard),
                color = if (heard.isBlank()) Color.White.copy(alpha = 0.35f) else Color.White,
                fontFamily = DisplayFont, fontWeight = FontWeight.Light, fontSize = 32.sp, letterSpacing = (-0.6).sp,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 14.dp),
            )
            // Bars that move with your voice (still while it's getting ready or done).
            Row(Modifier.height(86.dp).padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until 12) {
                    val shape = 0.35f + 0.65f * kotlin.math.abs(sin(i * 0.9f + 0.6f))
                    val move = if (listening) 0.55f + 0.45f * sin(wave + i * 0.7f) else 0.4f
                    val h = 6f + 62f * (if (listening) level.coerceAtLeast(0.08f) else 0.06f) * shape * move
                    Box(Modifier.width(7.dp).height(h.dp).background(accent.copy(alpha = 0.5f + 0.04f * (i % 5)), RoundedCornerShape(4.dp)))
                }
            }
            if (phase != VoiceSearch.Phase.DONE && problem == null && tips.isNotEmpty()) Text(
                tips, color = Color.White.copy(alpha = 0.38f), fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
            )
            problem?.let {
                Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            }
            // The closest games.
            Column(Modifier.padding(top = 18.dp).fillMaxWidth(0.78f)) {
                found.forEachIndexed { i, item ->
                    val here = i == pick && phase == VoiceSearch.Phase.DONE
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (here) Color.White.copy(alpha = 0.08f) else Color.Transparent, RoundedCornerShape(9.dp))
                            .clickable { item.run() }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            item.title, color = Color.White.copy(alpha = if (here || i == 0) 1f else 0.6f), fontSize = 15.sp,
                            fontWeight = if (here) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            item.tag, color = accent.copy(alpha = if (here) 1f else 0.6f),
                            fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
                if (phase == VoiceSearch.Phase.DONE && found.isEmpty() && problem == null && heard.isNotBlank()) Text(
                    "Nothing matches that. Hold Select and try again.", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // The buttons, as glyphs (as on the top screen).
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (phase == VoiceSearch.Phase.DONE) {
                if (found.isNotEmpty()) { Hint("▲▼", "Choose"); Hint("A", "Go to it") }
                Hint("B", "Close")
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PressGlyph("SEL", fontSize = 8.sp, dim = 0.7f)
                    Text("Let go when you’re done", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
                }
                Hint("B", "Stop")
            }
        }
    }
}

/** What you said: thin, with the word you're on (the last) bold, however short. */
private fun saidThinBold(said: String) = androidx.compose.ui.text.buildAnnotatedString {
    val words = said.trim().split(Regex("\\s+"))
    if (words.size > 1) {
        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Light)); append(words.dropLast(1).joinToString(" ") + " "); pop()
    }
    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)); append(words.last()); pop()
}
