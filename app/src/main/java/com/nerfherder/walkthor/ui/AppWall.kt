package com.nerfherder.walkthor.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.nerfherder.walkthor.data.GamePlays
import com.nerfherder.walkthor.data.look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

private const val WALL_W = 1440
private const val WALL_H = 810

private const val WALL_ROWS = 7
private const val WALL_COLS = 10

/**
 * Which of [count] pictures (newest first) goes in each place on the wall. The places you see best
 * are filled first, so something you've just added is always up there; then the rest, using each as
 * often as the others and never the same one side by side. [icon]: an app's icon covers the middle.
 */
internal fun wallOrder(count: Int, icon: Boolean): IntArray {
    val turn = Math.toRadians(-11.0)
    fun seen(i: Int): Pair<Int, Double> {
        val row = i / WALL_COLS; val col = i % WALL_COLS
        val dx = -170 + col * 140 + (row % 2) * 70 + 58 - 510.0; val dy = -170 + row * 138 + 58 - 280.0
        val x = 510 + dx * kotlin.math.cos(turn) - dy * kotlin.math.sin(turn); val y = 280 + dx * kotlin.math.sin(turn) + dy * kotlin.math.cos(turn)
        val far = kotlin.math.hypot(x - 259, y - 262)
        // How light it is there (see [WallBehind]), and how much of it is on the screen.
        fun up(v: Double, from: Double, to: Double) = ((v - from) / (to - from)).coerceIn(0.0, 1.0)
        var light = (1 - up(x, 288.0, 557.0)) * (0.45 + 0.55 * up(y, 0.0, 151.0)) * (1 - 0.94 * up(y, 346.0, 513.0))
        light *= up(x, -58.0, 58.0) * up(y, -58.0, 58.0)
        if (icon) light *= if (far < 135) 0.0 else 0.18 + 0.82 * up(far, 79.0, 248.0)
        // (Your avatar's there.)
        if (kotlin.math.hypot(x - 92, y - 62) < 80) light *= 0.3
        val rank = when {
            light > 0.05 -> 0
            x in -40.0..1000.0 && y in -40.0..580.0 -> 1
            else -> 2
        }
        return rank to (if (rank == 0) -light else far)
    }
    val to = IntArray(WALL_ROWS * WALL_COLS) { -1 }
    val used = IntArray(count)
    for (i in to.indices.sortedWith(compareBy({ seen(it).first }, { seen(it).second }))) {
        val row = i / WALL_COLS; val col = i % WALL_COLS
        val lean = if (row % 2 == 0) -1 else 1
        val beside = listOf(row to col - 1, row to col + 1, row - 1 to col, row - 1 to col + lean, row + 1 to col, row + 1 to col + lean)
            .filter { (r, c) -> r in 0 until WALL_ROWS && c in 0 until WALL_COLS }.map { (r, c) -> to[r * WALL_COLS + c] }
        // (With only a few, at least not the one to its left or right.)
        val row1 = listOf(col - 1, col + 1).filter { it in 0 until WALL_COLS }.map { to[row * WALL_COLS + it] }
        val free = (0 until count).filter { it !in beside }.ifEmpty { (0 until count).filter { it !in row1 } }.ifEmpty { (0 until count).toList() }
        val pick = free.minWith(compareBy({ used[it] }, { it }))
        to[i] = pick; used[pick]++
    }
    return to
}

