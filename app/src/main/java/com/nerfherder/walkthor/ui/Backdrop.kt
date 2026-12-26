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
 * What's behind your games is always the chosen game's own art. (There used to be a choice: this
 * lets go of the picture and setting kept for it.)
 */
internal object Backdrop {
    fun forgetOld(c: Context) {
        runCatching {
            c.filesDir.listFiles { f -> f.name.startsWith("backdrop") }?.forEach { it.delete() }
            c.deleteSharedPreferences("backdrop")
        }
    }
}

/** How much of the art shows behind your games on the bottom screen: a hint of it, so it doesn't colour everything. */
internal const val BACKDROP_ART = 0.20f

/** Over a picture that's this screen's own: it shows between the two fine rules, black above the header's and by the name. */
private val BETWEEN_RULES = Brush.verticalGradient(0.10f to Color.Black, 0.5f to Color.Black.copy(alpha = 0.12f), 0.66f to Color.Black.copy(alpha = 0.12f), 0.92f to Color.Black)

/**
 * The bottom screen's picture ([picture] null: none): the game's art, as one with the top
 * screen's (see ArtLayer), fading from one game's to the next.
 */
@Composable
internal fun BackdropPicture(picture: Any?, tilt: Tilt? = null) {
    Crossfade(picture, animationSpec = tween(450), label = "backdrop") { p ->
        // Your wall of apps, behind them: as faint as a game's art, and just where it is when it lights up (see LitWall).
        if (p is androidx.compose.ui.graphics.ImageBitmap) Box(Modifier.fillMaxSize()) {
            androidx.compose.foundation.Image(
                p, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = BACKDROP_ART },
            )
            Box(Modifier.fillMaxSize().background(BETWEEN_RULES))
        } else if (p != null) Box(Modifier.fillMaxSize()) {
            // Black where the name is.
            var whole by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            ArtLayer(
                p, top = false, tilt, onWhole = { whole = it },
                tint = if (p is Uri) backdropTint(rememberArtColor(p, Color.White)) else null,
            ) { BACKDROP_ART }
            Box(
                Modifier.fillMaxSize().background(
                    // (Running on from the top screen, it isn't dark where the two meet.)
                    if (whole) Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.16f), 0.5f to Color.Black.copy(alpha = 0.10f), 0.92f to Color.Black)
                    else BETWEEN_RULES,
                ),
            )
        }
    }
}
