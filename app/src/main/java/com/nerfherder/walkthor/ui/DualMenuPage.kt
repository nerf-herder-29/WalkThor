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
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            // Taps go no further (the page under it stays as it was).
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (live) "MENU · START TO GO BACK TO THE GAME" else "LAST MENU · START TO OPEN",
                style = SystemNameStyle.copy(color = Color(0xFFCFC8BC), fontSize = 10.sp, letterSpacing = 1.4.sp),
                maxLines = 1, modifier = Modifier.weight(1f),
            )
            if (live) {
                Box(Modifier.size(6.dp).background(accent, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("LIVE", style = SystemNameStyle.copy(color = accent, fontSize = 10.sp, letterSpacing = 1.4.sp))
            } else Text(
                "PUT AWAY", style = SystemNameStyle.copy(color = muted, fontSize = 10.sp, letterSpacing = 1.4.sp),
                modifier = Modifier.clickable { DualMenu.putAway() }.padding(4.dp),
            )
        }
        // The game's picture, full width.
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF0B0A0D)), contentAlignment = Alignment.Center) {
            val bmp = frame
            if (bmp != null) {
                // Read the version so each new picture redraws (the bitmaps are reused).
                val image = remember(bmp, version) { bmp.asImageBitmap() }
                Image(
                    image, contentDescription = "The game’s menu",
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                )
            } else Text(
                problem ?: "Waiting for the game’s picture…",
                color = muted, fontSize = 13.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(24.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        // Its buttons, or how long ago it was kept.
        if (live) {
            val legend = DualMenu.legend(DualMenu.title)
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                legend.forEach { (k, v) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(k, color = BookColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(v.uppercase(), style = SystemNameStyle.copy(color = muted, fontSize = 9.sp, letterSpacing = 1.sp), modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        } else {
            var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
            LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); now = android.os.SystemClock.elapsedRealtime() } }
            val mins = ((now - keptAt) / 60_000).toInt()
            Text(
                if (mins < 1) "Kept just now" else "Kept from $mins minute${if (mins == 1) "" else "s"} ago",
                color = muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
            )
        }
    }
}
