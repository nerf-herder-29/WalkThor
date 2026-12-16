package com.nerfherder.walkthor.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow

/** The setting being explained on the top screen. */
data class SettingInfo(val section: String, val group: String?, val title: String, val text: String?, val value: String?)

/**
 * Settings across both screens: while Settings is open with no game running, the top screen
 * explains the setting you're on (the last one you touched or moved to).
 */
object SettingsTop {
    /** The open section's name, or null when Settings isn't open. */
    val section = MutableStateFlow<String?>(null)
    /** The setting you're on, or null for none yet. */
    val current = MutableStateFlow<SettingInfo?>(null)
    /** The open section's settings, top to bottom, for the overview before you pick one. */
    val titles = mutableStateListOf<String>()

    fun pick(info: SettingInfo) {
        if (section.value != null) current.value = info
    }
}

/** The settings group a row sits in, for the top screen's breadcrumb. */
val LocalSettingsGroup = compositionLocalOf<String?> { null }
/** The section a row sits in. */
val LocalSettingsSection = compositionLocalOf<String> { "" }

/** One tab: its name and its small icon, drawn in the given colour. */
class TabItem(val label: String, val icon: @Composable (Color) -> Unit)

/**
 * A row of tabs drawn like the tabs during a game: a small icon over each name, and a short line
 * under the open one that glides to whichever you pick.
 */
