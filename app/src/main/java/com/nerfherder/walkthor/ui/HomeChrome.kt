@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nerfherder.walkthor.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Going between Games and Apps: the bubbles of the one you're leaving scatter out to the edges,
 * then the other's fly in and settle. [scatter] runs 0 to 1 while leaving, then -1 back to 0
 * while arriving; [BubbleCloud] reads it.
 */
object CloudSwap {
    val scatter = mutableFloatStateOf(0f)
    @Volatile var busy = false

    /**
     * Games and Apps as two islands in one space: the clouds leave the black and the dots to it
     * (so both show while you move between them), and dragging past a cloud's edge carries on
     * towards the other island ([onOverscroll], with the distance past the edge in pixels, then
     * [onOverscrollEnd] with the speed). [moving] while between the islands.
     */
    val inWorld = androidx.compose.runtime.mutableStateOf(false)
    val moving = androidx.compose.runtime.mutableStateOf(false)
    @Volatile var onOverscroll: ((Float) -> Unit)? = null
    @Volatile var onOverscrollEnd: ((Float) -> Unit)? = null
}

private val Quiet = Color(0xFF6C675F)

/**
 * A button, drawn like a key on a controller: a dark rounded key with its name ("L1", "START"),
 * round for a single letter.
 */
@Composable
fun KeyChip(name: String, color: Color = Quiet) {
    val shape = if (name.length == 1) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(6.dp)
    // Pressing that button: it dips and fills with your accent, as every button prompt does.
    val press = rememberKeyPress(name)
    val accent = frontAccent()
    Box(
        Modifier.height(17.dp).then(if (name.length == 1) Modifier.width(17.dp) else Modifier)
            .graphicsLayer { val k = 1f - 0.12f * press; scaleX = k; scaleY = k }
            .clip(shape).background(androidx.compose.ui.graphics.lerp(Color(0xFF1C1A20), accent, press))
            .border(1.dp, androidx.compose.ui.graphics.lerp(color.copy(alpha = 0.9f), accent, press), shape)
            .padding(horizontal = if (name.length == 1) 0.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Centred on the key (without the font's extra space above and below).
        Text(
            name, color = androidx.compose.ui.graphics.lerp(Color(0xFFE6E0D6), Color.Black, press), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, 
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeight = 8.sp,
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
            ),
        )
    }
}

/** How far down the rule under the header is. */
internal val HEADER_RULE = 47.dp

/**
 * The one quiet line under the cloud: Games or Apps (and L1 / R1 to switch), search, how the
 * cloud's arranged, and Settings. Everything else on the bottom screen is bubbles. The one
 * you're on is in the accent colour (the stick lights' colour, or white with them off).
 */
@Composable
fun QuietLine(
    onApps: Boolean,
    onSwitch: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    arrange: String? = null,
    onArrange: (() -> Unit)? = null,
    /** Say it (holding Select): on the games screen. */
    onSayIt: (() -> Unit)? = null,
) {
    val quiet = quietLook()
    // (With Game art's look, what the buttons do is on the top screen: see TopHints.)
    val placeSize = if (quiet) 15.sp else 12.sp
    /** What you can do, with the button that does it in front (tap it too). */
    @Composable
    fun Link(text: String, key: String, glyph: String = key, onClick: () -> Unit) = Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 3.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PressGlyph(glyph, key)
        Box(Modifier.width(4.dp))
        Text(text, color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
    }
    // (A fine rule under it, always at the same height.)
    if (quiet) Box(Modifier.fillMaxWidth().height(HEADER_RULE + 1.dp).drawBehind { fineRule(HEADER_RULE, 20.dp) })
    Row(modifier.padding(start = 16.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        // Where you are and the other, small, with the keys that switch between them (L1 / R1, or tap).
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSwitch).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Games", color = Color.White.copy(alpha = if (onApps) 0.3f else 0.85f), fontSize = placeSize, fontWeight = if (onApps) FontWeight.Light else if (quiet) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, softWrap = false)
            Text("Apps", color = Color.White.copy(alpha = if (onApps) 0.85f else 0.3f), fontSize = placeSize, fontWeight = if (onApps) (if (quiet) FontWeight.SemiBold else FontWeight.Normal) else FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 10.dp))
            if (!quiet) PressGlyph("L1", modifier = Modifier.padding(start = 8.dp))
            if (!quiet) PressGlyph("R1", modifier = Modifier.padding(start = 4.dp))
        }
        // Search (Select; held, Say it), how they're arranged (L3) and Settings (Start),
        // each with its button in front. They take the room that's left: if it's short, the least
        // needed step aside (how they're arranged first), so nothing is pushed off the screen.
        val links = buildList<Pair<Int, @Composable () -> Unit>> {
            // Search and Say it share Select (a tap, or held): one prompt, so both always fit.
            if (onSearch != null) add(1 to {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Link("Search", "SEL", onClick = onSearch)
                    if (onSayIt != null) Text(
                        "· hold: Say it", color = Color.White.copy(alpha = 0.32f), fontSize = 10.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSayIt).padding(vertical = 4.dp).padding(end = 3.dp),
                    )
                }
            })
            // (No search here, as on Apps: Say it on its own.)
            if (onSearch == null && onSayIt != null) add(1 to { Link("Say it", "SEL", "HOLD SEL", onClick = onSayIt) })
            if (arrange != null && onArrange != null) add(2 to { Link(arrange, "L3", onClick = onArrange) })
            add(0 to { Link("Settings", "START", onClick = onSettings) })
        }
        if (quiet) Box(Modifier.weight(1f)) else FitRow(
            count = links.size,
            keep = links.indices.sortedBy { links[it].first },
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        ) { links.forEach { it.second() } }
        // Then the time, the battery and your avatar: always in their place.
        val (time, battery) = rememberClock()
        Text(time, color = Color.White, fontSize = if (quiet) 13.sp else 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp))
        battery?.let { Text("$it%", color = Color.White.copy(alpha = 0.55f), fontSize = if (quiet) 13.sp else 11.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = if (quiet) 7.dp else 4.dp)) }
        // Your avatar at the very end (Settings › General › Your avatar). Tap it (or press Y) to change it.
        val hdrContext = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Avatars.load(hdrContext) }
        val me by com.nerfherder.walkthor.data.Avatars.current.collectAsState()
        val meShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
        // (Y opens it too: a small Y on its corner.)
        if (meShown) Box(
            Modifier.padding(start = 8.dp).clickable(
                interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
            ) { com.nerfherder.walkthor.data.Avatars.editing.value = true },
        ) {
            LiveAvatar(me, if (quiet) 32.dp else 28.dp, ring = true)
            if (!quiet) Box(Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp)) { RoundGlyph("Y") }
        }
    }
}

