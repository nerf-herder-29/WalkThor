package com.nerfherder.walkthor

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.ref.WeakReference

/**
 * "Swipe down from the top of the bottom screen to open WalkThor."
 *
 * Android blocks ordinary apps from bringing themselves to the front from the background;
 * accessibility services are allowed to, so the gesture lives in a small accessibility service
 * that lays a thin invisible strip along the top edge of the Thor's bottom screen.
 * Swiping again while WalkThor is showing puts it away. While a game is running, the service
 * also taps the game's screen once after WalkThor opens, to hand the game back Android's
 * top-app priority; see [SwipeGestureService.handBack].
 */
object SwipeLauncher {
    const val PREFS = "swipe"
    const val KEY_ENABLED = "enabled"
    /**
     * The user agreed to the in-app disclosure of what the accessibility service does.
     * ("consent3": the disclosure changed when the service started tapping the game's screen to
     * hand it back priority, so everyone is asked again.)
     */
    const val KEY_CONSENT = "consent3"

    /** The user's choice (the toggle). */
    val enabled = MutableStateFlow(false)
    /** True when the toggle is on but WalkThor's accessibility service hasn't been switched on. */
    val needsPermission = MutableStateFlow(false)

    fun init(context: Context) = refresh(context)

    fun hasConsent(context: Context) = prefs(context).getBoolean(KEY_CONSENT, false)