@Composable
fun TabsRow(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    // Many tabs: each keeps a comfortable size and the row scrolls, keeping the open one in view.
    if (items.size > 8) { ScrollingTabsRow(items, selected, onSelect, modifier); return }
    val narrow = LocalConfiguration.current.screenWidthDp < 480 || items.size > 6
    val bounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicator = remember { Animatable(Float.NaN) }
    val target = bounds[selected]?.let { (x, w) -> x + w / 2 }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (indicator.value.isNaN()) indicator.snapTo(target)
        else indicator.animateTo(target, spring(dampingRatio = 0.82f, stiffness = 420f))
    }
    Row(
        modifier
            .fillMaxHeight()
            .padding(vertical = 6.dp)
            .drawWithContent {
                drawContent()
                val cx = indicator.value
                if (!cx.isNaN()) {
                    val half = 14.dp.toPx()
                    val y = size.height - 2.dp.toPx()
                    drawLine(Color(0xFFF5F5FA), Offset(cx - half, y), Offset(cx + half, y), 3.dp.toPx(), StrokeCap.Round)
                }
            },
        horizontalArrangement = Arrangement.spacedBy(if (items.size > 6) 0.dp else if (narrow) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, item ->
            val on = i == selected
            val tint = if (on) BookColors.Text else Color.White.copy(alpha = 0.55f)
            Column(
                Modifier
                    // Longer names get more room, so none is cut off.
                    .weight(item.label.length.coerceAtLeast(5) + 3f)
                    .fillMaxHeight()
                    .onGloballyPositioned { c -> bounds[i] = c.positionInParent().x to c.size.width.toFloat() }
                    .focusProperties { canFocus = false }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                item.icon(tint)
                Spacer(Modifier.height(3.dp))
                Text(
                    item.label,
                    color = tint,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = if (items.size > 6) 10.5.sp else if (narrow) 11.sp else 12.sp,
                    letterSpacing = if (items.size > 6) (-0.2).sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** [TabsRow] for many tabs: full-size tabs in a row that scrolls, with soft fades at an edge that has more. */
@Composable
private fun ScrollingTabsRow(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val bounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicator = remember { Animatable(Float.NaN) }
    val scroll = androidx.compose.foundation.rememberScrollState()
    val target = bounds[selected]?.let { (x, w) -> x + w / 2 }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (indicator.value.isNaN()) indicator.snapTo(target)
        else indicator.animateTo(target, spring(dampingRatio = 0.82f, stiffness = 420f))
    }
    // Bring the open tab into the middle of the row.
    LaunchedEffect(selected, bounds[selected], scroll.viewportSize) {
        val (x, w) = bounds[selected] ?: return@LaunchedEffect
        val to = (x + w / 2 - scroll.viewportSize / 2f).toInt().coerceIn(0, scroll.maxValue)
        scroll.animateScrollTo(to)
    }
    val fade = 22.dp
    Box(
        modifier.fillMaxHeight()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val f = fade.toPx()
                if (scroll.value > 0) drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, f / size.width to Color.Black),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
                if (scroll.value < scroll.maxValue) drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(1f - f / size.width to Color.Black, 1f to Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            },
    ) {
        Row(
            Modifier
                .fillMaxHeight()
                .horizontalScroll(scroll)
                .padding(vertical = 6.dp)
                .drawWithContent {
                    drawContent()
                    val cx = indicator.value
                    if (!cx.isNaN()) {
                        val half = 14.dp.toPx()
                        val y = size.height - 2.dp.toPx()
                        drawLine(Color(0xFFF5F5FA), Offset(cx - half, y), Offset(cx + half, y), 3.dp.toPx(), StrokeCap.Round)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { i, item ->
                val on = i == selected
                val tint = if (on) BookColors.Text else Color.White.copy(alpha = 0.55f)
                Column(
                    Modifier
                        .fillMaxHeight()
                        .widthIn(min = 64.dp)
                        .onGloballyPositioned { c -> bounds[i] = c.positionInParent().x to c.size.width.toFloat() }
                        .focusProperties { canFocus = false }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(i) }
                        .padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    item.icon(tint)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.label,
                        color = tint,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** The settings sections as tabs (Settings during a game). */
@Composable
fun SettingsTabsRow(selected: SettingsSection, onSelect: (SettingsSection) -> Unit, modifier: Modifier = Modifier) {
    val items = remember { SettingsSection.entries.map { s -> TabItem(s.label) { c -> SectionIcon(s, c) } } }
    TabsRow(items, SettingsSection.entries.indexOf(selected), { onSelect(SettingsSection.entries[it]) }, modifier)
}

/** The bottom screen's tabs with no game running: your games, your apps, then each settings section. */
sealed class MainTab(val label: String) {
    data object Games : MainTab("Games")
    data object Apps : MainTab("Apps")
    /** Your emulators' updates (also in the drawer). */
    data object Updates : MainTab("Updates")
    class Settings(val section: SettingsSection) : MainTab(section.label) {
        override fun equals(other: Any?) = other is Settings && other.section == section
        override fun hashCode() = section.hashCode()
    }
    companion object {
        // Lazily: the tabs are subclasses, not yet made while this class is first being set up.
        val all: List<MainTab> by lazy { listOf(Games, Apps, Updates) + SettingsSection.entries.map { Settings(it) } }
        fun byName(name: String?): MainTab = all.firstOrNull { it.label == name } ?: Games
    }
}

/** The L1 / R1 handler for the main tabs, while they're up (MainActivity passes it presses first). */
object MainTabs {
    @Volatile var shoulder: ((android.view.KeyEvent) -> Boolean)? = null
    /** Whether a row of the open tab has the controller's focus (so the D-pad moves between rows). */
    @Volatile var rowFocused = false
    /** Puts the controller's focus on the open tab's first row; returns whether it could. */
    @Volatile var focusFirst: (() -> Boolean)? = null
}

/** The main tabs' row, with the search button (on Games) at the right. */
@Composable
fun MainTabBar(selected: MainTab, onSelect: (MainTab) -> Unit, onSearch: (() -> Unit)?) {
    val items = remember {
        MainTab.all.map { t ->
            TabItem(t.label) { c ->
                when (t) {
                    MainTab.Games -> GamesIcon(c)
                    MainTab.Apps -> AppsIcon(c)
                    MainTab.Updates -> UpdatesIcon(c)
                    is MainTab.Settings -> SectionIcon(t.section, c)
                }
            }
        }
    }
    // The whole width for the tabs, with just the search button's room at the right.
    Row(
        Modifier.fillMaxWidth().height(TabBarHeight).background(BookColors.Ink).padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabsRow(items, MainTab.all.indexOf(selected).coerceAtLeast(0), { onSelect(MainTab.all[it]) }, Modifier.weight(1f))
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            if (onSearch != null) {
                androidx.compose.material3.IconButton(onClick = onSearch) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.Search,
                        contentDescription = "Search your games", tint = BookColors.TextMuted,
                    )
                }
            }
        }
    }
}

/** A rounded screen with a play mark: your games. */
@Composable
internal fun GamesIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val s = size.width
        val w = 1.6.dp.toPx()
        drawRoundRect(tint, Offset(s * 0.06f, s * 0.14f), Size(s * 0.88f, s * 0.72f), CornerRadius(s * 0.2f), style = Stroke(w))
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(s * 0.42f, s * 0.34f); lineTo(s * 0.66f, s * 0.5f); lineTo(s * 0.42f, s * 0.66f); close()
        }
        drawPath(p, tint)
    }
}

/** An arrow down into a tray: updates. */
@Composable
internal fun UpdatesIcon(tint: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val s = size.width
        val st = Stroke(s * 0.08f, cap = StrokeCap.Round)
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(s * 0.5f, s * 0.1f); lineTo(s * 0.5f, s * 0.62f)
            moveTo(s * 0.3f, s * 0.43f); lineTo(s * 0.5f, s * 0.63f); lineTo(s * 0.7f, s * 0.43f)
            moveTo(s * 0.12f, s * 0.6f); lineTo(s * 0.12f, s * 0.88f); lineTo(s * 0.88f, s * 0.88f); lineTo(s * 0.88f, s * 0.6f)
        }
        drawPath(p, tint, style = st)
    }
}

