package com.nerfherder.walkthor.ui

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

/** [pictures] in rows on a wall, turned a little, over and over until it's covered. See-through between them. */
private fun hang(pictures: List<Bitmap>, corner: Float): Bitmap? {
    if (pictures.isEmpty()) return null
    val b = runCatching { Bitmap.createBitmap(WALL_W, WALL_H, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
    val c = Canvas(b)
    val k = WALL_H / 540f
    c.scale(k, k)
    c.rotate(-11f, 510f, 280f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // Each row starts further along, so the same one is never next to itself.
    val along = (pictures.size * 0.382f).toInt().coerceAtLeast(1)
    for (row in 0 until 7) for (col in 0 until 10) {
        val p = pictures[(row * along + row + col) % pictures.size]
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
        val names = apps.map { it.packageName }
        if (names == madeFor && picture.value != null) return
        // (Shuffled the same way each time, so neighbours aren't all one maker's.)
        val icons = apps.sortedBy { it.packageName.hashCode() * 31 }.mapNotNull { a -> (a.full ?: a.icon)?.let { runCatching { it.asAndroidBitmap() }.getOrNull() } }
        if (icons.isEmpty()) return
        val b = hang(icons, corner = 28f) ?: return
        madeFor = names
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
        val covers = spot.folderGames.take(24).mapIndexed { i, rom ->
            val uri = spot.folderCovers.getOrNull(i)
            val r = uri?.let { runCatching { coil.Coil.imageLoader(context).execute(coil.request.ImageRequest.Builder(context).data(it).size(220).scale(coil.size.Scale.FILL).allowHardware(false).build()) }.getOrNull() }
            (r?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: blank(SystemColors.color(rom.look))
        }
        return withContext(Dispatchers.Default) { hang(covers, corner = 11f)?.asImageBitmap() }?.also { made.put(key(spot), it) }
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
 * [there]: less of it as the icon leaves for the bottom screen. Without an [icon] (a folder), it's
 * brighter, and only dark round the name while that's in the middle.
 */
@Composable
internal fun WallBehind(wall: ImageBitmap, e: Entrance, icon: Boolean, there: () -> Float) {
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
            drawRect(Brush.radialGradient(0.32f to Color.Black.copy(alpha = 0.82f), 1f to Color.Transparent, center = at, radius = r))
        })
    }
}
