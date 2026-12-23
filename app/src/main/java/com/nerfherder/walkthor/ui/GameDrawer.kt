package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.DeviceModes
import com.nerfherder.walkthor.ScreenControls
import com.nerfherder.walkthor.StickLights
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// The drawer (no game) and the Drawer tab (in a game): true black, small spaced capitals for
// headings, plain words for choices with corner brackets on the chosen one, and your pinned apps
// framed like games. Everything here is drawn once and sits still (no blur, no moving light), so
// it costs next to nothing beside a game.

private val Muted = Color(0xFF8A847A)
private val Dim = Color(0xFF5F5A53)
private val Rule = Color(0xFF1A191D)

/** A small heading in spaced capitals. */
@Composable
internal fun DrawerHeading(text: String, modifier: Modifier = Modifier, color: Color = frontAccent()) {
    // (Game art's look: in plain words, a little larger.)
    if (quietLook()) Text(text.replaceFirstChar { it.uppercase() }, color = color, fontSize = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480) 11.5.sp else 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    else Text(text.uppercase(), style = SystemNameStyle.copy(color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp), maxLines = 1, modifier = modifier)
}

/** A small word that does something ("Add guide"): capitals, or as it is with Game art's look. */
@Composable
internal fun quietCaps(text: String) = if (quietLook()) text else text.uppercase()
@Composable
internal fun quietWord(color: Color) =
    if (quietLook()) androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    else SystemNameStyle.copy(color = color, fontSize = 11.sp, letterSpacing = 1.6.sp)

/** A word that's picked like a chip: brighter, with corner brackets, when [on]. */
@Composable
internal fun WordChip(label: String, on: Boolean, enabled: Boolean = true, fontSize: Int = 14, onClick: () -> Unit) {
    val accent = frontAccent()
    Text(
        label, color = if (on) Color.White else Color.White.copy(alpha = if (enabled) 0.45f else 0.22f),
        fontSize = fontSize.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Light, maxLines = 1, softWrap = false,
        modifier = Modifier.bracketed(on, accent, 6.dp, 2.dp).clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 9.dp, vertical = 5.dp),
    )
}

/** A thin rule across. */
@Composable
internal fun DrawerRule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Rule))
}

/** A small dot in the accent under whatever this is on, when [on] (as on the games screen). */
@Suppress("UNUSED_PARAMETER")
internal fun Modifier.bracketed(on: Boolean, accent: Color, corner: Dp = 8.dp, out: Dp = 4.dp, width: Dp? = null, arm: Dp? = null): Modifier =
    if (!on) this else drawBehind {
        drawCircle(accent, 2.5.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width / 2f, size.height + out.toPx() + 1.dp.toPx()))
    }

/** A label, its big value, and a thin slider under them. */
@Composable
private fun BigSlider(label: String, value: String, fraction: Float, fill: Color, onDrag: (Boolean) -> Unit, onChange: (Float) -> Unit, extra: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            DrawerHeading(label, Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            Text(value, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
        }
        ThinSlider(fraction, onDrag = onDrag, onChange = onChange, modifier = Modifier.fillMaxWidth(), fill = fill)
        extra()
    }
}

/**
 * Brightness (for the top screen, the bottom one or both), volume and the stick lights, stacked.
 * Kept up to date with changes made elsewhere (AYN's drawer, the volume buttons).
 */
