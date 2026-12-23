package com.nerfherder.walkthor.ui

import com.nerfherder.walkthor.data.look
import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.widget.Toast
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.nerfherder.walkthor.DisplayHelper
import com.nerfherder.walkthor.data.Book
import com.nerfherder.walkthor.data.GameArt
import com.nerfherder.walkthor.data.GameGuides
import com.nerfherder.walkthor.data.GameLaunch
import com.nerfherder.walkthor.data.GamePlays
import com.nerfherder.walkthor.data.Rom
import com.nerfherder.walkthor.data.RomLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withContext

/** The highlight colour (the ring around the chosen cover): your stick lights' colour, or white when they're off. */
@Composable
fun frontAccent(): Color {
    // (A page in a game's own colour.)
    LocalAccent.current?.let { return it }
    return lightsAccent()
}

/** Your stick lights' colour (or white), whatever page this is on: your avatar's, say. */
@Composable
fun lightsAccent(): Color {
    val context = LocalContext.current
    val bump by com.nerfherder.walkthor.StickLights.changed.collectAsState()
    return remember(bump) {
        // Lights off (or turned all the way down): plain white.
        com.nerfherder.walkthor.StickLights.accent(context)?.let { Color(it) } ?: Color(0xFFF5F5FA)
    }
}

/** What the top screen shows: the game chosen on the bottom screen. */
data class Spotlight(
    val rom: Rom,
    val system: String,
    val hero: Uri?,
    val cover: Uri?,
    /** The game's logo, shown in the middle of the top screen. */
    val logo: Uri? = null,
    val description: String?,
    val lastPlayed: String?,
    val playTime: String?,
    val guide: String?,
    val favorite: Boolean,
    /** What ScreenScraper says about it: year, developer, genre, players. */
    val info: com.nerfherder.walkthor.data.GameInfo.Info? = null,
    /** A picture of its disc, cartridge or card, if there is one. */
    val media: Uri? = null,
    /** With no description: what WalkThor knows about it instead (system, emulator, file, added). */
    val details: List<Pair<String, String>>? = null,
    /** A folder (rather than a game): it, and its games, for the top screen's slideshow and list. */
    val folder: com.nerfherder.walkthor.data.GameFolder? = null,
    val folderGames: List<Rom> = emptyList(),
    /** Its games' own top screens, shown one after another while you rest on the folder. */
    val folderSpots: List<Spotlight> = emptyList(),
    /** Where it is in what's shown (1 up), and how many: the big number at the bottom left. 0: none. */
    val position: Int = 0,
    val total: Int = 0,
)

object Frontend {
    /** Which folder the top screen's slideshow is showing, and which of its games (for the bottom screen's art). */
    val folderSlide = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Int>?>(null)
    /** The game chosen on the bottom screen, for the top screen. */
    val spotlight = MutableStateFlow<Spotlight?>(null)
    /** 0–1 while a game is launching (the top screen sweeps and fades along), else null. */
    val launching = MutableStateFlow<Float?>(null)
    /** A game's disc or cartridge on its way down to the bottom screen: [DROP_MS]'s progress, 0 to 1. */
    val dropping = MutableStateFlow<Float?>(null)

    private fun prefs(c: Context) = c.getSharedPreferences("frontend", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow<Boolean?>(null)

    /** WalkThor opens on your games (rather than the library) when no game is running. */
    fun enabled(c: Context): kotlinx.coroutines.flow.StateFlow<Boolean?> {
        if (_enabled.value == null) _enabled.value = prefs(c).getBoolean("on", true)
        return _enabled
    }
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        _enabled.value = on
        if (!on) hideTop()
    }
    /** Depth when you tilt the Thor: the art (both screens) and the logo and games in front move apart. */
    val topMotion = MutableStateFlow(true)
    fun loadTopMotion(c: Context) { topMotion.value = prefs(c).getBoolean("motion", true) }
    fun setTopMotion(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("motion", on).apply()
        topMotion.value = on
    }
    fun topOn(c: Context): Boolean = prefs(c).getBoolean("top", true)
    fun setTopOn(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("top", on).apply()
        if (!on) hideTop()
    }

    /** The open top-screen spotlight, so it can be closed. */
    @Volatile var top: java.lang.ref.WeakReference<Activity>? = null

    /** The games screen's buttons, so the top screen can pass on presses it gets. */
    @Volatile var keyHandler: ((KeyEvent) -> Boolean)? = null

    /**
     * Puts the spotlight on the top screen (if it isn't there already). The covers belong on the
     * bottom screen: if WalkThor is on the top one, it moves down first.
     */
    /** The bottom screen's WalkThor, which gets the buttons pressed while the top screen has them. */
    @Volatile var bottom: java.lang.ref.WeakReference<Activity>? = null

    fun showTop(activity: Activity, moveDown: Boolean = true) {
        val onBottom = runCatching { DisplayHelper.isOnBottom(activity) }.getOrDefault(true)
        if (!onBottom) {
            if (moveDown) runCatching { DisplayHelper.moveToBottom(activity) }
            return
        }
        bottom = java.lang.ref.WeakReference(activity)
        if (!topOn(activity)) return
        if (top?.get()?.isFinishing == false) return
        if (heldForGame(activity)) return
        val display = runCatching { DisplayHelper.detailsDisplay(activity) }.getOrNull() ?: return
        // Never over a game. Just after Android has closed and restarted WalkThor mid-game, what's
        // up there isn't known for a moment: wait for it (the watchdog asks again shortly).
        if (com.nerfherder.walkthor.EmulatorWatch.gameInFront(activity, display.displayId) == true) return
        if (!com.nerfherder.walkthor.EmulatorWatch.frontKnown.value &&
            android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis() < 6_000
        ) return
        val intent = Intent(activity, com.nerfherder.walkthor.FrontendTopActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        val options = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId).toBundle()
        runCatching { activity.startActivity(intent, options) }
        noteOpened(activity, "opened")
    }

    /**
     * Brings the top screen back if one of WalkThor's screens wants it and it's gone (closed by
     * something else, such as closing apps from the drawer), with no game running.
     */
    fun ensureTop(activity: Activity) {
        val wanted = keyHandler != null || SettingsTop.section.value != null || LibraryTop.active.value || AppsTop.active.value
        if (!wanted || com.nerfherder.walkthor.GameFocus.gameRunning.value) return
        val alive = top?.get()?.let { !it.isFinishing && !it.isDestroyed } == true
        if (!alive) { showTop(activity, moveDown = false); return }
        if (topVisible) return
        // Still open but covered: bring it back if what covers it is only a home screen or launcher
        // (left behind when an app was closed), not an app you opened up there.
        val topId = runCatching { DisplayHelper.detailsDisplay(activity)?.displayId }.getOrNull() ?: return
        val front = com.nerfherder.walkthor.EmulatorWatch.frontOn(topId) ?: return
        if (front == activity.packageName || front !in launchers(activity)) return
        bringTop(activity, topId)
    }

    /**
     * A game just sent to the top screen: for its first 15 seconds the top page isn't opened or
     * brought back there. Android is slow to say what's in front while a game starts (Asterwake
     * passes through a screen or two on the way in), and the page could open over the game.
     */
    @Volatile private var gameStartedAt = 0L
    @Volatile private var gameSeen = false
    fun gameStarting(on: Boolean = true) {
        gameStartedAt = if (on) android.os.SystemClock.uptimeMillis() else 0L
        gameSeen = false
        goneSince = 0L
    }
    /** The game's been seen in front (from EmulatorWatch). */
    fun noteGameSeen() { if (gameStartedAt != 0L) { gameSeen = true; goneSince = 0L } }
    /** Within a game's first 15 seconds, and it hasn't left the screen yet. */
    fun gameJustStarted(): Boolean {
        val at = gameStartedAt
        if (at == 0L || android.os.SystemClock.uptimeMillis() - at > 15_000) return false
        val running = com.nerfherder.walkthor.GameFocus.gameRunning.value
        val now = android.os.SystemClock.uptimeMillis()
        if (running) { gameSeen = true; goneSince = 0L; return true }
        // Seen in front and then gone for good (closed, or you left it): over, so the top page
        // comes back. Not for a moment's gap: a game passing from one of its screens to the next
        // can look gone for a second, and the page mustn't open over it then.
        if (gameSeen) {
            if (goneSince == 0L) goneSince = now
            if (now - goneSince > 2_500) { gameStartedAt = 0L; return false }
        }
        return true
    }
    @Volatile private var goneSince = 0L
    @Volatile private var heldNoted = 0L
    private fun heldForGame(c: Context): Boolean {
        val at = gameStartedAt
        if (!gameJustStarted()) return false
        if (heldNoted != at) {
            heldNoted = at
            runCatching { com.nerfherder.walkthor.MemoryWatch.noteFrom(c, "Kept WalkThor's top-screen page from opening over the game as it starts") }
        }
        return true
    }

    /** Systems whose emulators use the bottom screen too: what they put there stays. */
    private val TWO_SCREEN = setOf("3ds", "nds", "wiiu")

    /**
     * A game just started on the top screen, and its app has put a screen of its own on the bottom
     * one (Asterwake brings its library up there as its game starts): WalkThor's bottom screen, with
     * the game's page, is brought back over it. Watched for the game's first 10 seconds.
     */
    suspend fun reclaimBottom(activity: Activity, rom: com.nerfherder.walkthor.data.Rom) {
        if (rom.look in TWO_SCREEN) return
        if (runCatching { !DisplayHelper.isOnBottom(activity) }.getOrDefault(true)) return
        val topId = runCatching { DisplayHelper.topDisplay(activity)?.displayId }.getOrNull() ?: return
        val bottomId = runCatching { DisplayHelper.bottomDisplay(activity)?.displayId }.getOrNull() ?: return
        // Watched for the game's first 10 seconds, ten times a second, so the game app's screen is
        // gone about as soon as it shows; and again if it comes back (up to three times).
        val until = android.os.SystemClock.uptimeMillis() + 10_000
        var lastBack = 0L
        var times = 0
        while (android.os.SystemClock.uptimeMillis() < until && times < 3) {
            kotlinx.coroutines.delay(100)
            val game = com.nerfherder.walkthor.EmulatorWatch.frontOn(topId) ?: continue
            if (com.nerfherder.walkthor.EmulatorWatch.gameInFront(activity, topId) != true) continue
            val below = com.nerfherder.walkthor.EmulatorWatch.frontOn(bottomId)
            if (below != game) continue
            // (Just brought back: a moment for Android to say so before trying again.)
            if (android.os.SystemClock.uptimeMillis() - lastBack < 1_000) continue
            if (activity.isFinishing || activity.isDestroyed) return
            runCatching {
                activity.getSystemService(android.app.ActivityManager::class.java)
                    ?.moveTaskToFront(activity.taskId, android.app.ActivityManager.MOVE_TASK_NO_USER_ACTION)
            }
            lastBack = android.os.SystemClock.uptimeMillis()
            times++
            runCatching { com.nerfherder.walkthor.MemoryWatch.noteFrom(activity, "Brought WalkThor's bottom screen back over the game app's own screen ($game)") }
        }
    }

    /** Whether the top screen's WalkThor is showing (not covered, the screen on). */
    @Volatile var topVisible = false

    private var launcherCache: Set<String>? = null
    private fun launchers(c: Context): Set<String> = launcherCache ?: runCatching {
        c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            // Not Android's Settings: it has a stand-in home screen of its own (for the first
            // moments after start-up), so it would count, and its window would be covered.
            .filterNot { com.nerfherder.walkthor.EmulatorWatch.isFallbackHome(it.activityInfo) }
            .map { it.activityInfo.packageName }.toSet() + setOf("com.android.launcher3", "com.android.systemui")
    }.getOrDefault(emptySet()).also { launcherCache = it }

    private fun bringTop(activity: Activity, displayId: Int) {
        if (heldForGame(activity)) return
        val intent = Intent(activity, com.nerfherder.walkthor.FrontendTopActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        val options = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
        runCatching { activity.startActivity(intent, options) }
        noteOpened(activity, "brought back")
    }

    /** In the memory log (rare: only when the page was gone), so one opened over a game shows. */
    private fun noteOpened(c: Context, how: String) {
        val game = com.nerfherder.walkthor.GameFocus.gameRunning.value
        runCatching { com.nerfherder.walkthor.MemoryWatch.noteFrom(c, "WalkThor $how its top-screen page" + if (game) " (a game was running)" else "") }
    }

    /** Closes the top screen shortly, unless the games or Settings still want it by then. */
    fun hideTopSoon() {
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (keyHandler == null && SettingsTop.section.value == null && !LibraryTop.active.value && !AppsTop.active.value && !UpdatesTop.active.value) hideTop()
        }, 500)
    }

    fun hideTop() {
        top?.get()?.let { runCatching { it.finish() } }
        top = null
    }

    /** How the cloud is arranged (L3 cycles them). */
    val arrange = MutableStateFlow(Arrange.AZ)
    fun loadArrange(c: Context) {
        arrange.value = Arrange.entries.firstOrNull { it.name == prefs(c).getString("arrange", null) } ?: Arrange.AZ
    }
    fun setArrange(c: Context, a: Arrange) {
        prefs(c).edit().putString("arrange", a.name).apply()
        arrange.value = a
    }

    /** "G" for Golden Sun, "#" for numbers and symbols. */
    fun letter(title: String): Char {
        val t = title.trim().removePrefix("The ").removePrefix("the ")
        val c = t.firstOrNull()?.uppercaseChar() ?: '#'
        return if (c in 'A'..'Z') c else '#'
    }
}

/** How the games cloud is arranged: which games sit around the one you're on. */
enum class Arrange(val label: String, val groupWord: String) {
    AZ("A to Z", "letter"),
    SYSTEM("By system", "system"),
}

/** A system's name for people ("Switch", "GameCube"). */
internal fun systemName(key: String): String =
    com.nerfherder.walkthor.data.RomLibrary.system(key)?.name ?: SystemColors.label(key)

/**
 * The group [rom] is in when the cloud is arranged by [a]: its letter or its system. Groups come one after another in the cloud's order, so L2 / R2
 * and R3 can jump between them. Pairs of (sort position, words to show).
 */
internal fun arrangeGroup(c: Context, a: Arrange, rom: Rom): Pair<Int, String> = if (rom.system == com.nerfherder.walkthor.data.GameFolders.SYSTEM) (-1 to "Folders") else when (a) {
    Arrange.AZ -> Frontend.letter(rom.title).code to Frontend.letter(rom.title).toString()
    Arrange.SYSTEM -> 0 to systemName(rom.look)
}

