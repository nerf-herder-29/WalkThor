package com.nerfherder.walkthor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.DualMenu

/**
 * The dual-screen menu on the bottom screen: just the game's menu, filling the screen, live while
 * it's open (a still of your game covers the top screen meanwhile), or kept as you left it once
 * you're back in the game (tap it, or press Back, to put it away). The game's
 * picture fills the width; its buttons are spelled out underneath for games WalkThor knows.
 * Back (or tapping the heading) puts a kept menu away.
 */
@Composable
internal fun DualMenuPage() {
    val mode by DualMenu.mode.collectAsState()
    val frame by DualMenu.frame.collectAsState()
    val version by DualMenu.version.collectAsState()
    val problem by DualMenu.problem.collectAsState()
    val keptAt by DualMenu.keptAt.collectAsState()
    val live = mode == DualMenu.Mode.MENU
    val accent = frontAccent()
    val muted = Color(0xFF8A847A)
    if (!live) androidx.activity.compose.BackHandler { DualMenu.putAway() }
    // The game's picture fills the whole bottom screen (its sides trimmed to fit); drag sideways
    // to see what's trimmed. Where you've dragged it is kept.
    var pan by remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            // Taps go no further (the page under it stays as it was).
            // A tap on the kept menu puts it away (taps go no further either way).
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { if (!live) DualMenu.putAway() },
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val bmp = frame
            if (bmp != null) {
                val image = remember(bmp, version) { bmp.asImageBitmap() }
                val boxW = constraints.maxWidth.toFloat()
                val boxH = constraints.maxHeight.toFloat()
                val scale = maxOf(boxW / image.width, boxH / image.height)
                val drawnW = image.width * scale
                val spare = (drawnW - boxW).coerceAtLeast(0f)
                androidx.compose.foundation.Canvas(
                    Modifier.fillMaxSize().pointerInput(spare) {
                        detectHorizontalDragGestures { change, dx ->
                            change.consume()
                            if (spare > 0f) pan = (pan - dx / spare).coerceIn(0f, 1f)
                        }
                    },
                ) {
                    val left = -spare * pan
                    drawImage(
                        image,
                        dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), ((boxH - image.height * scale) / 2).toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(drawnW.toInt(), (image.height * scale).toInt()),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                    )
                }
            } else Text(
                problem ?: "Waiting for the game\u2019s picture\u2026",
                color = muted, fontSize = 13.sp, lineHeight = 18.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        }
    }
}
