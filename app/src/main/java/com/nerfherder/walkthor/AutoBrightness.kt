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

    /** The room's light as the sensor last gave it. */
    @Volatile private var lux = Float.NaN
    private var sensor: Sensor? = null

    // The sensor only speaks when the light changes (walk into a lit room: a reading or two, then
    // nothing while it stays lit). So the level follows the last reading on a steady beat of its
    // own, rather than moving only when a reading comes in, which could leave it short of the room.
    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            lux = e.values.firstOrNull() ?: return
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private const val TICK_MS = 500L

    private val tick = object : Runnable {
        override fun run() {
            val h = handler ?: return
            if (!screenOn) return // (started again when the screen comes back on)
            h.postDelayed(this, TICK_MS)
            val c = context ?: return
            val l = lux
            if (l.isNaN()) return
            val target = levelFor(l)
            smoothed = when {
                smoothed.isNaN() -> target
                // Brighter quickly (lights on: seconds), dimmer gently (not at every shadow).
                target > smoothed -> smoothed + (target - smoothed) * 0.35f
                else -> smoothed + (target - smoothed) * 0.12f
            }
            if (kotlin.math.abs(target - smoothed) < 0.01f) smoothed = target
            val now = SystemClock.uptimeMillis()
            if (now - statusAt > 1_000L) {
                statusAt = now
                status.value = "Room ${l.toInt()} lux → ${(target * 100).toInt()}% · last changed $lastSet"
            }
            // Worth changing: a visible step (or the last bit of the way), and not too soon after the last.
            val first = applied.isNaN()
            val step = kotlin.math.abs(smoothed - applied)
            if (!first && (step < 0.03f && !(smoothed == target && step > 0.005f) || now - appliedAt < 1_500L)) return
            if (MemoryWatch.yielding) return
            applied = smoothed; appliedAt = now
            lastSet = java.text.SimpleDateFormat("h:mm:ss a", java.util.Locale.US).format(java.util.Date()) + " to ${(smoothed * 100).toInt()}%" +
                (if (!ScreenControls.canSetTop(c)) " (bottom only: top needs Modify system settings)" else "")
            runCatching { ScreenControls.setTop(c, smoothed) }
            runCatching { ScreenControls.setBottom(c, smoothed) }
            top.value = smoothed; bottom.value = smoothed
        }
    }

    private val screens = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
            if (screenOn) {
                // Back on: the room may have changed, so a fresh reading, and it counts at once.
                smoothed = Float.NaN; applied = Float.NaN; lux = Float.NaN
                val sm = manager; val s = sensor; val h = handler
                if (sm != null && s != null && h != null) {
                    sm.unregisterListener(listener)
                    sm.registerListener(listener, s, SensorManager.SENSOR_DELAY_NORMAL, h)
                    h.removeCallbacks(tick); h.post(tick)
                }
            } else handler?.removeCallbacks(tick)
        }
    }

    /** Starts following the light (if it's on). From WalkThor's service, so it works in games too. */
    @Synchronized fun start(c: Context) {
        load(c)
        if (!enabled.value || thread != null) return
        val app = c.applicationContext
        val sm = app.getSystemService(SensorManager::class.java) ?: return
        val sensor = findSensor(sm) ?: run {
            status.value = "This Thor doesn’t show Android a light sensor, so it can’t follow the room (Diagnostics lists the sensors it does show)"
            return
        }
        context = app
        val t = HandlerThread("Auto brightness").apply { start() }
        thread = t
        handler = Handler(t.looper)
        manager = sm
        smoothed = Float.NaN; applied = Float.NaN; lux = Float.NaN
        this.sensor = sensor
        screenOn = true
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, handler)
        handler?.post(tick)
        runCatching {
            app.registerReceiver(screens, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }, null, handler)
        }
    }

    /**
     * The light sensor: Android's usual one, else its wake-up kind, else any sensor whose maker
     * calls it a light sensor (some devices list theirs under a type of their own).
     */
    private fun findSensor(sm: SensorManager): Sensor? =
        sm.getDefaultSensor(Sensor.TYPE_LIGHT)
            ?: runCatching { sm.getDefaultSensor(Sensor.TYPE_LIGHT, true) }.getOrNull()
            ?: sm.getSensorList(Sensor.TYPE_ALL).firstOrNull { it.type == Sensor.TYPE_LIGHT }
            ?: sm.getSensorList(Sensor.TYPE_ALL).firstOrNull { s ->
                val t = "${s.stringType} ${s.name}".lowercase()
                ("light" in t || "ambient" in t || "als" in t.split(' ', '_', '.', '-')) && "proximity" !in t
            }

    /** Every sensor Android shows WalkThor, for Diagnostics. */
    fun sensorsText(c: Context): String = runCatching {
        val sm = c.getSystemService(SensorManager::class.java) ?: return@runCatching "none"
        val all = sm.getSensorList(Sensor.TYPE_ALL)
        if (all.isEmpty()) "none" else all.joinToString("; ") { "${it.name} (${it.stringType})" } +
            " · using: " + (findSensor(sm)?.name ?: "none")
    }.getOrDefault("couldn’t list them")

    @Synchronized fun stop(c: Context) {
        handler?.removeCallbacks(tick)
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