/** A made-up cover for a game with no picture: colours and shapes from its name, and the name. */
/**
 * A game with no picture, in its bubble: its name in WalkThor's type over a glow in its system's
 * colour, with a short line in that colour under it.
 */
@Composable
fun BubbleStandIn(title: String, system: Color?) {
    val tint = system ?: Color(0xFF8A847A)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF141218)).drawBehind {
            drawCircle(
                Brush.radialGradient(listOf(tint.copy(alpha = 0.45f), Color.Transparent), Offset(size.width * 0.3f, size.height * 0.25f), size.width * 0.75f),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        val w = maxWidth
        // Measured, so the longest word fits on one line at the size used.
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val fit = remember(title, w) {
            val room = with(density) { (w * 0.62f).toPx() }
            val longest = title.split(' ').maxByOrNull { it.length } ?: title
            var size = (w.value * 0.13f).coerceIn(6f, 20f)
            while (size > 5f) {
                val width = measurer.measure(longest, androidx.compose.ui.text.TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = size.sp, letterSpacing = 0.sp)).size.width
                if (width <= room) break
                size -= 0.5f
            }
            size
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = w * 0.16f)) {
            Text(
                title, color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold,
                // Small enough that its longest word fits on a line (never broken mid-word).
                fontSize = fit.sp, lineHeight = (fit * 1.08f).sp, letterSpacing = 0.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.padding(top = w * 0.06f).width(w * 0.16f).height((w.value * 0.02f).coerceAtLeast(1.5f).dp).clip(RoundedCornerShape(50)).background(tint))
        }
    }
}

/** The chosen game's name and system, along the bottom left ([FocusCaption]). */
@Composable
fun NamePlate(title: String, system: String?, modifier: Modifier = Modifier, played: String? = null) =
    FocusCaption(title, system, played, modifier)

@Composable
fun PlaceholderArt(title: String, modifier: Modifier = Modifier, showTitle: Boolean = true, big: Boolean = false) {
    val seed = remember(title) { title.lowercase().hashCode() }
    val hue = ((seed ushr 3) % 360).toFloat()
    val glow = remember(hue) { Color.hsv(hue, 0.7f, 1f) }
    val deep = remember(hue) { Color.hsv((hue + 320f) % 360f, 0.75f, 0.22f) }
    val turn = ((seed ushr 9) % 90).toFloat()
    BoxWithConstraints(
        modifier
            .background(deep)
            .drawBehind {
                val w = size.width
                val h = size.height
                val r = (if (big) w * 0.4f else w * 0.45f)
                val cx = if (big) w * 0.72f else w * (0.3f + ((seed ushr 5) % 3) * 0.12f)
                val cy = if (big) h * 0.2f else h * 0.4f
                drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), Offset(cx, cy), r * 1.1f), r * 1.1f, Offset(cx, cy))
                val s = if (big) w * 0.18f else w * 0.5f
                rotate(turn, Offset(if (big) w * 0.7f else w * 0.6f, if (big) h * 0.45f else h * 0.6f)) {
                    drawRect(
                        glow.copy(alpha = 0.5f),
                        topLeft = Offset((if (big) w * 0.7f else w * 0.6f) - s / 2, (if (big) h * 0.45f else h * 0.6f) - s / 2),
                        size = Size(s, s),
                        style = Stroke(width = (w / 60f).coerceAtLeast(2f)),
                    )
                }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, deep), startY = h * 0.55f, endY = h))
            },
    ) {
        if (showTitle) {
            Text(
                title,
                color = Color.White,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = (maxWidth.value * 0.12f).coerceIn(10f, 22f).sp,
                lineHeight = (maxWidth.value * 0.13f).coerceIn(11f, 24f).sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = maxWidth * 0.08f, vertical = maxWidth * 0.08f),
            )
        }
    }
}

/** A game's cover: its picture from your art folder, or a made-up one. */
@Composable
private fun Cover(rom: Rom, picture: Uri?, selected: Boolean, modifier: Modifier) {
    // Rounded squares, like the icons in your art folder.
    val shape = RoundedCornerShape(24.dp)
    // A quick fade of the ring and a slight lift as the choice moves from game to game.
    val ring by androidx.compose.animation.animateColorAsState(
        if (selected) frontAccent() else Color.Transparent, androidx.compose.animation.core.tween(240), label = "ring",
    )
    val lift by androidx.compose.animation.core.animateFloatAsState(
        if (selected) 1f else 0.97f, androidx.compose.animation.core.tween(240), label = "lift",
    )
    Box(
        modifier
            .aspectRatio(1f, matchHeightConstraintsFirst = true)
            .graphicsLayer { scaleX = lift; scaleY = lift }
            .border(3.dp, ring, shape).padding(6.dp)
            .shadow(6.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp)),
    ) {
        if (picture != null) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).crossfade(180).build(),
                contentDescription = rom.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(BookColors.SurfaceHigh),
            )
        } else {
            PlaceholderArt(rom.title, Modifier.fillMaxSize())
        }
    }
}

/** Which games the grid shows. */
private sealed class Shelf(val label: String) {
    data object All : Shelf("All games")
    data object Recent : Shelf("Recent")
    data object Favorites : Shelf("Favorites")
    class System(val key: String, name: String) : Shelf(name)
}