/** [pictures] (newest first) in rows on a wall, turned a little, until it's covered. See-through between them. */
private fun hang(pictures: List<Bitmap>, corner: Float, icon: Boolean): Bitmap? {
    if (pictures.isEmpty()) return null
    val b = runCatching { Bitmap.createBitmap(WALL_W, WALL_H, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
    val c = Canvas(b)
    val k = WALL_H / 540f
    c.scale(k, k)
    c.rotate(-11f, 510f, 280f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val order = wallOrder(pictures.size, icon)
    for (row in 0 until WALL_ROWS) for (col in 0 until WALL_COLS) {
        val p = pictures[order[row * WALL_COLS + col]]
        val x = -170f + col * 140f + (row % 2) * 70f
        val y = -170f + row * 138f
        val box = RectF(x, y, x + 116f, y + 116f)
        // (The middle of it, if it isn't square.)
        val side = minOf(p.width, p.height)
        val from = Rect((p.width - side) / 2, (p.height - side) / 2, (p.width + side) / 2, (p.height + side) / 2)
        c.save()
        c.clipPath(android.graphics.Path().apply { addRoundRect(box, corner, corner, android.graphics.Path.Direction.CW) })
        c.drawBitmap(p, from, box, paint)
        c.restore()
    }
    return b
}

/**
 * Your apps' icons on a wall, turned a little, for behind the app you're on on the top screen (as
 * a game has its art). Made once for the apps you have, as one picture; it never moves.
 */
internal object AppWall {
    val picture = MutableStateFlow<ImageBitmap?>(null)
    @Volatile private var madeFor: List<String>? = null

    /** Makes it for [apps], unless it's there already. Not on the main thread. */
    @Synchronized
    fun make(apps: List<InstalledApp>) {
        // (Another app, one gone, or one updated: maybe with a new icon.)
        val names = apps.map { it.packageName + it.updated }
        if (names == madeFor && picture.value != null) return
        // Newest first (those that came with the Thor shuffled, the same way each time).
        val icons = apps.sortedWith(compareByDescending<InstalledApp> { it.added }.thenBy { it.packageName.hashCode() * 31 }).mapNotNull { a -> (a.full ?: a.icon)?.let { runCatching { it.asAndroidBitmap() }.getOrNull() } }
        if (icons.isEmpty()) return
        val b = hang(icons, corner = 28f, icon = true) ?: return
        madeFor = names
        b.prepareToDraw()
        picture.value = b.asImageBitmap()
    }

    /** Let go of it (it's made again in a moment when it's wanted). */
    fun release() { picture.value = null; madeFor = null; FolderWalls.release() }
}

/** The same wall for a folder, of its games' covers. The last couple are kept. */
internal object FolderWalls {
    private val made = android.util.LruCache<String, ImageBitmap>(2)

    private fun key(spot: Spotlight) = spot.folder?.id + "|" + spot.folderGames.joinToString { it.id } + "|" + spot.folderCovers.joinToString()
    fun ready(spot: Spotlight): ImageBitmap? = made.get(key(spot))

    suspend fun make(context: android.content.Context, spot: Spotlight): ImageBitmap? {
        ready(spot)?.let { return it }
        val covers = spot.folderGames.indices.reversed().take(40).map { i ->
            // (The last ones you added first.)
            val rom = spot.folderGames[i]
            val uri = spot.folderCovers.getOrNull(i)
            val r = uri?.let { runCatching { coil.Coil.imageLoader(context).execute(coil.request.ImageRequest.Builder(context).data(it).size(220).scale(coil.size.Scale.FILL).allowHardware(false).build()) }.getOrNull() }
            (r?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: blank(SystemColors.color(rom.look))
        }
        return withContext(Dispatchers.Default) { hang(covers, corner = 11f, icon = false)?.asImageBitmap() }?.also { made.put(key(spot), it) }
    }

    /** A game without a cover: a square in its system's colour. */
    private fun blank(c: Color): Bitmap {
        val b = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val a = androidx.compose.ui.graphics.lerp(c, Color.Black, 0.25f); val z = androidx.compose.ui.graphics.lerp(c, Color.Black, 0.75f)
        Canvas(b).drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 20f, 32f, a.toArgb(), z.toArgb(), android.graphics.Shader.TileMode.CLAMP) })
        return b
    }

    fun release() = made.evictAll()
}

/**
 * A folder on the top screen: its games' covers on the wall behind it, and on the right its name,
 * how long you've played them between them, and the last and most played.
 */
@Composable
internal fun FolderPage(spot: Spotlight, e: Entrance) {
    val f = spot.folder ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    var wall by androidx.compose.runtime.remember(f.id) { androidx.compose.runtime.mutableStateOf(FolderWalls.ready(spot)) }
    val up = androidx.compose.runtime.remember(f.id) { androidx.compose.animation.core.Animatable(if (wall != null) 1f else 0f) }
    LaunchedEffect(spot.folderGames, spot.folderCovers) {
        wall = FolderWalls.make(context, spot)
        up.animateTo(1f, androidx.compose.animation.core.tween(300))
    }
    val changed by GamePlays.changed.collectAsState()
    val facts = androidx.compose.runtime.remember(spot.folderGames, changed) { folderFacts(context, spot) }
    val avatar by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
    val turning = LocalTurn.current != null
    Box(Modifier.fillMaxSize().background(if (turning) Color.Transparent else Color.Black)) {
        Box(Modifier.fillMaxSize().topArt()) {
            FineTexture(top = true, TextureInk, strength = TEXTURE)
            wall?.let { WallBehind(it, e, icon = false) { up.value } }
        }
        ClockLine(Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(start = if (avatar) 55.dp + TOP_AVATAR + 16.dp else 55.dp, top = if (avatar) TOP_CLOCK else 40.dp))
        QuietColumn(
            spot.system, f.name, f.id, if (spot.folderGames.isEmpty()) spot.description else null, null, Color(f.color),
            facts = facts.takeIf { it.isNotEmpty() },
        )
    }
}

/** What's known of a folder's games together: how long you've played them, the last and the most played, and how many you haven't. */
private fun folderFacts(c: android.content.Context, spot: Spotlight): List<Pair<String, String>> {
    val games = spot.folderGames
    if (games.isEmpty()) return emptyList()
    val time = games.associateWith { GamePlays.playTime(c, it) }
    val last = games.filter { GamePlays.lastPlayed(c, it) > 0L }.maxByOrNull { GamePlays.lastPlayed(c, it) }
    val most = games.maxByOrNull { time.getValue(it) }?.takeIf { time.getValue(it) > 0L }
    val not = games.count { time.getValue(it) == 0L && GamePlays.lastPlayed(c, it) == 0L }
    return listOfNotNull(
        "Played" to (GamePlays.timeText(time.values.sum())?.let { if (games.size > 1) "$it between them" else it } ?: "Not yet"),
        last?.let { "Last played" to it.title },
        most?.takeIf { games.size > 1 }?.let { m -> "Most played" to listOfNotNull(m.title, GamePlays.timeText(time.getValue(m))).joinToString(", ") },
        if (not in 1 until games.size) "Not started" to "$not of them" else null,
    )
}

/** Keeps the wall made for the apps you have while the apps are on the top screen. */
@Composable
internal fun AppWallWhile() {
    val apps by AppCatalog.apps.collectAsState()
    val wall by AppWall.picture.collectAsState()
    // (Again if it was let go of for memory. Nothing runs here while this screen's covered.)
    LaunchedEffect(apps, wall == null) {
        val a = apps ?: return@LaunchedEffect
        withContext(Dispatchers.Default) { AppWall.make(a) }
    }
}

/**
 * The wall behind an app: dim all over while you're still moving ([e]), darker round its icon; once
 * you've settled it stays on the left, a little brighter, and it's black where the app is written.
 * [iconThere]: less of that dark as the icon leaves for the bottom screen. Without an [icon] (a folder), it's
 * brighter, and only dark round the name while that's in the middle.
 */
@Composable
internal fun WallBehind(wall: ImageBitmap, e: Entrance, icon: Boolean, iconThere: () -> Float = { 1f }, there: () -> Float) {
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = there() }) {
        Image(wall, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.22f + (if (icon) 0.16f else 0.36f) * e.shade() })
        Box(Modifier.fillMaxSize().drawBehind {
            val s = e.shade()
            val k = e.piecePlace()
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.28f to Color.Transparent, 0.64f to Color.Transparent, 0.95f to Color.Black.copy(alpha = 0.94f)))
            if (s > 0f) drawRect(Brush.horizontalGradient(0.30f to Color.Transparent, 0.46f to Color.Black.copy(alpha = 0.68f * s), 0.58f to Color.Black.copy(alpha = s)))
            if (!icon) {
                if (s < 1f) drawRect(Brush.radialGradient(0.3f to Color.Black.copy(alpha = 0.8f * (1f - s)), 1f to Color.Transparent, center = Offset(size.width * 0.5f, size.height * 0.51f), radius = size.height * 0.75f))
                return@drawBehind
            }
            // (Round the icon, wherever it is on its way over.)
            val at = Offset(size.width * (0.5f - 0.23f * k), size.height * (0.48f + 0.005f * k))
            val r = size.height * (0.70f - 0.24f * k)
            drawRect(Brush.radialGradient(0.32f to Color.Black.copy(alpha = 0.82f * iconThere()), 1f to Color.Transparent, center = at, radius = r))
        })
    }
}

