package com.nerfherder.walkthor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nerfherder.walkthor.data.look

/** The highlight colour on this page in place of your lights' (see [frontAccent]): the game's art's, with Game art's look. */
val LocalAccent = compositionLocalOf<Color?> { null }

/** The game you came to Settings from. */
@Composable
private fun cameFrom(): Spotlight? { val s by Frontend.spotlight.collectAsState(); return s }

/** With Game art's look, [content]'s highlights take the colour of the game you came from. */
@Composable
internal fun GameAccent(content: @Composable () -> Unit) {
    val from = cameFrom()
    if (!quietLook() || from == null) return content()
    val color = rememberArtColor(from.hero ?: from.cover, from.folder?.let { Color(it.color) } ?: SystemColors.color(from.rom.look))
    CompositionLocalProvider(LocalAccent provides color) { content() }
}

/** The game you came from, very dim down the left of Settings on the bottom screen. */
@Composable
internal fun BoxScope.SettingsArt() {
    val picture = cameFrom()?.let { it.hero ?: it.cover } ?: return
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).build(), contentDescription = null, contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize().graphicsLayer { alpha = 0.34f },
    )
    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.12f), 0.24f to Color.Black.copy(alpha = 0.45f), 0.5f to Color.Black.copy(alpha = 0.95f), 0.62f to Color.Black)))
}

/** The top screen behind Settings and Updates: the art of the game you came from, with your avatar, the clock and the battery. */
@Composable
internal fun BoxScope.SettingsTopArt() {
    val context = LocalContext.current
    val from = cameFrom()
    (from?.hero ?: from?.cover)?.let { ArtLayer(it, top = true, null) { 0.42f } }
    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0.22f to Color.Transparent, 0.5f to Color.Black.copy(alpha = 0.8f), 0.62f to Color.Black)))
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.4f to Color.Transparent)))
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Avatars.load(context) }
    val me by com.nerfherder.walkthor.data.Avatars.current.collectAsState()
    val meShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
    if (meShown) LiveAvatar(me, TOP_AVATAR, Modifier.align(Alignment.TopStart).padding(start = 55.dp, top = 24.dp), ring = true, rest = 0.3f)
    ClockLine(Modifier.align(Alignment.TopStart).padding(start = if (meShown) 55.dp + TOP_AVATAR + 16.dp else 55.dp, top = if (meShown) TOP_CLOCK else 40.dp))
}

/** On the left of the top screen in Settings: the setting itself where it can be shown, else its section's mark. */
@Composable
internal fun SettingPreview(section: SettingsSection?, info: SettingInfo?) {
    val context = LocalContext.current
    val accent = frontAccent()
    when (info?.title) {
        "Clock when left alone" -> {
            val (time, _) = rememberClock()
            Text(
                time.takeWhile { it.isDigit() || it == ':' || it == '.' }.ifEmpty { time }, color = Color.White, fontSize = 128.sp, lineHeight = 130.sp,
                fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.05).em, maxLines = 1,
            )
        }
        "Show your avatar" -> {
            val me by com.nerfherder.walkthor.data.Avatars.current.collectAsState()
            LiveAvatar(me, 230.dp, ring = true)
        }
        "Behind your games" -> {
            val mode by Backdrop.mode.collectAsState()
            val from = cameFrom()
            val picture: Any? = when (mode) {
                Backdrop.GAME -> from?.hero ?: from?.cover
                Backdrop.PICTURE -> Backdrop.file(context).takeIf { it.exists() }
                else -> null
            }
            Box(Modifier.size(300.dp, 190.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                if (picture != null) AsyncImage(
                    model = coil.request.ImageRequest.Builder(context).data(picture).build(), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                ) else Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(accent.copy(alpha = 0.5f), Color.Transparent))))
            }
        }
        "Layout" -> {
            val layout by GamesLayout.current.collectAsState()
            LayoutSketch(layout, accent)
        }
        else -> if (section != null) SectionIcon(section, Color.White.copy(alpha = 0.55f), Modifier.size(132.dp))
    }
}