/** Four small squares: your apps. */
@Composable
internal fun AppsIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val s = size.width
        val w = 1.6.dp.toPx()
        val k = s * 0.36f
        for ((x, y) in listOf(0.08f to 0.08f, 0.56f to 0.08f, 0.08f to 0.56f, 0.56f to 0.56f)) {
            drawRoundRect(tint, Offset(s * x, s * y), Size(k, k), CornerRadius(s * 0.08f), style = Stroke(w))
        }
    }
}

/** Each section's small line icon, in the same hand as the game tabs'. */
@Composable
fun SectionIcon(section: SettingsSection, tint: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val w = 1.6.dp.toPx()
        val s = size.width
        val stroke = Stroke(width = w, cap = StrokeCap.Round)
        when (section) {
            SettingsSection.SEARCH -> {
                // A magnifying glass.
                drawCircle(tint, radius = s * 0.26f, center = Offset(s * 0.42f, s * 0.42f), style = stroke)
                drawLine(tint, Offset(s * 0.61f, s * 0.61f), Offset(s * 0.86f, s * 0.86f), w, StrokeCap.Round)
            }
            SettingsSection.GENERAL -> {
                // A cog: a ring with teeth.
                drawCircle(tint, radius = s * 0.22f, style = stroke)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val c = Offset(s / 2, s / 2)
                    val from = c + Offset((kotlin.math.cos(a) * s * 0.32).toFloat(), (kotlin.math.sin(a) * s * 0.32).toFloat())
                    val to = c + Offset((kotlin.math.cos(a) * s * 0.45).toFloat(), (kotlin.math.sin(a) * s * 0.45).toFloat())
                    drawLine(tint, from, to, w, StrokeCap.Round)
                }
            }
            SettingsSection.SHORTCUTS -> {
                // Two buttons pressed together.
                drawCircle(tint, radius = s * 0.17f, center = Offset(s * 0.22f, s * 0.5f), style = stroke)
                drawCircle(tint, radius = s * 0.17f, center = Offset(s * 0.78f, s * 0.5f), style = stroke)
                drawLine(tint, Offset(s * 0.5f, s * 0.38f), Offset(s * 0.5f, s * 0.62f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.38f, s * 0.5f), Offset(s * 0.62f, s * 0.5f), w, StrokeCap.Round)
            }
            SettingsSection.SCREEN -> {
                // The two screens, the top one wider.
                drawRoundRect(tint, Offset(s * 0.04f, s * 0.08f), Size(s * 0.92f, s * 0.42f), CornerRadius(s * 0.06f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.16f, s * 0.58f), Size(s * 0.68f, s * 0.34f), CornerRadius(s * 0.06f), style = stroke)
            }
            SettingsSection.SOUND -> {
                // A speaker with two sound waves.
                val body = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.08f, s * 0.38f); lineTo(s * 0.26f, s * 0.38f); lineTo(s * 0.48f, s * 0.2f)
                    lineTo(s * 0.48f, s * 0.8f); lineTo(s * 0.26f, s * 0.62f); lineTo(s * 0.08f, s * 0.62f); close()
                }
                drawPath(body, tint, style = stroke)
                drawArc(tint, -45f, 90f, false, Offset(s * 0.46f, s * 0.32f), Size(s * 0.24f, s * 0.36f), style = stroke)
                drawArc(tint, -50f, 100f, false, Offset(s * 0.44f, s * 0.16f), Size(s * 0.48f, s * 0.68f), style = stroke)
            }
            SettingsSection.SPEED -> {
                // A dial with its needle turned down.
                drawArc(tint, 150f, 240f, false, Offset(s * 0.06f, s * 0.1f), Size(s * 0.88f, s * 0.88f), style = stroke)
                drawLine(tint, Offset(s * 0.5f, s * 0.54f), Offset(s * 0.28f, s * 0.36f), w, StrokeCap.Round)
                drawCircle(tint, radius = w * 1.1f, center = Offset(s * 0.5f, s * 0.54f))
            }
            SettingsSection.EMULATORS -> {
                // A controller: a body, a d-pad and two buttons.
                drawRoundRect(tint, Offset(s * 0.04f, s * 0.24f), Size(s * 0.92f, s * 0.52f), CornerRadius(s * 0.22f), style = stroke)
                drawLine(tint, Offset(s * 0.22f, s * 0.5f), Offset(s * 0.42f, s * 0.5f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.32f, s * 0.4f), Offset(s * 0.32f, s * 0.6f), w, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.9f, center = Offset(s * 0.66f, s * 0.44f))
                drawCircle(tint, radius = w * 0.9f, center = Offset(s * 0.76f, s * 0.56f))
            }
            SettingsSection.GUIDES -> {
                // An open book.
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.5f, s * 0.26f)
                    quadraticTo(s * 0.28f, s * 0.14f, s * 0.06f, s * 0.2f)
                    lineTo(s * 0.06f, s * 0.8f)
                    quadraticTo(s * 0.28f, s * 0.74f, s * 0.5f, s * 0.86f)
                    quadraticTo(s * 0.72f, s * 0.74f, s * 0.94f, s * 0.8f)
                    lineTo(s * 0.94f, s * 0.2f)
                    quadraticTo(s * 0.72f, s * 0.14f, s * 0.5f, s * 0.26f)
                    lineTo(s * 0.5f, s * 0.86f)
                }
                drawPath(p, tint, style = stroke)
            }
            SettingsSection.ARTWORK -> {
                // A picture: a frame with a hill and a sun.
                drawRoundRect(tint, Offset(s * 0.06f, s * 0.14f), Size(s * 0.88f, s * 0.72f), CornerRadius(s * 0.1f), style = stroke)
                val hill = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.14f, s * 0.76f); lineTo(s * 0.4f, s * 0.46f); lineTo(s * 0.58f, s * 0.64f)
                    lineTo(s * 0.68f, s * 0.54f); lineTo(s * 0.86f, s * 0.76f)
                }
                drawPath(hill, tint, style = stroke)
                drawCircle(tint, radius = s * 0.07f, center = Offset(s * 0.7f, s * 0.32f), style = stroke)
            }
            SettingsSection.CONTROLLERS -> {
                // An arcade stick: a ball-top stick on its base, and a button.
                drawRoundRect(tint, Offset(s * 0.125f, s * 0.73f), Size(s * 0.75f, s * 0.165f), CornerRadius(s * 0.06f), style = stroke)
                drawLine(tint, Offset(s * 0.5f, s * 0.73f), Offset(s * 0.5f, s * 0.425f), w, StrokeCap.Round)
                drawCircle(tint, radius = s * 0.158f, center = Offset(s * 0.5f, s * 0.267f), style = stroke)
                drawCircle(tint, radius = w * 0.9f, center = Offset(s * 0.75f, s * 0.608f))
            }
            SettingsSection.ABOUT -> {
                // An "i" in a circle.
                drawCircle(tint, radius = s * 0.44f, style = stroke)
                drawCircle(tint, radius = w * 0.8f, center = Offset(s / 2, s * 0.3f))
                drawLine(tint, Offset(s / 2, s * 0.45f), Offset(s / 2, s * 0.72f), w, StrokeCap.Round)
            }
        }
    }
}