/**
 * Your wall of apps lit up, and nothing else, while an app's on its way to a screen (as a game's art
 * is on both screens: see LightsUp). A little darker in the middle, where its icon lands.
 */
@Composable
internal fun LitWall(top: Boolean, amount: () -> Float) {
    val wall by AppWall.picture.collectAsState()
    // (Never quite nothing, so the picture's already on this screen when it's wanted: no hitch as you swipe.)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = amount().coerceIn(0.004f, 1f) }.drawBehind { drawRect(Color.Black) }) {
        wall?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (top) 0.92f else 1f }) }
        Box(Modifier.fillMaxSize().drawBehind {
            // (On the bottom screen your apps are in front of it, dimmed, so it needn't be darker there.)
            if (top) drawRect(Brush.radialGradient(0.2f to Color.Black.copy(alpha = 0.62f), 1f to Color.Transparent, center = center, radius = size.height * 0.62f))
            drawRect(
                if (top) Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.4f to Color.Transparent)
                // (The whole screen, just as a game's art: see LightsUp.)
                else Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)),
            )
        })
        FineTexture(top, Color.White, words = false)
    }
}

/**
 * The bottom screen's half: the wall lights up behind your apps, which stay where they are, as your
 * games do in front of a game's art (see LightsUp). It's back down as an app opens on the top screen.
 */
