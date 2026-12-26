package com.nerfherder.walkthor.ui

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.imageLoader
import com.nerfherder.walkthor.data.GamePlays

/**
 * WalkThor's look: the game's art very dim behind both screens, its colour for the highlights, and
 * little else. What the buttons do is one line along the bottom of the top screen (see TopHints).
 * (It was one of a few to choose from; it's the only one now, so this is always true.)
 */
internal fun quietLook(): Boolean = true

/** The colours worked out from pictures so far (by address), so going back to a game is instant. */
private val artTints = java.util.concurrent.ConcurrentHashMap<String, Color>()
internal fun knownTint(picture: Uri?): Color? = picture?.let { artTints[it.toString()] }

/** The colour [picture] is mostly, as it is (for the stick lights); null if it can't be read. */
internal suspend fun artTint(context: android.content.Context, picture: Uri): Color? {
    artTints[picture.toString()]?.let { return it }
    val bmp = smallCopy(context, picture, 64) ?: return null
    val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { iconTint(bmp.asImageBitmap()) }
    if (artTints.size > 600) artTints.clear()
    artTints[picture.toString()] = found
    return found
}

private suspend fun smallCopy(context: android.content.Context, picture: Uri, size: Int): android.graphics.Bitmap? {
    val request = coil.request.ImageRequest.Builder(context).data(picture).size(size).allowHardware(false).build()
    return (context.imageLoader.execute(request).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
}

/** How a game's logo goes on black: as it is, in white (a black one), or not at all (a dark one: its name is written instead). */
internal enum class LogoInk { AS_IS, WHITE, NAME }
private val logoInks = java.util.concurrent.ConcurrentHashMap<String, LogoInk>()

internal fun inkOf(b: android.graphics.Bitmap): LogoInk {
    var seen = 0; var bright = 0; var strong = 0
    val hsv = FloatArray(3)
    val sx = (b.width / 48).coerceAtLeast(1); val sy = (b.height / 32).coerceAtLeast(1)
    for (y in 0 until b.height step sy) for (x in 0 until b.width step sx) {
        val p = b.getPixel(x, y)
        if ((p ushr 24) < 128) continue
        seen++
        android.graphics.Color.colorToHSV(p, hsv)
        val light = (0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)) / 255f
        if (light > 0.30f || (hsv[1] > 0.55f && hsv[2] > 0.55f)) bright++
        if (hsv[1] > 0.35f && hsv[2] > 0.2f) strong++
    }
    return when {
        seen == 0 -> LogoInk.NAME
        bright >= seen * 0.14f -> LogoInk.AS_IS
        strong < seen * 0.15f -> LogoInk.WHITE
        else -> LogoInk.NAME
    }
}

/** How to show [logo], or null until that's known. */
@Composable
internal fun rememberLogoInk(logo: Uri?): LogoInk? {
    val context = LocalContext.current
    val key = logo?.toString() ?: return LogoInk.NAME
    var ink by remember(key) { mutableStateOf(logoInks[key]) }
    LaunchedEffect(key) {
        if (ink != null) return@LaunchedEffect
        val b = smallCopy(context, logo, 128)
        ink = (if (b == null) LogoInk.NAME else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { inkOf(b) }).also {
            if (b != null) logoInks[key] = it
        }
    }
    return ink
}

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
    var color by remember(key) { mutableStateOf(readable(knownTint(picture) ?: fallback)) }
    LaunchedEffect(key) { if (picture != null) artTint(context, picture)?.let { color = readable(it) } }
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

/**
 * The game on the top screen, in this look: its logo (or, without one, its system and its name,
 * large), its description and how long you've played.
 */
