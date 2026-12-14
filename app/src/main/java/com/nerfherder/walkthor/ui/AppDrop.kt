package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Opening an app as a game opens: its icon falls off the top screen and lands on the bottom one,
 * where it waits for up or down. Up: it goes back up, lands where it was, and the app opens up
 * there out of it. Down: the app opens right there out of it.
 *
 * The two screens are two activities, so what each one shows is shared here.
 */
object AppDrop {
    enum class Stage {
        /** Leaving the top screen (and gone from it while you choose). */
        FALL,
        /** Coming back up into its place on the top screen (opening there, or put back). */
        RISE,
        /** Back in its place on the top screen without coming up (it opened below). */
        BACK,
    }

    class Drop(val pkg: String, val stage: Stage)

    val now = MutableStateFlow<Drop?>(null)

    /** Where an app's icon is on a screen (by display), so its launch screen opens out of it. */
    class Spot(val pkg: String, val bounds: Rect, val round: Boolean)
    val spots = java.util.concurrent.ConcurrentHashMap<Int, Spot>()

    /** The lift and fall off the top screen. */
    const val FALL_MS = 720
    /** How long after A it lands on the bottom screen (it comes in as it leaves the top one). */
    const val LAND_DELAY_MS = 600L
    const val LAND_MS = 440
    const val RISE_MS = 440

    fun set(pkg: String, stage: Stage) {
        val d = Drop(pkg, stage)
        now.value = d
        if (stage != Stage.FALL) {
            // Done with once it's back (the launch screen covers it by then if it's opening up there).
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (now.value === d) now.value = null }, 2_000)
        }
    }

    /** Overshoots a little and settles: a landing. */
    val Land = Easing { x ->
        val c1 = 1.5f
        val c3 = c1 + 1f
        val y = x - 1f
        1f + c3 * y * y * y + c1 * y * y
    }

    fun ramp(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
    fun inOut(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f
    fun accel(x: Float) = x * x * x
}
