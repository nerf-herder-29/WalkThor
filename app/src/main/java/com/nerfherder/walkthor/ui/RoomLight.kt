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
 * The room's light, from the Thor's light sensor: in the dark the screens get dimmer and their
 * whites warmer (black stays true black), in daylight the bottom screen's art shows a bit more.
 * It follows slowly, like a good TV. Only while a WalkThor screen is showing; off in Settings.
 */
object RoomLight {
    /** 0: a dark room, about 0.5: indoors, 1: daylight. */
    val level = MutableStateFlow(0.5f)
    val enabled = MutableStateFlow(true)

    private fun prefs(c: Context) = c.getSharedPreferences("room_light", Context.MODE_PRIVATE)
    fun load(c: Context) { enabled.value = prefs(c).getBoolean("on", true) }
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        enabled.value = on
        if (!on) level.value = 0.5f
    }

    private var users = 0
    private var manager: SensorManager? = null
    private var smoothed = Float.NaN
    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val lux = e.values.firstOrNull() ?: return
            // On a log scale: about 5 lux and under is dark, 50 a dim room, 300 a lit one, 2000+ daylight.
            val target = ((kotlin.math.log10(lux + 1f) - 0.7f) / 2.6f).coerceIn(0f, 1f)
            smoothed = if (smoothed.isNaN()) target else smoothed + (target - smoothed) * 0.04f
            // Small steps aren't worth a redraw.
            if (kotlin.math.abs(smoothed - level.value) > 0.01f) level.value = smoothed
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    @Synchronized private fun start(c: Context) {
        if (users++ > 0) return
        val sm = c.applicationContext.getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        manager = sm
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    @Synchronized private fun stop() {
        if (users == 0) return
        if (--users > 0) return
        manager?.unregisterListener(listener)
        manager = null
    }

    /** How dark the room is, 0 (not) to 1 (very), while this screen is showing. */
    @Composable
    fun darkness(): Float {
        val context = LocalContext.current
        val on by enabled.collectAsState()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(on, lifecycle) {
            load(context)
            if (!on) return@DisposableEffect onDispose { }
            var running = false
            fun update() {
                val want = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (want && !running) { start(context); running = true }
                else if (!want && running) { stop(); running = false }
            }
            val observer = LifecycleEventObserver { _, _ -> update() }
            lifecycle.addObserver(observer)
            update()
            onDispose { lifecycle.removeObserver(observer); if (running) stop() }
        }
        val l by level.collectAsState()
        return if (on) ((0.35f - l) / 0.35f).coerceIn(0f, 1f) else 0f
    }

    /** How bright the room is, 0 (not) to 1 (daylight). */
    @Composable
    fun brightness(): Float {
        val on by enabled.collectAsState()
        val l by level.collectAsState()
        return if (on) ((l - 0.7f) / 0.3f).coerceIn(0f, 1f) else 0f
    }
}

/**
 * This screen, adjusted to the room: in the dark its whites go warm and everything a little
 * dimmer. Multiplied, so true black stays true black.
 */
@Composable
fun roomLightModifier(): Modifier {
    val d = RoomLight.darkness()
    if (d <= 0f) return Modifier
    val warm = Color(red = 1f, green = 1f - 0.12f * d, blue = 1f - 0.26f * d)
    val dim = 1f - 0.22f * d
    val tint = Color(warm.red * dim, warm.green * dim, warm.blue * dim)
    return Modifier.drawWithContent {
        drawContent()
        drawRect(tint, blendMode = BlendMode.Multiply)
    }
}

/**
 * Waking the Thor from sleep (not starting up): light opens outward from where the two screens
 * meet, up the top screen ([hingeAtBottom]) and down the bottom one at the same time, with a
 * faint warm glow at the seam that fades as it opens. About two seconds; nothing otherwise.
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
            t.animateTo(1f, androidx.compose.animation.core.tween(1_800, easing = androidx.compose.animation.core.CubicBezierEasing(0.45f, 0f, 0.25f, 1f)))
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