    fun setConsent(context: Context, agreed: Boolean) {
        prefs(context).edit().putBoolean(KEY_CONSENT, agreed).apply()
        if (!agreed) setEnabled(context, false) else refresh(context)
    }

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
        refresh(context)
    }

    /** Re-reads the settings and whether the service is on (e.g. after a trip to Settings). */
    fun refresh(context: Context) {
        enabled.value = prefs(context).getBoolean(KEY_ENABLED, false)
        needsPermission.value = enabled.value && (!hasConsent(context) || !isServiceOn(context))
        EmulatorWatch.refresh(context)
    }

    fun isServiceOn(context: Context): Boolean {
        val me = ComponentName(context, SwipeGestureService::class.java)
        val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /**
     * After WalkThor is closed for not responding or crashing, Android leaves its accessibility
     * service off (until it's switched off and on again by hand), so the drawer and the button
     * shortcuts stop working. With accessibility access on in WalkThor and AYN's system helper
     * there, this switches it off and on again itself. Not on the main thread.
     */
    fun restore(context: Context) {
        if (!prefs(context).getBoolean(KEY_ENABLED, false) || !hasConsent(context)) return
        if (SwipeGestureService.instance?.get() != null) return
        // Only after a crash or not responding (not when you switched it off in Android's settings).
        if (android.os.Build.VERSION.SDK_INT < 30) return
        val crashed = runCatching {
            context.getSystemService(android.app.ActivityManager::class.java)
                ?.getHistoricalProcessExitReasons(context.packageName, 0, 1)?.firstOrNull()?.reason
        }.getOrNull().let {
            it == android.app.ApplicationExitInfo.REASON_ANR || it == android.app.ApplicationExitInfo.REASON_CRASH ||
                it == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
        }
        if (!crashed) return
        if (!AynSystem.available()) return
        val me = ComponentName(context, SwipeGestureService::class.java).flattenToString()
        val cr = context.contentResolver
        val list = (Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').filter { it.isNotBlank() }
        val others = list.filter { ComponentName.unflattenFromString(it)?.packageName != context.packageName }
        val back = (others + me).joinToString(":")
        if ("'" in back) return
        val without = others.joinToString(":")
        // Off (if it's still listed), then on, so Android starts it afresh.
        if (list.size != others.size) {
            AynSystem.shell(if (without.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services '$without'")
            Thread.sleep(800)
        }
        AynSystem.shell("settings put secure enabled_accessibility_services '$back'")
        AynSystem.shell("settings put secure accessibility_enabled 1")
        MemoryWatch.noteFrom(context, "Accessibility access was off after a close: switched back on")
    }

    /** Opens Accessibility settings, where the user switches on "WalkThor swipe to open". */
    fun requestPermission(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Opens WalkThor's App info page (for Android's "Allow restricted settings" on sideloaded apps). */
    fun openAppInfo(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Set on the intent when WalkThor is opened by the swipe gesture. */
const val EXTRA_FROM_SWIPE = "walkthor.fromSwipe"

/** Set (to the emulator's package) when WalkThor is opened because an emulator started a game. */
const val EXTRA_FROM_EMULATOR = "walkthor.fromEmulator"

/** Where WalkThor's activity currently is, so the gesture can bring it to (or take it off) the right screen. */
object AppState {
    /** Display of the live activity, or null if none is running. */
    @Volatile var activityDisplayId: Int? = null
    /** Display WalkThor is currently in front on, or null when it's in the background. */
    @Volatile var resumedDisplayId: Int? = null
    /** The screen WalkThor's drawer is up on, if it is (see Drawer). */
    @Volatile var drawerDisplayId: Int? = null
    /** When the app last came up or went away (elapsedRealtime), to tell its effects on other apps apart. */
    @Volatile var appMovedAt = 0L
    /** Guide open in the reader, if any. */
    @Volatile var openBookId: String? = null
    @Volatile var activity: WeakReference<Activity>? = null

    /** Closes WalkThor so whatever was underneath shows again. */
    fun close() {
        activity?.get()?.finishAndRemoveTask()
    }
}

class SwipeGestureService : AccessibilityService() {

    private var strip: View? = null
    private var windowManager: WindowManager? = null
    private var attachedDisplay = -1
    private val handler = Handler(Looper.getMainLooper())

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == SwipeLauncher.KEY_ENABLED || key == SwipeLauncher.KEY_CONSENT) reattach(0)
    }

    /** Which bottom screen the strip was laid out for (id, size, on/off). */
    private var attachedSignature: String? = null

    private fun bottomSignature(): String? = DisplayHelper.bottomDisplay(this)?.let { d ->
        "${d.displayId}:${d.mode.physicalWidth}x${d.mode.physicalHeight}:${d.rotation}:${d.state == android.view.Display.STATE_OFF}"
    }

    // Displays report "changed" constantly (refresh rate, brightness, HDR, power state), especially
    // while a game starts. Only rebuild the strip when the bottom screen itself really changed,
    // so WalkThor isn't adding and removing windows while other apps are launching.
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = reattachIfChanged()
        override fun onDisplayRemoved(displayId: Int) = reattachIfChanged()
        override fun onDisplayChanged(displayId: Int) = reattachIfChanged()
    }

    private fun reattachIfChanged() {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (bottomSignature() != attachedSignature || strip == null) { detach(); attach() }
            runCatching { ControllerLock.displaysChanged(this) }
        }, 600)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = java.lang.ref.WeakReference(this)
        CrashLog.install(this)
        // Your scripts on boot, once per start of the Thor (if the boot broadcast didn't already).
        runCatching { BootScripts.onBoot(this) }
        // Your sound boost and CPU underclock, put back (after a reboot too).
        runCatching { SoundBoost.apply(this) }
        runCatching { Underclock.start(this) }
        runCatching { installWalkThorImageLoader(this) }
        runCatching { ExitHistory.collect(this) }
        runCatching { MemoryWatch.start(this) }
        runCatching { ControllerLock.restore(this) }
        // Notifications on the bottom screen: Android's banners off again, if that's switched on.
        runCatching { BottomNotifications.apply(this) }
        AynButton.load(this)
        applyEventTypes()
        // AYN puts its own stick lights back when the screen wakes: put yours back after it.
        runCatching {
            registerReceiver(screenOn, android.content.IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            })
        }
        // Stick light effects: they follow games coming and going, and the battery.
        runCatching {
            LightFx.start(this)
            registerReceiver(batteryWatch, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
        // Bring AYN's own stick-light settings in line with yours, so AYN draws yours after a wake.
        runCatching { StickLights.matchAynLater(this, 3_000) }
        // Note in the stick lights' log whenever AYN's own stick-light settings change.
        runCatching {
            for (k in listOf("joystick_light_enabled", "joystick_led_light_picker_color", "led_light_brightness_percent"))
                contentResolver.registerContentObserver(android.provider.Settings.System.getUriFor(k), false, aynLightsObserver)
        }
        // The bottom screen's dimming, if you'd turned it down.
        // (Not if the bottom screen's real brightness can be changed: then it isn't dimmed.)
        Thread({ if (!AynSystem.available()) handler.post { runCatching { BottomDim.restore(this) } } }, "WalkThor brightness check").start()
        // Start receiving button presses again if the AYN button is set to open WalkThor
        // (Android forgets this whenever the service restarts, as after a reboot).
        runCatching { setKeyWatch(com.nerfherder.walkthor.controls.ControllerInput.watching.value) }
        SwipeLauncher.prefs(this).registerOnSharedPreferenceChangeListener(prefListener)
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, handler)
        attach()
        // "Open when an emulator starts": listen for apps coming to the front only while it's on.
        EmulatorWatch.refresh(this)
        // Coming back after Android closes WalkThor: a keeper process that notices at once, and a
        // standing alarm behind it (see ComeBack).
        runCatching { bindService(Intent(this, Keeper::class.java), keeperLink, Context.BIND_AUTO_CREATE) }
        handler.removeCallbacks(standingAlarm)
        handler.post(standingAlarm)
        // What's in front on the game screen, as it was (Android only reports changes).
        runCatching { EmulatorWatch.restoreFront(this) }
        // Is the game it remembers still running? (It may have closed while WalkThor was down.)
        runCatching { EmulatorWatch.checkRestoredFront(this) }
        // Your home app back, if WalkThor stopped while it was paused for a game.
        runCatching { HomeSwap.recover(this) }
        // The bottom screen off again, if it was (before the drawer's turn: it stays down then).
        runCatching { BottomOff.afterRestart(this) }
        // If Android closed WalkThor while it was up, bring it back (see Revive).
        runCatching { Revive.onServiceStart(this) }
        // The top screen's FPS in its corner, if that's on. Closed for memory a moment ago, it
        // waits: the game is still squeezed, and putting it straight back just to have it taken
        // again is part of what makes the bottom screen flicker.
        if (MemoryWatch.closedForMemoryJustNow(this)) {
            handler.postDelayed({ runCatching { TopFps.start(this) } }, MemoryWatch.SETTLE_AFTER_KILL_MS)
        } else runCatching { TopFps.start(this) }
        handler.removeCallbacks(drawerBeat)
        handler.postDelayed(drawerBeat, 5_000)
    }

    private val keeperLink = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, service: android.os.IBinder?) = Unit
        override fun onServiceDisconnected(name: android.content.ComponentName?) = Unit
    }

    /** Pushes the standing alarm on while WalkThor's running (see ComeBack.arm). */
    private val standingAlarm = object : Runnable {
        override fun run() {
            ComeBack.arm(this@SwipeGestureService, 12_000)
            handler.postDelayed(this, 5_000)
        }
    }

    /** While the drawer is up during a game, note it, so it can come back if Android closes WalkThor. */
    private val drawerBeat = object : Runnable {
        override fun run() {
            if (Drawer.shown.value && GameFocus.gameRunning.value) runCatching { Revive.heartbeat(this@SwipeGestureService, drawer = true) }
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Only heard while the controller's locked to a screen: which window has focus changed.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) { runCatching { ControllerLock.onWindowsChanged(this) }; return }
        runCatching { ControllerLock.onAppFront(this, event) }
        runCatching { ButtonTest.onWindow(event) }
        // Only ever subscribed to while "Open when an emulator starts" is on (see applyEventTypes).
        // Never let a bad event take the service down: Android turns off an accessibility
        // service that keeps crashing, and WalkThor would lose its access.
        runCatching { EmulatorWatch.noteFront(this, event) }
        // "Open the trackpad with a browser".
        runCatching { BrowserPad.onFront(this, event) }
        // "Bottom screen off while a game plays": a game coming up or going.
        if (EmulatorWatch.frontKnown.value) runCatching { BottomOff.gameFront(this) }
        val started = try { EmulatorWatch.onEvent(this, event) } catch (_: Throwable) { null } ?: return
        runCatching { openForGame(started) }
    }

    /**
     * Listens for apps coming to the front (and the running emulator's notifications) only while
     * "Open when an emulator starts" is on; otherwise just the minimum, as before.
     */
    fun applyEventTypes() {
        val info = serviceInfo ?: return
        // Which app is in front, and nothing more: never notifications.
        // With the controller locked to a screen: also which window has focus (never what's in it).
        val lock = ControllerLock.locked.value != null
        val want = AccessibilityEvent.TYPE_ANNOUNCEMENT or AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            (if (lock) AccessibilityEvent.TYPE_WINDOWS_CHANGED else 0)
        // Never other apps' screen contents (an older version read your frontend's screen).
        val windowsFlag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        val flags = (info.flags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv())
            .let { if (lock) it or windowsFlag else it and windowsFlag.inv() }
        // While detecting, every app switch counts: don't let Android merge quick ones together
        // (a fast emulator launch could otherwise be missed).
        // The AYN button needs every switch too: Cocoon updates its own screen within a second of a
        // game starting, and with merging only that update arrived, so the game was never seen.
        val timeout = if (EmulatorWatch.active.value || AynButton.on || lock) 0L else 1000L
        if (info.eventTypes != want || info.notificationTimeout != timeout || info.flags != flags) {
            info.eventTypes = want
            info.notificationTimeout = timeout
            info.flags = flags
            serviceInfo = info
        }
    }

    /** An emulator just started a game: bring WalkThor up on the bottom screen (it then works out the game). */
    private fun openForGame(session: EmulatorWatch.Session) {
        val bottom = DisplayHelper.bottomDisplay(this)?.displayId ?: return
        // It draws on the bottom screen itself.
        if (EmulatorWatch.bothScreensGameShowing(this)) return
        // With the AYN button set up, as the drawer (Cocoon stays put underneath).
        // Already showing there: it picks the new game up by itself.
        if (Drawer.shown.value || AppState.resumedDisplayId == bottom) return
        openForGameNow(session, bottom)
    }

    private fun openForGameNow(session: EmulatorWatch.Session, bottom: Int) {
        if (AynButton.on) {
            if (!Drawer.shown.value && AppState.resumedDisplayId != bottom) openDrawerOrApp(bottom)
            return
        }
        if (AppState.resumedDisplayId == bottom) return
        val intent = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(DisplayHelper.EXTRA_RELAUNCHED, true)
            .putExtra(EXTRA_FROM_EMULATOR, session.pkg)
        // No window animation: it appears at once, black, and WalkThor zooms in inside it (see MainActivity).
        runCatching { startActivity(intent, ActivityOptions.makeCustomAnimation(this, 0, 0).setLaunchDisplayId(bottom).toBundle()) }
    }

    /**
     * Controls screen, "Show presses": while on, Android hands this service each button press
     * just before the game gets it, so the diagram can light up. Every press is passed straight
     * on (never kept or blocked). Switched on only while that screen is open with the option on.
     * Returns false if Android hasn't given the service this ability (switch it off and on again).
     */
    fun setKeyWatch(on: Boolean): Boolean {
        val info = serviceInfo ?: return false
        val can = (info.capabilities and android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS) != 0
        if (on && !can) return false
        val flag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        // Also kept on while the AYN button opens WalkThor, or a button test is running.
        val keep = on || AynButton.on || ButtonTest.active || Shortcuts.wantsKeys(this) || CloseCountdown.active
        val wanted = if (keep) info.flags or flag else info.flags and flag.inv()
        if (wanted != info.flags) {
            info.flags = wanted
            serviceInfo = info
        }
        if (!on) com.nerfherder.walkthor.controls.ControllerInput.clear()
        return true
    }

    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        com.nerfherder.walkthor.ui.UserIdle.poke()
        runCatching { ButtonTest.onKey(event) }
        // Every press, wherever it ends up: the glyphs on the top screen show it (see KeyPresses).
        runCatching { com.nerfherder.walkthor.ui.KeyPresses.note(event) }
        // The AYN button opens WalkThor instead of AYN's drawer (when that's switched on). Only
        // that button is ever kept from going on; everything else passes straight through.
        // The controller's Home button (not the AYN button): whatever it does goes on as usual (in
        // Cocoon, its app switcher), and the drawer gets out of the way so you can see it.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_HOME && !AynButton.isAynButton(event) &&
            event.action == android.view.KeyEvent.ACTION_DOWN && Drawer.shown.value
        ) {
            handler.post { runCatching { Drawer.hide(); AynButton.note("Home button → drawer put away") } }
        }
        // The Back that WalkThor sent on itself (a Back press with no D-pad combination): goes
        // straight through, and isn't counted again.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && passBack > 0 &&
            event.deviceId == android.view.KeyCharacterMap.VIRTUAL_KEYBOARD && android.os.SystemClock.uptimeMillis() < passBackUntil
        ) {
            if (event.action == android.view.KeyEvent.ACTION_UP) passBack--
            return false
        }
        // A D-pad press that was part of a combination: its release is kept too.
        if (event.action == android.view.KeyEvent.ACTION_UP && comboKeys.remove(event.keyCode)) return true
        // Back let go after being held back for the combinations. Checked before the countdown
        // below, which keeps releases to itself. No direction pressed: Back goes on as usual now.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP && backHeldBack) {
            backHeldBack = false
            runCatching { ComboGrab.release() }
            if (!comboUsed && !CloseCountdown.active) sendBack()
            return true
        }
        // "Closing all apps" is counting down: Back, B or Select cancel it. Those presses go
        // nowhere else (the game is hidden under the black anyway).
        if (CloseCountdown.active) {
            val k = event.keyCode
            if (k == android.view.KeyEvent.KEYCODE_BACK || k == android.view.KeyEvent.KEYCODE_BUTTON_B ||
                k == android.view.KeyEvent.KEYCODE_BUTTON_SELECT
            ) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    AynButton.lastBackAt = 0L
                    CloseCountdown.cancel()
                }
                return true
            }
        }
        // Back pressed twice quickly: its shortcut, if it has one. Both presses still go on as usual.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_DOWN &&
            event.repeatCount == 0 && Shortcuts.get(this, Shortcuts.Trigger.BACK_DOUBLE) != Shortcuts.Action.NOTHING
        ) {
            val t = android.os.SystemClock.uptimeMillis()
            if (t - AynButton.lastBackAt < AynButton.DOUBLE_BACK_MS) {
                AynButton.lastBackAt = 0L
                handler.post { runCatching { Shortcuts.fire(this, Shortcuts.Trigger.BACK_DOUBLE) } }
            } else {
                AynButton.lastBackAt = t
            }
        }
        // Back + a D-pad direction. While any combination is set, Back is held back until it's let
        // go (so a combination doesn't also do Back in the game); without a direction it's sent
        // on then. The direction pressed with it is kept from the app too.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0 && !backHeldBack && Shortcuts.anyCombo(this)) {
                backHeldBack = true
                comboUsed = false
                // The controller is kept from the game until Back is let go; the D-pad's
                // directions (sent as movement, not presses) are read there.
                runCatching { ComboGrab.grab(this) { code -> combo(code) } }
                    .onFailure { AynButton.note("couldn't take the controller for Back + D-pad (${it.javaClass.simpleName})") }
            }
            if (backHeldBack) return true
        }
        if (backHeldBack && event.action == android.view.KeyEvent.ACTION_DOWN) {
            Shortcuts.comboFor(event.keyCode)?.let {
                comboKeys += event.keyCode
                if (event.repeatCount == 0) combo(event.keyCode)
                return true
            }
        }
        if (AynButton.on && AynButton.isAynButton(event)) {
            // A tap, a double tap and a hold each do what Settings → Shortcuts says. A tap waits a
            // moment for a possible second one before acting. Only AYN's software can open AYN's
            // own drawer, so when the double tap is left to AYN, its second press goes straight on,
            // untouched. Never lets a problem here take the service (and with it the button) down.
            val now = android.os.SystemClock.uptimeMillis()
            // Held: its shortcut. The press then does nothing else.
            if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                Shortcuts.get(this, Shortcuts.Trigger.AYN_HOLD) != Shortcuts.Action.NOTHING
            ) {
                AynButton.held = false
                handler.removeCallbacks(aynHold)
                handler.postDelayed(aynHold, AynButton.HOLD_MS)
            }
            if (event.action == android.view.KeyEvent.ACTION_UP) handler.removeCallbacks(aynHold)
            if (AynButton.held) {
                if (event.action == android.view.KeyEvent.ACTION_UP) { AynButton.held = false; AynButton.passing = false; AynButton.doubled = false }
                return true
            }
            when (event.action) {
                android.view.KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    val second = now - AynButton.lastTapAt < AynButton.DOUBLE_TAP_MS
                    val toAyn = Shortcuts.get(this, Shortcuts.Trigger.AYN_DOUBLE) == Shortcuts.Action.AYN_DRAWER
                    AynButton.passing = second && toAyn
                    AynButton.doubled = second && !toAyn
                    if (second) {
                        handler.removeCallbacks(aynTap)
                        AynButton.lastTapAt = 0L
                        if (toAyn) handler.post { runCatching { if (Drawer.shown.value) Drawer.hide(); AynButton.note("double tap → AYN's drawer") } }
                        else handler.post { runCatching { Shortcuts.fire(this, Shortcuts.Trigger.AYN_DOUBLE) } }
                    }
                }
                android.view.KeyEvent.ACTION_UP -> if (AynButton.doubled) {
                    AynButton.doubled = false
                } else if (!AynButton.passing) {
                    AynButton.lastTapAt = now
                    handler.removeCallbacks(aynTap)
                    handler.postDelayed(aynTap, AynButton.DOUBLE_TAP_MS)
                }
            }
            if (AynButton.passing) {
                if (event.action == android.view.KeyEvent.ACTION_UP) AynButton.passing = false
                return false
            }
            return true
        }
        if (com.nerfherder.walkthor.controls.ControllerInput.watching.value) {
            com.nerfherder.walkthor.controls.ControllerInput.onKey(event)
        }
        return false // never consume: the game always gets the press
    }
    override fun onInterrupt() = Unit

    private val screenOn = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            StickLights.log("screen: " + intent.action?.substringAfterLast('.'))
            // Play time today only counts while the screen's on.
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> PlayToday.set(context, false)
                Intent.ACTION_SCREEN_ON -> PlayToday.set(context, EmulatorWatch.emulatorShowing.value)
            }
            handler.removeCallbacks(lightsWatch)
            if (intent.action != Intent.ACTION_SCREEN_ON) return
            // AYN draws the lights from its own settings when the screen wakes; WalkThor keeps those
            // matching yours, so it only writes yours once more, quietly, after AYN's done.
            handler.postDelayed(lightsWatch, 1_500)
        }
    }
    /** The battery's level and charging, for the stick light effects. */
    private val batteryWatch = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
            val charging = plugged || status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0) runCatching { LightFx.battery(context, level * 100 / scale, charging) }
        }
    }
    private val aynLightsObserver = object : android.database.ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            val k = uri?.lastPathSegment ?: return
            StickLights.log("AYN changed $k=" + runCatching { android.provider.Settings.System.getString(contentResolver, k) }.getOrNull())
        }
    }
    private val lightsWatch = Runnable {
        runCatching { StickLights.touchUp(this@SwipeGestureService, "after wake") }
            .onFailure { StickLights.log("after wake: ${it.javaClass.simpleName} ${it.message}") }
    }

    /** Android is short of memory: let go of what WalkThor can rebuild, and note it. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runCatching { MemoryWatch.trimRequested(this, level) }
        @Suppress("DEPRECATION")
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && gameInFront()) runCatching { Drawer.trimIfHidden() }
    }

    override fun onDestroy() {
        handler.removeCallbacks(lightsWatch)
        runCatching { contentResolver.unregisterContentObserver(aynLightsObserver) }
        runCatching { unregisterReceiver(screenOn) }
        runCatching { unregisterReceiver(batteryWatch) }
        runCatching { Drawer.destroy() }
        runCatching { TopFps.stop() }
        // Switched off on purpose: nothing should bring it back, and the bottom screen's on again.
        handler.removeCallbacks(standingAlarm)
        ComeBack.disarm(this)
        runCatching { unbindService(keeperLink) }
        runCatching { BottomOff.turnOn(this) }
        runCatching { Trackpad.stop() }
        // Without the service, WalkThor can't show notifications: Android's own banners back on.
        runCatching { BottomNotifications.restore(this) }
        com.nerfherder.walkthor.controls.ControllerInput.clear()
        if (instance?.get() === this) instance = null
        SwipeLauncher.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        detach()
        super.onDestroy()
    }

    // ---- the strip ------------------------------------------------------------------------------

    private fun reattach(delayMs: Long) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ detach(); attach() }, delayMs)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attach() {
        // The swipe down to open is gone (the AYN button opens WalkThor during games now).
        if (!SWIPE_STRIP) return
        if (strip != null) return
        // Stays inert until the user has both switched the feature on and agreed to the disclosure.
        if (!SwipeLauncher.prefs(this).getBoolean(SwipeLauncher.KEY_ENABLED, false) || !SwipeLauncher.hasConsent(this)) return
        val display = DisplayHelper.bottomDisplay(this) ?: return
        val ctx = if (Build.VERSION.SDK_INT >= 30) {
            createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
        } else {
            // Before Android 11 accessibility overlays can only go on the main display.
            if (display.displayId != android.view.Display.DEFAULT_DISPLAY) return
            this
        }
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return
        val density = ctx.resources.displayMetrics.density
        val trigger = TRIGGER_DP * density

        val view = View(ctx)
        var startY = 0f
        var fired = false
        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startY = e.rawY; fired = false }
                MotionEvent.ACTION_MOVE -> if (!fired && e.rawY - startY > trigger) {
                    fired = true
                    onSwipe(display.displayId)
                }
            }
            true
        }

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            (STRIP_DP * density).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "WalkThor swipe strip"
        }
        runCatching {
            wm.addView(view, params)
            strip = view
            windowManager = wm
            attachedDisplay = display.displayId
            attachedSignature = bottomSignature()
        }
    }

    private fun detach() {
        strip?.let { v -> runCatching { windowManager?.removeView(v) } }
        strip = null
        windowManager = null
        attachedDisplay = -1
        attachedSignature = null
    }

    private fun isWalkThorUpOnBottom() = DisplayHelper.bottomDisplay(this)?.displayId.let { it != null && AppState.resumedDisplayId == it }

    private var lastComboKey = 0
    private var lastComboAt = 0L

    /** Back is down and being kept until it's let go, for the Back + D-pad combinations. */
    private var backHeldBack = false
    /** A direction was pressed while Back was down. */
    private var comboUsed = false
    /** D-pad keys pressed as part of a combination, whose release is kept too. */
    private val comboKeys = mutableSetOf<Int>()
    /** Back presses WalkThor has sent on itself, to let through untouched. */
    private var passBack = 0
    private var passBackUntil = 0L

    /** A D-pad direction ([keyCode]) pressed while Back is held: its shortcut. */
    private fun combo(keyCode: Int) {
        val t = Shortcuts.comboFor(keyCode) ?: return
        // A trigger can arrive both as a press and as movement: once per hold, per button, within a moment.
        val at = android.os.SystemClock.uptimeMillis()
        if (lastComboKey == keyCode && at - lastComboAt < 250) return
        lastComboKey = keyCode
        lastComboAt = at
        comboUsed = true
        if (Shortcuts.get(this, t) != Shortcuts.Action.NOTHING) handler.post { runCatching { Shortcuts.fire(this, t) } }
    }

    /** Sends on a Back press that was held back for the combinations. */
    private fun sendBack() {
        passBack++
        passBackUntil = android.os.SystemClock.uptimeMillis() + 600
        if (!performGlobalAction(GLOBAL_ACTION_BACK)) passBack = 0
    }

    /** The AYN button held down. */
    private val aynHold = Runnable {
        // The second press of a double tap has its own job, held or not.
        if (AynButton.passing || AynButton.doubled) return@Runnable
        AynButton.held = true
        handler.removeCallbacks(aynTap)
        AynButton.lastTapAt = 0L
        runCatching { Shortcuts.fire(this, Shortcuts.Trigger.AYN_HOLD) }
    }

    /** A single tap (no second one came). */
    private val aynTap = Runnable {
        AynButton.lastTapAt = 0L
        runCatching { Shortcuts.fire(this, Shortcuts.Trigger.AYN_PRESS) }
    }

    /** WalkThor's drawer slides up over the bottom screen, or away (the "Open the drawer" shortcut). */
    internal fun toggleDrawer() {
        // With the bottom screen off or dimmed right down, it comes back, and the drawer comes up on it.
        if (BottomOff.off.value) runCatching { BottomOff.turnOn(this) }
        runCatching { BottomOff.undim(this) }
        try { onAynButton() } catch (e: Throwable) { AynButton.note("couldn't open (${e.javaClass.simpleName}: ${e.message?.take(100)})") }
    }

    /** The AYN button during a game: WalkThor's drawer slides up over the bottom screen, or away. */
    private fun onAynButton() {
        val bottom = DisplayHelper.bottomDisplay(this)?.displayId
        if (bottom == null) { AynButton.note("no bottom screen found"); return }
        when {
            Drawer.shown.value -> { AynButton.note("drawer up → put away"); Drawer.hide() }
            // The app's already up there (opened from its icon): put it away, as the button would.
            AppState.resumedDisplayId == bottom -> { AynButton.note("app up → closed"); AppState.close() }
            // If the drawer can't open, open the app instead so the button still does something.
            else -> {
                val ok = Drawer.show(this, bottom, opened = true, onFail = { AynButton.note("drawer didn't appear → app"); onSwipe(bottom) })
                AynButton.note(if (ok) "drawer opened" else "drawer couldn't open (${Drawer.problem.value}) → app")
                if (!ok) onSwipe(bottom)
            }
        }
    }

    /** As a game starts: the drawer fades in (the app, if the drawer can't open). */
    private fun openDrawerOrApp(bottom: Int) {
        if (!Drawer.show(this, bottom, opened = true, fade = true, onFail = { onSwipe(bottom) })) onSwipe(bottom)
    }

    private fun onSwipe(bottomDisplayId: Int) {
        // Swiping again while WalkThor is up on the bottom screen puts it away.
        if (AppState.resumedDisplayId == bottomDisplayId) {
            AppState.close()
            return
        }
        val runningOn = AppState.activityDisplayId
        val book = AppState.openBookId
        val elsewhere = runningOn != null && runningOn != bottomDisplayId
        if (elsewhere) {
            // WalkThor is open on the other screen; Android would bring it back up there, so close
            // that copy and reopen it on the bottom screen at the same guide.
            getSystemService(ActivityManager::class.java)?.appTasks?.forEach { runCatching { it.finishAndRemoveTask() } }
        }
        val intent = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            // CLEAR_TOP + SINGLE_TOP: a running WalkThor hears about the swipe in onNewIntent.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(DisplayHelper.EXTRA_RELAUNCHED, true)
            .putExtra(EXTRA_FROM_SWIPE, true)
        if (elsewhere && book != null) intent.putExtra(DisplayHelper.EXTRA_BOOK, book)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(bottomDisplayId)
        runCatching { startActivity(intent, options.toBundle()) }
    }

    /**
     * Hands the game back Android's top-app priority with one short tap on its screen
     * ([gameDisplayId]), exactly as if you had tapped it: Android moves its focus to the screen
     * you touch, without pausing anything. The tap lands on the very top edge, in the middle,
     * where games rarely have anything to press. Nothing on the screen is read.
     * Returns a short outcome for the performance check.
     */
    fun handBack(gameDisplayId: Int): String {
        if (Build.VERSION.SDK_INT < 30) return "needs Android 11+"
        if (!SwipeLauncher.hasConsent(this)) return "accessibility access needs setting up again (library banner)"
        val info = serviceInfo
        if (info == null ||
            (info.capabilities and android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) == 0
        ) return "turn WalkThor off and on in Accessibility settings"
        return runCatching {
            val display = getSystemService(DisplayManager::class.java)?.getDisplay(gameDisplayId)
                ?: return "game screen not found"
            val size = android.graphics.Point()
            @Suppress("DEPRECATION") display.getRealSize(size)
            // Just below the status bar: a tap on the bar itself (an app that shows it) doesn't
            // give the screen the controller. Its height is known even while a game hides it.
            val barTop = runCatching {
                createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
                    .getSystemService(WindowManager::class.java)!!.currentWindowMetrics.windowInsets
                    .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout()).top
            }.getOrDefault(0)
            val path = android.graphics.Path().apply { moveTo(size.x / 2f, barTop + 3f) }
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 40))
                .setDisplayId(gameDisplayId)
                .build()
            if (dispatchGesture(gesture, null, null)) "tapped the game screen" else "Android refused the tap"
        }.getOrElse { "error: ${it.javaClass.simpleName}" }
    }

    /**
     * Moves Android's focus (and with it the controller) to display [displayId] with one short
     * tap on its very top edge, in the middle. For [ControllerLock] when the system helper isn't
     * usable. Returns a short outcome.
     */
    fun tapToFocus(displayId: Int): String {
        if (Build.VERSION.SDK_INT < 30) return "needs Android 11+"
        return runCatching {
            val display = getSystemService(DisplayManager::class.java)?.getDisplay(displayId) ?: return "screen not found"
            val size = android.graphics.Point()
            @Suppress("DEPRECATION") display.getRealSize(size)
            // Just below the status bar: a tap on the bar itself (an app that shows it) doesn't
            // give the screen the controller. Its height is known even while a game hides it.
            val barTop = runCatching {
                createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
                    .getSystemService(WindowManager::class.java)!!.currentWindowMetrics.windowInsets
                    .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout()).top
            }.getOrDefault(0)
            val path = android.graphics.Path().apply { moveTo(size.x / 2f, barTop + 3f) }
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 40))
                .setDisplayId(displayId)
                .build()
            if (dispatchGesture(gesture, null, null)) "tap" else "Android refused the tap"
        }.getOrElse { "error: ${it.javaClass.simpleName}" }
    }

    companion object {
        /** The running service, for [handBack]. */
        @Volatile var instance: java.lang.ref.WeakReference<SwipeGestureService>? = null

        /** The swipe-down strip (no longer used). */
        private const val SWIPE_STRIP = false
        /** Height of the invisible touch strip; thin so it rarely gets in the way of other apps. */
        private const val STRIP_DP = 12f
        /** How far the finger has to travel down before WalkThor opens. */
        private const val TRIGGER_DP = 36f
    }
}

