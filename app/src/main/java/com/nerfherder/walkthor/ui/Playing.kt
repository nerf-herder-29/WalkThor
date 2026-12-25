package com.nerfherder.walkthor.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nerfherder.walkthor.data.GameArt
import com.nerfherder.walkthor.data.PinnedShortcuts
import com.nerfherder.walkthor.data.Rom

// The bottom screen while a game plays, with Game art's look: the game's art very dim behind every
// page, and its colour for the highlights. One small copy of the picture for all of them, and
// nothing that moves, so it costs next to nothing beside a game.

/** The game that's playing, for its pages: its logo, and whether they're in this look at all. */
internal class Playing(val logo: Uri?)
internal val LocalPlaying = compositionLocalOf<Playing?> { null }

/** Behind every page while [rom] plays. (As it was, with another look.) */
@Composable
internal fun PlayingLook(rom: Rom?, previewArt: Uri? = null, previewLogo: Uri? = null, content: @Composable () -> Unit) {
    if (!quietLook()) { content(); return }
    val context = LocalContext.current
    val art = remember { GameArt.get(context) }
    LaunchedEffect(Unit) { if (rom != null) art.load() }
    val version by art.version.collectAsState()
    val hero = previewArt ?: remember(rom?.id, version) { rom?.let { art.picture(it, GameArt.Kind.HERO) ?: art.picture(it, GameArt.Kind.COVER) } }
    val logo = previewLogo ?: remember(rom?.id, version) { rom?.let { art.picture(it, GameArt.Kind.LOGO) } }
    val color = rememberArtColor(hero, rom?.let { SystemColors.color(PinnedShortcuts.looksLike(it)) } ?: lightsAccent())
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hero != null) AsyncImage(
            model = coil.request.ImageRequest.Builder(context).data(hero).size(900, 780).build(),
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.34f },
        ) else Box(Modifier.fillMaxSize().background(Brush.radialGradient(0f to color.copy(alpha = 0.20f), 1f to Color.Transparent, center = Offset(900f, 100f), radius = 1200f)))
        // Darker on the left and along the bottom, where most of the words are.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.66f), 1f to Color.Black.copy(alpha = 0.34f))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
        // (Fainter here: there are words all over these pages.)
        FineTexture(top = false, TextureInk, strength = 0.8f * TEXTURE)
        CompositionLocalProvider(LocalBackdrop provides true, LocalAccent provides color, LocalPlaying provides Playing(logo), content = content)
    }
}

/**
 * Home while a game plays: its logo (or name), the time, large, how long you've been playing, and
 * a place for every page with a few words on it, the last one closing the game. [startedAt]: when
 * it came up; [played]: how long you've played it in all; [usualFor]: what its battery use is kept under.
 */