/**
 * The top screen while Settings is open: the setting you're on, explained in full (where it is,
 * what it does, how it's set now). Before you pick one, the open section and what's in it.
 */
@Composable
fun SettingsExplainer(section: String, info: SettingInfo?, titles: List<String>) {
    val entry = SettingsSection.entries.firstOrNull { it.label == section }
    val accent = frontAccent()
    // Split, as for a game: on the left a soft glow in your accent with the section's mark faint in
    // it; on the right the setting you're on, in large thin type.
    Box(Modifier.fillMaxSize().background(Color(0xFF08080A))) {
        // (Over the whole screen, so the glow fades out on its own, with no edge.)
        Box(
            Modifier.fillMaxSize().drawBehind {
                // (Not before it has a size: a gradient can't have no radius.)
                if (size.width < 2f) return@drawBehind
                val c = androidx.compose.ui.geometry.Offset(size.width * 0.22f, size.height * 0.55f)
                drawRect(
                    androidx.compose.ui.graphics.Brush.radialGradient(
                        0f to accent.copy(alpha = 0.22f), 1f to Color.Transparent, center = c, radius = size.width * 0.42f,
                    ),
                )
            },
        )
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f), contentAlignment = Alignment.Center) {
            if (entry != null) SectionIcon(entry, Color.White.copy(alpha = 0.08f), Modifier.size(150.dp))
        }
        Column(
            Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.46f)
                .padding(end = 55.dp, top = 96.dp, bottom = 46.dp),
        ) {
            val crumb = listOfNotNull("Settings", section, info?.group).joinToString(" · ").uppercase()
            Text(crumb, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (info == null) {
                Text(section, color = Color.White, fontWeight = FontWeight.ExtraLight, fontSize = 54.sp, letterSpacing = (-0.6).sp, modifier = Modifier.padding(top = 10.dp))
                // What's in the section, one to a line: only as many as fit above the hint.
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 16.dp).clipToBounds()) {
                    val fit = (maxHeight / 30.dp).toInt().coerceIn(1, 9)
                    Column { titles.distinct().take(fit).forEach { TitleLine(it) } }
                }
                Text("Touch a setting or move to it to read about it here.", color = Color.White.copy(alpha = 0.4f), fontSize = 13.sp, fontWeight = FontWeight.Light)
            } else {
                // One size for each kind of text, whatever the setting.
                Text(
                    info.title, color = Color.White, fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.5).sp,
                    fontSize = 42.sp, lineHeight = 44.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.fillMaxSize()) {
                        info.text?.let {
                            // Whole lines only: as many as fit, the last ending in "…" if there's more.
                            BoxWithConstraints(Modifier.weight(1f, fill = false).padding(top = 18.dp).fillMaxWidth()) {
                                val lines = (maxHeight / 25.dp).toInt().coerceAtLeast(1)
                                Text(
                                    it, color = Color.White.copy(alpha = 0.72f), fontSize = 16.sp, lineHeight = 25.sp, fontWeight = FontWeight.Light,
                                    maxLines = lines, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        info.value?.let {
                            Text("NOW", color = Color.White.copy(alpha = 0.4f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, modifier = Modifier.padding(top = 20.dp))
                            Text(
                                it, color = Color.White, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Light,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                            )
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                KeyHint("A", "Change")
                KeyHint("B", "Back")
            }
        }
    }
}

@Composable
private fun TitleLine(text: String) {
    Text(
        text, color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.height(30.dp).padding(vertical = 4.dp),
    )
}

@Composable
private fun KeyHint(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
            Text(key, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
            style = androidx.compose.ui.text.TextStyle(
                // Centred in the circle (without the font's extra space above and below).
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeight = 11.sp,
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
            ),
        )
        }
        Spacer(Modifier.width(7.dp))
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, fontWeight = FontWeight.Light)
    }
}
