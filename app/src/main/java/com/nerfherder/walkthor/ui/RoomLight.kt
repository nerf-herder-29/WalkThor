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
 * Waking the Thor from sleep (not starting up): this screen fades up from black as a soft band of
 * light sweeps across it, the top screen first, then the bottom ([delayMs]), as one sweep down
 * the two. Under a second; nothing at all otherwise.
 */
@Composable
fun WakeGreeting(delayMs: Int = 0) {
    val awake by rememberScreenAwake()
    val wasAwake = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    val t = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(awake) {
        if (awake && !wasAwake.value) {
            t.snapTo(0f)
            kotlinx.coroutines.delay(delayMs.toLong())
            t.animateTo(1f, androidx.compose.animation.core.tween(750, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        wasAwake.value = awake
    }
    val v = t.value
    if (v >= 1f) return
    androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
        // Black lifting away...
        drawRect(Color.Black.copy(alpha = (1f - v * 1.4f).coerceIn(0f, 1f)))
        // ...as a band of light passes, from the top left down to the bottom right.
        val w = size.width; val h = size.height
        val c = -0.3f + v * 1.6f
        val band = androidx.compose.ui.graphics.Brush.linearGradient(
            0f to Color.Transparent,
            (c - 0.12f).coerceIn(0f, 1f) to Color.Transparent,
            c.coerceIn(0f, 1f) to Color.White.copy(alpha = 0.16f * (1f - v)),
            (c + 0.12f).coerceIn(0f, 1f) to Color.Transparent,
            1f to Color.Transparent,
            start = androidx.compose.ui.geometry.Offset(0f, 0f), end = androidx.compose.ui.geometry.Offset(w, h),
        )
        drawRect(band)
    }
}