/**
 * The bottom screen with no game running: your games as covers, four across, with the chosen one
 * ringed (and shown big on the top screen). D-pad or a tap to choose, A or a second tap to play,
 * Y for its guide, X to make it a favorite, L1 and R1 to go through All, Recent, Favorites and
 * each system, Select to search.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FrontendScreen(
    roms: List<Rom>,
    books: List<Book>,
    coverFile: (Book) -> java.io.File?,
    onOpenGuide: (Book) -> Unit,
    onAddGuideFor: (com.nerfherder.walkthor.data.LaunchedGame) -> Unit,
    onOpenLibrary: () -> Unit,
    /** Your other apps (for when WalkThor is the home app). */
    onOpenApps: () -> Unit = {},
    /** No ROMs folder yet: link one. */
    onLinkRoms: () -> Unit = {},
    /** Bumped by the search button on the tabs. */
    searchRequests: Int = 0,
    /** Whether this has the controller (Games and Apps are two islands; only the one you're on does). */
    active: Boolean = true,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val art = remember { GameArt.get(context) }
    LaunchedEffect(Unit) { art.load() }
    val artVersion by art.version.collectAsState()
    val plays by GamePlays.changed.collectAsState()

    // The top screen's spotlight, whenever you're here.
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        // Back on the games, the game started from here is over; not while it's still starting or
        // running (WalkThor's bottom screen brought back over the game's app, or WalkThor reopened).
        if (!Frontend.gameJustStarted() && !com.nerfherder.walkthor.GameFocus.gameRunning.value) GamePlays.ended(context)
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) activity?.let { Frontend.showTop(it) }
        }
        lifecycle.lifecycle.addObserver(obs)
        if (lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) activity?.let { Frontend.showTop(it) }
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    // All your games on one screen.
    val shelves = remember { listOf<Shelf>(Shelf.All) }
    var shelfIndex by remember { mutableStateOf(0) }
    /** Your favorites or one system's games, from Say it ("my favorites", "GameCube games"); B goes back to all. */
    var voiceShelf by remember { mutableStateOf<Shelf?>(null) }
    val shelf = voiceShelf ?: shelves[shelfIndex.coerceIn(0, shelves.lastIndex)]
    var searching by remember { mutableStateOf(false) }
    /** B cleared a search (its release is taken too, so it isn't also Back). */
    var bTaken by remember { mutableStateOf(false) }
    // B (Back) leaves the search box, keeping what you typed.
    androidx.activity.compose.BackHandler(enabled = searching) { searching = false }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { Frontend.loadArrange(context) }
    val arrange by Frontend.arrange.collectAsState()
    // Your folders (stacks, first), and the one that's open (its games shown in its place).
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.GameFolders.load(context) }
    val folders by com.nerfherder.walkthor.data.GameFolders.all.collectAsState()
    var openFolder by remember { mutableStateOf<String?>(null) }
    val inFolder = openFolder?.let { id -> folders.firstOrNull { it.id == id } }
    val byId = remember(roms) { roms.associateBy { it.id } }
    val games = remember(roms, shelf, query, plays, arrange) {
        val q = query.trim()
        val hidden = GamePlays.hidden(context)
        val visible = roms.filter { it.id !in hidden && RomLibrary.isGame(it) }
        val base = when (shelf) {
            Shelf.All -> {
                val name = compareBy<Rom>({ Frontend.letter(it.title) }, { it.title.lowercase().removePrefix("the ") })
                when (arrange) {
                    Arrange.AZ -> visible.sortedWith(name)
                    Arrange.SYSTEM -> visible.sortedWith(compareBy<Rom> { systemName(it.look).lowercase() }.then(name))
                }
            }
            Shelf.Recent -> roms.filter { GamePlays.lastPlayed(context, it) > 0 }.sortedByDescending { GamePlays.lastPlayed(context, it) }
            Shelf.Favorites -> GamePlays.favorites(context).let { f -> visible.filter { it.id in f }.sortedBy { it.title.lowercase() } }
            is Shelf.System -> visible.filter { it.look == shelf.key }.sortedBy { it.title.lowercase() }
        }
        // Each game once (the same title can be in two folders of a system).
        base.filter { q.isEmpty() || it.title.contains(q, ignoreCase = true) }
    }
    val shown = remember(games, folders, inFolder, query, byId) {
        val q = query.trim()
        if (inFolder != null) {
            // Inside a folder: its games, in the order they went in.
            val hidden = GamePlays.hidden(context)
            inFolder.games.mapNotNull { byId[it] }.filter { it.id !in hidden && (q.isEmpty() || it.title.contains(q, ignoreCase = true)) }
        } else folders.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }.map { com.nerfherder.walkthor.data.GameFolders.asRom(it) } + games
    }
    /** A folder's stand-in: the folder. */
    fun folderOf(r: Rom?) = r?.let { com.nerfherder.walkthor.data.GameFolders.of(it) }
    /** Its colour: the folder's, or the system's. */
    fun colorOf(r: Rom): Color = folderOf(r)?.let { Color(it.color) } ?: SystemColors.color(r.look)
    /** Under its name: FOLDER · 6 GAMES for a folder, the system's name for a game. */
    fun labelOf(r: Rom): String = folderOf(r)?.let { "FOLDER · " + it.games.count { g -> byId.containsKey(g) } } ?: SystemColors.label(r.look)
    /** A folder's games (the ones still in your library). */
    fun gamesIn(f: com.nerfherder.walkthor.data.GameFolder) = f.games.mapNotNull { byId[it] }
    // The game you were on, kept for next time WalkThor opens (it opens right where you left it).
    val lastPrefs = remember { context.getSharedPreferences("frontend", android.content.Context.MODE_PRIVATE) }
    var selectedId by remember { mutableStateOf(lastPrefs.getString("selected", null)) }
    LaunchedEffect(selectedId) {
        kotlinx.coroutines.delay(600)
        selectedId?.let { lastPrefs.edit().putString("selected", it).apply() }
    }
    val selected = shown.indexOfFirst { it.id == selectedId }.takeIf { it >= 0 } ?: 0
    // The stick lights take the colour of the game you're on (while this is on screen and awake).
    val fxAwake by rememberScreenAwake()
    var fxResumed by remember { mutableStateOf(lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, _ -> fxResumed = lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.lifecycle.addObserver(obs)
        onDispose {
            lifecycle.lifecycle.removeObserver(obs)
            com.nerfherder.walkthor.LightFx.browsing(context, "games", null)
        }
    }
    val fxRom = shown.getOrNull(selected)
    // (With Game art: its art's colour, once that's known; its system's if the art has next to none.)
    val fxArtOn = quietLook()
    var fxColor by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(fxRom?.id, fxArtOn, artVersion, folders) {
        val own = fxRom?.let { colorOf(it).toArgb() }
        val picture = fxRom?.takeIf { fxArtOn && folderOf(it) == null }?.let { art.picture(it, GameArt.Kind.HERO) ?: art.picture(it, GameArt.Kind.COVER) }
        fxColor = picture?.let { artTint(context, it) }?.toArgb()?.takeIf { com.nerfherder.walkthor.LightFx.forLights(it) != null } ?: own
    }
    LaunchedEffect(fxColor, fxAwake, fxResumed, active) {
        com.nerfherder.walkthor.LightFx.browsing(context, "games", fxColor.takeIf { fxAwake && fxResumed && active })
    }
    val grid = rememberLazyGridState()
    /** Rows of icons; the games run left to right in columns of this many. */
    val rows = 3
    var choosingFor by remember { mutableStateOf<Rom?>(null) }
    var launchError by remember { mutableStateOf<String?>(null) }
    /** The launch ripple's progress (0 at rest). */
    val launchAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.UiSounds.warm(context) }
    // The top screen follows the ripple.
    /** The game held as its disc or cartridge where its bubble was, waiting: up for the top screen, down for the bottom. */
    var holding by remember { mutableStateOf<Rom?>(null) }
    /** On its way to the top screen (which then shows it landing), or down off the bottom one. */
    var goingUp by remember { mutableStateOf(false) }
    var launchDown by remember { mutableStateOf(false) }
    LaunchedEffect(launchAnim.value) { Frontend.launching.value = launchAnim.value.takeIf { it > 0f && goingUp } }
    /** The game whose disc or cartridge came down from the top screen (and waits, or goes on from here). */
    var dropped by remember { mutableStateOf<Rom?>(null) }
    val dropAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(dropAnim.value, dropped) { Frontend.dropping.value = dropAnim.value.takeIf { dropped != null } }
    /** The game whose options are open (X, or a long press). */
    var menuFor by remember { mutableStateOf<Rom?>(null) }
    /** The game whose folders you're choosing. */
    var folderPickFor by remember { mutableStateOf<Rom?>(null) }
    /** Naming a folder: a new one for [NameJob.romId], or renaming [NameJob.folderId]. */
    var naming by remember { mutableStateOf<NameJob?>(null) }
    LaunchedEffect(Unit) { GamesWhere.load(context) }
    /** The game whose emulator you're choosing. */
    var emulatorFor by remember { mutableStateOf<Rom?>(null) }
    // Choosing your own icon, hero picture or logo for a game.
    var picking by remember { mutableStateOf<Pair<Rom, GameArt.Kind>?>(null) }
    val pickPicture = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri ->
        val (rom, kind) = picking ?: return@rememberLauncherForActivityResult
        picking = null
        if (uri != null) scope.launch {
            val ok = art.setCustom(rom, kind, uri)
            if (!ok) com.nerfherder.walkthor.ScreenMessage.toast(context, "Couldn't read that picture", Toast.LENGTH_SHORT).show()
        }
    }

    // How the games are laid out: the bubbles, or a shelf, grid, list or wheel.
    LaunchedEffect(Unit) { GamesLayout.load(context) }
    val layout by GamesLayout.current.collectAsState()
    val bubbleScale = GamesLayout.bubbleSize.collectAsState().value.scale

    // How wide this screen is, for placing sounds between the speakers where the game sits.
    val screenPx = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.toPx() }
    fun panAt(i: Int) = Lit.panOf("games", i, screenPx)
    // The end of a row: the games give a little and spring back, with a knock.
    val bump = remember { androidx.compose.animation.core.Animatable(Offset.Zero, Offset.VectorConverter) }
    val bumpScope = rememberCoroutineScope()
    val bumpPx = with(androidx.compose.ui.platform.LocalDensity.current) { 9.dp.toPx() }
    fun bumpEdge(dx: Int, dy: Int) {
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.EDGE, panAt(selected))
        bumpScope.launch {
            bump.snapTo(Offset(dx * bumpPx, dy * bumpPx))
            bump.animateTo(Offset.Zero, androidx.compose.animation.core.spring(dampingRatio = 0.32f, stiffness = 700f))
        }
    }
    fun select(i: Int) {
        if (shown.isEmpty()) return
        val n = i.coerceIn(0, shown.lastIndex)
        if (shown[n].id != shown.getOrNull(selected)?.id) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.MOVE, panAt(n))
        selectedId = shown[n].id
    }

    // The guide that goes with each game is worked out off the main thread.
    val guideFor by produceState<Map<String, Book>>(emptyMap(), roms, books) {
        value = withContext(Dispatchers.Default) {
            if (books.isEmpty()) emptyMap()
            else roms.mapNotNull { r -> GameGuides.pick(context, books, r.asGame())?.let { r.id to it } }.toMap()
        }
    }

    // Tell the top screen.
    val current = shown.getOrNull(selected)
    val infoVersion by com.nerfherder.walkthor.data.GameInfo.version.collectAsState()
    /** What the top screen shows for game [rom]. */
    fun spotFor(rom: Rom, details: List<Pair<String, String>>? = null) = Spotlight(
        rom = rom,
        system = RomLibrary.system(rom.look)?.name
            ?: if (rom.look == com.nerfherder.walkthor.data.PinnedShortcuts.SYSTEM) {
                com.nerfherder.walkthor.data.PinnedShortcuts.find(context, rom)?.appLabel ?: "Shortcut"
            } else rom.system,
        hero = art.picture(rom, GameArt.Kind.HERO),
        cover = art.picture(rom, GameArt.Kind.COVER),
        logo = art.picture(rom, GameArt.Kind.LOGO),
        media = art.picture(rom, GameArt.Kind.MEDIA),
        info = com.nerfherder.walkthor.data.GameInfo.get(context, rom.id),
        description = com.nerfherder.walkthor.data.GameInfo.get(context, rom.id)?.description ?: art.description(rom),
        lastPlayed = GamePlays.whenText(GamePlays.lastPlayed(context, rom)),
        playTime = GamePlays.timeText(GamePlays.playTime(context, rom)),
        guide = guideFor[rom.id]?.title,
        favorite = GamePlays.isFavorite(context, rom),
        details = details,
    )
    LaunchedEffect(current?.id, artVersion, plays, guideFor, infoVersion, folders, selected, shown.size) {
        // (Coming back from your apps, the game you left stays up while the list is read again.)
        val rom = current ?: run { if (!CloudSwap.moving.value) Frontend.spotlight.value = null; return@LaunchedEffect }
        // A folder: up top, its name, how many games and how long you've played them, over its
        // first game's art.
        folderOf(rom)?.let { f ->
            val inside = gamesIn(f)
            val first = inside.firstOrNull()
            val names = inside.map { it.title }
            Frontend.spotlight.value = Spotlight(
                rom = rom,
                system = "Folder · " + (if (inside.size == 1) "1 game" else "${inside.size} games"),
                hero = first?.let { art.picture(it, GameArt.Kind.HERO) },
                cover = first?.let { art.picture(it, GameArt.Kind.COVER) },
                logo = null, media = null, info = null,
                description = when {
                    names.isEmpty() -> "Empty for now. Press X on a game and choose Add to a folder."
                    names.size <= 3 -> names.joinToString(", ")
                    else -> names.take(3).joinToString(", ") + " and ${names.size - 3} more"
                },
                lastPlayed = GamePlays.whenText(inside.maxOfOrNull { GamePlays.lastPlayed(context, it) } ?: 0L),
                playTime = GamePlays.timeText(inside.sumOf { GamePlays.playTime(context, it) }),
                guide = null, favorite = false, details = null,
                // Up top, its games' own top screens, one after another.
                folder = f, folderGames = inside, folderSpots = inside.map { spotFor(it) },
                position = selected + 1, total = shown.size,
            )
            return@LaunchedEffect
        }
        // Moving quickly through games: only the one you stop on goes up top (no flicker on the way).
        if (Frontend.spotlight.value?.rom?.id != rom.id && Frontend.spotlight.value != null) kotlinx.coroutines.delay(140)
        // Kept while it's the same game (no flicker while they're looked up again).
        Frontend.spotlight.value = spotFor(rom, Frontend.spotlight.value?.takeIf { it.rom.id == rom.id }?.details)
            .copy(position = selected + 1, total = shown.size)
        // No description: its details take the space (looked up off the main thread).
        val spot = Frontend.spotlight.value
        if (spot != null && spot.rom.id == rom.id && spot.description == null) {
            val details = com.nerfherder.walkthor.data.GameDetails.of(context, rom, spot.system)
            Frontend.spotlight.value?.takeIf { it.rom.id == rom.id }?.let { Frontend.spotlight.value = it.copy(details = details) }
        }
    }

    /** Back to rest after a launch (or a held game put back). */
    suspend fun settle() {
        launchAnim.snapTo(0f)
        dropped = null
        dropAnim.snapTo(0f)
        Frontend.dropping.value = null
        goingUp = false
        launchDown = false
        Frontend.launching.value = null
    }
    /** Up: it lifts off for the top screen, lands there, then the game starts up there. */
    fun sendUp(rom: Rom, sound: Boolean = true) {
        holding = null
        goingUp = true
        launchDown = false
        com.nerfherder.walkthor.LightFx.launched(context, fxColor ?: colorOf(rom).toArgb())
        if (sound) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.LAUNCH)
        if (sound && dropped != null) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_UP)
        // Room for the game is made while the launch plays, not after it.
        val room = scope.async { runCatching { com.nerfherder.walkthor.MemoryRoom.beforeGame(context, rom) } }
        scope.launch {
            // Down from the top screen: it goes on from where it waits (the cloud's held point).
            if (dropped != null) { dropAnim.snapTo(1f); launchAnim.snapTo(HOLD_AT) }
            val left = ((1f - launchAnim.value) * LAUNCH_MS).toInt().coerceAtLeast(1)
            launchAnim.animateTo(1f, androidx.compose.animation.core.tween(left, easing = androidx.compose.animation.core.LinearEasing))
            room.await()
            Frontend.gameStarting()
            val error = GameLaunch.start(context, rom, runCatching { DisplayHelper.topDisplay(context) }.getOrNull(), roomMade = true)
            if (error != null) {
                Frontend.gameStarting(false)
                settle()
                launchError = error
            } else {
                activity?.let { a -> scope.launch { Frontend.reclaimBottom(a, rom) } }
                // Back to normal shortly (the game is up by now; if it isn't, the games come back).
                kotlinx.coroutines.delay(1500)
                settle()
            }
        }
    }
    /** Down: it drops off the bottom of this screen, and the game starts down here. */
    fun sendDown(rom: Rom, sound: Boolean = true) {
        holding = null
        goingUp = false
        launchDown = true
        com.nerfherder.walkthor.LightFx.launched(context, fxColor ?: colorOf(rom).toArgb())
        if (sound) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.LAUNCH)
        if (sound && dropped != null) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_DOWN)
        val room = scope.async { runCatching { com.nerfherder.walkthor.MemoryRoom.beforeGame(context, rom) } }
        scope.launch {
            if (dropped != null) { dropAnim.snapTo(1f); launchAnim.snapTo(HOLD_AT) }
            val to = 0.36f
            val left = ((to - launchAnim.value) * LAUNCH_MS).toInt().coerceAtLeast(1)
            launchAnim.animateTo(to, androidx.compose.animation.core.tween(left, easing = androidx.compose.animation.core.LinearEasing))
            room.await()
            val error = GameLaunch.start(context, rom, runCatching { DisplayHelper.bottomDisplay(context) }.getOrNull(), roomMade = true)
            if (error != null) launchError = error
            kotlinx.coroutines.delay(if (error != null) 0L else 1500L)
            settle()
        }
    }
    /** A: the bubble becomes its disc or cartridge where it is, and waits for up or down. */
    fun hold(rom: Rom) {
        holding = rom
        goingUp = false
        launchDown = false
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK, panAt(selected))
        // With a disc or cartridge: it comes down from the top screen to wait in the middle here.
        if (mediaFor(rom.look) != null) {
            dropped = rom
            val media = mediaFor(rom.look)
            scope.launch {
                dropAnim.snapTo(0f)
                dropAnim.animateTo(1f, androidx.compose.animation.core.tween(DROP_MS, easing = androidx.compose.animation.core.LinearEasing))
            }
            // Its sounds, in time with it: a swish as it lifts, a whoosh as it falls, a tap as it lands
            // (a deeper thud for a cartridge).
            scope.launch {
                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_SLIDE)
                kotlinx.coroutines.delay((DROP_SLIDE * 1000).toLong())
                if (dropped != rom) return@launch
                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_FALL)
                kotlinx.coroutines.delay(((DROP_IN - DROP_SLIDE) * 1000).toLong())
                if (dropped != rom) return@launch
                com.nerfherder.walkthor.data.UiSounds.play(context, if (media == Media.DISC) com.nerfherder.walkthor.data.UiSounds.Kind.DROP_LAND_DISC else com.nerfherder.walkthor.data.UiSounds.Kind.DROP_LAND_CART)
            }
            return
        }
        scope.launch {
            launchAnim.snapTo(0f)
            launchAnim.animateTo(HOLD_AT, androidx.compose.animation.core.tween((HOLD_AT * LAUNCH_MS).toInt()))
        }
    }
    fun putBack() {
        holding = null
        // Back up to its place on the top screen.
        if (dropped != null) {
            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_UP)
            scope.launch {
                dropAnim.animateTo(0f, androidx.compose.animation.core.tween(700, easing = androidx.compose.animation.core.LinearEasing))
                settle()
            }
            return
        }
        scope.launch {
            launchAnim.animateTo(0f, androidx.compose.animation.core.tween(220))
            settle()
        }
    }
    /** Into a folder: its games spread out in its place. */
    fun openIt(f: com.nerfherder.walkthor.data.GameFolder) {
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK, panAt(selected))
        com.nerfherder.walkthor.data.Haptics.play(context, com.nerfherder.walkthor.data.Haptics.Kind.PICK)
        query = ""
        openFolder = f.id
        selectedId = gamesIn(f).firstOrNull()?.id
    }
    /** Out of the folder, back on its stack. */
    fun closeFolder() {
        val id = openFolder ?: return
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
        openFolder = null
        query = ""
        selectedId = "${com.nerfherder.walkthor.data.GameFolders.SYSTEM}/$id"
    }
    /** Starts [rom] on the screen chosen for games (or holds it up to choose). */
    fun play(rom: Rom) {
        folderOf(rom)?.let { openIt(it); return }
        holding?.let { if (it.id == rom.id) sendUp(it); return }
        if (launchAnim.isRunning || launchAnim.value > 0f) return
        when (GamesWhere.choice.value) {
            GamesWhere.ASK -> hold(rom)
            GamesWhere.BOTTOM -> sendDown(rom)
            else -> sendUp(rom)
        }
    }
    androidx.activity.compose.BackHandler(enabled = holding != null) { putBack() }
    // B in a folder: back out onto its stack.
    androidx.activity.compose.BackHandler(enabled = openFolder != null && holding == null && !searching && menuFor == null) { closeFolder() }
    fun guide(rom: Rom) {
        val book = guideFor[rom.id]
        if (book != null) onOpenGuide(book) else choosingFor = rom
    }
    fun favorite(rom: Rom) {
        val on = GamePlays.toggleFavorite(context, rom)
        if (on) com.nerfherder.walkthor.LightFx.favorited(context)
        com.nerfherder.walkthor.ScreenMessage.toast(context, if (on) "Added to Favorites" else "Taken off Favorites", Toast.LENGTH_SHORT).show()
    }
    /** Each shown game's group, in the cloud's order. */
    fun groupsOf(list: List<Rom>): List<String> = list.map { arrangeGroup(context, arrange, it).second }
    fun nextArrange() {
        val next = Arrange.entries[(arrange.ordinal + 1) % Arrange.entries.size]
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
        Frontend.setArrange(context, next)
    }
    /** One game along within the group you're in, wrapping round inside it. */
    fun stepInGroup(dir: Int) {
        if (shown.isEmpty()) return
        val keys = groupsOf(shown)
        val at = selected.coerceIn(0, shown.lastIndex)
        var start = at; while (start > 0 && keys[start - 1] == keys[at]) start--
        var end = at; while (end < shown.lastIndex && keys[end + 1] == keys[at]) end++
        val i = if (dir > 0) (if (at < end) at + 1 else start) else (if (at > start) at - 1 else end)
        if (i != at) select(i)
    }
    val triggerRepeat = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val stepRef = androidx.compose.runtime.rememberUpdatedState<(Int) -> Unit> { d -> stepInGroup(d) }
    fun stepNow(d: Int) = stepRef.value(d)
    fun moveShelf(by: Int) {
        shelfIndex = (shelfIndex + by + shelves.size) % shelves.size
        selectedId = null
    }

    /** A button press, from either screen. */
    // ---- Say it: hold Select and say a game's name (a tap still searches by typing) ----
    var voiceOpen by remember { mutableStateOf(false) }
    var voicePick by remember { mutableStateOf(0) }
    val selectHold = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val voiceGames = remember(roms) { roms.filter { RomLibrary.isGame(it) } }
    /** The systems in your library: (key, name), for "GameCube games". */
    val voiceSystems = remember(voiceGames) { voiceGames.map { it.look }.distinct().map { it to systemName(it) } }
    // Your avatar's extras: earned by playing (checked as your play changes).
    LaunchedEffect(plays, roms) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.nerfherder.walkthor.data.AvatarUnlocks.check(context, voiceGames) } }
    }
    val micAsk = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok ->
        com.nerfherder.walkthor.ScreenMessage.toast(
            context, if (ok) "Ready: hold Select and say a game’s name" else "Say it needs the microphone", Toast.LENGTH_SHORT,
        ).show()
    }
    fun startVoice() {
        val mic = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!mic) { runCatching { micAsk.launch(android.Manifest.permission.RECORD_AUDIO) }; return }
        voicePick = 0
        voiceOpen = true
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
        com.nerfherder.walkthor.data.VoiceSearch.start(
            context, voiceGames.map { it.title }, com.nerfherder.walkthor.data.VoiceCommands.words(voiceSystems.map { it.second }),
        )
    }
    fun closeVoice() {
        com.nerfherder.walkthor.data.VoiceSearch.cancel()
        voiceOpen = false
    }
    fun voiceJump(rom: Rom) {
        closeVoice()
        query = ""
        voiceShelf = null
        val i = games.indexOfFirst { it.id == rom.id }.let { if (it >= 0) it + (shown.size - games.size) else -1 }
        if (i >= 0) select(i) else selectedId = rom.id
    }
    /** What you said as choices: a command first (if it was one), then the closest games. */
    fun voiceMatches(): List<com.nerfherder.walkthor.data.VoiceSearch.Item> {
        val said = com.nerfherder.walkthor.data.VoiceSearch.heard.value
        val cmd = com.nerfherder.walkthor.data.VoiceCommands.find(said, voiceSystems, games = true)
        val command = cmd?.let { c ->
            val (title, tag) = com.nerfherder.walkthor.data.VoiceCommands.label(c)
            com.nerfherder.walkthor.data.VoiceSearch.Item(title, tag) {
                closeVoice()
                when (c) {
                    com.nerfherder.walkthor.data.VoiceCommands.Command.PlayLast ->
                        voiceGames.filter { GamePlays.lastPlayed(context, it) > 0 }.maxByOrNull { GamePlays.lastPlayed(context, it) }?.let { play(it) }
                            ?: com.nerfherder.walkthor.ScreenMessage.toast(context, "Nothing played yet", Toast.LENGTH_SHORT).show()
                    com.nerfherder.walkthor.data.VoiceCommands.Command.Random -> games.randomOrNull()?.let { voiceJump(it) }
                    com.nerfherder.walkthor.data.VoiceCommands.Command.Favorites -> { query = ""; voiceShelf = Shelf.Favorites; selectedId = null }
                    com.nerfherder.walkthor.data.VoiceCommands.Command.AllGames -> { query = ""; voiceShelf = null }
                    is com.nerfherder.walkthor.data.VoiceCommands.Command.System -> { query = ""; voiceShelf = Shelf.System(c.key, c.name); selectedId = null }
                    else -> com.nerfherder.walkthor.data.VoiceCommands.doEverywhere(context, c)
                }
            }
        }
        val found = com.nerfherder.walkthor.data.VoiceSearch.best(said, voiceGames, if (command != null) 2 else 3) { it.title }.map { rom ->
            com.nerfherder.walkthor.data.VoiceSearch.Item(displayTitle(rom.title), systemName(rom.look).uppercase()) { voiceJump(rom) }
        }
        return listOfNotNull(command) + found
    }

    fun onKey(k: KeyEvent): Boolean {
        // Saying it: letting go of Select finishes; up and down pick a match, A goes to it, B stops.
        if (voiceOpen) {
            if (k.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT) {
                if (k.action == KeyEvent.ACTION_UP) com.nerfherder.walkthor.data.VoiceSearch.finish()
                return true
            }
            if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) when (k.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> voicePick = (voicePick - 1).coerceAtLeast(0)
                KeyEvent.KEYCODE_DPAD_DOWN -> voicePick = (voicePick + 1).coerceAtMost((voiceMatches().size - 1).coerceAtLeast(0))
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                    voiceMatches().getOrNull(voicePick)?.run?.invoke()
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> closeVoice()
            }
            return true
        }
        // Letting go of L2 / R2 always stops them, whatever's open.
        if (k.action == KeyEvent.ACTION_UP && (k.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || k.keyCode == KeyEvent.KEYCODE_BUTTON_R2)) {
            triggerRepeat[0]?.cancel(); triggerRepeat[0] = null
        }
        // A game held as its disc or cartridge: up (or A) for the top screen, down for the bottom, B puts it back.
        holding?.let { r ->
            // Still coming down from the top screen: wait for it to land.
            if (dropped != null && dropAnim.isRunning) return true
            if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) when (k.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> sendUp(r)
                KeyEvent.KEYCODE_DPAD_DOWN -> sendDown(r)
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> putBack()
            }
            return true
        }
        // Mid-launch: nothing else.
        if (launchAnim.value > 0f) return true
        if (searching || choosingFor != null || launchError != null || menuFor != null || emulatorFor != null || folderPickFor != null || naming != null) return false
        // B with a search showing clears it (otherwise B is Back as usual).
        if (k.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (k.action == KeyEvent.ACTION_DOWN && (query.isNotBlank() || voiceShelf != null)) { query = ""; voiceShelf = null; bTaken = true; return true }
            if (k.action == KeyEvent.ACTION_UP && bTaken) { bTaken = false; return true }
            return false
        }
        // Letting go of L2 / R2 stops them.
        if (k.action == KeyEvent.ACTION_UP && (k.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || k.keyCode == KeyEvent.KEYCODE_BUTTON_R2)) {
            triggerRepeat[0]?.cancel(); triggerRepeat[0] = null
            return true
        }
        // Letting go of Select before it's held long enough: search by typing, as before.
        if (k.action == KeyEvent.ACTION_UP && k.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT) {
            if (selectHold[0]?.isActive == true) { selectHold[0]?.cancel(); selectHold[0] = null; searching = true }
            return true
        }
        if (k.action != KeyEvent.ACTION_DOWN) return k.keyCode in HANDLED
        val rom = shown.getOrNull(selected)
        when (k.keyCode) {
            // Left and right go along the columns, up and down within one.
            // The D-pad moves to the neighbouring bubble that way.
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                val dx = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
                val dy = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
                val to = if (layout == GamesLayout.BUBBLES) BubbleLayout.neighbor(selected, shown.size, dx, dy)
                else GamesLayout.step(layout, selected, shown.size, dx, dy)
                // (Off the edge stays put: L1 / R1 go between games and apps.) It knocks, once per press.
                if (to != null) select(to) else if (k.repeatCount == 0 && shown.isNotEmpty()) bumpEdge(dx, dy)
            }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (k.repeatCount == 0) {
                when {
                    rom != null -> play(rom)
                    // Nothing to play: A does what the screen offers (clear the search, or link your ROMs).
                    query.isNotBlank() -> query = ""
                    roms.isEmpty() -> onLinkRoms()
                }
            }
            KeyEvent.KEYCODE_BUTTON_X -> if (k.repeatCount == 0) rom?.let {
                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                menuFor = it
            }
            // L2 / R2: the previous or next game in this group (held, they keep going).
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2 -> if (k.repeatCount == 0) {
                val dir = if (k.keyCode == KeyEvent.KEYCODE_BUTTON_R2) 1 else -1
                stepInGroup(dir)
                triggerRepeat[0]?.cancel()
                // Held: keep going, but never for long (in case the letting go is missed).
                triggerRepeat[0] = scope.launch {
                    kotlinx.coroutines.delay(380)
                    repeat(40) { stepNow(dir); kotlinx.coroutines.delay(110) }
                }
            }
            // R3: the next group (letter, system or time), round and round.
            KeyEvent.KEYCODE_BUTTON_THUMBR -> if (shown.isNotEmpty() && k.repeatCount == 0) {
                val keys = groupsOf(shown)
                val here = keys.getOrElse(selected) { keys[0] }
                val i = (selected + 1 until shown.size).firstOrNull { keys[it] != here } ?: 0
                if (i != selected) select(i)
            }
            // L3: the next way of arranging the cloud.
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (k.repeatCount == 0) nextArrange()
            // Select: a tap searches by typing; held, Say it.
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (k.repeatCount == 0) {
                selectHold[0]?.cancel()
                selectHold[0] = scope.launch {
                    kotlinx.coroutines.delay(380)
                    selectHold[0] = null
                    startVoice()
                }
            }
            KeyEvent.KEYCODE_BUTTON_START -> if (k.repeatCount == 0) onOpenLibrary()
            // Y: your avatar (to change it).
            KeyEvent.KEYCODE_BUTTON_Y -> if (k.repeatCount == 0) {
                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                com.nerfherder.walkthor.data.Avatars.editing.value = true
            }
            else -> return false
        }
        return true
    }
    // The top screen hands its presses over here.
    androidx.compose.runtime.SideEffect { if (active) Frontend.keyHandler = ::onKey }
    val activeNow by androidx.compose.runtime.rememberUpdatedState(active)
    DisposableEffect(Unit) { onDispose { if (activeNow) Frontend.keyHandler = null } }

    // Only a press of the search button since this screen came up (coming back to Games isn't one).
    var searchesSeen by remember { mutableStateOf(searchRequests) }
    LaunchedEffect(searchRequests) {
        if (searchRequests > searchesSeen) { searchesSeen = searchRequests; searching = true }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(searching, active) { if (!searching && active) runCatching { focus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .then(if (CloudSwap.inWorld.value) Modifier else Modifier.background(BookColors.Ink))
            .behindGlass()
            .focusRequester(focus)
            .onPreviewKeyEvent { e -> onKey(e.nativeKeyEvent) }
            .focusable(),
    ) {
        // The finish on your games (see Finish), in the colour of the one you're on.
        val finish = rememberFinish(gameColor())
        androidx.compose.runtime.CompositionLocalProvider(LocalFinish provides finish) {
        // Searching: WalkThor's own keyboard along the bottom, the cloud still in view above it.
        // (Fading and rising in, and back out, rather than popping.)
        androidx.compose.animation.AnimatedVisibility(
            visible = searching,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(260)) { it / 5 },
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)) +
                androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(200)) { it / 5 },
        ) {
            MiniKeyboard(
                onType = { t -> query += t; selectedId = null },
                onBack = { if (query.isNotEmpty()) { query = query.dropLast(1); selectedId = null } },
                onDone = { searching = false },
                modifier = Modifier.height(212.dp),
            )
        }
        Column(Modifier.fillMaxSize().padding(bottom = if (searching) 212.dp else 0.dp)) {
            // ---- search (from the search button on the tabs, or Select) ----
            androidx.compose.animation.AnimatedVisibility(
                visible = searching || query.isNotBlank() || voiceShelf != null,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(220)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(200)),
            ) { Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (searching) {
                    // What you've typed (on WalkThor's own keyboard, below).
                    Row(
                        Modifier.weight(1f).border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (query.isEmpty()) "Search ${shelf.label.lowercase()}" else query + "▏",
                            color = if (query.isEmpty()) BookColors.TextMuted else BookColors.Text, fontSize = 13.sp, maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Pill("Done") { searching = false }
                } else {
                    Text(
                        if (query.isNotBlank()) "${shown.size} games matching" else "${shown.size} games",
                        color = Color(0xFF7D766D), fontSize = 14.sp,
                    )
                    Spacer(Modifier.width(8.dp))
                    voiceShelf?.let { sh -> Pill("${sh.label} ×") { voiceShelf = null }; Spacer(Modifier.width(6.dp)) }
                    if (query.isNotBlank()) Pill("“${query.trim()}” ×") { query = "" }
                    Spacer(Modifier.weight(1f))
                }
            } }
            Column(Modifier.weight(1f).fillMaxWidth()) {
                if (shown.isEmpty()) {
                    Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            inFolder != null && query.isBlank() -> "“${inFolder.name}” is empty. Press X on a game and choose Add to a folder. B goes back."
                            query.isNotBlank() -> "No games match “${query.trim()}”."
                            roms.isEmpty() -> "Link your ROMs folder (one folder per system) to see your games here."
                            shelf == Shelf.Favorites -> "No favorites yet. Press X on a game to add it."
                            shelf == Shelf.Recent -> "Games you start here show up here."
                            else -> "No games here."
                        },
                        color = BookColors.TextMuted, fontSize = 13.sp,
                        modifier = Modifier.padding(18.dp),
                    )
                    if (roms.isEmpty()) Box(Modifier.padding(start = 16.dp)) { Pill("Link ROMs folder…") { onLinkRoms() } }
                    }
                } else {
                    // Your games as a cloud of round bubbles: the chosen one big in the middle.
                    // Opening or closing a folder: its games spread out from the stack (a quick grow and fade in).
                    val spread = remember { androidx.compose.animation.core.Animatable(1f) }
                    val firstOpen = remember { booleanArrayOf(true) }
                    LaunchedEffect(openFolder) {
                        if (firstOpen[0]) { firstOpen[0] = false; return@LaunchedEffect }
                        spread.snapTo(0f)
                        spread.animateTo(1f, androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    }
                    Box(
                        Modifier.weight(1f).fillMaxWidth().pinchToResize(layout, context).graphicsLayer {
                            val v = spread.value
                            alpha = 0.25f + 0.75f * v
                            val sc = (if (openFolder != null) 0.9f else 1.06f) + (1f - (if (openFolder != null) 0.9f else 1.06f)) * v
                            scaleX = sc; scaleY = sc
                        },
                    ) {
                        val ring = frontAccent()
                        val here = shown.getOrNull(selected)
                        val launchRom = shown.getOrNull(selected)
                        val launchMedia = launchRom?.let { mediaFor(it.look) }
                        val launchCover = remember(launchRom?.id, artVersion) { launchRom?.let { art.picture(it, GameArt.Kind.COVER) } }
                        val launchReal = remember(launchRom?.id, artVersion) { launchRom?.let { art.picture(it, GameArt.Kind.MEDIA) } }
                        val launchPiece: (@Composable (Float) -> Unit)? =
                            if (launchRom != null && launchMedia != null) { { t -> LaunchPiece(launchMedia, launchCover, launchRom.title, launchReal, t, launchRom.look) } } else null
                        // After resting on a game for a second, its name and system fade in under it.
                        var plateOn by remember { mutableStateOf(false) }
                        LaunchedEffect(selected, shown.getOrNull(selected)?.id) { plateOn = false; kotlinx.coroutines.delay(1_000); plateOn = true }
                        val plateAlpha by androidx.compose.animation.core.animateFloatAsState(if (plateOn) 1f else 0f, androidx.compose.animation.core.tween(if (plateOn) 320 else 120), label = "plate")
                        val plateRom = shown.getOrNull(selected)
                        // The end of a row: the games give a little that way and spring back.
                        Box(Modifier.fillMaxSize().graphicsLayer { translationX = bump.value.x; translationY = bump.value.y }) {
                        if (layout != GamesLayout.BUBBLES) GameLayout(
                            layout = layout,
                            count = shown.size,
                            selected = selected,
                            facts = GameFacts(
                                title = { i -> shown.getOrNull(i)?.title.orEmpty() },
                                system = { i -> shown.getOrNull(i)?.let { labelOf(it) }.orEmpty() },
                                played = { i ->
                                    shown.getOrNull(i)?.let { r ->
                                        folderOf(r)?.let { f -> GamePlays.timeText(gamesIn(f).sumOf { GamePlays.playTime(context, it) }) }
                                            ?: GamePlays.timeText(GamePlays.playTime(context, r))
                                    }
                                },
                                color = { i -> shown.getOrNull(i)?.let { colorOf(it) } },
                                stack = { i -> shown.getOrNull(i)?.let { com.nerfherder.walkthor.data.GameFolders.isFolder(it) } == true },
                            ),
                            onSelect = { if (holding == null && launchAnim.value == 0f) select(it) },
                            onActivate = { shown.getOrNull(it)?.let(::play) },
                            onLongPress = { i -> shown.getOrNull(i)?.let { menuFor = it } },
                            ring = ring,
                            launching = launchAnim.value.takeIf { it > 0f && dropped == null },
                            liftDown = launchDown,
                            launchPiece = launchPiece,
                        ) { i ->
                            val rom = shown[i]
                            // On the Shelf: its box (tall, like the shelf's covers), or its icon.
                            val box = layout == GamesLayout.SHELF
                            folderOf(rom)?.let { f -> FolderFace(gamesIn(f), Color(f.color), round = false, art = art, artVersion = artVersion, badgeTop = layout == GamesLayout.WHEEL, box = box); return@GameLayout }
                            val picture = remember(rom.id, artVersion, box) { (if (box) art.picture(rom, GameArt.Kind.BOX) else null) ?: art.picture(rom, GameArt.Kind.COVER) }
                            if (picture != null) {
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).allowRgb565(false).crossfade(180).build(),
                                    contentDescription = rom.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().background(BookColors.SurfaceHigh),
                                )
                            } else {
                                BubbleStandIn(rom.title, SystemColors.color(rom.look))
                            }
                        } else { val bubblePx = with(androidx.compose.ui.platform.LocalDensity.current) { (72.dp * bubbleScale * 1.7f).roundToPx() }; BubbleCloud(
                            step = 84.dp * bubbleScale,
                            baseSize = 72.dp * bubbleScale,
                            // (Its name is on the floor line along the bottom.)
                            plate = null,
                            count = shown.size,
                            selected = selected,
                            onSelect = { if (holding == null && launchAnim.value == 0f) select(it) },
                            onActivate = { shown.getOrNull(it)?.let(::play) },
                            onLongPress = { i -> shown.getOrNull(i)?.let { menuFor = it } },
                            ring = ring,
                            launching = launchAnim.value.takeIf { it > 0f && dropped == null },
                            // The chosen game's disc, cartridge or card lifts off for the top screen.
                            liftOff = true,
                            liftDown = launchDown,
                            launchPiece = launchPiece,
                            // Each game's system, as a coloured ring with its name.
                            ringColor = { i -> shown.getOrNull(i)?.let { colorOf(it) } },
                            ringLabel = { i -> shown.getOrNull(i)?.let { labelOf(it) } },
                        ) { i ->
                            val rom = shown[i]
                            folderOf(rom)?.let { f -> FolderFace(gamesIn(f), Color(f.color), round = true, art = art, artVersion = artVersion); return@BubbleCloud }
                            val picture = remember(rom.id, artVersion) { art.picture(rom, GameArt.Kind.COVER) }
                            if (picture != null) {
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).allowRgb565(false)
                                        // (As large as the one you're on is shown: it used to be blown up from the small size.)
                                        .size(bubblePx).scale(coil.size.Scale.FILL).crossfade(180).build(),
                                    contentDescription = rom.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().background(BookColors.SurfaceHigh),
                                )
                            } else {
                                BubbleStandIn(rom.title, SystemColors.color(rom.look))
                            }
                        } }
                        }
                        // Everything else, in one quiet line along the top (not while moving between islands).
                        // In a folder: its name along the top, in its colour, and how to get back out.
                        if (inFolder != null && !searching && holding == null && launchAnim.value == 0f) Row(
                            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("FOLDER", style = SystemNameStyle.copy(color = Color(inFolder.color)))
                            Spacer(Modifier.width(10.dp))
                            Text(inFolder.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Spacer(Modifier.weight(1f))
                            // (With Game art, the top screen says so.)
                            Text(
                                if (quietLook()) "Close" else "B closes", color = Color(0xFF8A847A), fontSize = 13.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { closeFolder() }.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        else if (!searching && query.isBlank() && !CloudSwap.moving.value && holding == null && launchAnim.value == 0f) QuietLine(
                            onApps = false,
                            onSwitch = onOpenApps,
                            onSettings = onOpenLibrary,
                            onSearch = { searching = true },
                            onSayIt = { startVoice() },
                            arrange = arrange.label,
                            onArrange = { nextArrange() },
                            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 6.dp),
                        )
                        // The floor line: the one you're on, along the bottom (every layout).
                        if (!searching && query.isBlank() && !CloudSwap.moving.value && holding == null && launchAnim.value == 0f) {
                            shown.getOrNull(selected)?.let { r ->
                                val played = folderOf(r)?.let { f -> GamePlays.timeText(gamesIn(f).sumOf { GamePlays.playTime(context, it) }) }
                                    ?: GamePlays.timeText(GamePlays.playTime(context, r))
                                FloorLine(
                                    r.title, labelOf(r),
                                    listOfNotNull(played, "${selected + 1} / ${shown.size}").joinToString(" · "),
                                    Modifier.align(Alignment.BottomCenter),
                                )
                            }
                        }
                        // The ring round the one you're on, gliding from game to game.
                        SelectionRing(
                            "games", layout,
                            // (Game art: the ring takes the game's colour too.)
                            ring = if (quietLook()) shown.getOrNull(selected)?.let { on ->
                                val spotNow by Frontend.spotlight.collectAsState()
                                val at = spotNow?.takeIf { it.rom.id == on.id }
                                rememberArtColor(at?.hero ?: at?.cover, colorOf(on))
                            } ?: frontAccent() else frontAccent(),
                            visible = holding == null && dropped == null && launchAnim.value == 0f && !CloudSwap.moving.value,
                        )
                        dropped?.let { dr ->
                            val m = mediaFor(dr.look)
                            if (m != null) DroppedPiece(
                                dr, m,
                                cover = remember(dr.id, artVersion) { art.picture(dr, GameArt.Kind.COVER) },
                                picture = remember(dr.id, artVersion) { art.picture(dr, GameArt.Kind.MEDIA) },
                                drop = { dropAnim.value }, launch = { launchAnim.value }, down = launchDown,
                                // Flicked: up to the top screen, or down to start here.
                                canFlick = { holding != null && !dropAnim.isRunning },
                                onFlick = { up -> holding?.let { if (up) sendUp(it) else sendDown(it) } },
                            )
                        }
                        SizeNote(Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
                        // A game held as its disc or cartridge: where each way goes (tap one too).
                        if (holding != null) {
                            val accent = if (quietLook()) gameColor() else frontAccent()
                            Text(
                                "▲  Top screen", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp).clip(RoundedCornerShape(50))
                                    .clickable { holding?.let { sendUp(it) } }.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                            Text(
                                "Bottom screen  ▼", color = accent.copy(alpha = 0.75f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).clip(RoundedCornerShape(50))
                                    .clickable { holding?.let { sendDown(it) } }.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                            Text(
                                "B puts it back", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                            )
                        }
                    }
                }
            }
        }
        }
        // Your avatar's editor (Y, or tapping it on the header), from here while you're on Games.
        if (active) AvatarEditorHost()
        // Say it: over everything while you're holding Select (and after, to pick).
        androidx.compose.animation.AnimatedVisibility(
            visible = voiceOpen,
            modifier = Modifier.matchParentSize(),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)),
        ) {
            Box(Modifier.fillMaxSize()) {
                VoiceOverlay(
                    matches = { voiceMatches() },
                    pick = voicePick,
                    onClose = { closeVoice() },
                )
            }
        }
    }

    // What the buttons do here, for the top screen, when it isn't the usual.
    if (active) TopHintsWhile(when {
        voiceOpen -> listOf(HintKey("B", "Close"))
        searching -> listOf(HintKey("B", "Close"), HintKey("A", "Choose"))
        inFolder != null -> listOf(HintKey("B", "Close folder"), HintKey("Y", "Avatar"), HintKey("X", "Options"), HintKey("A", "Play"))
        else -> null
    })
    // The game's own page: what you can do with it (fading in and out, not popping).
    var menuShown by remember { mutableStateOf<Rom?>(null) }
    if (menuFor != null) menuShown = menuFor
    androidx.compose.animation.AnimatedVisibility(
        visible = menuFor != null,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240)) +
            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(240), initialScale = 0.97f),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)),
    ) { menuShown?.let menu@{ rom ->
        // A folder's own page: open it, rename it, change its colour, or let it go.
        folderOf(rom)?.let { f ->
            val inside = gamesIn(f)
            val first = inside.firstOrNull()
            GameMenuPage(
                title = f.name,
                systemName = "Folder · " + (if (inside.size == 1) "1 game" else "${inside.size} games"),
                systemColor = Color(f.color),
                cover = remember(first?.id, artVersion) { first?.let { art.picture(it, GameArt.Kind.COVER) } },
                hero = remember(first?.id, artVersion) { first?.let { art.picture(it, GameArt.Kind.HERO) } },
                items = listOf(
                    GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Open") { menuFor = null; openIt(f) },
                    GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Rename", f.name) { menuFor = null; naming = NameJob(f.id, null, f.name) },
                    GameMenuItem(androidx.compose.material.icons.Icons.Filled.Refresh, "Colour", com.nerfherder.walkthor.data.GameFolders.colorName(f.color)) { com.nerfherder.walkthor.data.GameFolders.nextColor(context, f.id) },
                    GameMenuItem(androidx.compose.material.icons.Icons.Filled.Delete, "Delete this folder", "Its games stay in your library") {
                        menuFor = null
                        com.nerfherder.walkthor.data.GameFolders.delete(context, f.id)
                        com.nerfherder.walkthor.ScreenMessage.toast(context, "Folder deleted. Its games are still here.", Toast.LENGTH_SHORT).show()
                    },
                ),
                onClose = { menuFor = null },
            )
            return@menu
        }
        val shortcut = rom.system == com.nerfherder.walkthor.data.PinnedShortcuts.SYSTEM
        val emulatorNow = remember(rom.id) { if (shortcut) null else com.nerfherder.walkthor.data.GameLaunch.emulatorName(context, rom) }
        val cover = remember(rom.id, artVersion) { art.picture(rom, GameArt.Kind.COVER) }
        val hero = remember(rom.id, artVersion) { art.picture(rom, GameArt.Kind.HERO) }
        fun pick(kind: GameArt.Kind) { menuFor = null; picking = rom to kind; runCatching { pickPicture.launch("image/*") } }
        // Its pictures, on a list of their own.
        var onPictures by remember(rom.id) { mutableStateOf(false) }
        val pictures = buildList {
            // Each of its pictures, with a preview: A chooses one of your own, X goes back to the usual one.
            val media = mediaFor(rom.look)
            val logo = remember(rom.id, artVersion) { art.picture(rom, GameArt.Kind.LOGO) }
            val real = remember(rom.id, artVersion) { art.picture(rom, GameArt.Kind.MEDIA) }
            fun artRow(kind: GameArt.Kind, label: String, pic: android.net.Uri?, fit: Boolean, standIn: String?, thumb: (@Composable () -> Unit)? = null, removable: Boolean = true) {
                val mine = art.hasCustom(rom, kind)
                // Any picture that isn't yours (downloaded, or from your art folder) can be removed, and that undone.
                val removed = removable && !mine && art.isHidden(rom, kind)
                // (Not a shortcut's own icon standing in: there's nothing to remove.)
                val canRemove = removable && !mine && !removed && pic != null && "/shortcuts/" !in pic.toString()
                val preview: (@Composable () -> Unit)? = thumb ?: if (pic == null) null else ({
                    coil.compose.AsyncImage(
                        model = coil.request.ImageRequest.Builder(context).data(pic).build(), contentDescription = null,
                        contentScale = if (fit) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().padding(if (fit) 4.dp else 0.dp),
                    )
                })
                add(GameMenuItem(
                    androidx.compose.material.icons.Icons.Filled.Edit, label,
                    detail = when { mine -> "Your own"; removed -> "Removed: $standIn"; pic == null -> standIn; else -> null },
                    thumb = preview,
                    onX = when {
                        mine -> ({ art.clearCustom(rom, kind) })
                        canRemove -> ({ art.hide(rom, kind) })
                        removed -> ({ art.unhide(rom, kind) })
                        else -> null
                    },
                    xLabel = when { canRemove -> "removes it"; removed -> "undoes the removal"; else -> null },
                ) { pick(kind) })
            }
            artRow(GameArt.Kind.COVER, "Icon", cover, fit = false, standIn = "None yet")
            val box = remember(rom.id, artVersion) { art.picture(rom, GameArt.Kind.BOX) }
            artRow(GameArt.Kind.BOX, "Box", box, fit = true, standIn = "None yet")
            artRow(GameArt.Kind.HERO, "Hero picture", hero, fit = false, standIn = "None yet")
            artRow(GameArt.Kind.LOGO, "Logo", logo, fit = true, standIn = "None yet")
            if (media != null) artRow(
                GameArt.Kind.MEDIA,
                when (media) { Media.DISC -> "Disc"; Media.CART -> "Cartridge"; Media.CARD -> "Game card" },
                real, fit = true, standIn = "Made from the icon",
                // No picture of it: the one made from its icon, as it's shown.
                thumb = if (real != null) null else ({
                    when (media) {
                        Media.DISC -> GameDisc(cover, rom.title, 36.dp, 0f)
                        else -> GameCart(cover, rom.title, if (media == Media.CARD) 28.dp else 38.dp, media == Media.CARD, system = rom.look)
                    }
                }),
            )
            if (art.hasCustom(rom)) add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Refresh, "Go back to its usual pictures") { menuFor = null; art.clearCustom(rom) })
        }
        val items = buildList {
            // Start it: on the screen you usually use, or the other one.
            val below = GamesWhere.choice.value == GamesWhere.BOTTOM
            fun startOn(bottom: Boolean) { menuFor = null; if (launchAnim.isRunning || launchAnim.value > 0f || holding != null) return; if (bottom) sendDown(rom) else sendUp(rom) }
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Play", if (below) "bottom screen" else "top screen") { startOn(below) })
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, if (below) "Play on the top screen" else "Play on the bottom screen") { startOn(!below) })
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Info, "Guide", guideFor[rom.id]?.title ?: "none") { menuFor = null; choosingFor = rom })
            val liked = remember(rom.id, plays) { GamePlays.isFavorite(context, rom) }
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Star, "Favorite", if (liked) "yes" else "no") { favorite(rom) })
            // Folders: into one (or a new one), or out of the one you're in.
            val its = folders.filter { rom.id in it.games }
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Add, "Folder", its.joinToString(", ") { it.name }.ifBlank { "none" }) { menuFor = null; folderPickFor = rom })
            inFolder?.let { f ->
                add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Close, "Take out of “${f.name}”") {
                    menuFor = null
                    com.nerfherder.walkthor.data.GameFolders.remove(context, f.id, rom.id)
                })
            }
            if (!shortcut) add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Start it in", emulatorNow) { menuFor = null; emulatorFor = rom })
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Pictures and logo") { onPictures = true })
            if (shortcut) add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Delete, "Remove this shortcut") {
                menuFor = null
                com.nerfherder.walkthor.data.PinnedShortcuts.remove(context, rom.file)
            })
            add(GameMenuItem(androidx.compose.material.icons.Icons.Filled.Close, "Hide this game") {
                menuFor = null
                GamePlays.setHidden(context, rom, true)
                com.nerfherder.walkthor.ScreenMessage.toast(context, "Hidden. Show it again on the Library tab.", Toast.LENGTH_LONG).show()
            })
        }
        GameMenuPage(
            title = rom.title,
            systemName = RomLibrary.system(rom.look)?.name,
            systemColor = SystemColors.color(rom.look),
            facts = com.nerfherder.walkthor.data.GameInfo.get(context, rom.id)?.let { i ->
                listOfNotNull(i.year, i.genre, i.players?.let { p -> if (p == "1") "1 player" else "$p players" }, i.developer)
            }.orEmpty(),
            cover = cover, hero = hero, items = if (onPictures) pictures else items,
            list = if (onPictures) "pictures" else "",
            onClose = { if (onPictures) onPictures = false else menuFor = null },
        )
    } }
    // Which folders a game is in: tap one to put it in (or take it out), or make a new one.
    folderPickFor?.let { rom ->
        androidx.compose.material3.AlertDialog(
            containerColor = glassDialog(androidx.compose.material3.AlertDialogDefaults.containerColor),
            onDismissRequest = { folderPickFor = null },
            confirmButton = { FocusTextButton(onClick = { folderPickFor = null }) { Text("Done") } },
            title = { Text("Add ${rom.title} to") },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    FocusTextButton(onClick = {
                        folderPickFor = null
                        naming = NameJob(null, rom.id, com.nerfherder.walkthor.data.GameFolders.suggestName(listOf(rom.title)))
                    }) { Text("+  New folder…") }
                    folders.forEach { f ->
                        val inIt = rom.id in f.games
                        FocusTextButton(onClick = {
                            if (inIt) com.nerfherder.walkthor.data.GameFolders.remove(context, f.id, rom.id) else com.nerfherder.walkthor.data.GameFolders.add(context, f.id, rom.id)
                        }) {
                            Box(Modifier.size(12.dp).background(Color(f.color), androidx.compose.foundation.shape.CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Text((if (inIt) "✓ " else "") + f.name)
                        }
                    }
                }
            },
        )
    }
    // Naming a folder, on WalkThor's keyboard (a name is suggested from the game's title).
    naming?.let { job ->
        var text by remember(job) { mutableStateOf(job.text) }
        androidx.activity.compose.BackHandler { naming = null }
        fun done() {
            naming = null
            if (job.folderId != null) com.nerfherder.walkthor.data.GameFolders.rename(context, job.folderId, text)
            else {
                val f = com.nerfherder.walkthor.data.GameFolders.create(context, text, listOfNotNull(job.romId))
                com.nerfherder.walkthor.data.Haptics.play(context, com.nerfherder.walkthor.data.Haptics.Kind.LAND_DISC)
                // Land on the new folder (folders come first).
                if (openFolder == null) selectedId = "${com.nerfherder.walkthor.data.GameFolders.SYSTEM}/${f.id}"
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f)).clickable(enabled = false) {}) {
            MapLines(top = false, MapSilver, strength = 0.35f)
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 70.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (job.folderId != null) "RENAME THIS FOLDER" else "NAME THIS FOLDER", style = SystemNameStyle)
                Text(
                    text.ifEmpty { " " } + "▏", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, modifier = Modifier.padding(top = 10.dp),
                )
                if (job.folderId == null) Text(
                    "Suggested from the title. Change it, then Done.",
                    color = Color(0xFF8A847A), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
                )
            }
            MiniKeyboard(
                onType = { t -> if (text.length < 32) text += t },
                onBack = { text = text.dropLast(1) },
                onDone = { done() },
                modifier = Modifier.align(Alignment.BottomCenter).height(212.dp),
            )
        }
    }
    emulatorFor?.let { rom ->
        val options = remember(rom.id) { com.nerfherder.walkthor.data.GameLaunch.choices(context, rom.system) }
        val mine = remember(rom.id) { com.nerfherder.walkthor.data.GameLaunch.preferredFor(context, rom) }
        val systemName = RomLibrary.system(rom.system)?.name ?: "this system’s"
        androidx.compose.material3.AlertDialog(
            containerColor = glassDialog(androidx.compose.material3.AlertDialogDefaults.containerColor),
            onDismissRequest = { emulatorFor = null },
            confirmButton = { FocusTextButton(onClick = { emulatorFor = null }) { Text("Cancel") } },
            title = { Text("Start ${rom.title} in") },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    if (options.isEmpty()) Text("No emulator for it is installed.", fontSize = 13.sp)
                    FocusTextButton(onClick = {
                        com.nerfherder.walkthor.data.GameLaunch.setPreferredFor(context, rom, null); emulatorFor = null
                    }) { Text((if (mine == null) "✓ " else "") + "The same as other $systemName games") }
                    options.forEach { o ->
                        FocusTextButton(onClick = {
                            com.nerfherder.walkthor.data.GameLaunch.setPreferredFor(context, rom, o.id); emulatorFor = null
                        }) { Text((if (mine == o.id) "✓ " else "") + o.label) }
                    }
                }
            },
        )
    }
    launchError?.let { text ->
        androidx.compose.material3.AlertDialog(
            containerColor = glassDialog(androidx.compose.material3.AlertDialogDefaults.containerColor),
            onDismissRequest = { launchError = null },
            confirmButton = { FocusTextButton(onClick = { launchError = null }) { Text("OK") } },
            title = { Text("Couldn’t start the game") },
            text = { Text(text, fontSize = 13.sp) },
        )
    }
    choosingFor?.let { rom ->
        GuideChooserDialog(
            title = rom.title,
            books = books,
            coverFile = coverFile,
            onPick = { b -> choosingFor = null; GameGuides.remember(context, rom.asGame(), b.id); onOpenGuide(b) },
            onAddFile = { choosingFor = null; onAddGuideFor(rom.asGame()) },
            onDismiss = { choosingFor = null },
        )
    }
}

