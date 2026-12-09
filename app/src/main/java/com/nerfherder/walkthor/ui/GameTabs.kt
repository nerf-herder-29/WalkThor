package com.nerfherder.walkthor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow

/** The tabs across the top of the bottom screen while a game is playing. */
enum class GameTab(val label: String, val shortLabel: String = label) {
    /** The same Home as when no game is running: clock, levels, your apps. */
    HOME("Home"),
    /** The drawer, in a game: levels, fan and real buttons, this game's settings, your pinned apps. */
    DRAWER("Drawer"),
    /** Several tabs at a glance, in panels you choose (named Multi; ALL is kept so saved choices still match). */
    ALL("Multi"),
    GUIDE("Guide"),
    MIRROR("Mirror"),
    FACE("Controls"),
    STATS("Stats"),
    /** Screenshots and clips of the top screen. */
    SHOTS("Shots"),
    /** Captions of the game's speech (a test for now). */
    CAPTIONS("Captions"),
    /** Brightness (top screen, bottom screen or both) and volume. */
    LEVELS("Light & Sound", "Levels"),
    /** Your apps, opened on the bottom (or top) screen. */
    APPS("Apps"),
    ;

    companion object {
        /**
         * The tabs along the top during a game. (Controls, Shots, Captions, Light & Sound and Apps
         * are put away for now: the Drawer tab covers the levels, the fan and your apps.)
         */
        val SHOWN = listOf(HOME, DRAWER, ALL, GUIDE, MIRROR, STATS)
        /** [t] if it's one of the tabs shown, else null (an older saved choice). */
        fun shownOrNull(t: GameTab?) = t?.takeIf { it in SHOWN }
    }
}

/**
 * What the tab bar shows right now, so the dimmed screen can draw the same tabs in the same place.
 * [pinned] is the tab this game opens on; [onPin] (long-press a tab) sets or clears it.
 */
data class TabsState(
    val selected: GameTab?,
    val pinned: GameTab? = null,
    val onPin: ((GameTab) -> Unit)? = null,
    val onSelect: (GameTab) -> Unit,
)

object GameTabs {
    /** Where the open tab's line was last drawn, so the next tab bar can glide it from there. */
    internal var indicatorX = Float.NaN

    /**
     * How far the tab bar is scrolled, shared by every tab bar (and the dimmed screen's copy of
     * the tabs), so the tabs stay put as you move between screens.
     */
    val scroll = androidx.compose.foundation.ScrollState(0)

    /** Set while a game's tabs are on screen; null otherwise. */
    val state = MutableStateFlow<TabsState?>(null)

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences("tabs", android.content.Context.MODE_PRIVATE)
    private fun key(title: String) = "open/" + title.trim().lowercase()

    /** The tab the drawer opens on during a game, or null for Home. ([title] is one fixed key now: it's the same for every game.) */
    fun openOn(context: android.content.Context, title: String): GameTab? =
        GameTab.entries.firstOrNull { it.name == prefs(context).getString(key(title), null) }

    fun setOpenOn(context: android.content.Context, title: String, tab: GameTab?) {
        prefs(context).edit().apply { if (tab == null) remove(key(title)) else putString(key(title), tab.name) }.apply()
    }
}

/** Height of the bar the tabs sit in, the same everywhere so the tabs never move. */
val TabBarHeight = 64.dp

/** Width of one icon slot at either end of the bar. */
val TabBarSlot = 48.dp

/**
 * How many icon slots the right end of the bar keeps: one, the same as the left (back), so the
 * tabs sit exactly in the middle, the same size and in the same place on every screen.
 */
@Composable
fun tabBarRightSlots(): Int = 1

/**
 * The tabs: an icon over a label, with a short line gliding under the open one. Each tab keeps
 * the size it had when there were five, so they don't shrink as tabs are added; the row scrolls
 * sideways instead (with a soft fade at an edge that has more). [actOnDown] makes a tab act on
 * touch down (the dimmed screen, where the same touch also wakes it).
 */
