@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nerfherder.walkthor.ui

import androidx.compose.ui.draw.shadow
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/**
 * One thing you can do with a game, on its page. [thumb]: a small preview at the row's end (its
 * pictures). [onX]: what X does on this row (going back to the usual picture).
 */
class GameMenuItem(
    val icon: ImageVector,
    val label: String,
    val detail: String? = null,
    val thumb: (@Composable () -> Unit)? = null,
    val onX: (() -> Unit)? = null,
    /** What X does on this row, for the hint at the bottom (going back to the usual one, if not said). */
    val xLabel: String? = null,
    val action: () -> Unit,
)

/**
 * A game's own page (X, or a long press): its art faded in behind, its cover and name on the
 * left, and what you can do with it as a list on the right. Up and down move, A picks, B closes.
 * An app's page is the same, with its icon ([innerPicture]) in place of the cover, in the same shape.
 */
@Composable
fun GameMenuPage(
    title: String,
    systemName: String?,
    systemColor: Color,
    cover: Uri?,
    hero: Uri?,
    items: List<GameMenuItem>,
    onClose: () -> Unit,
    /** In place of the cover, in the same shape as your games and apps (an app's icon, say). */
    innerPicture: (@Composable () -> Unit)? = null,
    /** What else is known about it (its year, genre, players and developer), under its name. */
    facts: List<String> = emptyList(),
    /** Which list this is, when a page has more than one (its pictures): each comes back to where you were on it. */
    list: String = "",
) {
    val quiet = quietLook()
    // (Game art's look: the page in the game's own colour.)
    val accent = if (quiet) rememberArtColor(hero ?: cover, systemColor) else frontAccent()
    val ink = androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.88f)
    val first = remember { FocusRequester() }
    var focusedAt by remember { mutableStateOf(0) }
    val wasAt = remember { HashMap<String, Int>() }
    var anyFocused by remember { mutableStateOf(false) }
    val startAt = (wasAt[list] ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
    LaunchedEffect(list) { runCatching { first.requestFocus() } }
    androidx.activity.compose.BackHandler { onClose() }
    // (Game art's look: a sheet of frosted glass, with your games blurred behind it.)
    GlassWhile()
    Box(
        Modifier.fillMaxSize().background(if (quiet) Color.Black.copy(alpha = 0.28f) else Color.Black)
            // Taps on empty space close it; nothing falls through to the cloud.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                when (k.keyCode) {
                    KeyEvent.KEYCODE_BUTTON_B -> { if (k.action == KeyEvent.ACTION_UP) onClose(); true }
                    // X on a picture's row: back to its usual one.
                    KeyEvent.KEYCODE_BUTTON_X -> {
                        if (k.action == KeyEvent.ACTION_UP) items.getOrNull(focusedAt)?.onX?.invoke()
                        true
                    }
                    else -> false
                }
            },
    ) {
        // The game's art, faded in behind.
        if (!quiet) (hero ?: cover)?.let { art ->
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(art).build(),
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.45f },
            )
        }
        if (!quiet) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.92f)))))
        if (!quiet) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))))
        Row(
            (if (quiet) Modifier.fillMaxSize().padding(16.dp).glass(30.dp, accent).padding(horizontal = 24.dp, vertical = 14.dp)
            else Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 26.dp)), verticalAlignment = Alignment.CenterVertically) {
            // The game: its cover in its system's ring, its name and system.
            Column(Modifier.width(if (quiet) 176.dp else 210.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                val picture: @Composable () -> Unit = {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1E1C22))) {
                        if (innerPicture != null) innerPicture()
                        else if (cover != null) AsyncImage(
                            model = coil.request.ImageRequest.Builder(LocalContext.current).data(cover).build(),
                            contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        ) else BubbleStandIn("", systemColor) // (its name is just below)
                    }
                }
                // Shaped as the games screen shows it: a bubble, a cover, a square…
                val layout by GamesLayout.current.collectAsState()
                when (layout) {
                    // (No ring: the picture alone, with a soft shadow, as on the games screen.)
                    GamesLayout.BUBBLES, GamesLayout.WHEEL -> Box(
                        Modifier.size(if (quiet) 156.dp else 170.dp).shadow(24.dp, CircleShape).clip(CircleShape),
                    ) { picture() }
                    GamesLayout.SHELF -> SystemFrame(systemColor, null, 10.dp, false, accent, Modifier.width(150.dp).aspectRatio(0.71f), stroke = 3.dp) { picture() }
                    GamesLayout.LIST -> SystemFrame(systemColor, null, 22.dp, false, accent, Modifier.size(if (quiet) 156.dp else 170.dp), stroke = 3.dp) { picture() }
                    GamesLayout.GRID -> SystemFrame(systemColor, null, 8.dp, false, accent, Modifier.size(if (quiet) 156.dp else 170.dp), stroke = 3.dp) { picture() }
                }
                // Its system in small capitals in your accent, then its name.
                systemName?.let {
                    Text(
                        if (quiet) it else it.uppercase(), color = accent, fontSize = if (quiet) 13.sp else 9.sp,
                        fontWeight = if (quiet) FontWeight.SemiBold else FontWeight.Bold, letterSpacing = if (quiet) 0.sp else 1.8.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 22.dp),
                    )
                }
                Text(
                    title, color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp,
                    // Smaller for long names, so the whole name shows.
                    fontSize = when { title.length > 40 -> 17.sp; title.length > 24 -> 20.sp; else -> 24.sp },
                    lineHeight = when { title.length > 40 -> 20.sp; title.length > 24 -> 23.sp; else -> 27.sp },
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (facts.isNotEmpty()) Text(
                    facts.joinToString(", "), color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, fontWeight = FontWeight.Light, lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 8.dp, end = 8.dp),
                )
            }
            Spacer(Modifier.width(if (quiet) 24.dp else 34.dp))
            // What you can do with it.
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .onFocusChanged { anyFocused = it.hasFocus }
                    .focusProperties { exit = { FocusRequester.Cancel } }.focusGroup(),
                verticalArrangement = Arrangement.Center,
            ) {
                items.forEachIndexed { i, item -> androidx.compose.runtime.key(list, i) {
                    var onIt by remember { mutableStateOf(false) }
                    // (Opened by touch, nothing has the controller yet: the first one, Play, stands out.)
                    val focused = onIt || (quiet && !anyFocused && i == startAt && list.isEmpty())
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (i == startAt) Modifier.focusRequester(first) else Modifier)
                            .onFocusChanged { onIt = it.isFocused; if (it.isFocused) { focusedAt = i; wasAt[list] = i } }
                            .clip(RoundedCornerShape(if (quiet) 12.dp else 10.dp))
                            .background(if (!focused) Color.Transparent else if (quiet) accent else Color.White.copy(alpha = 0.07f))
                            .clickable { item.action() }
                            .padding(horizontal = if (quiet) 16.dp else 12.dp, vertical = if (quiet) 11.dp else 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (quiet) {
                            // Its name, and how it stands now on the right.
                            Text(
                                item.label, color = if (focused) ink else Color.White.copy(alpha = 0.92f), fontSize = 16.sp, lineHeight = 20.sp,
                                fontWeight = if (focused) FontWeight.Bold else FontWeight.Light, maxLines = 2,
                                modifier = if (item.detail == null) Modifier.weight(1f) else Modifier.widthIn(max = 220.dp),
                            )
                            item.detail?.let {
                                Text(
                                    it, color = if (focused) ink.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.5f), fontSize = 13.sp, lineHeight = 17.sp,
                                    fontWeight = if (focused) FontWeight.Medium else FontWeight.Light, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).padding(start = 14.dp),
                                )
                            }
                        } else {
                        Icon(item.icon, contentDescription = null, tint = if (focused) accent else Color.White.copy(alpha = 0.4f), modifier = Modifier.size(18.dp))
                        // Everything fits: the name wraps if it must, and its detail goes underneath it.
                        Column(Modifier.padding(start = 14.dp).weight(1f)) {
                            Text(
                                item.label, color = if (focused) Color.White else Color.White.copy(alpha = 0.82f), fontSize = 15.sp, lineHeight = 18.sp,
                                fontWeight = if (focused) FontWeight.Normal else FontWeight.Light, letterSpacing = 0.sp,
                            )
                            item.detail?.let { Text(it, color = Color.White.copy(alpha = 0.42f), fontSize = 11.sp, fontWeight = FontWeight.Light, lineHeight = 15.sp, letterSpacing = 0.sp, modifier = Modifier.padding(top = 2.dp)) }
                        }
                        }
                        item.thumb?.let { thumb ->
                            Box(
                                Modifier.padding(start = 12.dp).size(width = 64.dp, height = 42.dp).clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF141218)),
                                contentAlignment = Alignment.Center,
                            ) { thumb() }
                        }
                    }
                    if (!quiet && i < items.lastIndex) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(Color.White.copy(alpha = 0.06f)))
                } }
            }
        }
        // What the buttons do, small, along the bottom right.
        val xOn = items.getOrNull(focusedAt)?.takeIf { it.onX != null }
        // (With Game art's look, on the top screen.)
        if (quiet) TopHintsWhile(listOfNotNull(
            HintKey("B", if (list.isEmpty()) "Close" else "Back"), xOn?.let { HintKey("X", it.xLabel ?: "Usual one") }, HintKey("A", "Choose"),
        )) else QuietHints(
            Modifier.align(Alignment.BottomEnd).padding(end = 30.dp, bottom = 14.dp),
            a = if (xOn != null) "Choose" else null, x = xOn?.let { it.xLabel ?: "Usual one" }, b = if (list.isEmpty()) "Close" else "Back",
        )
    }
}