/**
 * The AYN button (below the bottom screen) can open and put away WalkThor instead of AYN's
 * drawer. It reaches Android as Home from the "gpio-keys" device with scan code 194; the
 * controller's own Home button is scan code 102 from the controller, and is never touched.
 */
object AynButton {
    private const val SCAN_CODE = 194
    @Volatile var on = false
        private set
    /** The current press is WalkThor's (decided when it went down). */
    @Volatile var ours = false
    const val AYN_DRAWER = "com.odin.dualscreen.assistant"
    /** When the last single tap came (uptimeMillis), to spot a double tap. */
    @Volatile var lastTapAt = 0L
    /** The current press is going to AYN (the second of a double tap). */
    @Volatile var passing = false
    const val DOUBLE_TAP_MS = 300L
    /** When the Back button last went down, and how soon a second press counts. */
    @Volatile var lastBackAt = 0L
    const val DOUBLE_BACK_MS = 400L
    /** How long a press counts as holding the button. */
    const val HOLD_MS = 600L
    /** The current press is the second of a double tap that WalkThor acts on (it isn't passed to AYN). */
    @Volatile var doubled = false
    /** The current press was a hold (it's done its job; its release does nothing). */
    @Volatile var held = false
    /** The last few presses and what WalkThor made of them, for Diagnostics. */
    val log = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())

    fun note(line: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        log.value = (log.value + "$t AYN: $line").takeLast(10)
    }

    fun load(context: Context) { on = SwipeLauncher.prefs(context).getBoolean("aynButton", false) }

    fun set(context: Context, value: Boolean) {
        on = value
        if (!value) Drawer.destroy()
        SwipeGestureService.instance?.get()?.applyEventTypes()
        SwipeLauncher.prefs(context).edit().putBoolean("aynButton", value).apply()
        // Start or stop receiving button presses to match.
        val service = SwipeGestureService.instance?.get() ?: return
        service.setKeyWatch(com.nerfherder.walkthor.controls.ControllerInput.watching.value)
    }

    fun isAynButton(e: android.view.KeyEvent) =
        e.keyCode == android.view.KeyEvent.KEYCODE_HOME && e.scanCode == SCAN_CODE &&
            (e.source and android.view.InputDevice.SOURCE_GAMEPAD) != android.view.InputDevice.SOURCE_GAMEPAD
}