private val HANDLED = setOf(
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_Y,
    KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_SELECT,
    KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
)

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = BookColors.TextMuted, fontSize = 12.sp, maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF1D1B20))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/**
 * The top screen with no game running: the game chosen on the bottom screen, big. Its picture
 * fills the screen behind its system, when you last played, its title, description, play time
 * and guide, with the buttons that act on it.
 */
@Composable
fun TopSpotlight(spot: Spotlight?) = Box(Modifier.fillMaxSize()) {
    val tilt = rememberTilt()
    val quiet = quietLook()
    val finish = rememberFinish(gameColor())
    androidx.compose.runtime.CompositionLocalProvider(LocalFinish provides finish, LocalTilt provides tilt) {
    val moves = quiet && topMoves()
    val busy = Frontend.launching.collectAsState().value != null || Frontend.dropping.collectAsState().value != null
    // Moving from game to game: with Game art's look the new one comes on over the old (its logo
    // first: see Entrance), otherwise the top screen fades across, quickly.
    val change = androidx.compose.animation.core.updateTransition(spot, label = "spotlight")
    change.AnimatedContent(
        // The new game fades in over the old one (which stays until it's covered), so the
        // screen never dips to black between them.
        transitionSpec = {
            val ms = nextFade(moves && initialState != null && targetState != null && targetState?.folder == null)
            (
                androidx.compose.animation.fadeIn(
                    androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(1, delayMillis = ms))
            ).apply { targetContentZIndex = 1f }
        },
        contentKey = { it?.rom?.id },
    ) { s ->
        if (s?.folder != null) FolderSlides(s, tilt)
        else {
            // (Not for the first one there, nor coming back from somewhere else.)
            val from = change.segment.initialState
            val comesOn = remember { moves && from != null && s != null && from.rom.id != s.rom.id }
            val entrance = rememberEntrance(comesOn, skip = busy)
            androidx.compose.runtime.CompositionLocalProvider(LocalEntrance provides entrance.takeIf { moves }) { TopSpotlightBody(s, tilt) }
        }
    }
    // Launching: a band of light sweeps across, then the screen fades to black for the game.
    val launching by Frontend.launching.collectAsState()
    // Where you are, outside the fade between games, so it rolls from one number to the next.
    if (spot != null && launching == null && !quiet) PlaceNumber(spot.position, spot.total)
    if (quiet) {
        // The game's art lit up as it starts.
        LightsUp(spot?.let { it.hero ?: it.cover }, top = true)
        // What the buttons do, along the bottom (not while a game's on its way in, or down to the other screen).
        val dropping by Frontend.dropping.collectAsState()
        if (spot != null && launching == null && dropping == null) {
            val arrange by Frontend.arrange.collectAsState()
            val color = rememberArtColor(spot.hero ?: spot.cover, spot.folder?.let { Color(it.color) } ?: SystemColors.color(spot.rom.look))
            androidx.compose.runtime.CompositionLocalProvider(LocalAccent provides color) {
                TopHintLine(listOf(
                    HintKey(listOf("L1", "R1"), "Apps"), HintKey("SELECT", "Search", "hold to talk"), HintKey("L3", arrange.label),
                    HintKey("START", "Settings"), HintKey("Y", "Avatar"), HintKey("X", "Options"), HintKey("A", if (spot.folder != null) "Open" else "Play"),
                ), Modifier.topHints())
            }
        }
    }
    // Your avatar beside the clock (outside the fade between games, so it can glance as you move,
    // and smiles as a game starts).
    val topContext = LocalContext.current
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Avatars.load(topContext) }
    val me by com.nerfherder.walkthor.data.Avatars.current.collectAsState()
    val meShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
    if (spot != null && spot.folder == null && meShown) LiveAvatar(
        me, TOP_AVATAR, Modifier.align(Alignment.TopStart).padding(start = 55.dp, top = 24.dp),
        ring = true, rest = 0.3f, place = spot.position, cheer = launching != null,
    )
    // A game with a disc, cartridge or card: that goes in.
    val media = spot?.let { mediaFor(it.rom.look) }
    if (launching != null && spot != null) {
        // It lifted off the bottom screen: it lands here, then the screen goes dark for the game.
        MediaArrive(media, spot.cover, spot.rom.title, launching!!, spot.media, spot.rom.look, lit = quiet && (spot.hero ?: spot.cover) != null)
    } else launching?.let { t ->
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = t)) }
    }
    }
}

