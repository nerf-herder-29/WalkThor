package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nerfherder.walkthor.data.GameArt
import com.nerfherder.walkthor.data.Rom

private val CardFill = Color(0xFF0B0A0D)
private val CardEdge = Color(0xFF222026)
private val MarkDim = Color(0xFF6A655E)
private val HintColor = Color(0xFF8A847A)
internal val CloseRed = Color(0xFFFF8A80)

/**
 * Home while a game plays: a band of the game's art across the top with its name, the time and
 * battery, then a card for every page (Drawer, Guide, Mirror, Stats, Shots, Captions, Buttons)
 * and one to close the game. Each card has a small mark, its name and a short live hint ([hints]).
 * The one you're on (with the d-pad) gets the corner brackets and its mark lights in your colour.
 * [rom]: the game, when you started it from WalkThor (for its art); [title] and [sub] otherwise.
 */
@Composable
internal fun GameCardsHome(
    title: String,
    sub: String?,
    /** The emulator it's running in, top left. */
    emulator: String? = null,
    rom: Rom?,
    hints: Map<GameTab, String>,
    onOpen: (GameTab) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Stands in for the art (screenshots). */
    previewArt: Any? = null,
    /** When it came up, how long it's been played in all, and what its battery use is kept under. */
    startedAt: Long = 0L,
    played: String? = null,
    usualFor: String? = null,
) {
    // Game art's look has its own (see Playing).
    if (LocalPlaying.current != null) { PlayingHome(title, emulator, hints, startedAt, played, usualFor, onOpen, onClose, modifier); return }
    val context = LocalContext.current
    val art = remember { GameArt.get(context) }
    LaunchedEffect(Unit) { if (rom != null) art.load() }
    val artVersion by art.version.collectAsState()
    val hero = previewArt ?: remember(rom?.id, artVersion) {
        rom?.let { art.picture(it, GameArt.Kind.HERO) ?: art.picture(it, GameArt.Kind.COVER) }
    }
    val tint = rom?.let { SystemColors.color(com.nerfherder.walkthor.data.PinnedShortcuts.looksLike(it)) } ?: frontAccent()
    // On a short screen (a larger display size): a smaller name, and the cards without hints.
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
    Box(modifier.fillMaxSize().background(Color.Black)) {
        // The game's art fills the whole screen, a little dimmed (more at the top and bottom).
        if (hero != null) AsyncImage(
            model = coil.request.ImageRequest.Builder(context).data(hero).crossfade(220).build(),
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        ) else Box(
            // No art: a soft wash of the system's colour (or yours) instead.
            Modifier.fillMaxSize().background(
                Brush.radialGradient(0f to tint.copy(alpha = 0.38f), 1f to Color.Transparent, center = Offset(1000f, 120f), radius = 1300f),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x8C000000), 0.3f to Color(0x59000000), 0.6f to Color(0x59000000), 1f to Color(0x99000000)),
            ),
        )
        Column(Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, top = 22.dp, bottom = 26.dp)) {
            // The emulator top left, the time and battery top right.
            val (time, battery) = rememberClock()
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    emulator?.uppercase().orEmpty(), style = SystemNameStyle.copy(color = Color(0xFFE8E1D6), fontSize = 10.sp, letterSpacing = 1.4.sp, shadow = Soft),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = 4.dp, end = 16.dp),
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(time, color = BookColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = LocalShadowed)
                    if (battery != null) Text("$battery%", color = Color(0xFFE8E1D6), fontSize = 11.sp, maxLines = 1, style = LocalShadowed)
                }
            }
            // The system, then the name on up to two lines.
            if (!sub.isNullOrBlank()) Text(
                sub.uppercase(), style = SystemNameStyle.copy(color = Color(0xFFE8E1D6), fontSize = 10.sp, letterSpacing = 1.4.sp, shadow = Soft),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (compact) 6.dp else 14.dp),
            )
            Text(
                title, color = BookColors.Text, fontSize = if (compact) 19.sp else 26.sp, lineHeight = if (compact) 23.sp else 30.sp,
                fontWeight = FontWeight.Bold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = LocalShadowed, modifier = Modifier.padding(top = 6.dp),
            )
            // The art shows in the gap; the buttons sit low, four across, clear of the swipe-up
            // handle at the bottom edge (your apps are still a swipe up from there).
            Spacer(Modifier.weight(1f))
            val pages = GameTab.PAGES
            val bh = if (compact) 58.dp else 75.dp
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 20.dp)) {
                listOf(pages.take(4), pages.drop(4)).forEachIndexed { row, items ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 30.dp)) {
                        items.forEach { tab ->
                            PageCard(tab.label, null, { TabIcon(tab, it) }, red = false, compact = compact, onClick = { onOpen(tab) }, modifier = Modifier.weight(1f).height(bh))
                        }
                        if (row == 1) {
                            // Asks once: a second press within a few seconds closes it.
                            var armed by remember { mutableStateOf(false) }
                            LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(3_000); armed = false } }
                            PageCard(
                                if (armed) "Press again" else if (compact) "Close" else "Close game", null, { CloseMark(it) }, red = true, compact = compact,
                                onClick = { if (armed) { armed = false; onClose() } else armed = true },
                                modifier = Modifier.weight(1f).height(bh),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A soft shadow behind words, so they read over any picture. */
private val Soft = androidx.compose.ui.graphics.Shadow(Color(0x99000000), Offset(0f, 1f), 10f)
private val LocalShadowed: androidx.compose.ui.text.TextStyle
    @Composable get() = androidx.compose.material3.LocalTextStyle.current.copy(shadow = Soft)

/** One card: its mark at the top left, its name and hint at the bottom. */
@Composable
private fun PageCard(name: String, hint: String?, mark: @Composable (Color) -> Unit, red: Boolean, onClick: () -> Unit, modifier: Modifier, compact: Boolean = false) {
    val accent = frontAccent()
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            // No outline: just four corners, like your games in the library; yours in your colour when you're on it.
            .bracketed(true, if (focused) accent else Color.White.copy(alpha = 0.7f), 5.dp, 0.dp, width = if (focused) 2.5.dp else 1.5.dp, arm = if (focused) 7.dp else 3.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(if (compact) 16.dp else 20.dp)) {
            Box(Modifier.size(20.dp).graphicsLayer {
                if (compact) { scaleX = 0.8f; scaleY = 0.8f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
            }) { mark(if (focused) accent else if (red) CloseRed else Color.White) }
        }
        Text(
            name, color = if (red) CloseRed else BookColors.Text, fontSize = if (compact) 10.sp else 12.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = LocalShadowed, modifier = Modifier.padding(top = if (compact) 4.dp else 6.dp),
        )
    }
}

/** A small cross, for Close game. */
@Composable
internal fun CloseMark(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val w = 1.6.dp.toPx()
        val a = size.width * 0.25f
        val b = size.width * 0.75f
        drawLine(tint, Offset(a, a), Offset(b, b), w, StrokeCap.Round)
        drawLine(tint, Offset(b, a), Offset(a, b), w, StrokeCap.Round)
    }
}
