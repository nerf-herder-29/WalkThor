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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * Your apps' icons on a wall, turned a little, for behind the app you're on on the top screen (as
 * a game has its art). Made once for the apps you have, as one picture; it never moves.
 */
internal object AppWall {
    val picture = MutableStateFlow<ImageBitmap?>(null)
    @Volatile private var madeFor: List<String>? = null

    private const val W = 1440
    private const val H = 810

    /** Makes it for [apps], unless it's there already. Not on the main thread. */
    @Synchronized
    fun make(apps: List<InstalledApp>) {
        val names = apps.map { it.packageName }
        if (names == madeFor && picture.value != null) return
        // (Shuffled the same way each time, so neighbours aren't all one maker's.)
        val icons = apps.sortedBy { it.packageName.hashCode() * 31 }.mapNotNull { a -> (a.full ?: a.icon)?.let { runCatching { it.asAndroidBitmap() }.getOrNull() } }
        if (icons.isEmpty()) return
        val b = runCatching { Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
        val c = Canvas(b)
        val k = H / 540f
        c.scale(k, k)
        c.rotate(-11f, 510f, 280f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // Each row starts further along your apps, so the same one is never next to itself.
        val along = (icons.size * 0.382f).toInt().coerceAtLeast(1)
        for (row in 0 until 7) for (col in 0 until 10) {
            val i = icons[(row * along + row + col) % icons.size]
            val x = -170f + col * 140f + (row % 2) * 70f
            val y = -170f + row * 138f
            val box = RectF(x, y, x + 112f, y + 112f)
            c.save()
            c.clipPath(android.graphics.Path().apply { addRoundRect(box, 28f, 28f, android.graphics.Path.Direction.CW) })
            c.drawBitmap(i, Rect(0, 0, i.width, i.height), box, paint)
            c.restore()
        }
        madeFor = names
        picture.value = b.asImageBitmap()
    }

    /** Let go of it (it's made again in a moment when it's wanted). */
    fun release() { picture.value = null; madeFor = null }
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
 * [there]: less of it as the icon leaves for the bottom screen.
 */
@Composable
internal fun AppWallBehind(wall: ImageBitmap, e: Entrance, there: () -> Float) {
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = there() }) {
        Image(wall, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.22f + 0.16f * e.shade() })
        Box(Modifier.fillMaxSize().drawBehind {
            val s = e.shade()
            val k = e.piecePlace()
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.28f to Color.Transparent, 0.64f to Color.Transparent, 0.95f to Color.Black.copy(alpha = 0.94f)))
            if (s > 0f) drawRect(Brush.horizontalGradient(0.30f to Color.Transparent, 0.46f to Color.Black.copy(alpha = 0.68f * s), 0.58f to Color.Black.copy(alpha = s)))
            // (Round the icon, wherever it is on its way over.)
            val at = Offset(size.width * (0.5f - 0.23f * k), size.height * (0.48f + 0.005f * k))
            val r = size.height * (0.70f - 0.24f * k)
            drawRect(Brush.radialGradient(0.32f to Color.Black.copy(alpha = 0.82f), 1f to Color.Transparent, center = at, radius = r))
        })
    }
}
