package com.nerfherder.walkthor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Adaptive brightness for both screens. Android's own only follows the light for the top screen;
 * with this on, WalkThor reads the Thor's light sensor and sets both screens from it, the top
 * through Android's brightness and the bottom as WalkThor's quick controls do. Smoothed and
 * spaced out (a change only when it's worth seeing, at most every few seconds) so the screens
 * don't flicker and the bottom screen's helper isn't run all the time. Paused while the screen's
 * off, and while memory is critical.
 */
object AutoBrightness {
    private const val PREFS = "auto_brightness"
    val enabled = MutableStateFlow(false)

    /** Each screen's brightness as WalkThor last set or read it (0–1), for the top screen's readout. */
    val top = MutableStateFlow<Float?>(null)
    val bottom = MutableStateFlow<Float?>(null)

    /** What it's doing, for Settings and Diagnostics: the room's light, the level it's aiming for, and the last change. */
    val status = MutableStateFlow("Waiting for the light sensor")
    private var statusAt = 0L
    private var lastSet = "not yet"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun load(c: Context) { enabled.value = prefs(c).getBoolean("on", false) }

    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        enabled.value = on
        val app = c.applicationContext
        if (on) start(app) else stop(app)
    }

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var manager: SensorManager? = null
    private var smoothed = Float.NaN
    private var applied = Float.NaN
    private var appliedAt = 0L
    private var context: Context? = null
    @Volatile private var screenOn = true

    /** Lux to brightness: about 6% in the dark, half in a lit room, full in daylight. */
    private fun levelFor(lux: Float): Float {
        val t = (kotlin.math.log10(lux + 1f) / 3.4f).coerceIn(0f, 1f)
        return 0.06f + 0.94f * t
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val c = context ?: return
            if (!screenOn) return
            val lux = e.values.firstOrNull() ?: return
            val target = levelFor(lux)
            smoothed = if (smoothed.isNaN()) target else smoothed + (target - smoothed) * 0.15f
            val now = SystemClock.uptimeMillis()
            if (now - statusAt > 1_000L) {
                statusAt = now
                status.value = "Room ${lux.toInt()} lux → ${(smoothed * 100).toInt()}% · last changed $lastSet"
            }
            // Worth changing: a visible step, and not too soon after the last.
            val first = applied.isNaN()
            if (!first && (kotlin.math.abs(smoothed - applied) < 0.04f || now - appliedAt < 4_000L)) return
            if (MemoryWatch.yielding) return
            applied = smoothed; appliedAt = now
            lastSet = java.text.SimpleDateFormat("h:mm:ss a", java.util.Locale.US).format(java.util.Date()) + " to ${(smoothed * 100).toInt()}%" +
                (if (!ScreenControls.canSetTop(c)) " (bottom only: top needs Modify system settings)" else "")
            runCatching { ScreenControls.setTop(c, smoothed) }
            runCatching { ScreenControls.setBottom(c, smoothed) }
            top.value = smoothed; bottom.value = smoothed
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private val screens = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
            // Back on: the room may have changed, so the next reading counts at once.
            if (screenOn) { smoothed = Float.NaN; applied = Float.NaN }
        }
    }

    /** Starts following the light (if it's on). From WalkThor's service, so it works in games too. */
    @Synchronized fun start(c: Context) {
        load(c)
        if (!enabled.value || thread != null) return
        val app = c.applicationContext
        val sm = app.getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: run { status.value = "No light sensor found"; return }
        context = app
        val t = HandlerThread("Auto brightness").apply { start() }
        thread = t
        handler = Handler(t.looper)
        manager = sm
        smoothed = Float.NaN; applied = Float.NaN
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, handler)
        runCatching {
            app.registerReceiver(screens, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }, null, handler)
        }
    }

    @Synchronized fun stop(c: Context) {
        manager?.unregisterListener(listener)
        runCatching { c.applicationContext.unregisterReceiver(screens) }
        thread?.quitSafely()
        thread = null; handler = null; manager = null
    }

    /** The current levels, read once (not on the main thread) for the readout. */
    fun read(c: Context) {
        // (The bottom screen's level can mean starting the Thor's helper: not while memory's critical.)
        if (MemoryWatch.yielding) return
        if (top.value == null) top.value = runCatching { ScreenControls.top(c) }.getOrNull()
        if (bottom.value == null) bottom.value = runCatching { ScreenControls.bottom(c) }.getOrNull()
    }
}