/** Whether the controller is on Settings' rail (so the D-pad moves along it, not into the section). */
object RailFocus {
    @Volatile var focused = false
    /** Puts the controller on the open section's place on the rail; returns whether it could. */
    @Volatile var request: (() -> Boolean)? = null
}

/** Settings' sections, down the side rail: Updates, then each section. */
val SettingsTabs: List<MainTab> by lazy {
    val first = listOf(SettingsSection.CONNECTIVITY, SettingsSection.SHORTCUTS)
    // Search first, then Updates, then each section.
    listOf<MainTab>(MainTab.Settings(SettingsSection.SEARCH), MainTab.Updates) +
        (first + SettingsSection.entries.filter { it !in first && it != SettingsSection.SEARCH }).map { MainTab.Settings(it) }
}

/**
 * Settings, opened with Start: its sections down a rail on the left (the D-pad moves along them,
 * or tap one), the chosen one beside it. B, or Start again, goes back to your games.
 */
@Composable
fun SettingsRail(selected: MainTab, onSelect: (MainTab) -> Unit, onClose: () -> Unit, content: @Composable () -> Unit) {
    val quiet = quietLook()
    val accent = frontAccent()
    val here = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        RailFocus.request = { runCatching { here.requestFocus() }.isSuccess }
        onDispose { RailFocus.request = null; RailFocus.focused = false }
    }
    // (Game art's look: Settings' own map shows through from behind; see SettingsBehind.)
    Box(Modifier.fillMaxSize().background(if (quiet) Color.Transparent else Color(0xFF08080A))) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.width(150.dp).fillMaxHeight().padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
        ) {
            Text(
                "Settings", color = Color.White, fontWeight = if (quiet) FontWeight.Bold else FontWeight.ExtraLight, fontSize = if (quiet) 25.sp else 27.sp, letterSpacing = (-0.4).sp,
                modifier = Modifier.padding(start = 10.dp, bottom = 12.dp),
            )
            Column(
                Modifier.weight(1f)
                    .onFocusChanged { RailFocus.focused = it.hasFocus }
                    // Coming back to the rail lands on the open section, not whichever is level
                    // with where you were (which opened that one instead).
                    .focusProperties { enter = { here } }
                    .focusGroup()
                    .verticalScroll(rememberScrollState()),
            ) {
                SettingsTabs.forEach { tab ->
                    val on = tab == selected
                    val tint = if (on) (if (quiet) accent else Color.White) else Color.White.copy(alpha = if (quiet) 0.62f else 0.45f)
                    var focusedHere by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (on && (!quiet || focusedHere)) Color.White.copy(alpha = 0.09f) else Color.Transparent)
                            // On the rail with the controller, moving to a section opens it beside.
                            .then(if (on) Modifier.focusRequester(here) else Modifier)
                            .onFocusChanged { focusedHere = it.isFocused; if (it.isFocused && tab != selected) onSelect(tab) }
                            .clickable { onSelect(tab) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        // Words only, the open one marked with a dot in your accent.
                        if (!quiet) Box(Modifier.size(5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (on) accent else Color.Transparent))
                        Text(tab.label, color = tint, fontSize = 14.sp, fontWeight = if (on) (if (quiet) FontWeight.Bold else FontWeight.Normal) else FontWeight.Light, maxLines = 1)
                    }
                }
            }
            Row(
                Modifier.padding(start = 6.dp, top = 6.dp, bottom = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (quiet) Text("‹  Back to games", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, fontWeight = FontWeight.Light)
                else { KeyChip("B"); Text("Back to games", color = Quiet, fontSize = 10.sp) }
            }
        }
        if (!quiet) Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.05f)))
        Box(Modifier.weight(1f).fillMaxHeight()) { content() }
    }
    }
}
