package com.nerfherder.walkthor.ui

import android.content.Context
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
 * What's behind the bubbles on the bottom screen: Lit, the chosen game's art (changing as
 * you move between games), or a picture of yours (the same for every game).
 */
object Backdrop {
    const val DOTS = 0
    const val GAME = 1
    const val PICTURE = 2
    /** True black, glossy pieces with shadows, and a soft light round the one you're on in its system's colour. */
    const val LIT = 3
    val LABELS = listOf("Dots", "Game art", "Your picture", "Lit")

    val mode = MutableStateFlow(LIT)
    /** Bumped when your picture changes (so it's loaded again). */
    val version = MutableStateFlow(0)
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("backdrop", Context.MODE_PRIVATE)
    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        // Lit arrived as the new look: the dots move over to it, once (other choices stay).
        if (!p.getBoolean("lit_v1", false)) {
            if (p.getInt("mode", DOTS) == DOTS) p.edit().putInt("mode", LIT).apply()
            p.edit().putBoolean("lit_v1", true).apply()
        }
        // The dots are no longer offered: anyone still on them moves to Lit.
        if (p.getInt("mode", LIT) == DOTS) p.edit().putInt("mode", LIT).apply()
        mode.value = p.getInt("mode", LIT).let { if (it == PICTURE && !file(c).exists()) LIT else it }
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
internal fun BackdropPicture(picture: Any?, tilt: Tilt? = null) {
    // In daylight the picture shows a little more, so it isn't lost in the glare.
    val bright = RoomLight.brightness()
    Crossfade(picture, animationSpec = tween(450), label = "backdrop") { p ->
        if (p != null) Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current).data(p).build(),
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = 0.5f + 0.15f * bright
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
