package com.nerfherder.walkthor.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Waking the Thor from sleep (not starting up): light opens outward from where the two screens
 * meet, up the top screen ([hingeAtBottom]) and down the bottom one at the same time, with a
 * faint warm glow at the seam that fades as it opens. Under a second; nothing otherwise.
 */
@Composable
fun WakeGreeting(hingeAtBottom: Boolean) {
    val awake by rememberScreenAwake()
    val t = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(awake) {
        if (!awake) {
            // Black already as the screen goes off, so the first thing it shows on waking is black
            // (it used to show the screen as it was for a moment, then go black, then open).
            t.snapTo(0f)
        } else if (t.value < 1f) {
            t.animateTo(1f, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.CubicBezierEasing(0.45f, 0f, 0.25f, 1f)))
        }
    }
    val p = t.value
    if (p >= 1f) return
    androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
        // How far the light has opened from the seam (0 at the seam, 1 the far edge), with a soft edge.
        val open = p * 1.3f - 0.3f
        val soft = 0.3f
        // Fractions measured from the seam, turned into this screen's top-to-bottom.
        fun y(fromSeam: Float) = (if (hingeAtBottom) 1f - fromSeam else fromSeam).coerceIn(0f, 1f)
        val clearTo = open.coerceIn(0f, 1f)
        val blackFrom = (open + soft).coerceIn(0f, 1f)
        val stops = if (hingeAtBottom) arrayOf(
            0f to Color.Black, y(blackFrom) to Color.Black, y(clearTo) to Color.Transparent, 1f to Color.Transparent,
        ) else arrayOf(
            0f to Color.Transparent, y(clearTo) to Color.Transparent, y(blackFrom) to Color.Black, 1f to Color.Black,
        )
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(*stops))
        // The warm glow at the seam, strongest halfway through.
        val warmth = 0.22f * kotlin.math.sin(Math.PI.toFloat() * p)
        val glow = Color(0xFFFFBE78).copy(alpha = warmth)
        val glowStops = if (hingeAtBottom) arrayOf(0f to Color.Transparent, 0.65f to Color.Transparent, 1f to glow)
            else arrayOf(0f to glow, 0.35f to Color.Transparent, 1f to Color.Transparent)
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(*glowStops))
    }
}
