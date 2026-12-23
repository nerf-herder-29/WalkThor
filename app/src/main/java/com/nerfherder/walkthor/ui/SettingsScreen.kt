package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown

/** The sections of the settings screen, in the order of the list on its left. */
enum class SettingsSection(val label: String) {
    /** Find any setting by name. */
    SEARCH("Search"),
    /** Wi-Fi, Bluetooth, and controllers (Joy-Cons as the Thor's own). */
    CONNECTIVITY("Connectivity"),
    GENERAL("General"),
    SHORTCUTS("Shortcuts"),
    SCREEN("Screen"),
    /** Sound boost and tone for the Thor's speakers. */
    SOUND("Sound"),
    /** CPU underclocking. */
    SPEED("Speed"),
    EMULATORS("Emulators"),
    /** Your games: the ROMs folder, the games screen, hidden games, music. */
    GUIDES("Library"),
    /** Your games' pictures: the art folder, art sites, downloads. */
    ARTWORK("Artwork"),
    ABOUT("About"),
}

/**
 * The settings screen: a header, the sections down the left, and the chosen section's settings on
 * the right. It covers the shelf; back (or the arrow) returns to it.
 */
@Composable
fun SettingsFrame(
    section: SettingsSection,
    onSection: (SettingsSection) -> Unit,
    version: String,
    onBack: () -> Unit,
    onClose: () -> Unit,
    /** Its own row of section tabs (not when the main tabs already show the sections). */
    showBar: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val narrow = LocalConfiguration.current.screenWidthDp < 520
    // The top screen follows the open section.
    androidx.compose.runtime.LaunchedEffect(section) {
        SettingsTop.section.value = section.label
        SettingsTop.current.value = null
    }
    // With no game running, the top screen explains the setting you're on.
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val gameRunning by com.nerfherder.walkthor.GameFocus.gameRunning.collectAsState()
    androidx.compose.runtime.DisposableEffect(activity, gameRunning) {
        if (activity != null && !gameRunning) Frontend.showTop(activity, moveDown = false)
        onDispose { }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            SettingsTop.section.value = null
            SettingsTop.current.value = null
            Frontend.hideTopSoon()
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            // (Game art's look: Settings' own page has the art behind it.)
            .background(if (!showBar && quietLook()) Color.Transparent else Color(0xFF08080A))
            // Taps on empty space shouldn't fall through to the shelf underneath. (Not a place
            // the controller can land: moving right from Settings' rail landed on this whole
            // page, so the D-pad seemed not to go into the settings.)
            .focusProperties { canFocus = false }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        // The sections as tabs, the way the tabs look during a game.
        if (showBar) TabBarFrame(
            overlay = false,
            start = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = BookColors.TextMuted)
                }
            },
            middle = { SettingsTabsRow(section, onSection, Modifier.weight(1f)) },
            // No close button: closing WalkThor from here left the screens in a bad state.
            end = {},
        )
        if (showBar) HorizontalDivider(color = BookColors.Hairline)
        // The controller: the first D-pad press puts the focus on the first setting.
        val first = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.DisposableEffect(Unit) {
            MainTabs.focusFirst = { runCatching { first.requestFocus() }.isSuccess }
            onDispose { MainTabs.focusFirst = null; MainTabs.rowFocused = false }
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalSettingsSection provides section.label) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .focusRequester(first)
                    // Whether the controller is anywhere among the settings (not row by row, which
                    // briefly reads "nowhere" while moving between rows).
                    .onFocusChanged { MainTabs.rowFocused = it.hasFocus }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (narrow) 12.dp else 20.dp, vertical = 15.dp),
                content = content,
            )
        }
    }
}

/** A group of settings rows under a small heading in your accent (no box round them). */
@Composable
fun SettingsGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    if (title != null && quietLook()) {
        Text(title, color = frontAccent(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 14.dp, bottom = 4.dp))
    } else if (title != null) {
        Text(
            title.uppercase(), color = frontAccent(), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp,
            modifier = Modifier.padding(start = 14.dp, bottom = 4.dp),
        )
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalSettingsGroup provides title) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
    Spacer(Modifier.height(20.dp))
}

/** A short note under a group (what a section needs before its settings appear). */
@Composable
fun SettingsNote(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.42f), fontSize = 12.sp, fontWeight = FontWeight.Light, lineHeight = 17.sp, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp))
}

