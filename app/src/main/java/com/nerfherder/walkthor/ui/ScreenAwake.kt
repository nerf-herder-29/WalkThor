package com.nerfherder.walkthor.ui

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Whether the screen this is drawn on is on. Animations that redraw every frame (the top screen's
 * light, the bubbles' bob) stop while it isn't: a screen that's off or asleep stops taking frames,
 * and an app still drawing to it waits for the next one with its screens stuck, so Android said
 * WalkThor wasn't responding (seen when the screen turned off, and when idle on the games screen).
 */
@Composable
fun rememberScreenAwake(): State<Boolean> {
    val context = LocalContext.current
    val view = LocalView.current
    val awake = remember { mutableStateOf(true) }
    DisposableEffect(view) {
        val dm = context.getSystemService(DisplayManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        fun check() {
            val display = view.display
            val on = (display == null || display.state == Display.STATE_ON) && pm?.isInteractive != false
            if (awake.value != on) awake.value = on
        }
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) = check()
        }
        val screen = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) = check()
        }
        check()
        runCatching { dm?.registerDisplayListener(listener, Handler(Looper.getMainLooper())) }
        runCatching {
            context.registerReceiver(screen, android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_SCREEN_OFF)
                addAction(android.content.Intent.ACTION_SCREEN_ON)
            })
        }
        onDispose {
            runCatching { dm?.unregisterDisplayListener(listener) }
            runCatching { context.unregisterReceiver(screen) }
        }
    }
    return awake
}

/**
 * Whether you've left WalkThor alone for a while (20 seconds without a press or touch). Anything
 * that moves on its own stops then, so nothing is mid-frame when the screen times out and turns
 * off: a screen turning off stops taking frames, and a frame being drawn just then left WalkThor
 * stuck waiting for it (Android said it wasn't responding).
 */
object UserIdle {
    private const val AFTER_MS = 20_000L
    val idle = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val main = Handler(Looper.getMainLooper())
    private val check = Runnable { idle.value = true }
    /** Nothing pressed for a minute (see AtRest). */
    val long = kotlinx.coroutines.flow.MutableStateFlow(false)
    private const val LONG_MS = 60_000L
    private val checkLong = Runnable { long.value = true }

    /** A press, a touch or a stick: not idle, for another 20 seconds. */
    fun poke() {
        AtRest.poke()
        if (idle.value) idle.value = false
        if (long.value) long.value = false
        main.removeCallbacks(checkLong)
        main.postDelayed(checkLong, LONG_MS)
        main.removeCallbacks(check)
        main.postDelayed(check, AFTER_MS)
    }
}

/** Whether things that move on their own should move: the screen's on and you're not idle. */
@Composable
fun rememberMotionAllowed(): Boolean {
    val awake by rememberScreenAwake()
    val idle by UserIdle.idle.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { UserIdle.poke() }
    return awake && !idle
}