/**
 * The tabs: plain words, evenly across, with corner brackets in your accent round the open one and
 * a small dot under the one this game opens on (long-press a tab to choose it). [actOnDown] makes
 * a tab act on touch down (the dimmed screen, where the same touch also wakes it).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GameTabsRow(
    selected: GameTab?,
    onSelect: (GameTab) -> Unit,
    modifier: Modifier = Modifier,
    actOnDown: Boolean = false,
) {
    val narrow = LocalConfiguration.current.screenWidthDp < 480
    val state by GameTabs.state.collectAsState()
    val pinned = state?.pinned
    val onPin = state?.onPin
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val accent = frontAccent()
    Row(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        GameTab.SHOWN.forEach { tab ->
            val on = tab == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .then(
                        if (actOnDown) Modifier.pointerInput(tab) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                onSelect(tab)
                            }
                        } else Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            onLongClick = onPin?.let { pin ->
                                {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    pin(tab)
                                }
                            },
                        ) { onSelect(tab) }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tab.label,
                    color = if (on) BookColors.Text else Color.White.copy(alpha = 0.42f),
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = if (narrow) 12.sp else 14.sp,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.bracketed(on, accent, 4.dp, 1.dp).padding(horizontal = 8.dp, vertical = 3.dp),
                )
                if (tab == pinned) Box(
                    // This game opens on this tab.
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(5.dp)
                        .background(accent, androidx.compose.foundation.shape.CircleShape),
                )
            }
        }
    }
}

/** Each tab's small icon: an open book, a picture-in-picture, the four face buttons. */
@Composable
private fun TabIcon(tab: GameTab, tint: Color) {
    when (tab) {
        GameTab.DRAWER -> Unit
        GameTab.HOME -> Canvas(Modifier.size(20.dp)) {
            // A small house: a roof over a box.
            val w = 1.6.dp.toPx()
            val roof = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.08f, size.height * 0.5f)
                lineTo(size.width * 0.5f, size.height * 0.12f)
                lineTo(size.width * 0.92f, size.height * 0.5f)
            }
            drawPath(roof, tint, style = Stroke(w, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawRoundRect(
                tint,
                topLeft = Offset(size.width * 0.22f, size.height * 0.46f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.56f, size.height * 0.44f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.08f),
                style = Stroke(w),
            )
        }
        GameTab.GUIDE -> Icon(AppIcons.Spread, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        GameTab.MIRROR -> Icon(PictureInPicture, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        GameTab.ALL -> Canvas(Modifier.size(20.dp)) {
            // Four small squares: everything at once.
            // A touch smaller than the box, like the other tabs' icons, so it doesn't crowd the border.
            val s = size.minDimension * 0.3f
            val g = size.minDimension * 0.1f
            val o = (size.minDimension - 2 * s - g) / 2
            for (i in 0..1) for (j in 0..1) {
                drawRoundRect(
                    tint,
                    topLeft = Offset(o + i * (s + g), o + j * (s + g)),
                    size = androidx.compose.ui.geometry.Size(s, s),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(s / 4),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()),
                )
            }
        }
        GameTab.STATS -> Canvas(Modifier.size(20.dp)) {
            // Three bars, like a small chart.
            val w = size.width * 0.18f
            listOf(0.45f, 0.9f, 0.65f).forEachIndexed { i, h ->
                val x = size.width * (0.2f + 0.3f * i) - w / 2
                drawRoundRect(
                    tint,
                    topLeft = Offset(x, size.height * (0.95f - h)),
                    size = androidx.compose.ui.geometry.Size(w, size.height * h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 3),
                )
            }
        }
        GameTab.SHOTS -> Canvas(Modifier.size(20.dp)) {
            // A camera: body, lens and the bump on top.
            val stroke = Stroke(1.6.dp.toPx())
            val top = size.height * 0.28f
            drawRoundRect(
                tint,
                topLeft = Offset(size.width * 0.06f, top),
                size = androidx.compose.ui.geometry.Size(size.width * 0.88f, size.height * 0.62f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.12f),
                style = stroke,
            )
            drawRoundRect(
                tint,
                topLeft = Offset(size.width * 0.32f, size.height * 0.14f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.36f, size.height * 0.16f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.05f),
                style = stroke,
            )
            drawCircle(tint, size.minDimension * 0.17f, Offset(size.width / 2f, top + size.height * 0.31f), style = stroke)
        }
        GameTab.CAPTIONS -> Canvas(Modifier.size(20.dp)) {
            // A speech bubble with two lines of text.
            val stroke = Stroke(1.6.dp.toPx())
            drawRoundRect(
                tint,
                topLeft = Offset(size.width * 0.06f, size.height * 0.14f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.88f, size.height * 0.58f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.14f),
                style = stroke,
            )
            drawLine(tint, Offset(size.width * 0.3f, size.height * 0.72f), Offset(size.width * 0.22f, size.height * 0.9f), 1.6.dp.toPx(), StrokeCap.Round)
            drawLine(tint, Offset(size.width * 0.24f, size.height * 0.36f), Offset(size.width * 0.76f, size.height * 0.36f), 1.6.dp.toPx(), StrokeCap.Round)
            drawLine(tint, Offset(size.width * 0.24f, size.height * 0.52f), Offset(size.width * 0.6f, size.height * 0.52f), 1.6.dp.toPx(), StrokeCap.Round)
        }
        GameTab.LEVELS -> Canvas(Modifier.size(20.dp)) {
            // Two slider lines with knobs: levels.
            val w = 1.6.dp.toPx()
            listOf(0.32f to 0.66f, 0.7f to 0.34f).forEach { (y, k) ->
                drawLine(tint, Offset(size.width * 0.08f, size.height * y), Offset(size.width * 0.92f, size.height * y), w, StrokeCap.Round)
                drawCircle(tint, size.minDimension * 0.12f, Offset(size.width * k, size.height * y))
            }
        }
        GameTab.APPS -> Canvas(Modifier.size(20.dp)) {
            // Nine dots: an app grid.
            val step = size.minDimension / 3f
            for (i in 0..2) for (j in 0..2) {
                drawCircle(tint, size.minDimension * 0.09f, Offset(step * (i + 0.5f), step * (j + 0.5f)))
            }
        }
        GameTab.FACE -> Canvas(Modifier.size(20.dp)) {
            val r = size.minDimension * 0.15f
            val d = size.minDimension * 0.32f
            val stroke = Stroke(1.6.dp.toPx())
            listOf(Offset(0f, -d), Offset(d, 0f), Offset(0f, d), Offset(-d, 0f)).forEach {
                drawCircle(tint, r, center + it, style = stroke)
            }
        }
    }
}

private val PictureInPicture: ImageVector by lazy {
    ImageVector.Builder("PictureInPicture", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M19,7h-8v6h8L19,7zM21,3L3,3c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,1.98 2,1.98h18c1.1,0 2,-0.88 2,-1.98L23,5" +
                    "c0,-1.1 -0.9,-2 -2,-2zM21,19.01L3,19.01L3,4.98h18v14.03z"
            ).toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
        )
    }.build()
}