@Composable
private fun TopSpotlightBody(spot: Spotlight?, tilt: Tilt, inFolder: Boolean = false) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Frontend.loadTopMotion(context) }
    val motionOn by Frontend.topMotion.collectAsState()
    // Android's “Remove animations” turns it off too.
    val systemAnims = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val moving = motionOn && systemAnims && spot != null
    // Nothing moves on its own any more (no settling in, drifting or floating): only tilting
    // the Thor moves things, so nothing redraws while it's held still. The clock's left at the
    // end of the old entrances, so everything simply shows.
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(99f) }
    val drift = if (moving) 1f else 0f
    // Resting on a game for a moment brings up its case and description.
    val media = spot?.let { mediaFor(it.rom.look) }
    val rest = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(900)
        rest.animateTo(1f, androidx.compose.animation.core.tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    // Every game, description or not: its logo (or name), details and play time at least.
    val detailed = spot != null
    val quiet = quietLook()
    // (Game art: its disc or cartridge is simply there, coming in with the rest as you move to it.)
    val r = if (!detailed) 0f else if (quiet) 1f else rest.value
    val turning = LocalTurn.current != null
    Box(Modifier.fillMaxSize().background(if (turning) Color.Transparent else if (quiet) Color.Black else Color(0xFF0C0B0E))) {
        if (spot == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("WalkThor", color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraLight, fontSize = 52.sp, letterSpacing = (-1).sp)
                Text(
                    "YOUR GAMES ARE ON THE BOTTOM SCREEN",
                    color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, modifier = Modifier.padding(top = 10.dp),
                )
            }
            return@Box
        }
        val picture = spot.hero ?: spot.cover
        Box(Modifier.fillMaxSize().topArt()) {
        // (Dimmer while its logo's in the middle on its own, up to full as you settle on it.)
        val entrance = LocalEntrance.current
        if (picture != null && quiet) SharpArt(picture, tilt.takeIf { moving }, tint = backdropTint(rememberArtColor(picture, SystemColors.color(spot.rom.look)))) { 0.4f + 0.6f * (entrance?.shade() ?: 1f) }
        else if (picture != null) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(picture).crossfade(320).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { heroMotion(this, clock.floatValue, drift, tilt) },
            )
        } else {
            PlaceholderArt(spot.rom.title, Modifier.fillMaxSize().graphicsLayer { heroMotion(this, clock.floatValue, drift, tilt); if (quiet) alpha = 0.5f }, showTitle = false, big = true)
        }
        // The picture on the left, falling away to black on the right, where the game is written.
        Box(
            Modifier.fillMaxSize().topShade().background(
                // (Game art: the picture's clear on the left, and all the way to black as the words begin.)
                if (quiet && picture != null) Brush.horizontalGradient(0.33f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.52f), 0.55f to Color.Black.copy(alpha = 0.95f), 0.60f to Color.Black)
                else if (quiet) Brush.horizontalGradient(0.24f to Color.Transparent, 0.42f to Color.Black.copy(alpha = 0.62f), 0.56f to Color.Black)
                else Brush.horizontalGradient(0.34f to Color.Transparent, 0.6f to Color(0xE608080A), 0.72f to Color(0xFA08080A), 1f to Color(0xFF08080A)),
            ),
        )
        Box(Modifier.fillMaxSize().background(if (quiet && picture != null) Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.27f to Color.Transparent, 0.66f to Color.Transparent, 0.96f to Color.Black.copy(alpha = 0.94f)) else if (quiet) Brush.verticalGradient(0.45f to Color.Transparent, 0.98f to Color.Black) else Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0x9908080A))))
        // Settings' map lines, here too (fainter over the picture than on plain black).
        if (quiet) MapLines(top = true, MapSilver, strength = if (picture != null) 0.45f else MAP_LINES)
        }
        val logo = spot.logo
        // The game's logo, in the middle of its picture (giving way to its disc or cartridge).
        // (Not with Game art: there it's the game's title, on the right.)
        if (logo != null && !quiet) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(logo).crossfade(180).build(),
                contentDescription = spot.rom.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 40.dp).fillMaxWidth(0.42f).fillMaxHeight(0.36f)
                    .graphicsLayer { logoMotion(this, clock.floatValue, drift, tilt); alpha *= 1f - (if (media != null) r else 0f) },
            )
        }
        // (A folder's name takes the clock's place.)
        // (Moved along for your avatar, when it's showing.)
        val avatarRoom by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
        if (!inFolder) ClockLine(Modifier.align(Alignment.TopStart).padding(start = if (avatarRoom) 55.dp + TOP_AVATAR + 16.dp else 55.dp, top = if (avatarRoom) TOP_CLOCK else 40.dp))
        // Each screen's brightness, top right (as the time and battery are top left).
        if (!inFolder && !quiet) BrightnessLine(Modifier.align(Alignment.TopEnd).padding(end = 55.dp, top = 40.dp))
        if (r > 0f) RestedDetails(spot, media, r, dim = !quiet) { clock.floatValue }
        if (quiet) {
            val changed by GamePlays.changed.collectAsState()
            val sessions = remember(spot.rom.id, changed) { GamePlays.sessions(context, spot.rom.id) }
            QuietColumn(spot.system, spot.rom.title, spot.rom.id, spot.description, playedLine(spot.playTime, sessions.lastOrNull()), Color.White, logo = spot.logo,
                facts = if (spot.description == null && spot.folder == null) factsFor(spot, sessions, named = spot.logo == null) else null)
        } else {
            ColumnRule()
            GameColumn(spot, r, Modifier.align(Alignment.TopEnd))
        }
        // (With Game art, they're on the line along the bottom: see TopHints.)
        if (!quiet) Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 55.dp, bottom = 46.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // (On a folder, A opens it.)
            Hint("A", if (inFolder) "Open" else "Play")
            Hint("X", "Options")
        }
    }
}