@Composable
internal fun PlayingHome(
    title: String, emulator: String?, hints: Map<GameTab, String>, startedAt: Long, played: String?, usualFor: String?,
    onOpen: (GameTab) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accent = frontAccent()
    // On a short screen (a larger display size): everything a little smaller, and the pages without their words.
    val compact = LocalConfiguration.current.screenHeightDp < 480
    val side = if (compact) 20.dp else 36.dp
    val (time, battery) = rememberClock()
    Column(modifier.fillMaxSize().padding(start = side, end = side, top = if (compact) 16.dp else 28.dp, bottom = if (compact) 20.dp else 26.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            val logo = LocalPlaying.current?.logo
            val ink = rememberLogoInk(logo)
            Box(Modifier.weight(1f).height(if (compact) 48.dp else 88.dp), contentAlignment = Alignment.CenterStart) {
                if (logo != null && ink != LogoInk.NAME) AsyncImage(
                    model = coil.request.ImageRequest.Builder(context).data(logo).size(640, 240).build(),
                    contentDescription = title, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                    colorFilter = if (ink == LogoInk.WHITE) ColorFilter.tint(Color.White) else null,
                    modifier = Modifier.fillMaxHeight().fillMaxWidth(0.72f).graphicsLayer { alpha = if (ink == null) 0f else 1f },
                ) else {
                    val size = when { compact -> 18.sp; title.length > 34 -> 24.sp; title.length > 20 -> 28.sp; else -> 36.sp }
                    Text(
                        thinBold(title), color = Color.White, fontSize = size, lineHeight = size * 1.08f, letterSpacing = (-0.02).em,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 20.dp),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val soft = Color.White.copy(alpha = 0.72f)
                if (battery != null) Text("Battery $battery%", color = Color.White, fontSize = if (compact) 12.sp else 15.sp, maxLines = 1)
                // About how long that lasts in this game, once WalkThor knows what it uses.
                val left = remember(time, usualFor) {
                    val full = usualFor?.let { PlayStats.usualWatts(context, it) }?.let { StatsReader.fullChargeHours(context, it) }
                    if (full == null || battery == null) null else (full * battery / 100f * 60).toInt()
                }
                if (left != null && left > 0 && !compact) Text(
                    "about " + (if (left >= 60) "${left / 60} h" + (if (left < 300) " ${(left % 60) / 10 * 10} m" else "") else "$left m") + " left",
                    color = soft, fontSize = 13.5.sp, fontWeight = FontWeight.Light, maxLines = 1, modifier = Modifier.padding(top = 3.dp),
                )
                if (emulator != null && !compact) Text(emulator, color = soft, fontSize = 13.5.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        // The time: its digits large, with what follows them (AM) small.
        Row(verticalAlignment = Alignment.Bottom) {
            val digits = time.takeWhile { it.isDigit() || it == ':' || it == '.' }.ifEmpty { time }
            Text(
                digits, color = Color.White, fontSize = if (compact) 54.sp else 112.sp, lineHeight = if (compact) 56.sp else 112.sp,
                fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.05).em, maxLines = 1, modifier = Modifier.alignByBaseline(),
            )
            time.removePrefix(digits).trim().takeIf { it.isNotEmpty() }?.let {
                Text(it, color = Color.White.copy(alpha = 0.6f), fontSize = if (compact) 13.sp else 20.sp, fontWeight = FontWeight.Light, modifier = Modifier.alignByBaseline().padding(start = 12.dp))
            }
        }
        // (The clock's tick redoes this each minute.)
        val now = remember(time) { System.currentTimeMillis() }
        val here = if (startedAt > 0L) com.nerfherder.walkthor.data.GamePlays.timeText(now - startedAt) else null
        val line = buildAnnotatedString {
            if (here != null) { withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append(here) }; append(" this time") }
            if (played != null) append(if (here != null) ", $played before" else "$played played")
            if (here == null && played == null) append("Just started")
        }
        Text(line, color = Color.White.copy(alpha = 0.82f), fontSize = if (compact) 13.sp else 17.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (compact) 2.dp else 8.dp))
        Spacer(Modifier.weight(1f))
        // Every page, four across, with a last one to close the game.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
            listOf(GameTab.PAGES.take(4), GameTab.PAGES.drop(4)).forEachIndexed { row, items ->
                Row(Modifier.fillMaxWidth()) {
                    items.forEach { tab -> PlayingPage(tab.label, hints[tab], accent, compact, { TabIcon(tab, it) }, Modifier.weight(1f)) { onOpen(tab) } }
                    if (row == 1) {
                        // Asks once: a second press within a few seconds closes it.
                        var armed by remember { mutableStateOf(false) }
                        LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(3_000); armed = false } }
                        PlayingPage(
                            if (armed) "Sure?" else "Close", if (armed) "Press again" else "Save first", CloseRed, compact, { CloseMark(it) }, Modifier.weight(1f),
                        ) { if (armed) { armed = false; onClose() } else armed = true }
                    }
                }
            }
        }
    }
}

/** One page's place on Home: a hairline, its mark in [color], its name and a few words. */
@Composable
private fun PlayingPage(name: String, words: String?, color: Color, compact: Boolean, mark: @Composable (Color) -> Unit, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(modifier.height(if (compact) 58.dp else 88.dp)) {
        Box(Modifier.padding(vertical = 8.dp).width(1.dp).fillMaxHeight().background(if (focused) color else Color.White.copy(alpha = 0.16f)))
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(start = 3.dp).clip(RoundedCornerShape(12.dp)).onFocusChanged { focused = it.isFocused }
                .background(if (focused) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                .clickable(onClick = onClick).padding(start = if (compact) 8.dp else 12.dp, end = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(20.dp)) { mark(color) }
            Text(
                name, color = Color.White, fontSize = if (compact) 13.sp else 16.sp, lineHeight = if (compact) 16.sp else 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (compact) 4.dp else 7.dp),
            )
            if (!compact && words != null) Text(
                words, color = Color.White.copy(alpha = 0.66f), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Light,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}
