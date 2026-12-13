package com.nerfherder.walkthor.data

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.InputDevice

/**
 * Little rumbles that go with WalkThor's sounds: a tick as you move between games, a bump as a
 * disc or cartridge lands, a firmer one when it's sent up or down. One switch (Settings › Sound)
 * covers these and the WalkThor keyboard's taps.
 */
object Haptics {
    enum class Kind(val ms: Long, val amplitude: Int) {
        TICK(18, 120), PICK(32, 180), SEND(50, 240), LAND_DISC(45, 210), LAND_CART(65, 255),
        /** The end of a row: firmer than a tick. */
        EDGE(28, 230),
        /** Into another system's games: between a tick and a pick. */
        SECTION(24, 160),
        /** A key of the WalkThor keyboard. */
        KEY(20, 140),
    }

    private fun prefs(c: Context) = c.getSharedPreferences("haptics", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("on", on).apply()

    @Volatile private var motors: List<Vibrator>? = null
    @Volatile private var lastTick = 0L

    /** The device's own motor and the built-in controller's (looked for once). */
    private fun motors(c: Context): List<Vibrator> = motors ?: buildList {
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) c.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator?.let(::add)
            else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)?.let(::add)
        }
        runCatching {
            InputDevice.getDeviceIds().forEach { id ->
                val d = InputDevice.getDevice(id) ?: return@forEach
                if ((d.sources and InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD) return@forEach
                if (Build.VERSION.SDK_INT >= 31) d.vibratorManager.vibratorIds.forEach { v -> add(d.vibratorManager.getVibrator(v)) }
                else @Suppress("DEPRECATION") add(d.vibrator)
            }
        }
    }.filter { runCatching { it.hasVibrator() }.getOrDefault(false) }.also { if (it.isNotEmpty()) motors = it }

    fun play(c: Context, kind: Kind) {
        if (!enabled(c)) return
        if (kind == Kind.TICK) {
            // Holding the D-pad: not a buzz for every game that flies past.
            val now = SystemClock.uptimeMillis()
            if (now - lastTick < 90) return
            lastTick = now
        }
        motors(c.applicationContext).forEach { m ->
            runCatching {
                val amp = if (m.hasAmplitudeControl()) kind.amplitude else VibrationEffect.DEFAULT_AMPLITUDE
                @Suppress("DEPRECATION")
                m.vibrate(VibrationEffect.createOneShot(kind.ms, amp), android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
            }
        }
    }

    /** The rumble that goes with one of WalkThor's sounds (played even with the sounds off). */
    fun forSound(c: Context, sound: UiSounds.Kind) {
        val kind = when (sound) {
            UiSounds.Kind.MOVE, UiSounds.Kind.TAB -> Kind.TICK
            UiSounds.Kind.PICK -> Kind.PICK
            UiSounds.Kind.LAUNCH -> Kind.SEND
            UiSounds.Kind.DROP_LAND_DISC -> Kind.LAND_DISC
            UiSounds.Kind.DROP_LAND_CART -> Kind.LAND_CART
            UiSounds.Kind.EDGE -> Kind.EDGE
            UiSounds.Kind.SECTION -> Kind.SECTION
            else -> null
        } ?: return
        play(c, kind)
    }
}