/**
 * The game, on the right of the top screen: its system in small capitals in your accent, its name
 * thin with its last word bold, its description, then how long you've played it and when you last did. After
 * resting on it ([r]), what else WalkThor knows and your recent sessions. Its year, genre, players
 * and developer in small boxes at the end.
 */
@Composable
private fun GameColumn(spot: Spotlight, r: Float, modifier: Modifier = Modifier) {
    val accent = frontAccent()
    Column(
        modifier
            // Below the time and brightness, above A Play · X Options.
            .padding(top = 96.dp, end = 55.dp, bottom = 88.dp)
            .fillMaxWidth(0.36f),
    ) {
        val info = spot.info
        // (The year's in the boxes below.)
        val eyebrow = spot.system.uppercase()
        Text(eyebrow, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val long = spot.rom.title.length > 18
        Text(
            thinBold(spot.rom.title, rememberBoldLanding(spot.rom.id)),
            color = Color.White, letterSpacing = (-1.2).sp,
            fontSize = if (long) 36.sp else 46.sp, lineHeight = if (long) 39.sp else 49.sp,
            maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp),
        )
        // (When room's short, the description gives way first: it scrolls.)
        // (With no description, once what WalkThor knows is there instead, that says enough.)
        val description = spot.description ?: "No description available.".takeIf { r <= 0f || spot.details == null }
        if (description != null) ScrollingDescription(description, Modifier.weight(1f, fill = false).padding(top = 16.dp).fillMaxWidth(), start = true, maxHeight = 92.dp)
        if (spot.description == null && r > 0f) {
            // No description: what WalkThor knows instead (soft bars hold their place until it's looked up).
            val details = spot.details
            val shown by androidx.compose.animation.core.animateFloatAsState(if (details != null) 1f else 0f, androidx.compose.animation.core.tween(260), label = "details")
            Box(Modifier.weight(1f, fill = false).padding(top = 14.dp).clipToBounds().graphicsLayer { alpha = r }) {
                if (shown < 1f) DetailPlaceholder(Modifier.graphicsLayer { alpha = 1f - shown })
                if (details != null) GameDetailRows(details, Modifier.graphicsLayer { alpha = shown })
            }
        }
        // Played, and the last time, as large thin numbers.
        // (Once rested, the recent sessions say when you last played.)
        val stats = listOfNotNull(spot.playTime?.let { it to "PLAYED" }, spot.lastPlayed?.takeIf { r <= 0f }?.let { it to "LAST PLAYED" })
        if (stats.isNotEmpty()) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            stats.forEach { (big, small) ->
                Column {
                    Text(big, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light, maxLines = 1)
                    Text(small, color = Color.White.copy(alpha = 0.4f), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        // This game's own last few sessions, once you've rested on it.
        if (r > 0f) RecentSessions(spot.rom.id, Modifier.padding(top = 16.dp).graphicsLayer { alpha = r })
        // What ScreenScraper knows, in small boxes.
        FactBoxes(
            listOfNotNull(
                info?.year?.let { "YEAR" to it },
                info?.genre?.let { "GENRE" to it },
                info?.players?.let { "PLAYERS" to it },
                info?.developer?.let { "DEVELOPER" to it },
            ),
            Modifier.padding(top = 12.dp),
        )
    }
}

/** After resting on a game: its disc, cartridge or card on the left (for systems with physical media). [r] fades it in. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.RestedDetails(spot: Spotlight, media: Media?, r: Float, dim: Boolean = true, t: () -> Float) {
    if (media != null) {
        // The picture darker behind it.
        if (dim) Box(Modifier.fillMaxSize().graphicsLayer { alpha = r }.background(Brush.horizontalGradient(0f to Color(0x9908080A), 0.6f to Color(0x4D08080A), 1f to Color.Transparent)))
        CoverAndMedia(spot, media, r, t)
    }
}

/**
 * When you last played this game, over a bar for each of its last few sessions (as long as the
 * session was), the latest in your colour. Nothing for a game you haven't played from here yet.
 */
@Composable
private fun RecentSessions(romId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val changed by GamePlays.changed.collectAsState()
    val sessions = remember(romId, changed) { GamePlays.sessions(context, romId) }
    val last = sessions.lastOrNull() ?: return
    val accent = frontAccent()
    // Kept short, so a game's details (no description) all still fit above it.
    Column(modifier) {
        Text(
            listOfNotNull("LAST PLAYED " + GamePlays.whenText(last.startedAt + last.ms).orEmpty(), GamePlays.timeText(last.ms))
                .joinToString(" · ").uppercase(),
            color = accent, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
        val longest = sessions.maxOf { it.ms }.coerceAtLeast(1L)
        Row(
            Modifier.padding(top = 8.dp).height(28.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            sessions.forEachIndexed { i, s ->
                Box(
                    Modifier.width(12.dp).height((28f * s.ms / longest).coerceAtLeast(4f).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (i == sessions.lastIndex) accent else Color.White.copy(alpha = 0.22f)),
                )
            }
        }
    }
}

/** How the Thor is tilted from the way it's usually held, -1 to 1 each way, for the top screen. */
internal class Tilt {
    val x = androidx.compose.runtime.mutableFloatStateOf(0f)
    val y = androidx.compose.runtime.mutableFloatStateOf(0f)
}

/**
 * Follows the Thor's tilt through its gravity sensor (or accelerometer) while the top screen is
 * showing and moving. However you hold it is level: that slowly becomes the middle, so only
 * tilting it moves things. Nothing is kept.
 */
@Composable
internal fun rememberTilt(enabled: Boolean = true): Tilt {
    val tilt = remember { Tilt() }
    val context = LocalContext.current
    val motionOn by Frontend.topMotion.collectAsState()
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(motionOn, enabled, lifecycle) {
        val sm = context.getSystemService(android.hardware.SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        val systemAnims = android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) > 0f
        if (sm == null || sensor == null || !motionOn || !systemAnims || !enabled) {
            tilt.x.floatValue = 0f; tilt.y.floatValue = 0f
            return@DisposableEffect onDispose { }
        }
        @Suppress("DEPRECATION")
        val rotation = runCatching { (context as? Activity)?.windowManager?.defaultDisplay?.rotation }.getOrNull() ?: 0
        var gx = Float.NaN; var gy = 0f // smoothed gravity, on the screen's own axes
        var bx = 0f; var by = 0f // the usual hold
        var lastNs = 0L
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val (ax, ay) = when (rotation) {
                    android.view.Surface.ROTATION_90 -> -e.values[1] to e.values[0]
                    android.view.Surface.ROTATION_180 -> -e.values[0] to -e.values[1]
                    android.view.Surface.ROTATION_270 -> e.values[1] to -e.values[0]
                    else -> e.values[0] to e.values[1]
                }
                val dt = if (lastNs == 0L) 0.02f else ((e.timestamp - lastNs) / 1e9f).coerceIn(0.001f, 0.2f)
                lastNs = e.timestamp
                if (gx.isNaN()) { gx = ax; gy = ay; bx = ax; by = ay }
                // Smooth out the shake, then let the usual hold follow over a few seconds.
                val k = (dt / 0.12f).coerceAtMost(1f)
                gx += (ax - gx) * k; gy += (ay - gy) * k
                val kb = (dt / 3.5f).coerceAtMost(1f)
                bx += (gx - bx) * kb; by += (gy - by) * kb
                // About 15° of tilt is all the way.
                tilt.x.floatValue = ((gx - bx) / 2.5f).coerceIn(-1f, 1f)
                tilt.y.floatValue = ((gy - by) / 2.5f).coerceIn(-1f, 1f)
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        var registered = false
        fun update() {
            val want = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            if (want && !registered) { registered = sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME) }
            else if (!want && registered) {
                sm.unregisterListener(listener); registered = false
                gx = Float.NaN; lastNs = 0L
                tilt.x.floatValue = 0f; tilt.y.floatValue = 0f
            }
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> update() }
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            if (registered) sm.unregisterListener(listener)
        }
    }
    return tilt
}

private fun easeOut(x: Float): Float { val c = 1f - x.coerceIn(0f, 1f); return 1f - c * c * c }

/**
 * The picture: the far layer. Tilting the Thor moves it a little (and the bottom screen's art
 * the same way, so the two screens look into one scene); zoomed in just enough that it never
 * shows an edge. Still otherwise.
 */
internal fun heroMotion(g: androidx.compose.ui.graphics.GraphicsLayerScope, @Suppress("UNUSED_PARAMETER") t: Float, drift: Float, tilt: Tilt) {
    val s = 1f + 0.07f * drift
    g.scaleX = s; g.scaleY = s
    g.translationX = tilt.x.floatValue * 0.025f * g.size.width * drift
    g.translationY = tilt.y.floatValue * 0.025f * g.size.height * drift
}

/** The logo (or name): the near layer, moving the other way as you tilt, so the picture looks deep. */
private fun logoMotion(g: androidx.compose.ui.graphics.GraphicsLayerScope, @Suppress("UNUSED_PARAMETER") t: Float, drift: Float, tilt: Tilt) {
    val px = with(g) { 14.dp.toPx() }
    g.translationX = -tilt.x.floatValue * px * drift
    g.translationY = -tilt.y.floatValue * px * 0.7f * drift
}

/** The words: each rises into place a moment after the picture, one after another. */
private fun riseIn(g: androidx.compose.ui.graphics.GraphicsLayerScope, t: Float, delay: Float) {
    val e = easeOut((t - delay) / 0.5f)
    g.translationY = (1f - e) * with(g) { 14.dp.toPx() }
    g.alpha = e
}

@Composable
internal fun Hint(key: String, label: String) {
    // Pressing the real button: the glyph dips and fills with your accent for a moment.
    val press = rememberKeyPress(key)
    val accent = frontAccent()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(20.dp)
                .graphicsLayer { val k = 1f - 0.14f * press; scaleX = k; scaleY = k }
                .background(accent.copy(alpha = 0.9f * press), CircleShape)
                .border(1.dp, androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.6f), accent, press), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                key, color = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.8f), Color.Black, press), fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                // Centred in the circle (without the font's extra space above and below).
                style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, 
                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                    lineHeight = 12.sp,
                    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                        androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                    ),
                ),
            )
        }
        Spacer(Modifier.width(7.dp))
        Text(label, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, fontWeight = FontWeight.Light)
    }
}

