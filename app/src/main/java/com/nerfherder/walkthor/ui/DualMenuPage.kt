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
 * The dual-screen menu on the bottom screen: the game's menu, live while it's open (the top
 * screen dimmed meanwhile), or kept as you left it once you're back in the game. The game's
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
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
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
        // Along the top, on a fade so it reads over the picture.
        Row(
            Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                .padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (live) "MENU \u00B7 START OR B TO GO BACK" else "LAST MENU \u00B7 START TO OPEN",
                style = SystemNameStyle.copy(color = Color(0xFFE8E1D6), fontSize = 10.sp, letterSpacing = 1.4.sp),
                maxLines = 1, modifier = Modifier.weight(1f),
            )
            if (live) {
                Box(Modifier.size(6.dp).background(accent, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("LIVE", style = SystemNameStyle.copy(color = accent, fontSize = 10.sp, letterSpacing = 1.4.sp))
            } else Text(
                "PUT AWAY", style = SystemNameStyle.copy(color = Color(0xFFE8E1D6), fontSize = 10.sp, letterSpacing = 1.4.sp),
                modifier = Modifier.clickable { DualMenu.putAway() }.padding(4.dp),
            )
        }
        // Along the bottom: its buttons while live, or how long ago it was kept.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))),
        ) {
            if (live) {
                val legend = DualMenu.legend(DualMenu.title)
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    legend.forEach { (k, v) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(k, color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(v.uppercase(), style = SystemNameStyle.copy(color = Color(0xFFCFC8BC), fontSize = 9.sp, letterSpacing = 1.sp), modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            } else {
                var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
                LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); now = android.os.SystemClock.elapsedRealtime() } }
                val mins = ((now - keptAt) / 60_000).toInt()
                Text(
                    if (mins < 1) "Kept just now" else "Kept from $mins minute${if (mins == 1) "" else "s"} ago",
                    color = Color(0xFFCFC8BC), fontSize = 12.sp, modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 14.dp),
                )
            }
        }
    }
}