@Composable
internal fun AppsLightUp() {
    val going by AppDrop.going.collectAsState()
    val lit = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(going) {
        val ease = androidx.compose.animation.core.FastOutSlowInEasing
        val g = going
        if (g != null) {
            lit.animateTo(1f, androidx.compose.animation.core.tween(AppDrop.LIT_MS, easing = ease))
            if (!g.up) return@LaunchedEffect
            kotlinx.coroutines.delay(AppDrop.OPEN_AT - AppDrop.LIT_MS)
        }
        if (lit.value > 0f) lit.animateTo(0f, androidx.compose.animation.core.tween(420, easing = ease))
    }
    LaunchedEffect(Unit) { androidx.compose.runtime.snapshotFlow { lit.value }.collect { AppDrop.lower.floatValue = it } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { AppDrop.lower.floatValue = 0f } }
    if (going != null || lit.value > 0f) LitWall(top = false) { lit.value }
}

/** The top screen's half of opening an app: the wall lights up, and (going up) its icon comes in and lands in the middle. */
@Composable
internal fun AppArrives(app: InstalledApp?, lit: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, displayId: Int?) {
    val going by AppDrop.going.collectAsState()
    // (Kept while it fades away again.)
    var last by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<AppDrop.Go?>(null) }
    val come = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val rock = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(going) {
        val g = going
        if (g == null) {
            if (last != null) lit.animateTo(0f, androidx.compose.animation.core.tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            last = null
            return@LaunchedEffect
        }
        come.snapTo(0f); rock.snapTo(0f)
        last = g
        lit.animateTo(1f, androidx.compose.animation.core.tween(AppDrop.LIT_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    LaunchedEffect(going) {
        if (going?.up != true) return@LaunchedEffect
        kotlinx.coroutines.delay(AppDrop.ARRIVE_AT)
        come.animateTo(1f, androidx.compose.animation.core.tween(AppDrop.ARRIVE_MS, easing = { x -> 1f - (1f - x) * (1f - x) * (1f - x) }))
        rock.animateTo(1f, androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.LinearEasing))
    }
    if (last == null) return
    LitWall(top = true) { lit.value }
    if (app == null || last?.up != true || last?.pkg != app.packageName) return
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { displayId?.let { AppDrop.landed.remove(it) } } }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        val below = maxHeight / 2 + TOP_ICON / 2 + 20.dp
        Box(
            Modifier.onGloballyPositioned { at -> displayId?.let { AppDrop.landed[it] = AppDrop.Spot(app.packageName, at.boundsInWindow(), round = false) } }
                .size(TOP_ICON)
                .graphicsLayer {
                    translationY = below.toPx() * (1f - come.value)
                    rotationZ = -6f * (1f - come.value) + 2.5f * kotlin.math.sin(rock.value * 2f * Math.PI.toFloat()) * (1f - rock.value)
                    // (Going, once the app's come and gone: with the wall.)
                    alpha = if (going == null) lit.value else 1f
                },
        ) { AppPicture(app) }
    }
}
