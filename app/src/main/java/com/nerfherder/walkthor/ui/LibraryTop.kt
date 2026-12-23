package com.nerfherder.walkthor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nerfherder.walkthor.data.Book
import com.nerfherder.walkthor.data.GameArt
import com.nerfherder.walkthor.data.GamePlays
import com.nerfherder.walkthor.data.Rom
import com.nerfherder.walkthor.data.RomLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** The game you're on in the library, with its guide. */
data class LibrarySpot(val rom: Rom, val guide: Book?, val cover: File?)

/** The library across both screens: the top screen shows the game you're on and its guide. */
object LibraryTop {
    /** Whether the library's game list is up (with no game running). */
    val active = MutableStateFlow(false)
    val current = MutableStateFlow<LibrarySpot?>(null)
}

/**
 * The top screen while you're in the library: the game you're on, big (its picture, system and
 * play time), with its guide beside it: the guide's cover, where you left off and how far
 * through you are. A opens the guide there.
 */
@Composable
fun LibrarySpotlight(spot: LibrarySpot?) {
    val context = LocalContext.current
    val accent = frontAccent()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (spot == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Library", color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 40.sp)
                Text("Pick a game on the bottom screen", color = BookColors.TextMuted, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            }
            return@Box
        }
        val art = remember { GameArt.get(context) }
        val picture = remember(spot.rom.id) { art.picture(spot.rom, GameArt.Kind.HERO) }
        if (picture != null) {
            AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            PlaceholderArt(spot.rom.title, Modifier.fillMaxSize(), showTitle = false, big = true)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xF008080A), 0.55f to Color(0x9908080A), 1f to Color(0x6608080A))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE608080A))))
        MapLines(top = true, MapSilver, strength = 0.45f)
        Text(
            "Library", color = BookColors.TextMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 55.dp, top = 40.dp),
        )
        // The guide's cover, on the right.
        spot.guide?.let { book ->
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 70.dp, bottom = 40.dp)
                    .size(220.dp),
            ) { GuideTile(book, spot.cover, Modifier.fillMaxSize()) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 55.dp, bottom = 64.dp).fillMaxWidth(0.58f)) {
            val played = GamePlays.timeText(GamePlays.playTime(context, spot.rom))
            val eyebrow = listOfNotNull(RomLibrary.system(spot.rom.system)?.name ?: spot.rom.system, played?.let { "$it played" })
                .joinToString(" · ").uppercase()
            Text(eyebrow, color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
            Text(
                spot.rom.title,
                color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold,
                fontSize = if (spot.rom.title.length > 22) 44.sp else 60.sp,
                lineHeight = if (spot.rom.title.length > 22) 46.sp else 60.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
            )
            val book = spot.guide
            if (book == null) {
                Text("No guide yet", color = Color(0xFFCFC8BC), fontSize = 17.sp)
            } else {
                val where = when {
                    book.pageCount > 0 && book.lastPage > 0 -> "you stopped on page ${book.lastPage + 1} of ${book.pageCount}"
                    book.pageCount > 0 -> "${book.pageCount} pages, not started"
                    book.lastOffset > 0 -> "part way through"
                    else -> "not started"
                }
                Text(
                    "Guide: ${book.title} · $where",
                    color = Color(0xFFCFC8BC), fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (book.pageCount > 0) {
                    val f = ((book.lastPage + 1).toFloat() / book.pageCount).coerceIn(0f, 1f)
                    Box(Modifier.padding(top = 12.dp).width(380.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF2A272E))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(if (book.lastPage > 0) f else 0f).background(accent))
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 55.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (spot.guide != null) {
                TopHint("A", "Open guide")
                TopHint("Y", "Other guides")
            } else {
                TopHint("A", "Add a guide")
            }
        }
    }
}

@Composable
private fun TopHint(key: String, label: String) {
    // Pressing it: it dips and fills with your accent, as every button prompt does.
    val press = rememberKeyPress(key)
    val accent = frontAccent()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).graphicsLayer { val k = 1f - 0.12f * press; scaleX = k; scaleY = k }
                .background(accent.copy(alpha = 0.9f * press), CircleShape)
                .border(1.5.dp, androidx.compose.ui.graphics.lerp(Color(0xFF4A4540), accent, press), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(key, color = androidx.compose.ui.graphics.lerp(BookColors.Text, Color.Black, press), fontSize = 11.sp, fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, 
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
        Text(label, color = BookColors.TextMuted, fontSize = 13.sp)
    }
}

/** Apps across both screens: the top screen shows the app you're on. */
object AppsTop {
    /** Whether the Apps screen is up (from your games, with no game running). */
    val active = MutableStateFlow(false)
    /** Moving between games and apps: which it's going to (true for apps), until it's there. */
    val heading = MutableStateFlow<Boolean?>(null)
    val current = MutableStateFlow<InstalledApp?>(null)
    /** Where it is in your apps (1 up; 0: unknown), for the big number at the bottom left. */
    val position = MutableStateFlow(0)
}

/**
 * The top screen while Apps is open: laid out like Settings' top screen, with the app you're on
 * (its icon and name, big) and what you can do with it.
 */
@Composable
fun AppsExplainer(app: InstalledApp?, count: Int) {
    val quiet = quietLook()
    val context = LocalContext.current
    val pinnedIds by AppCatalog.pinned.collectAsState()
    val appPosition by AppsTop.position.collectAsState()
    val displayId = remember { runCatching { (context as? android.app.Activity)?.display?.displayId }.getOrNull() }
    // Opening it: its icon falls off this screen to the bottom one, and may come back up (see AppDrop).
    val drop by AppDrop.now.collectAsState()
    val dropAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(drop) {
        when (drop?.stage) {
            AppDrop.Stage.FALL -> { dropAnim.snapTo(0f); dropAnim.animateTo(1f, androidx.compose.animation.core.tween(AppDrop.FALL_MS, easing = androidx.compose.animation.core.LinearEasing)) }
            AppDrop.Stage.RISE -> { dropAnim.snapTo(0f); dropAnim.animateTo(1f, androidx.compose.animation.core.tween(AppDrop.RISE_MS, easing = AppDrop.Land)) }
            AppDrop.Stage.BACK -> { dropAnim.snapTo(0f); dropAnim.animateTo(1f, androidx.compose.animation.core.tween(400)) }
            null -> dropAnim.snapTo(0f)
        }
    }
    /** How much of the name and the rest shows (none while its icon is away). */
    fun ghost(pkg: String?): Float {
        val d = drop?.takeIf { it.pkg == pkg } ?: return 1f
        val p = dropAnim.value
        return when (d.stage) {
            AppDrop.Stage.FALL -> 1f - AppDrop.ramp(p, 0.42f, 0.75f)
            else -> p.coerceIn(0f, 1f)
        }
    }
    /** What lies round the icon where it stands (its reflection): gone before it falls, back as it lands. */
    fun under(pkg: String?): Float {
        val d = drop?.takeIf { it.pkg == pkg } ?: return 1f
        val p = dropAnim.value
        return when (d.stage) {
            AppDrop.Stage.FALL -> 1f - AppDrop.ramp(p, 0.05f, 0.45f)
            AppDrop.Stage.RISE -> AppDrop.ramp(p, 0.7f, 1f)
            AppDrop.Stage.BACK -> p.coerceIn(0f, 1f)
        }
    }
    val moves = quiet && topMoves()
    val turning = LocalTurn.current != null
    Box(
        Modifier.fillMaxSize().background(if (turning) Color.Transparent else Color.Black),
    ) {
        // Moving to another app: as between games, the new one fades in over the old (which stays
        // until it's covered), so the screen never dips to black between them. (With Game art's
        // look its icon comes on first, then its name from behind it: see Entrance.)
        val change = androidx.compose.animation.core.updateTransition(app, label = "app")
        change.AnimatedContent(
            contentKey = { it?.packageName },
            transitionSpec = {
                // (The first one there is simply there.)
                val ms = if (initialState == null) 1 else nextFade(moves && targetState != null)
                (
                    androidx.compose.animation.fadeIn(
                        androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    ) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(1, delayMillis = ms))
                ).apply { targetContentZIndex = 1f }
            },
            modifier = Modifier.fillMaxSize(),
        ) { app ->
        val from = change.segment.initialState
        val comesOn = remember { moves && from != null && app != null && from.packageName != app.packageName }
        val entrance = rememberEntrance(comesOn, skip = drop != null, iconFirst = true)
        val finish = rememberFinish(app?.let { readable(iconTint(it.icon)) } ?: Color.White)
        androidx.compose.runtime.CompositionLocalProvider(LocalEntrance provides entrance.takeIf { moves }, LocalFinish provides finish) {
        // What's known about it: its kind, version, last update and size.
        val facts = remember(app?.packageName) {
            app ?: return@remember null
            val pm = context.packageManager
            val info = runCatching { pm.getPackageInfo(app.packageName, 0) }.getOrNull()
            val ai = info?.applicationInfo
            val kind = ai?.category?.takeIf { it >= 0 }?.let { c ->
                runCatching { android.content.pm.ApplicationInfo.getCategoryTitle(context, c)?.toString() }.getOrNull()
            }
            val version = info?.versionName?.takeIf { it.isNotBlank() && it.length < 24 }
            val updated = info?.lastUpdateTime?.takeIf { it > 0 }?.let {
                android.text.format.DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS).toString()
            }
            val size = runCatching {
                val files = listOfNotNull(ai?.sourceDir) + (ai?.splitSourceDirs?.toList() ?: emptyList())
                files.sumOf { java.io.File(it).length() }
            }.getOrNull()?.takeIf { it > 0 }?.let { b ->
                if (b >= 1_000_000_000L) "%.1f GB".format(b / 1e9) else "${(b / 1_000_000L).coerceAtLeast(1)} MB"
            }
            AppFacts(kind, version, updated, size)
        }
        Box(Modifier.fillMaxSize().background(if (turning) Color.Transparent else if (quiet) Color.Black else Color(0xFF08080A))) {
            // (Until the app you land on is known: nothing, rather than a title in between.)
            if (app != null) {
                val icon = app.icon
                val tint = remember(app.packageName) { iconTint(icon) }
                // On the left, a field in the icon's own colour (as a game's art), falling away to
                // black on the right where the app is written.
                Box(Modifier.fillMaxSize().topArt()) {
                // Coming on, its colour glows from the middle; then that gives way to the field behind
                // the icon. Both are light on black right across the screen, so neither has an edge.
                val glow = with(androidx.compose.ui.platform.LocalDensity.current) { 620.dp.toPx() }
                if (comesOn) Box(Modifier.fillMaxSize().topShade(gone = true).background(Brush.radialGradient(0f to tint.copy(alpha = 0.16f), 1f to tint.copy(alpha = 0f), radius = glow)))
                Box(Modifier.fillMaxSize().topShade().drawBehind {
                    val on = ghost(app.packageName)
                    drawRect(Brush.linearGradient(
                        0f to tint.copy(alpha = 0.16f * on), 0.45f to tint.copy(alpha = 0.05f * on), 0.85f to tint.copy(alpha = 0f),
                        start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(size.width * 0.62f, size.height * 0.9f),
                    ))
                })
                MapLines(top = true, MapSilver, strength = MAP_LINES)
                }
                // The icon, large, on the left, with its reflection on the floor below: centred in the
                // room between your avatar (top left) and the place number (bottom left).
                // (Over the name, which comes out from behind it.)
                Box(Modifier.zIndex(1f).fillMaxHeight().fillMaxWidth(0.54f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 40.dp)) {
                        val iconModifier = Modifier.size(TOP_ICON)
                        Box(
                            iconModifier
                                // Where it is, so its launch screen opens out of it.
                                .onGloballyPositioned { at ->
                                    displayId?.let { AppDrop.spots[it] = AppDrop.Spot(app.packageName, at.boundsInWindow(), round = false) }
                                }
                                .topPiece(app = true)
                                .graphicsLayer {
                                    val d = drop?.takeIf { it.pkg == app.packageName } ?: return@graphicsLayer
                                    val p = dropAnim.value
                                    when (d.stage) {
                                        AppDrop.Stage.FALL -> {
                                            // A lift, then it drops off the bottom edge, turning a little.
                                            val lift = AppDrop.inOut(AppDrop.ramp(p, 0f, 0.42f))
                                            val fall = AppDrop.accel(AppDrop.ramp(p, 0.42f, 1f))
                                            translationY = (-12f * lift + 560f * fall).dp.toPx()
                                            rotationZ = 9f * fall
                                            val sc = 1f + 0.08f * lift - 0.06f * fall
                                            scaleX = sc; scaleY = sc
                                        }
                                        // Up from the bottom edge into its place, settling.
                                        AppDrop.Stage.RISE -> {
                                            translationY = (560f * (1f - p)).dp.toPx()
                                            rotationZ = -6f * (1f - p).coerceAtLeast(0f)
                                        }
                                        AppDrop.Stage.BACK -> alpha = p
                                    }
                                }
                                // Its shadow goes with it (it used to stay behind when the icon fell to the bottom screen).
                                .topFinish(disc = false, shape = RoundedCornerShape(49.dp))
                                .shadow(30.dp, RoundedCornerShape(49.dp)),
                        ) { AppPicture(app) }
                        // Its reflection: upside down just under it, fading out (gone while it's away).
                        Box(
                            Modifier.padding(top = 10.dp).topReflection().size(TOP_ICON, 60.dp).clipToBounds()
                                .graphicsLayer { alpha = 0.16f * under(app.packageName); scaleY = -1f }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                                },
                        ) { Box(Modifier.requiredSize(TOP_ICON).align(Alignment.BottomCenter)) { AppPicture(app) } }
                    }
                }
                // On the right, as for a game: kind, name, version, then a few numbers.
                val kind = facts?.kind
                val accent = frontAccent()
                val where by AppsWhere.choice.collectAsState()
                if (quiet) QuietColumn(
                    kind ?: "Android", app.label, app.packageName, null,
                    when (where) { AppsWhere.TOP -> "Opens on the top screen"; AppsWhere.BOTTOM -> "Opens on the bottom screen"; else -> "Asks which screen to open on" } +
                        if (app.packageName in pinnedIds) ", pinned to the dock" else "",
                    Color.White, Modifier.graphicsLayer { alpha = ghost(app.packageName) },
                ) else Column(
                    Modifier.align(Alignment.TopEnd).padding(top = 96.dp, end = 55.dp, bottom = 88.dp).fillMaxWidth(0.36f)
                        .graphicsLayer { alpha = ghost(app.packageName) },
                ) {
                    Text(
                        listOfNotNull("Android", kind).joinToString(" · ").uppercase(),
                        color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp, maxLines = 1,
                    )
                    Text(
                        thinBold(app.label, rememberBoldLanding(app.packageName)), color = Color.White, letterSpacing = (-1.2).sp,
                        fontSize = if (app.label.length > 18) 36.sp else 46.sp, lineHeight = if (app.label.length > 18) 39.sp else 49.sp,
                        maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp),
                    )
                    val stats = listOfNotNull(
                        when (where) { AppsWhere.TOP -> "Top"; AppsWhere.BOTTOM -> "Bottom"; else -> "Ask" } to "OPENS ON",
                        (if (app.packageName in pinnedIds) "Pinned" else "Not pinned") to "DOCK",
                    )
                    Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        stats.forEach { (big, small) ->
                            Column {
                                Text(big, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light, maxLines = 1)
                                Text(small, color = Color.White.copy(alpha = 0.4f), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                    // Its version, last update and size, in small boxes (as a game's facts).
                    FactBoxes(
                        listOfNotNull(
                            facts?.version?.let { "VERSION" to it },
                            facts?.updated?.let { "UPDATED" to it },
                            facts?.size?.let { "SIZE" to it },
                        ),
                        Modifier.padding(top = 20.dp),
                    )
                }
                if (!quiet) ColumnRule()
            }
        }
        }
        }
        // Outside the fade between apps, so it rolls from one number to the next.
        if (app != null && !quiet) PlaceNumber(appPosition, count, Modifier.graphicsLayer { alpha = ghost(app.packageName) })
        // Your avatar beside the clock (glancing as you move through your apps).
        val me by com.nerfherder.walkthor.data.Avatars.current.collectAsState()
        val meShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
        val topContext = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Avatars.load(topContext) }
        if (meShown) LiveAvatar(me, TOP_AVATAR, Modifier.align(Alignment.TopStart).padding(start = 55.dp, top = 24.dp), ring = true, rest = 0.3f, place = appPosition)
        ClockLine(Modifier.align(Alignment.TopStart).padding(start = if (meShown) 55.dp + TOP_AVATAR + 16.dp else 55.dp, top = if (meShown) TOP_CLOCK else 40.dp))
        // Each screen's brightness, top right, as on the games screen.
        if (!quiet) BrightnessLine(Modifier.align(Alignment.TopEnd).padding(end = 55.dp, top = 40.dp))
        if (app != null && quiet) androidx.compose.runtime.CompositionLocalProvider(LocalAccent provides readable(iconTint(app.icon))) {
            TopHintLine(listOf(
                HintKey(listOf("L1", "R1"), "Games"), HintKey("SELECT", "Hold to talk"), HintKey("START", "Settings"),
                HintKey("Y", "Avatar"), HintKey("X", "Options"), HintKey("A", "Open"),
            ), Modifier.topHints().graphicsLayer { alpha = ghost(app.packageName) })
        }
        if (app != null && !quiet) Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 55.dp, bottom = 46.dp).graphicsLayer { alpha = ghost(app.packageName) },
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Hint("A", "Open"); Hint("X", "Options") }
    }
}

/** How large an app's icon stands on the top screen. */
private val TOP_ICON = 190.dp

/** What's known about an app for its top screen. */
private data class AppFacts(val kind: String?, val version: String?, val updated: String?, val size: String?)

/** An app's icon filling its rounded square (an older icon as it is), for its top screen. */
@Composable
private fun AppPicture(app: InstalledApp) {
    val sharp = rememberSharpIcon(app.packageName, TOP_ICON)
    val full = sharp?.takeIf { it.fills }?.picture ?: app.full
    val icon = sharp?.takeIf { !it.fills }?.picture ?: app.icon
    if (full != null) androidx.compose.foundation.Image(
        full, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(49.dp)),
    )
    else if (icon != null) androidx.compose.foundation.Image(icon, contentDescription = null, modifier = Modifier.fillMaxSize())
    else Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(49.dp)))
}