@Composable
internal fun BoxScope.QuietColumn(system: String, title: String, titleKey: Any?, description: String?, below: String?, color: Color, modifier: Modifier = Modifier, logo: Uri? = null, facts: List<Pair<String, String>>? = null) {
    val ink = rememberLogoInk(logo)
    // (A list under it needs the room.)
    val high = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val tall = if (facts != null) (if (high < 500) 108.dp else 124.dp) else if (high < 500) 132.dp else 148.dp
    // Its logo or name comes on first, then the rest (see Entrance); between games and apps, they tip over (see Turn).
    val entrance = LocalEntrance.current
    val turning = LocalTurn.current != null
    val logoH = with(androidx.compose.ui.platform.LocalDensity.current) { tall.toPx() }
    var wide by remember(logo, title) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(ink, wide) { if (ink == LogoInk.NAME || (ink != null && wide > 0f)) entrance?.ready = true }
    Column(
        modifier.align(Alignment.CenterEnd).padding(end = 44.dp, top = TOP_LINE + 12.dp, bottom = 72.dp).fillMaxHeight().fillMaxWidth(0.435f),
        verticalArrangement = BelowTheLine,
    ) {
        if (logo != null && ink != LogoInk.NAME) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(logo).build(),
                contentDescription = title, contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.CenterStart,
                colorFilter = if (ink == LogoInk.WHITE) androidx.compose.ui.graphics.ColorFilter.tint(Color.White) else null,
                onSuccess = { s -> s.painter.intrinsicSize.let { if (it.height > 0f) wide = it.width / it.height } },
                // (Held back the moment it takes to know how it should be shown.)
                modifier = Modifier.fillMaxWidth(0.94f).height(tall).topTitle { wide * logoH }.graphicsLayer { alpha = if (ink == null) 0f else 1f },
            )
        } else {
            Text(system, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.topLine(0))
            val size = when { title.length > 34 -> 34.sp; title.length > (if (facts != null) 13 else 20) -> 42.sp; else -> 58.sp }
            Text(
                thinBold(title, if (entrance != null || turning) 1f else rememberBoldLanding(titleKey)),
                color = Color.White, fontSize = size, lineHeight = size * 1.02f, letterSpacing = (-0.025).em,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
                onTextLayout = { l -> wide = (0 until l.lineCount).maxOfOrNull { l.getLineRight(it) } ?: 0f },
                modifier = Modifier.padding(top = 10.dp).topTitle { wide },
            )
        }
        if (description != null) ScrollingDescription(description, Modifier.weight(1f, fill = false).topLine(1).padding(top = 18.dp).fillMaxWidth(0.94f), start = true, maxHeight = 92.dp)
        // No description: what WalkThor knows about it, in a short list.
        // (As many as there's room for, whatever the screen: each is 34 tall.)
        if (facts != null) FactList(facts.take(
            ((high - TOP_LINE.value - 12 - 72 - 18 - (if (logo != null && ink != LogoInk.NAME) tall.value else 31f + when { title.length > 34 -> 105f; title.length > 13 -> 87f; else -> 60f })) / 34f).toInt().coerceIn(2, 5),
        ), color, Modifier.padding(top = 18.dp))
        if (below != null && facts == null) Text(below, color = color, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, modifier = Modifier.topLine(2).padding(top = 18.dp))
        // (Its system last, under a logo.)
        if (logo != null && ink != LogoInk.NAME && facts == null) Text(system, color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.topLine(3).padding(top = 12.dp))
    }
}

/** In the middle of the screen where there's room, and never up over the line above (see TopLine). */
private object BelowTheLine : Arrangement.Vertical {
    override fun androidx.compose.ui.unit.Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val tall = sizes.sum()
        var y = (totalSize * 0.47f - tall / 2f).toInt().coerceIn(0, (totalSize - tall).coerceAtLeast(0))
        sizes.forEachIndexed { i, h -> outPositions[i] = y; y += h }
    }
}

/** What's known about a game without a description: how much you've played it first, in its [color]. */
@Composable
private fun FactList(facts: List<Pair<String, String>>, color: Color, modifier: Modifier) {
    Column(modifier.fillMaxWidth(0.96f)) {
        facts.forEachIndexed { i, (name, value) ->
            androidx.compose.foundation.layout.Row(Modifier.topLine(i).fillMaxWidth().padding(vertical = 6.5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = Color.White.copy(alpha = 0.6f), fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
                Text(
                    value, color = if (i == 0) color else Color.White, fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).padding(start = 20.dp),
                )
            }
            if (i < facts.lastIndex) androidx.compose.foundation.layout.Box(Modifier.topLine(i).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.11f)))
        }
    }
}

/**
 * The list for a game with no description: how much you've played it, its longest session, then
 * what's known of its system, year, kind, emulator, guide and when you added it. At most five.
 */
internal fun factsFor(spot: Spotlight, sessions: List<GamePlays.Session>, named: Boolean): List<Pair<String, String>> {
    val known = spot.details.orEmpty().toMap()
    val last = sessions.lastOrNull()?.let { GamePlays.whenText(it.startedAt + it.ms) } ?: spot.lastPlayed
    val longest = sessions.maxByOrNull { it.ms }?.takeIf { sessions.size > 1 }
    return listOfNotNull(
        "Played" to (spot.playTime?.let { t -> listOfNotNull(t, last?.let { "last $it" }).joinToString(", ") } ?: last?.let { "Last $it" } ?: "Not yet"),
        // (The last ten sessions are kept.)
        longest?.let { s -> GamePlays.timeText(s.ms)?.let { (if (sessions.size >= 10) "Longest lately" else "Longest") to listOfNotNull(it, GamePlays.whenText(s.startedAt)).joinToString(", ") } },
        // (Its system is above its name already, when there's no logo.)
        if (named) null else "System" to spot.system,
        spot.info?.year?.let { "Released" to it },
        spot.info?.genre?.let { "Genre" to it },
        known["Opens in"]?.let { "Opens in" to it },
        spot.guide?.let { "Guide" to it },
        known["Added"]?.let { "Added" to it },
        known["File"]?.let { "File" to it },
        known["App"]?.let { "App" to it },
    ).take(5)
}