/** The time and battery, kept up to date. */
/** The time (kept up to the minute) and the battery's charge, or null if unknown. */
@Composable
internal fun rememberClock(): Pair<String, Int?> {
    val context = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { now = System.currentTimeMillis() }
        }
        androidx.core.content.ContextCompat.registerReceiver(context, receiver, android.content.IntentFilter(Intent.ACTION_TIME_TICK), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val battery = remember(now / 60_000L) {
        context.getSystemService(android.os.BatteryManager::class.java)?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }?.takeIf { it in 0..100 }
    return android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(now)) to battery
}

/** Your avatar's size beside the top screen's clock. */
internal val TOP_AVATAR = 88.dp
/** Where the top screen's clock sits beside your avatar: level with its middle. */
internal val TOP_CLOCK = 24.dp + TOP_AVATAR / 2 - 12.dp

@Composable
internal fun ClockLine(modifier: Modifier) {
    val (time, battery) = rememberClock()
    // Plain and light (with a soft shadow so it reads over any picture).
    val shade = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), blurRadius = 8f))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(time, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Normal, style = shade)
        if (battery != null) {
            Text("$battery%", color = Color.White.copy(alpha = 0.55f), fontSize = 15.sp, fontWeight = FontWeight.Light, style = shade)
        }
    }
}


/**
 * Each screen's brightness, on a dark pill like the time's: TOP 62%  BOTTOM 48%. Kept up to date
 * as it changes (adaptive brightness, WalkThor's quick controls, or Android's own slider).
 */
