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
private val CloseRed = Color(0xFFE0483E)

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
) {
    val context = LocalContext.current
    val art = remember { GameArt.get(context) }
    LaunchedEffect(Unit) { if (rom != null) art.load() }
    val artVersion by art.version.collectAsState()
    val hero = previewArt ?: remember(rom?.id, artVersion) {
        rom?.let { art.picture(it, GameArt.Kind.HERO) ?: art.picture(it, GameArt.Kind.COVER) }
    }
    val tint = rom?.let { SystemColors.color(it.system) } ?: frontAccent()
    Box(modifier.fillMaxSize().background(Color.Black)) {
        // The art band, fading into the black the cards sit on.
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.37f)) {
            if (hero != null) AsyncImage(
                model = coil.request.ImageRequest.Builder(context).data(hero).crossfade(220).build(),
                contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            ) else Box(
                // No art: a soft wash of the system's colour (or yours) instead.
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(0f to tint.copy(alpha = 0.35f), 1f to Color.Transparent, center = Offset(900f, 60f), radius = 900f),
                ),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x66000000), 0.35f to Color.Transparent, 1f to Color.Black)))
        }
        // The emulator it's running in, top left.
        if (!emulator.isNullOrBlank()) Text(
            emulator.uppercase(), style = SystemNameStyle.copy(color = Color(0xFFCFC8BC), fontSize = 10.sp, letterSpacing = 1.4.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 26.dp, start = 30.dp, end = 140.dp),
        )
        // The time and battery, top right.
        val (time, battery) = rememberClock()
        Column(Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 30.dp), horizontalAlignment = Alignment.End) {
            Text(time, color = BookColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (battery != null) Text("$battery%", color = Color(0xFFCFC8BC), fontSize = 11.sp, maxLines = 1)
        }
        Column(Modifier.fillMaxSize().padding(start = 25.dp, end = 25.dp, bottom = 25.dp)) {
            Spacer(Modifier.height(64.dp))
            Spacer(Modifier.weight(1f))
            // The system, then the name on up to two lines.
            Column(Modifier.padding(start = 5.dp, end = 30.dp)) {
                if (!sub.isNullOrBlank()) Text(
                    sub.uppercase(), style = SystemNameStyle.copy(color = Color(0xFFCFC8BC), fontSize = 10.sp, letterSpacing = 1.4.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    title, color = BookColors.Text, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            val pages = GameTab.PAGES
            Column(Modifier.height(276.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(pages.take(4), pages.drop(4)).forEachIndexed { row, items ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.forEach { tab ->
                            PageCard(tab.label, hints[tab], { TabIcon(tab, it) }, red = false, onClick = { onOpen(tab) }, modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                        if (row == 1) {
                            // Asks once: a second press within a few seconds closes it.
                            var armed by remember { mutableStateOf(false) }
                            LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(3_000); armed = false } }
                            PageCard(
                                "Close game", if (armed) "Press again to close" else null, { CloseMark(it) }, red = true,
                                onClick = { if (armed) { armed = false; onClose() } else armed = true },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One card: its mark at the top left, its name and hint at the bottom. */
@Composable
private fun PageCard(name: String, hint: String?, mark: @Composable (Color) -> Unit, red: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val accent = frontAccent()
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .bracketed(focused, accent, 9.dp, 3.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(9.dp))
            .background(CardFill)
            .border(1.dp, CardEdge, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Box(Modifier.align(Alignment.TopStart).size(20.dp)) { mark(if (focused) accent else MarkDim) }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(
                name, color = if (red) CloseRed else BookColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (!hint.isNullOrBlank()) Text(
                hint, color = if (focused) BookColors.Text else HintColor, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** A small cross, for Close game. */
@Composable
private fun CloseMark(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val w = 1.6.dp.toPx()
        val a = size.width * 0.25f
        val b = size.width * 0.75f
        drawLine(tint, Offset(a, a), Offset(b, b), w, StrokeCap.Round)
        drawLine(tint, Offset(b, a), Offset(a, b), w, StrokeCap.Round)
    }
}
