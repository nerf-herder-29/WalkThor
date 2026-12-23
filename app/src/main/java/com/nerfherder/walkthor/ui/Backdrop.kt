package com.nerfherder.walkthor.ui

import android.content.Context
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * What's behind your games: the chosen game's art, very dim, on both screens (with the quiet look
 * that goes with it: see QuietLook), a picture of yours (the same for every game), or Lit.
 */
object Backdrop {
    const val DOTS = 0
    const val GAME = 1
    const val PICTURE = 2
    /** True black, glossy pieces with shadows, and a soft light round the one you're on in its system's colour. */
    const val LIT = 3
    val LABELS = listOf("Dots", "Game art", "Your picture", "Lit")

    val mode = MutableStateFlow(GAME)
    /** Bumped when your picture changes (so it's loaded again). */
    val version = MutableStateFlow(0)
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("backdrop", Context.MODE_PRIVATE)
    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        // Game art arrived as the new look (3.7.6): everyone moves over to it once, except from a
        // picture of their own. Lit can be picked again.
        if (!p.getBoolean("art_v1", false)) {
            if (p.getInt("mode", GAME) != PICTURE) p.edit().putInt("mode", GAME).apply()
            p.edit().putBoolean("art_v1", true).apply()
        }
        mode.value = p.getInt("mode", GAME).let { if (it == DOTS || (it == PICTURE && !file(c).exists())) GAME else it }
    }
    fun setMode(c: Context, m: Int) { prefs(c).edit().putInt("mode", m).apply(); mode.value = m }
    /** Your picture (a new name each time it changes, so it's never shown from an old copy). */
    fun file(c: Context) = File(c.filesDir, prefs(c).getString("file", null) ?: "backdrop.img")
    fun hasPicture(c: Context) = file(c).exists()

    /** Keeps a copy of the picture you chose (so it stays even if the original moves). Not on the main thread. */
    fun setPicture(c: Context, uri: Uri): Boolean = runCatching {
        val tmp = File(c.filesDir, "backdrop.tmp")
        c.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        val old = file(c)
        val next = File(c.filesDir, "backdrop-${System.currentTimeMillis()}.img")
        tmp.renameTo(next).also {
            if (it) {
                prefs(c).edit().putString("file", next.name).apply()
                if (old != next) old.delete()
                version.value++
                setMode(c, PICTURE)
            }
        }
    }.getOrDefault(false)
}

/**
 * The bottom screen's picture ([picture] null: none), dimmed so the bubbles stand out, fading
 * from one game's to the next.
 */
@Composable
internal fun BackdropPicture(picture: Any?, tilt: Tilt? = null, quiet: Boolean = false) {
    Crossfade(picture, animationSpec = tween(450), label = "backdrop") { p ->
        if (p != null && quiet) Box(Modifier.fillMaxSize()) {
            // Game art: one picture with the top screen's (see ArtLayer), black where the name is.
            var whole by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            ArtLayer(
                p, top = false, tilt, onWhole = { whole = it },
                tint = if (p is Uri) backdropTint(rememberArtColor(p, Color.White)) else null,
            ) { 0.44f }
            Box(
                Modifier.fillMaxSize().background(
                    // (Running on from the top screen, it isn't dark where the two meet.)
                    if (whole) Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.16f), 0.5f to Color.Black.copy(alpha = 0.10f), 0.92f to Color.Black)
                    else Brush.verticalGradient(0.10f to Color.Black, 0.5f to Color.Black.copy(alpha = 0.12f), 0.66f to Color.Black.copy(alpha = 0.12f), 0.92f to Color.Black),
                ),
            )
        } else if (p != null) Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(p).build(),
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = 0.5f
                    // The far layer, moving with the top screen's picture as you tilt.
                    if (tilt != null) heroMotion(this, 0f, 1f, tilt)
                },
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.35f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.6f)),
                ),
            )
        }
    }
}