@Composable
internal fun LevelSliders(modifier: Modifier = Modifier, spacing: Dp = 14.dp, compact: Boolean = false, withLights: Boolean = !compact) {
    val context = LocalContext.current
    var target by remember { mutableStateOf(ScreenControls.target(context)) }
    var canTop by remember { mutableStateOf(ScreenControls.canSetTop(context)) }
    var top by remember { mutableFloatStateOf(ScreenControls.top(context)) }
    var bottom by remember { mutableFloatStateOf(1f) }
    var volume by remember { mutableFloatStateOf(ScreenControls.volume(context)) }
    var dragging by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        com.nerfherder.walkthor.AynSystem.liveStart(context)
        onDispose { com.nerfherder.walkthor.AynSystem.liveStop() }
    }
    LaunchedEffect(Unit) {
        bottom = withContext(Dispatchers.IO) { ScreenControls.bottom(context) }
        while (true) {
            if (!dragging) {
                canTop = ScreenControls.canSetTop(context)
                top = ScreenControls.top(context)
                volume = ScreenControls.volume(context)
            }
            delay(1_500)
        }
    }
    val shown = if (target == ScreenControls.Target.BOTTOM) bottom else top
    val needsTop = target != ScreenControls.Target.BOTTOM && !canTop
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        if (needsTop) Column {
            DrawerHeading("Brightness")
            Text(
                "Tap to let WalkThor change the brightness", color = BookColors.Text, fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { ScreenControls.askTop(context) }.padding(vertical = 6.dp),
            )
        } else BigSlider(
            "Brightness", "${(shown * 100).roundToInt()}", shown, BookColors.Text, { dragging = it },
            onChange = { v ->
                when (target) {
                    ScreenControls.Target.TOP -> { top = v; ScreenControls.setTop(context, v) }
                    ScreenControls.Target.BOTTOM -> { bottom = v; ScreenControls.setBottom(context, v) }
                    ScreenControls.Target.BOTH -> { top = v; bottom = v; ScreenControls.setTop(context, v); ScreenControls.setBottom(context, v) }
                }
            },
            extra = if (compact) ({}) else ({
                // Which screen it changes: top, bottom or both.
                Row(Modifier.offset(x = (-5).dp)) {
                    ScreenControls.Target.entries.forEach { tg ->
                        val on = tg == target
                        Text(
                            tg.label.removeSuffix(" screen"), fontSize = 12.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) BookColors.Text else Dim,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { target = tg; ScreenControls.setTarget(context, tg) }
                                .padding(horizontal = 5.dp, vertical = 3.dp),
                        )
                    }
                }
            }),
        )
        BigSlider("Volume", "${(volume * 100).roundToInt()}", volume, BookColors.Text, { dragging = it }, onChange = { v -> volume = v; ScreenControls.setVolume(context, v) })
        if (withLights) StickLightControls()
    }
}

/**
 * The stick lights: their brightness (or a word when they're off or following the screens) and
 * a row of colours, the last one "off" (a ring with a line through it).
 */
@Composable
internal fun StickLightControls(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (!remember { StickLights.available() }) return
    var color by remember { mutableIntStateOf(StickLights.color(context)) }
    var lights by remember { mutableFloatStateOf(StickLights.level(context)) }
    val follow = remember { StickLights.followsScreens(context) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_500)
            color = StickLights.color(context)
            if (follow) lights = StickLights.level(context)
        }
    }
    Column(modifier) {
        val lightColor = if (color == 0) Color.White.copy(alpha = 0.3f) else Color(StickLights.swatch(color))
        if (color != 0 && !follow) BigSlider(
            "Stick lights", "${(lights * 100).roundToInt()}", lights, lightColor, {},
            onChange = { v -> lights = v; StickLights.setLevel(context, v) },
        ) else Column {
            DrawerHeading("Stick lights")
            Text(if (color == 0) "Off" else "Following the screens", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        }
        // Their colour: spread across the width, so all of them (off included) always fit.
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            StickLights.COLORS.forEach { c ->
                val on = c == color
                val ring = if (on) BookColors.Text else Color.White.copy(alpha = if (c == 0) 0.45f else 0.25f)
                Box(
                    Modifier.size(17.dp).clip(CircleShape)
                        .background(if (c == 0) Color.Transparent else Color(StickLights.swatch(c)))
                        .border(if (on) 2.dp else 1.dp, ring, CircleShape)
                        .then(
                            if (c == 0) Modifier.drawBehind {
                                val i = size.width * 0.22f
                                drawLine(ring, androidx.compose.ui.geometry.Offset(size.width - i, i), androidx.compose.ui.geometry.Offset(i, size.height - i), 1.5.dp.toPx())
                            } else Modifier,
                        )
                        .clickable { color = c; StickLights.setColor(context, c) },
                )
            }
        }
    }
}

