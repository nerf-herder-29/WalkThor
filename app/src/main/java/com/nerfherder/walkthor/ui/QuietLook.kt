package com.nerfherder.walkthor.ui

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.imageLoader
import com.nerfherder.walkthor.data.GamePlays

/**
 * The look that goes with "Behind your games: Game art": the game's art very dim behind both
 * screens, its colour for the highlights, and little else. The button hints come in once you've
 * stopped on something for a moment.
 */
@Composable
internal fun quietLook(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Backdrop.load(context) }
    val mode by Backdrop.mode.collectAsState()
    return mode == Backdrop.GAME && !LocalLit.current
}

/** 0 while you're moving, fading to 1 once you've been on the same thing ([key]) for a couple of seconds. */
@Composable
internal fun rememberRested(key: Any?): State<Float> {
    var rested by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { kotlinx.coroutines.delay(2_200); rested = true }
    return animateFloatAsState(if (rested) 1f else 0f, tween(if (rested) 500 else 160), label = "rested")
}

/** The colours worked out from pictures so far (by address), so going back to a game is instant. */
private val artColors = java.util.concurrent.ConcurrentHashMap<String, Color>()

/** [c] made light enough, and not too strong, to write with on black. */
internal fun readable(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
    // (A picture with next to no colour: plain soft white.)
    if (hsv[1] < 0.10f) return Color(0xFFE6E4E0)
    // Blues and purples look darkest at the same strength: they're kept paler.
    val blue = hsv[0] in 215f..290f
    hsv[1] = hsv[1].coerceIn(0.30f, if (blue) 0.48f else 0.66f)
    hsv[2] = 0.96f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** The colour [picture] is mostly, fit to write with; [fallback]'s (the system's) without one, or until it's known. */
@Composable
internal fun rememberArtColor(picture: Uri?, fallback: Color): Color {
    val context = LocalContext.current
    val key = picture?.toString()
    var color by remember(key) { mutableStateOf(key?.let { artColors[it] } ?: readable(fallback)) }
    LaunchedEffect(key) {
        if (key == null || artColors[key] != null) return@LaunchedEffect
        val request = coil.request.ImageRequest.Builder(context).data(picture).size(64).allowHardware(false).build()
        val bmp = (context.imageLoader.execute(request).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@LaunchedEffect
        val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { readable(iconTint(bmp.asImageBitmap())) }
        if (artColors.size > 600) artColors.clear()
        artColors[key] = found
        color = found
    }
    val shown by animateColorAsState(color, tween(260), label = "art colour")
    return shown
}

/** "12 h 40 m played, 48 m of it yesterday". Null for a game you haven't played from here. */
internal fun playedLine(playTime: String?, last: GamePlays.Session?): String? {
    val lastFor = last?.let { GamePlays.timeText(it.ms) }
    val lastAt = last?.let { GamePlays.whenText(it.startedAt + it.ms) }
    return when {
        playTime == null -> lastAt?.let { "Last played $it" }
        lastAt == null -> "$playTime played"
        // (Played only the once.)
        lastFor == null || lastFor == playTime -> "$playTime played, last $lastAt"
        else -> "$playTime played, $lastFor of it " + if (lastAt.first().isUpperCase()) "on $lastAt" else lastAt
    }
}

/** The game on the top screen, in this look: its system, its name large, its description and how long you've played. */
@Composable
internal fun BoxScope.QuietColumn(system: String, title: String, titleKey: Any?, description: String?, below: String?, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.align(Alignment.CenterEnd).padding(end = 44.dp, top = 76.dp, bottom = 76.dp).fillMaxHeight().fillMaxWidth(0.435f),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(system, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val size = when { title.length > 34 -> 34.sp; title.length > 20 -> 42.sp; else -> 58.sp }
        Text(
            thinBold(title, rememberBoldLanding(titleKey)),
            color = Color.White, fontSize = size, lineHeight = size * 1.02f, letterSpacing = (-0.025).em,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp),
        )
        if (description != null) ScrollingDescription(description, Modifier.weight(1f, fill = false).padding(top = 18.dp).fillMaxWidth(0.94f), start = true, maxHeight = 92.dp)
        if (below != null) Text(below, color = color, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, modifier = Modifier.padding(top = 18.dp))
    }
}