@Composable
internal fun BrightnessLine(modifier: Modifier) {
    val context = LocalContext.current
    // Android's own brightness changing (its slider, or adaptive brightness on the top screen alone).
    androidx.compose.runtime.DisposableEffect(Unit) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                com.nerfherder.walkthor.BrightnessLevels.top.value = runCatching { com.nerfherder.walkthor.ScreenControls.top(context) }.getOrNull()
            }
        }
        runCatching { context.contentResolver.registerContentObserver(android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS), false, observer) }
        onDispose { runCatching { context.contentResolver.unregisterContentObserver(observer) } }
    }
    val top by com.nerfherder.walkthor.BrightnessLevels.top.collectAsState()
    val bottom by com.nerfherder.walkthor.BrightnessLevels.bottom.collectAsState()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nerfherder.walkthor.BrightnessLevels.read(context) } }
    fun pct(v: Float?) = v?.let { "${kotlin.math.round(it * 100).toInt()}%" } ?: "—"
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("TOP", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.SemiBold)
        Text(pct(top), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Light)
        Text("BOTTOM", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
        Text(pct(bottom), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Light)
    }
}

/** How far into the launch a held game is: its disc or cartridge in place, not yet moving. */
private const val HOLD_AT = 0.125f

/** Which screen games open on: the top one, the bottom one, or ask each time (holding it up first). */
object GamesWhere {
    const val ASK = "ask"
    const val TOP = "top"
    const val BOTTOM = "bottom"
    val choice = MutableStateFlow(ASK)
    private fun prefs(c: Context) = c.getSharedPreferences("games", Context.MODE_PRIVATE)
    fun load(c: Context) { choice.value = prefs(c).getString("where", ASK) ?: ASK }
    fun set(c: Context, v: String) { prefs(c).edit().putString("where", v).apply(); choice.value = v }
    fun label(v: String) = when (v) { ASK -> "Ask each time"; BOTTOM -> "Bottom screen"; else -> "Top screen" }
}

/**
 * The bottom screen's half of the drop: the game's disc or cartridge falls in from the top edge,
 * lands in the middle with a bounce (your games dimming behind), and waits, floating a little;
 * then lifts off the top edge for the top screen, or falls off the bottom for this one.
 */
@Composable
private fun DroppedPiece(
    rom: Rom, media: Media, cover: android.net.Uri?, picture: android.net.Uri?, drop: () -> Float, launch: () -> Float, down: Boolean,
    canFlick: () -> Boolean = { false }, onFlick: (up: Boolean) -> Unit = {},
) {
    // Where your finger has pulled it (it follows, then springs back unless it was flicked away).
    val pull = remember { androidx.compose.animation.core.Animatable(0f) }
    var flicked by remember { mutableStateOf(false) }
    val flickScope = rememberCoroutineScope()
    val float = androidx.compose.animation.core.rememberInfiniteTransition(label = "wait").animateFloat(
        0f, (2 * Math.PI).toFloat(),
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.LinearEasing)),
        label = "float",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxH = maxHeight
        val size = if (media == Media.DISC) maxHeight * 0.52f else minOf(maxHeight * 0.62f, maxWidth * 0.5f)
        val pieceH = mediaHeight(media, size)
        // Your games dim as it comes down.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.6f * dropOut(dropRamp(drop() * DROP_MS / 1000f, 0.5f, 1.1f)) }.background(Color.Black))
        // (The map lines stay, over the dark.)
        if (quietLook()) MapLines(top = false, MapSilver, Modifier.graphicsLayer { alpha = dropOut(dropRamp(drop() * DROP_MS / 1000f, 0.5f, 1.1f)) }, strength = 0.5f)
        MediaPiece(
            media, cover, rom.title, picture, size, rom.look,
            Modifier.align(Alignment.Center)
                .pointerInput(Unit) {
                    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onVerticalDrag = { change, dy ->
                            if (!canFlick() || flicked) return@detectVerticalDragGestures
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            flickScope.launch { pull.snapTo(pull.value + dy) }
                        },
                        onDragEnd = {
                            if (flicked || !canFlick()) return@detectVerticalDragGestures
                            val v = tracker.calculateVelocity().y
                            val far = 70.dp.toPx()
                            // Fast enough, or pulled far enough: it goes that way.
                            when {
                                v < -900f || pull.value < -far -> { flicked = true; onFlick(true) }
                                v > 900f || pull.value > far -> { flicked = true; onFlick(false) }
                                else -> flickScope.launch { pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.6f)) }
                            }
                        },
                        onDragCancel = { flickScope.launch { pull.animateTo(0f) } },
                    )
                }
                .graphicsLayer {
                val s = drop() * DROP_MS / 1000f
                val l = launch()
                val enter = dropRamp(s, DROP_OFF_TOP, DROP_IN)
                val land = dropRamp(s, DROP_IN, DROP_LANDED)
                val rise = dropRamp(l, 0.128f, 0.328f).let { it * it * it }
                val away = boxH.toPx() / 2f + pieceH.toPx()
                var y = -away * (1f - enter)
                y -= 26.dp.toPx() * kotlin.math.sin(land * Math.PI.toFloat()) * (1f - land)
                val waiting = land >= 1f && l == 0f
                if (waiting) y += 5.dp.toPx() * kotlin.math.sin(float.value)
                if (rise > 0f) y += if (down) away * rise else -away * rise
                translationY = y + pull.value
                val sc = 0.9f + 0.1f * dropOut(land)
                scaleX = sc; scaleY = sc
                rotationZ = if (media == Media.DISC) {
                    720f + 140f * enter + 60f * dropOut(land) + 400f * rise
                } else {
                    val r = if (land <= 0f) -38f + 26f * enter
                    else -12f * (1f - land) * kotlin.math.cos(land * 3f * Math.PI.toFloat())
                    r + (if (waiting) 1.5f * kotlin.math.sin(float.value * 0.75f) else 0f) + (if (down) -14f else 6f) * rise
                }
                alpha = if (s < DROP_OFF_TOP) 0f else 1f
            },
        )
    }
}

/**
 * The top screen's game: just its disc, cartridge or card, with a soft reflection under it.
 * Pressing A (when you choose the screen each time) lifts it, spinning up, and drops it off the
 * bottom edge, down to the bottom screen ([Frontend.dropping]).
 */
@Composable
private fun CoverAndMedia(spot: Spotlight, media: Media, r: Float, t: () -> Float) {
    val dropping by Frontend.dropping.collectAsState()
    // Mid-drop it's all there, even if you pressed A before it had faded in.
    val a = if (dropping != null) 1f else r
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val screenH = maxHeight
        // The space the left side gives it (where the case used to stand).
        val areaH = (screenH - 56.dp) * 0.64f
        val areaW = areaH * 0.95f
        val pieceSize = when (media) {
            Media.DISC -> areaH * 0.92f
            Media.CART -> areaW * 1.05f
            Media.CARD -> areaW * 0.9f
        }
        val pieceH = mediaHeight(media, pieceSize)
        val restX = 55.dp + areaW / 2
        val restY = screenH / 2 + 28.dp
        val place = Modifier.offset(restX - pieceSize / 2, restY - pieceH / 2)
        // Its reflection in the glossy floor: upside down just under it, fading out.
        if (dropping == null) MediaPiece(
            media, spot.cover, spot.rom.title, spot.media, pieceSize, spot.rom.look,
            place.topReflection()
                .graphicsLayer {
                    alpha = a * 0.28f
                    translationX = (1f - a) * -40.dp.toPx()
                    translationY = pieceH.toPx() + 10.dp.toPx()
                    scaleY = -1f
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                    )
                },
        )
        MediaPiece(
            media, spot.cover, spot.rom.title, spot.media, pieceSize, spot.rom.look,
            place.topPiece(app = false, rolls = media == Media.DISC).graphicsLayer {
                val s = (dropping ?: 0f) * DROP_MS / 1000f
                val lift = dropRamp(s, 0f, DROP_SLIDE)
                val fall = dropRamp(s, DROP_SLIDE, DROP_OFF_TOP)
                // Up a little first (spinning up, or tipping back), then down off the bottom edge,
                // heading for the middle (over the bottom screen), faster and faster.
                translationX = (screenW.toPx() / 2f - restX.toPx()) * dropOut(fall) + (1f - a) * -40.dp.toPx()
                translationY = -28.dp.toPx() * kotlin.math.sin(lift * Math.PI.toFloat() * 0.5f) * (1f - fall) +
                    (screenH - restY + pieceH).toPx() * fall * fall
                rotationZ = if (media == Media.DISC) 200f * dropOut(lift) + 520f * fall
                else -8f * dropOut(lift) + 30f * kotlin.math.sin(fall * 1.5f * Math.PI.toFloat())
                alpha = if (s >= DROP_OFF_TOP) 0f else a
            }.topFinish(disc = media == Media.DISC),
        )
    }
}

/** A game's details in two columns, names dimmed on the left, centred under its name. */
@Composable
private fun GameDetailRows(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            rows.forEach { (name, _) -> Text(name, color = Color(0xFF8F887C), fontSize = 14.sp, maxLines = 1, lineHeight = 20.sp) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            rows.forEach { (_, value) ->
                Text(
                    value, color = Color(0xFFE4DED3), fontSize = 14.sp, maxLines = 1, lineHeight = 20.sp,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 340.dp),
                )
            }
        }
    }
}

/** Where a game's details will be, while they're looked up: four soft bars the size of their lines. */
@Composable
private fun DetailPlaceholder(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(0.62f, 0.5f, 0.74f, 0.42f).forEach { w ->
            Box(Modifier.width(380.dp * w).height(20.dp).padding(vertical = 4.dp).background(Color(0x1FFFFFFF), RoundedCornerShape(6.dp)))
        }
    }
}

/**
 * A folder's face, inside its outline: its first game's picture with how many are in it (a
 * stack's top card), or, for a bubble, three little bubbles of its first games floating inside.
 */
@Composable
private fun FolderFace(games: List<Rom>, color: Color, round: Boolean, art: GameArt, artVersion: Any?, badgeTop: Boolean = false, box: Boolean = false) {
    val context = LocalContext.current
    @Composable
    fun Pic(rom: Rom?, modifier: Modifier) {
        val picture = remember(rom?.id, artVersion, box) { rom?.let { (if (box) art.picture(it, GameArt.Kind.BOX) else null) ?: art.picture(it, GameArt.Kind.COVER) } }
        if (picture != null) AsyncImage(
            model = coil.request.ImageRequest.Builder(context).data(picture).crossfade(180).build(),
            contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.background(BookColors.SurfaceHigh),
        ) else if (rom != null) Box(modifier) { BubbleStandIn(rom.title, SystemColors.color(rom.look)) }
        else Box(modifier.background(color.copy(alpha = 0.18f)))
    }
    if (round) {
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.08f), 0.7f to Color(0xFF141218), 1f to Color(0xFF101014),
            )),
        ) {
            val d = maxWidth
            listOf(Triple(-0.17f, -0.13f, 0.38f), Triple(0.19f, -0.10f, 0.33f), Triple(0f, 0.20f, 0.36f)).forEachIndexed { k, (x, y, sz) ->
                val g = games.getOrNull(k)
                Box(
                    Modifier.align(Alignment.Center).offset(d * x, d * y).size(d * sz)
                        .border(2.dp, color, androidx.compose.foundation.shape.CircleShape).padding(2.5.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape),
                ) { Pic(g, Modifier.fillMaxSize()) }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        val first = games.firstOrNull()
        if (first != null) Pic(first, Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize().background(color.copy(alpha = 0.18f)))
        // How many, in a little round badge in the folder's colour.
        Box(
            Modifier.align(if (badgeTop) Alignment.TopCenter else Alignment.TopEnd).padding(5.dp).size(22.dp)
                .background(color, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("${games.size}", color = Color(0xFF15110A), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
}

/** Naming a folder: a new one with [romId] in it, or renaming [folderId]; [text] to start from. */
private data class NameJob(val folderId: String?, val romId: String?, val text: String)

/**
 * A folder on the top screen: each of its games' own top screens in turn, crossfading every few
 * seconds, with a small tag saying which folder and which game of how many.
 */
@Composable
private fun FolderSlides(spot: Spotlight, tilt: Tilt) {
    val context = LocalContext.current
    val f = spot.folder ?: return
    val slides = spot.folderSpots
    val color = Color(f.color)
    var at by remember(f.id) { mutableStateOf(0) }
    val awake = rememberMotionAllowed()
    // (Held on the first with the top screen's movement off, as a game's page holds still.)
    LaunchedEffect(Unit) { Frontend.loadTopMotion(context) }
    val motionOn by Frontend.topMotion.collectAsState()
    // Tells the bottom screen which game the slideshow's on (its game-art background follows).
    LaunchedEffect(f.id, at) { Frontend.folderSlide.value = f.id to at }
    LaunchedEffect(f.id, slides.size, awake, motionOn) {
        if (slides.size < 2 || !awake || !motionOn) return@LaunchedEffect
        while (true) { kotlinx.coroutines.delay(4_200); at = (at + 1) % slides.size }
    }
    val now = slides.getOrNull(at.coerceIn(0, (slides.size - 1).coerceAtLeast(0)))
    Box(Modifier.fillMaxSize().background(if (LocalTurn.current != null) Color.Transparent else Color.Black)) {
        if (now == null) TopSpotlightBody(spot, tilt)
        else androidx.compose.animation.Crossfade(
            now, animationSpec = androidx.compose.animation.core.tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "slides",
        ) { s -> TopSpotlightBody(s, tilt, inFolder = true) }
        // Which folder, large where the clock sits, with a segment per game that fills as each
        // one shows, and where you are in it.
        val fill = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(at, slides.size, awake, motionOn) {
            fill.snapTo(0f)
            if (slides.size > 1 && awake && motionOn) fill.animateTo(1f, androidx.compose.animation.core.tween(4_200, easing = androidx.compose.animation.core.LinearEasing))
        }
        Column(Modifier.align(Alignment.TopStart).topArt().padding(start = 55.dp, top = 30.dp).width(300.dp)) {
            Text("FOLDER", style = SystemNameStyle.copy(color = color, fontSize = 11.sp))
            Text(
                f.name, color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 32.sp,
                lineHeight = 36.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (slides.size > 1) {
                Row(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    slides.indices.take(24).forEach { k ->
                        Box(
                            Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.22f))
                                .drawBehind {
                                    val p = when { k < at -> 1f; k == at -> fill.value; else -> 0f }
                                    if (p > 0f) drawRect(color, size = androidx.compose.ui.geometry.Size(size.width * p, size.height))
                                },
                        )
                    }
                }
                Text("${at + 1} OF ${slides.size}", style = SystemNameStyle.copy(fontSize = 11.sp), modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