/**
 * A heading and a row of words, the chosen one in corner brackets. The words are spread across
 * the full width and sized in dp (so a larger system font size can't push the last one off the
 * edge).
 */
@Composable
private fun WordChoice(label: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, fontSize: Int = 15) {
    val accent = frontAccent()
    val size = with(androidx.compose.ui.platform.LocalDensity.current) { fontSize.dp.toSp() }
    Column(Modifier.fillMaxWidth()) {
        DrawerHeading(label)
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().offset(x = (-6).dp), horizontalArrangement = Arrangement.SpaceBetween) {
            options.forEachIndexed { i, o ->
                val on = i == selected
                Text(
                    o, color = if (on) Color.White else Color.White.copy(alpha = 0.45f), fontSize = size,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Light, maxLines = 1, softWrap = false,
                    modifier = Modifier.bracketed(on, accent, 6.dp, 2.dp).clip(RoundedCornerShape(6.dp))
                        .clickable { onPick(i) }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * The Thor's fan. Hidden where the Thor's system helper can't be reached. (AYN's performance
 * mode isn't here: WalkThor's own performance settings look after that. Which way round the real
 * buttons are stays in AYN's settings.)
 */
@Composable
internal fun FanChoice(modifier: Modifier = Modifier, fontSize: Int = 15) {
    val context = LocalContext.current
    var helper by remember { mutableStateOf(DeviceModes.canChange().takeIf { it }) }
    var fan by remember { mutableStateOf(DeviceModes.fan(context)) }
    LaunchedEffect(Unit) {
        if (helper == null) helper = withContext(Dispatchers.IO) { DeviceModes.check() }
        while (true) { delay(2_000); fan = DeviceModes.fan(context) }
    }
    if (helper == false) return
    Box(modifier.fillMaxWidth()) {
        WordChoice("Fan", DeviceModes.Fan.entries.map { it.label }, fan?.let { DeviceModes.Fan.entries.indexOf(it) } ?: -1, onPick = { i ->
            val f = DeviceModes.Fan.entries[i]; fan = f; DeviceModes.setFan(f)
        }, fontSize = fontSize)
    }
}

/**
 * Your pinned apps, framed like games, [cols] across (up to [max]), with a + to pin another when
 * [onPinMore] is given. Hold one to unpin it or move it. The same apps are your dock in games.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PinnedAppsGrid(
    cols: Int, max: Int, tile: Dp, onOpenApp: (String) -> Unit, onPinMore: (() -> Unit)?, modifier: Modifier = Modifier,
    preview: List<InstalledApp>? = null,
) {
    val context = LocalContext.current
    val accent = frontAccent()
    LaunchedEffect(Unit) {
        if (preview == null) {
            AppCatalog.loadPins(context)
            if (AppCatalog.apps.value == null) {
                // During a game, only the pinned apps' icons (not every app's at once).
                if (com.nerfherder.walkthor.gameInFront()) AppCatalog.loadPinnedOnly(context) else AppCatalog.refresh(context)
            }
        }
    }
    val loaded by AppCatalog.apps.collectAsState()
    val pinnedOnly by AppCatalog.pinnedOnly.collectAsState()
    val pins by AppCatalog.pinned.collectAsState()
    val apps = remember(loaded, pinnedOnly, pins, preview) {
        preview ?: run {
            val byPkg = loaded?.associateBy { it.packageName } ?: pinnedOnly
            pins.mapNotNull { byPkg[it] }
        }
    }
    var holding by remember { mutableStateOf<String?>(null) }
    val shown = apps.take(max)
    val items: List<InstalledApp?> = shown + (if (onPinMore != null && shown.size < max) listOf(null) else emptyList())
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { app ->
                    Column(Modifier.width(tile + 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (app == null) {
                            Box(
                                Modifier.size(tile).clip(RoundedCornerShape(14.dp))
                                    .border(1.5.dp, Color(0xFF34313A), RoundedCornerShape(14.dp))
                                    .clickable { onPinMore?.invoke() },
                                contentAlignment = Alignment.Center,
                            ) { Text("+", color = Muted, fontSize = 26.sp) }
                            Text("Pin an app", color = Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                        } else {
                            val tint = remember(app.packageName) { iconTint(app.icon) }
                            Box(
                                Modifier.size(tile)
                                    .bracketed(holding == app.packageName, accent, 14.dp, 4.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(2.5.dp, tint, RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1A181E))
                                    .combinedClickable(onLongClick = { holding = app.packageName }) { onOpenApp(app.packageName) }
                                    .padding(5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (app.icon != null) androidx.compose.foundation.Image(app.icon, contentDescription = app.label, modifier = Modifier.fillMaxSize())
                            }
                            Text(
                                app.label, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        if (apps.isEmpty() && onPinMore == null) Text("Pin apps in the drawer to have them here.", color = Muted, fontSize = 13.sp)
    }
    // Holding an app: unpin it, or move it along.
    holding?.let { pkg ->
        val i = pins.indexOf(pkg)
        val name = apps.firstOrNull { it.packageName == pkg }?.label ?: "This app"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { holding = null },
            confirmButton = { FocusTextButton(onClick = { holding = null }) { Text("Done") } },
            title = { Text(name) },
            text = {
                Column {
                    FocusTextButton(onClick = { AppCatalog.setPinned(context, pkg, false); holding = null }) { Text("Unpin") }
                    if (i > 0) FocusTextButton(onClick = { AppCatalog.movePin(context, pkg, -1) }) { Text("Move earlier") }
                    if (i in 0 until pins.size - 1) FocusTextButton(onClick = { AppCatalog.movePin(context, pkg, 1) }) { Text("Move later") }
                }
            },
        )
    }
}

/**
 * The drawer with no game in front: the time, the battery, the levels, the stick lights and the
 * fan on the left; just your pinned apps on the right (up to nine, and a + to pin another).
 */
@Composable
internal fun DrawerHome(onOpenApp: (String) -> Unit, onPinMore: () -> Unit, previewApps: List<InstalledApp>? = null, previewTime: Pair<String, String>? = null) {
    Row(Modifier.fillMaxSize().background(backdropOr(Color.Black)).padding(horizontal = 30.dp, vertical = 24.dp)) {
        Column(Modifier.weight(0.47f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            ClockRow(previewTime, roomy = true)
            LevelSliders(spacing = 20.dp)
            FanChoice()
        }
        Box(Modifier.padding(horizontal = 22.dp).width(1.dp).fillMaxHeight().background(Rule))
        Column(Modifier.weight(0.53f).fillMaxHeight()) {
            DrawerHeading("Pinned · also your dock in games")
            Spacer(Modifier.height(16.dp))
            PinnedAppsGrid(cols = 3, max = 9, tile = 62.dp, onOpenApp = onOpenApp, onPinMore = onPinMore, preview = previewApps)
            Spacer(Modifier.weight(1f))
            DrawerHeading("Hold an app to unpin or move it", color = Dim)
        }
    }
}

/**
 * Picking the drawer's apps: every app, on plain black, six across. A tap pins or unpins one;
 * pinned ones are framed in their own colour with their name bright, the rest sit back. The
 * first nine pinned show in the drawer, and all of them in a game's swipe-up strip.
 */
@Composable
internal fun PinAppsPicker(onDone: () -> Unit, preview: List<InstalledApp>? = null) {
    val context = LocalContext.current
    val accent = frontAccent()
    androidx.activity.compose.BackHandler { onDone() }
    LaunchedEffect(Unit) {
        if (preview == null) {
            AppCatalog.loadPins(context)
            AppCatalog.restore(context)
            AppCatalog.refresh(context)
        }
    }
    val loaded by AppCatalog.apps.collectAsState()
    val pins by AppCatalog.pinned.collectAsState()
    val all = remember(loaded, preview) { (preview ?: loaded)?.sortedBy { it.label.lowercase() } }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 30.dp, vertical = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            var focused by remember { mutableStateOf(false) }
            Text(
                "\u2039  Done", color = BookColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.offset(x = (-8).dp).bracketed(focused, accent, 6.dp, 2.dp)
                    .onFocusChanged { focused = it.isFocused }
                    .clip(RoundedCornerShape(6.dp)).clickable { onDone() }.padding(horizontal = 8.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            DrawerHeading("Pinned \u00B7 ${pins.size}", color = BookColors.Text)
        }
        Spacer(Modifier.height(10.dp))
        DrawerHeading("Tap an app to pin or unpin it \u00B7 the first nine show in the drawer")
        Spacer(Modifier.height(10.dp))
        DrawerRule()
        if (all == null) {
            Text("Loading\u2026", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 20.dp))
            return@Column
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(6),
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 18.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(all.size, key = { all[it].packageName }) { i ->
                val app = all[i]
                val on = app.packageName in pins
                var focused by remember { mutableStateOf(false) }
                val tint = remember(app.packageName) { iconTint(app.icon) }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).onFocusChanged { focused = it.isFocused }
                        .clickable { AppCatalog.setPinned(context, app.packageName, !on) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.padding(top = 6.dp).size(54.dp)
                            .bracketed(focused, accent, 14.dp, 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(if (on) 2.5.dp else 1.dp, if (on) tint else Color(0xFF26242A), RoundedCornerShape(14.dp))
                            .background(Color(0xFF111014))
                            .padding(5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (app.icon != null) androidx.compose.foundation.Image(
                            app.icon, contentDescription = app.label,
                            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (on) 1f else 0.45f },
                        )
                    }
                    Text(
                        app.label, color = if (on || focused) BookColors.Text else Dim, fontSize = 11.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp),
                    )
                    Text(
                        if (on) "PINNED" else " ", style = SystemNameStyle.copy(color = accent, fontSize = 8.sp, letterSpacing = 1.2.sp),
                        maxLines = 1, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                    )
                }
            }
        }
    }
}

/** One "This game" row: what it is, what it's set to, and a tap to change it. */
@Composable
private fun GameSettingRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp, fontWeight = FontWeight.Light, modifier = Modifier.width(84.dp))
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("›", color = Dim, fontSize = 16.sp)
    }
}

