@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    Box(
        Modifier.height(17.dp).then(if (name.length == 1) Modifier.width(17.dp) else Modifier)
            .clip(shape).background(Color(0xFF1C1A20)).border(1.dp, color.copy(alpha = 0.9f), shape)
            .padding(horizontal = if (name.length == 1) 0.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Centred on the key (without the font's extra space above and below).
        Text(
            name, color = Color(0xFFE6E0D6), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(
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
    /** The console island you're on (null on all your games, or Apps). */
    place: String? = null,
    /** Y: the map of your islands. */
    onMap: (() -> Unit)? = null,
) {
    val accent = frontAccent()
    @Composable
    fun Item(onClick: () -> Unit, content: @Composable () -> Unit) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) { content() }
    }
    Row(modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Item(onSwitch) {
            Box(Modifier.padding(end = 1.dp)) { GamesIcon(if (onApps) Quiet else accent) }
            AppsIcon(if (onApps) accent else Quiet)
            KeyChip("L1"); KeyChip("R1")
            place?.let { Text(it, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp)) }
        }
        if (onMap != null) Item(onMap) { KeyChip("Y"); Text("Map", color = Quiet, fontSize = 10.sp) }
        if (onSearch == null && arrange == null) Box(Modifier.width(1.dp))
        if (onSearch != null) Item(onSearch) { KeyChip("SELECT"); Text("Search", color = Quiet, fontSize = 10.sp) }
        if (arrange != null && onArrange != null) Item(onArrange) { KeyChip("L3"); Text(arrange, color = Quiet, fontSize = 10.sp) }
        Item(onSettings) { KeyChip("START"); Text("Settings", color = Quiet, fontSize = 10.sp) }
        // The time and battery, so the bottom screen is complete on its own.
        val (time, battery) = rememberClock()
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(time, color = Color(0xFFE6E0D6), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            battery?.let { Text("$it%", color = Quiet, fontSize = 10.sp, maxLines = 1, softWrap = false) }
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
    val first = listOf(SettingsSection.CONTROLLERS, SettingsSection.SHORTCUTS)
    listOf<MainTab>(MainTab.Updates) + (first + SettingsSection.entries.filter { it !in first }).map { MainTab.Settings(it) }
}

/**
 * Settings, opened with Start: its sections down a rail on the left (the D-pad moves along them,
 * or tap one), the chosen one beside it. B, or Start again, goes back to your games.
 */
@Composable
fun SettingsRail(selected: MainTab, onSelect: (MainTab) -> Unit, onClose: () -> Unit, content: @Composable () -> Unit) {
    val accent = frontAccent()
    val here = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        RailFocus.request = { runCatching { here.requestFocus() }.isSuccess }
        onDispose { RailFocus.request = null; RailFocus.focused = false }
    }
    Row(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier.width(150.dp).fillMaxHeight().padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
        ) {
            Text(
                "Settings", color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 19.sp,
                modifier = Modifier.padding(start = 10.dp, bottom = 10.dp),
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
                    val tint = if (on) accent else Color(0xFF9A948A)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (on) accent.copy(alpha = 0.10f) else Color.Transparent)
                            // On the rail with the controller, moving to a section opens it beside.
                            .then(if (on) Modifier.focusRequester(here) else Modifier)
                            .onFocusChanged { if (it.isFocused && tab != selected) onSelect(tab) }
                            .clickable { onSelect(tab) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        when (tab) {
                            MainTab.Updates -> UpdatesIcon(tint)
                            is MainTab.Settings -> SectionIcon(tab.section, tint)
                            else -> {}
                        }
                        Text(tab.label, color = tint, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
            Row(
                Modifier.padding(start = 6.dp, top = 6.dp, bottom = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                KeyChip("B"); Text("Back to games", color = Quiet, fontSize = 10.sp)
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF17161B)))
        Box(Modifier.weight(1f).fillMaxHeight()) { content() }
    }
}