/**
 * The bar across the top during a game: back, the tabs across the full width, then the right-hand
 * icon slots ([trailing], ending at the right edge; close by default). With [overlay] it fades
 * over what's behind it instead of having a solid background.
 */
@Composable
fun GameTabBar(
    selected: GameTab?,
    onSelect: (GameTab) -> Unit,
    onBack: () -> Unit,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val tint = if (overlay) Color.White.copy(alpha = 0.85f) else BookColors.TextMuted
    TabBarFrame(
        overlay = overlay,
        modifier = modifier,
        start = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = tint)
            }
        },
        middle = { GameTabsRow(selected, onSelect, Modifier.weight(1f)) },
        // No close button (closing WalkThor from here broke things): the slot stays for the tabs' size.
        end = trailing ?: {},
    )
}

/**
 * The bar's frame: a back slot, the middle (tabs, or the guide's search box) taking the rest, and
 * a fixed set of slots on the right, so the middle is always the same size.
 */
@Composable
fun TabBarFrame(
    overlay: Boolean,
    modifier: Modifier = Modifier,
    /** No background at all (the dimmed screen draws the tabs straight onto its dim). */
    bare: Boolean = false,
    start: @Composable RowScope.() -> Unit,
    middle: @Composable RowScope.() -> Unit,
    end: @Composable RowScope.() -> Unit,
) {
    val slots = tabBarRightSlots()
    Row(
        modifier
            .fillMaxWidth()
            .height(TabBarHeight)
            .then(
                if (bare) Modifier
                else if (overlay) Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                else Modifier.background(backdropOr(BookColors.Ink))
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.width(TabBarSlot), verticalAlignment = Alignment.CenterVertically) { start() }
        middle()
        Row(
            Modifier.width(TabBarSlot * slots),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) { end() }
    }
}

/** The tabs alone, placed exactly where [GameTabBar] puts them (for the dimmed screen). */
@Composable
fun GameTabPillInBarPosition(selected: GameTab?, onSelect: (GameTab) -> Unit, modifier: Modifier = Modifier) {
    TabBarFrame(
        overlay = true,
        modifier = modifier,
        bare = true,
        start = {},
        middle = { GameTabsRow(selected, onSelect, Modifier.weight(1f), actOnDown = true) },
        end = {},
    )
}