/**
 * One row: a title, an optional line under it, and whatever goes on the right. Buttons that
 * don't fit beside the title (on the small screen) drop below it.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    divider: Boolean = true,
    buttons: (@Composable RowScope.() -> Unit)? = null,
    /** How it's set now, for the top screen ("On"). */
    value: String? = null,
    /** Puts the buttons on their own line under the title (for longer sets), wrapping if need be. */
    wideButtons: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    if (divider) HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 14.dp))
    // The top screen explains whichever row you touch or move to.
    val section = LocalSettingsSection.current
    val group = LocalSettingsGroup.current
    val info = SettingInfo(section, group, title, subtitle, value)
    val latest = androidx.compose.runtime.rememberUpdatedState(info)
    androidx.compose.runtime.DisposableEffect(title) {
        SettingsTop.titles.add(title)
        onDispose { SettingsTop.titles.remove(title) }
    }
    // Keep the top screen current when this row's value changes.
    androidx.compose.runtime.LaunchedEffect(info) {
        if (SettingsTop.current.value?.title == title) SettingsTop.pick(info)
    }
    var focused by remember { androidx.compose.runtime.mutableStateOf(false) }
    val ring = frontAccent()
    // Found with Search: scrolled to, the controller put on it, and its ring shown for a moment.
    val wanted by SettingsSearch.target.collectAsState()
    var flash by remember { androidx.compose.runtime.mutableStateOf(false) }
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val here = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(wanted) {
        val w = wanted ?: return@LaunchedEffect
        if (w.title != title || w.section.label != section) return@LaunchedEffect
        kotlinx.coroutines.delay(200)
        runCatching { bring.bringIntoView() }
        runCatching { here.requestFocus() }
        SettingsSearch.target.value = null
        flash = true
        kotlinx.coroutines.delay(1_600)
        flash = false
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bring)
            .focusRequester(here)
            .onFocusChanged {
                focused = it.hasFocus
                if (it.hasFocus) SettingsTop.pick(latest.value)
            }
            // Where the controller is: softly lit (and found with Search: your accent, for a moment).
            .background(if (focused) Color.White.copy(alpha = 0.07f) else Color.Transparent, RoundedCornerShape(12.dp))
            .border(1.dp, if (flash) ring else Color.Transparent, RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    SettingsTop.pick(latest.value)
                }
            }
            // (The row's own ring shows where the controller is, so no second one from the press effect.)
            .then(if (onClick != null) Modifier.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick) else Modifier),
    ) {
        val stack = buttons != null && (wideButtons || maxWidth < 380.dp)
        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title, fontSize = 15.sp, fontWeight = if (focused) FontWeight.Normal else FontWeight.Light,
                        color = if (focused) Color.White else Color.White.copy(alpha = 0.82f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(subtitle, fontSize = 11.sp, fontWeight = FontWeight.Light, color = Color.White.copy(alpha = 0.42f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                if (buttons != null && !stack) {
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = buttons)
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
                }
            }
            if (buttons != null && stack) {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) { buttons() }
            }
        }
    }
}

/** An on/off setting: the whole row toggles it. */
@Composable
fun SettingSwitch(title: String, subtitle: String? = null, checked: Boolean, divider: Boolean = true, onChange: (Boolean) -> Unit) {
    SettingRow(title, subtitle, onClick = { onChange(!checked) }, divider = divider, value = if (checked) "On" else "Off") {
        // Shows the setting; the row is what the controller lands on and toggles.
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.scale(0.8f),
            colors = SwitchDefaults.colors(
                checkedTrackColor = frontAccent(),
                checkedThumbColor = Color.Black,
                checkedBorderColor = Color.Transparent,
                uncheckedTrackColor = BookColors.Hairline,
                uncheckedThumbColor = BookColors.TextMuted,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** A row that opens something: an optional value, then a chevron. */
@Composable
fun SettingLink(title: String, subtitle: String? = null, value: String? = null, divider: Boolean = true, onClick: () -> Unit) {
    SettingRow(title, subtitle, onClick = onClick, divider = divider, value = value) {
        if (value != null) Text(value, fontSize = 12.sp, color = BookColors.TextMuted, maxLines = 1)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = BookColors.TextMuted.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

/** A small rounded button inside a row; [quiet] for the less common choice (Unlink). */
@Composable
fun PillButton(text: String, quiet: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = if (quiet) FontWeight.Light else FontWeight.Normal,
        color = if (quiet) Color.White.copy(alpha = 0.5f) else Color.White,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, if (quiet) Color.Transparent else Color.White.copy(alpha = 0.45f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    )
}

/** "Linked" / "Not linked" status tag. */
@Composable
fun StatusTag(text: String, ok: Boolean) {
    Text(
        text,
        fontSize = 10.sp,
        color = if (ok) BookColors.Text else BookColors.TextMuted,
        maxLines = 1,
        modifier = Modifier
            .border(1.dp, if (ok) BookColors.Brass else BookColors.Hairline, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