/** A games layout, drawn small: plain shapes where the games go, the chosen one in [accent]. */
@Composable
private fun LayoutSketch(layout: GamesLayout, accent: Color) = Canvas(Modifier.size(300.dp, 210.dp)) {
    val u = size.height / 210f
    val quiet = Color.White.copy(alpha = 0.30f)
    fun dot(x: Float, y: Float, r: Float, on: Boolean = false) = drawCircle(if (on) accent else quiet, r * u, Offset(x * u, y * u))
    fun box(x: Float, y: Float, w: Float, h: Float, c: Float, on: Boolean = false) =
        drawRoundRect(if (on) accent else quiet, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(c * u))
    when (layout) {
        GamesLayout.BUBBLES -> {
            dot(150f, 105f, 44f, true)
            listOf(76f to 105f, 224f to 105f, 113f to 38f, 187f to 38f, 113f to 172f, 187f to 172f).forEach { (x, y) -> dot(x, y, 24f) }
            listOf(26f to 62f, 26f to 148f, 274f to 62f, 274f to 148f).forEach { (x, y) -> dot(x, y, 14f) }
        }
        GamesLayout.SHELF -> { box(0f, 60f, 62f, 90f, 6f); box(238f, 60f, 62f, 90f, 6f); box(74f, 48f, 42f, 114f, 6f); box(184f, 48f, 42f, 114f, 6f); box(102f, 26f, 96f, 148f, 8f, true) }
        GamesLayout.GRID -> for (c in 0..3) for (r in 0..2) box(12f + c * 72f, r * 72f, 62f, 62f, 8f, c == 1 && r == 1)
        GamesLayout.LIST -> for (r in 0..3) { val on = r == 1; box(10f, r * 54f, 44f, 44f, 12f, on); box(68f, r * 54f + 14f, if (on) 200f else 160f - r * 14f, 16f, 8f, on) }
        GamesLayout.WHEEL -> {
            for (i in -3..3) if (i != 0) { val a = i * 0.42f; dot(-20f + 130f * kotlin.math.cos(a), 105f + 130f * kotlin.math.sin(a), 22f - 2f * kotlin.math.abs(i)) }
            dot(120f, 105f, 36f, true); box(176f, 95f, 116f, 20f, 10f, true)
        }
    }
}

/** The words on the top screen in Settings with this look. */
@Composable
internal fun BoxScope.SettingsWords(section: String, info: SettingInfo?, titles: List<String>) {
    val accent = frontAccent()
    Column(
        Modifier.align(Alignment.CenterEnd).padding(end = 44.dp, top = 44.dp, bottom = 72.dp).fillMaxHeight().fillMaxWidth(0.435f),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) { SettingsWordsBody(section, info, titles, accent) }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SettingsWordsBody(section: String, info: SettingInfo?, titles: List<String>, accent: Color) {
    if (info == null) {
        Text(section, color = Color.White, fontSize = 58.sp, lineHeight = 60.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.025).em, maxLines = 1)
        titles.distinct().take(6).forEach {
            Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, lineHeight = 30.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = if (it == titles.first()) Modifier.padding(top = 16.dp) else Modifier)
        }
        return
    }
    Text(info.group ?: section, color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    val size = if (info.title.length > 30) 36.sp else 46.sp
    Text(thinBold(info.title), color = Color.White, fontSize = size, lineHeight = size * 1.06f, letterSpacing = (-0.02).em, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
    info.text?.let {
        Text(it, color = Color.White.copy(alpha = 0.78f), fontSize = 16.sp, lineHeight = 25.sp, fontWeight = FontWeight.Light, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(top = 18.dp))
    }
    info.value?.let { Text(it, color = accent, fontSize = 17.sp, lineHeight = 23.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp)) }
}