/**
 * The Drawer tab while a game plays: brightness, volume and the stick lights on the left; on the
 * right, this game's own settings (in a faint halo of its system's colour) and the fan. Your
 * pinned apps are a swipe up from the bottom edge, as on the other tabs. [gameName] and
 * [systemColor] are the game's; [opensOn] and [guide] its settings, changed with [onOpensOn] and
 * [onGuide].
 */
@Composable
internal fun DrawerTab(
    gameName: String?, systemColor: Color?, opensOn: String, guide: String?,
    onOpensOn: () -> Unit, onGuide: () -> Unit, topBar: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(backdropOr(Color.Black))) {
        topBar()
        // Room kept at the bottom for the swipe-up handle.
        Row(Modifier.weight(1f).fillMaxWidth().padding(start = 30.dp, end = 30.dp, top = 22.dp, bottom = 30.dp)) {
            LevelSliders(Modifier.weight(0.45f).fillMaxHeight().padding(top = 8.dp), spacing = 44.dp)
            Box(Modifier.padding(horizontal = 24.dp).width(1.dp).fillMaxHeight().background(Rule))
            Column(Modifier.weight(0.55f).fillMaxHeight()) {
                // (Game art's look: the art's colour, as everywhere else on the page.)
                val tint = systemColor?.takeIf { !quietLook() } ?: frontAccent()
                Column(
                    Modifier.drawBehind {
                        // A soft round glow (drawn past the edges, so it has none of its own).
                        val c = center.copy(x = size.width * 0.3f)
                        val r = size.width * 0.75f
                        drawCircle(Brush.radialGradient(0f to tint.copy(alpha = 0.16f), 1f to Color.Transparent, center = c, radius = r), r, c)
                    },
                ) {
                    // The game's name on its own lines (up to two), so long names fit.
                    DrawerHeading("This game", color = tint)
                    if (gameName != null) Text(
                        gameName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, lineHeight = 26.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    GameSettingRow("Opens on", opensOn, onOpensOn)
                    DrawerRule()
                    GameSettingRow("Guide", guide ?: "None yet", onGuide)
                }
                Spacer(Modifier.height(40.dp))
                FanChoice()
            }
        }
    }
}
