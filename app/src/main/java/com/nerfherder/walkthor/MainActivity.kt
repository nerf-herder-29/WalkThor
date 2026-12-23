package com.nerfherder.walkthor

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.nerfherder.walkthor.data.LaunchedGame
import com.nerfherder.walkthor.data.Book
import com.nerfherder.walkthor.ui.AtRestBottom
import com.nerfherder.walkthor.ui.LightsUp
import com.nerfherder.walkthor.ui.GuideIntro
import com.nerfherder.walkthor.ui.BookColors
import com.nerfherder.walkthor.ui.ControlsScreen
import com.nerfherder.walkthor.ui.GameTab
import com.nerfherder.walkthor.ui.asGame
import com.nerfherder.walkthor.ui.GameTabBar
import com.nerfherder.walkthor.ui.GameTabs
import com.nerfherder.walkthor.ui.MirrorScreen
import com.nerfherder.walkthor.ui.TabsState
import com.nerfherder.walkthor.ui.rememberMirrorFrame
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import com.nerfherder.walkthor.ui.behindGlass
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import com.nerfherder.walkthor.ui.BootScreen
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.drawWithContent
import com.nerfherder.walkthor.ui.ImportDialogs
import com.nerfherder.walkthor.ui.LibraryActions
import com.nerfherder.walkthor.ui.LibraryScreen
import com.nerfherder.walkthor.ui.ReaderScreen
import com.nerfherder.walkthor.ui.WalkThorTheme
import com.nerfherder.walkthor.ui.PageStyle
import com.nerfherder.walkthor.ui.AutoDim
import com.nerfherder.walkthor.ui.AutoDimOverlay
import com.nerfherder.walkthor.ui.LocalPageColors
import com.nerfherder.walkthor.ui.DarkPages
import com.nerfherder.walkthor.ui.LightPages
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity(), WalkThorHost {

    /** A document handed to us by "Open with" / "Share", waiting to be imported. */
    private val incoming = MutableStateFlow<Uri?>(null)
    private val hasOtherScreen = MutableStateFlow(false)
    /** Bumped each time WalkThor is opened by the swipe gesture. */
    private val swipeTick = MutableStateFlow(0L)
    /** Ticks every few seconds while WalkThor is on screen, to notice a game launched meanwhile. */
    private val pollTick = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val guidePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) incoming.value = uri
    }
    /** Your ROMs folder: read its games. */
    private val romFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onRomFolderPicked(this, lifecycleScope, uri)
    }
    /** Your music folder: background music on your games. */
    private val musicFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) com.nerfherder.walkthor.data.MenuMusic.link(this, uri)
    }
    /** WalkThor's folder: where it keeps its artwork and copies of its settings and logs. */
    private val dataFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) com.nerfherder.walkthor.data.DataFolder.choose(this, uri)
    }
    /** Your art folder: covers and pictures for your games. */
    private val artFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onArtFolderPicked(this, lifecycleScope, uri)
    }
    // Mirror: Android's "start recording or casting?" prompt.
    private val captureConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) Mirror.start(this, result.resultCode, data)
    }

    /** Asks Android for permission to capture the top screen (it asks every time). */
    override fun requestMirror() {
        val intent = screenCaptureIntent(this) ?: return
        runCatching { captureConsent.launch(intent) }
            .onFailure { Mirror.error.value = "Couldn't ask for screen capture (${it.javaClass.simpleName})" }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        openedAt = android.os.SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        // Joy-Cons join by themselves when both connect (Settings › Connectivity).
        com.nerfherder.walkthor.controls.JoyCons.watch(this)
        CrashLog.install(this)
        CrashLog.watchMain(this)
        // Accessibility access lost when Android last closed WalkThor: switch it back on.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            delay(6_000)
            runCatching { SwipeLauncher.restore(this@MainActivity) }
            delay(4_000)
            withContext(kotlinx.coroutines.Dispatchers.Main) { SwipeLauncher.refresh(this@MainActivity) }
        }
        installImageLoader()
        DisplayHelper.init(this)
        SwipeLauncher.init(this)
        PageStyle.init(this)
        AutoDim.init(this)
        // A fresh open always starts bright (the idle clock may have been running in the background).
        AutoDim.wake()
        GameFocus.init(this)
        PerfCheck.init(this)
        // Opening the app puts away the drawer, so there's only ever one WalkThor on screen.
        if (Drawer.shown.value) Drawer.hide()
        if (DisplayHelper.ensureOnBottomScreen(this, savedInstanceState)) return
        // Full screen, like the other side: no system bar over the controls line (swipe for it).
        runCatching {
            androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        // A fresh start: nothing's mid-move between Games and Apps.
        com.nerfherder.walkthor.ui.CloudSwap.moving.value = false
        com.nerfherder.walkthor.ui.CloudSwap.busy = false
        // A game may be running: WalkThor never grabs focus from it while starting up.
        GameFocus.gameRunning.value = gameInFront()
        applyGameFocus(initial = true)
        lifecycleScope.launch {
            var typing = GameFocus.wantFocus.value
            kotlinx.coroutines.flow.combine(
                GameFocus.keepOnGame, GameFocus.gameRunning, GameFocus.wantFocus, EmulatorWatch.gameShowing, EmulatorWatch.frontKnown,
            ) { _, _, _, _, _ -> }
                .collect {
                    applyGameFocus(initial = false)
                    // Just finished typing a search: WalkThor took focus for the keyboard, so hand
                    // the game its priority back with the same tap as after opening.
                    val finishedTyping = typing && !GameFocus.wantFocus.value
                    typing = GameFocus.wantFocus.value
                    if (finishedTyping) openedAt = android.os.SystemClock.elapsedRealtime()
                    if (yielding == true && PerfCheck.walkThorIsTop.value == true) scheduleHandBack()
                }
        }
        // Only one WalkThor on the bottom screen: Android may start a second as the bottom
        // screen's home (when WalkThor is your home app); the newer one stays.
        AppState.activity?.get()?.takeIf { old ->
            old !== this && !old.isFinishing &&
                runCatching { DisplayHelper.currentDisplayId(old) == DisplayHelper.currentDisplayId(this) }.getOrDefault(false)
        }?.let { old -> runCatching { old.finishAndRemoveTask() } }
        AppState.activity = java.lang.ref.WeakReference(this)

        if (savedInstanceState == null) handleIntent(intent)
        val initialBook = intent.getStringExtra(DisplayHelper.EXTRA_BOOK)
        // The boot screen plays on a fresh open, but not when moving screens with a guide open
        // or when opening a file handed over from another app.
        // Nor when WalkThor reopens itself after Android closed it mid-game: get back fast.
        revived = savedInstanceState == null && intent.getBooleanExtra(EXTRA_REVIVED, false)
        val boot = savedInstanceState == null && initialBook == null && incoming.value == null && !revived

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    pollTick.tryEmit(Unit)
                    delay(3_000)
                }
            }
        }
        // Performance check: count WalkThor's drawn frames while it's switched on.
        lifecycleScope.launch {
            PerfCheck.enabled.collect { on ->
                if (on && !frameListenerOn) {
                    runCatching { window.addOnFrameMetricsAvailableListener(frameListener, android.os.Handler(mainLooper)) }
                    frameListenerOn = true
                } else if (!on && frameListenerOn) {
                    runCatching { window.removeOnFrameMetricsAvailableListener(frameListener) }
                    frameListenerOn = false
                }
            }
        }
        lifecycleScope.launch {
            while (true) {
                delay(10_000)
                PerfCheck.recentFrames.value = PerfCheck.frameCounter.getAndSet(0)
            }
        }
        // While WalkThor is on screen during a game, note that it's up, so if Android closes it
        // to free memory for the game, it can come back (see Revive).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var beats = 0
                ExitHistory.collect(this@MainActivity)
                while (true) {
                    ExitHistory.snapshot(this@MainActivity)
                    if (GameFocus.gameRunning.value) {
                        Revive.heartbeat(this@MainActivity)
                        // Every half minute, note the game's power draw (for the Stats tab's
                        // "usually lasts about …").
                        if (++beats % 6 == 0) {
                            EmulatorWatch.topGame(this@MainActivity)?.name?.let { com.nerfherder.walkthor.ui.PlayStats.record(this@MainActivity, it) }
                        }
                    }
                    delay(5_000)
                }
            }
        }

        // Opened by itself on the bottom screen (a game starting, or back after Android closed it):
        // the window comes up black at once and WalkThor zooms in out of it, as the drawer does.
        val zoom = savedInstanceState == null &&
            (intent.getStringExtra(EXTRA_FROM_EMULATOR) != null || intent.getBooleanExtra(EXTRA_REVIVED, false))
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            if (!zoom) WalkThorRoot(initialBookId = initialBook, boot = boot, host = this@MainActivity)
            else {
                val grow = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    grow.animateTo(1f, androidx.compose.animation.core.tween(380, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
                }
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                ) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().graphicsLayer {
                            alpha = grow.value
                            val s = 0.9f + 0.1f * grow.value
                            scaleX = s; scaleY = s
                        },
                    ) { WalkThorRoot(initialBookId = initialBook, boot = boot, host = this@MainActivity) }
                }
            }
            // Waking the Thor: light opens down from the seam with the top screen.
            AtRestBottom()
            com.nerfherder.walkthor.ui.WakeGreeting(hingeAtBottom = false)
            // Opening an app here: WalkThor's own launch screen for it.
            com.nerfherder.walkthor.ui.AppLaunchOverlay()
            }
        }
    }

    private var yielding: Boolean? = null
    /** Reopened by [Revive]: the first hand-back comes sooner (nothing is loading). */
    private var revived = false

    // ---- performance check: is WalkThor Android's top app, and is it drawing? ----
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        PerfCheck.setTop(isTopResumedActivity)
        if (isTopResumedActivity) {
            scheduleHandBack()
        } else {
            if (handBackJob?.isActive == true) {
                PerfCheck.handBack.value = "worked (${PerfCheck.handBack.value ?: "try 1"})"
            }
            handBackJob?.cancel()
        }
    }

    private var handBackJob: kotlinx.coroutines.Job? = null
    /** When WalkThor was last opened or brought back (elapsedRealtime). */
    private var openedAt = 0L

    /**
     * WalkThor just became Android's top app while a game is running (e.g. Cocoon opened it as
     * the companion): shortly after, hand that priority back with one tap on the game's screen
     * (through the swipe-to-open service; see [SwipeGestureService.handBack]).
     */
    private fun scheduleHandBack() {
        handBackJob?.cancel()
        handBackJob = lifecycleScope.launch {
            // Let the launch (and boot screen) settle first; after reopening itself there's no boot screen.
            delay(if (revived) REVIVED_HAND_BACK_DELAY_MS else HAND_BACK_DELAY_MS)
            revived = false
            // Only tap the game's screen just after WalkThor opens, never in the middle of play.
            if (android.os.SystemClock.elapsedRealtime() - openedAt > HAND_BACK_WINDOW_MS) {
                PerfCheck.handBack.value = "skipped (WalkThor wasn't just opened)"
                return@launch
            }
            for (attempt in 0 until 2) {
                val skip = when {
                    !GameFocus.gameRunning.value -> "skipped (no game running)"
                    GameFocus.wantFocus.value -> "paused while typing"
                    else -> null
                }
                if (skip != null) { PerfCheck.handBack.value = skip; return@launch }
                if (yielding != true || PerfCheck.walkThorIsTop.value != true) return@launch
                val gameDisplay = DisplayHelper.gameDisplay(this@MainActivity)
                if (gameDisplay == null) { PerfCheck.handBack.value = "no game screen found"; return@launch }
                // Cocoon (or another frontend) on the game screen, not a game: a tap there would
                // press something in it (turning its pages), so never tap.
                // Not known yet (WalkThor's service just restarted, as after Android closes and
                // WalkThor reopens itself mid-game): go by Cocoon's log, as before. Skipping the tap
                // then would leave the game without its performance priority.
                if (EmulatorWatch.gameInFront(this@MainActivity, gameDisplay.displayId) == false) {
                    PerfCheck.handBack.value = "skipped (no game in front on the game screen)"
                    return@launch
                }
                val service = SwipeGestureService.instance?.get()
                if (service == null) {
                    PerfCheck.handBack.value = "needs accessibility access switched on"
                    return@launch
                }
                val outcome = service.handBack(gameDisplay.displayId)
                PerfCheck.handBack.value = "try ${attempt + 1}: $outcome"
                if (outcome != "tapped the game screen") return@launch
                delay(2_000L)
            }
            if (PerfCheck.walkThorIsTop.value == true) {
                PerfCheck.handBack.value = (PerfCheck.handBack.value ?: "") + " · Android kept WalkThor on top"
            }
        }
    }

    private val frameListener = android.view.Window.OnFrameMetricsAvailableListener { _, _, _ ->
        PerfCheck.frameCounter.incrementAndGet()
    }
    private var frameListenerOn = false

    /**
     * Cover images: a small in-memory cache (the default takes a quarter of the app's memory),
     * so WalkThor leaves room for the game and other apps running alongside it.
     */
    private fun installImageLoader() = installWalkThorImageLoader(applicationContext)

    /**
     * Android is short of memory (often a heavy game loading), or WalkThor went to the background:
     * let go of what can be rebuilt, so Android has less reason to close WalkThor.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            com.nerfherder.walkthor.data.PdfSource.trimAll()
            runCatching { coil.Coil.imageLoader(this).memoryCache?.clear() }
        }
    }

    /** Makes the window non-focusable while a game is running (see [GameFocus]). */
    private fun applyGameFocus(initial: Boolean) {
        // Only when a game is actually in front on the other screen. Cocoon's log alone isn't
        // enough: back in Cocoon after playing, a non-focusable WalkThor sends your controller to
        // Cocoon and Android reports WalkThor as not responding. (Without accessibility access
        // WalkThor can't see what's in front, so it goes by the log as before.)
        val gameInFront = !EmulatorWatch.frontKnown.value || EmulatorWatch.gameShowing.value
        val yieldToGame = GameFocus.keepOnGame.value && GameFocus.gameRunning.value && gameInFront && !GameFocus.wantFocus.value
        if (yielding == yieldToGame) return
        yielding = yieldToGame
        GameFocus.yielding.value = yieldToGame
        if (yieldToGame) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            // Asked for focus (e.g. tapped the search field): bring WalkThor forward so typing works.
            if (!initial && GameFocus.wantFocus.value) {
                runCatching {
                    getSystemService(android.app.ActivityManager::class.java)?.moveTaskToFront(taskId, 0)
                }
            }
        }
    }

    override fun onResume() {
        openedAt = android.os.SystemClock.elapsedRealtime()
        AppState.appMovedAt = openedAt
        super.onResume()
        hasOtherScreen.value = DisplayHelper.otherDisplay(this) != null
        AppState.activityDisplayId = DisplayHelper.currentDisplayId(this)
        AppState.resumedDisplayId = AppState.activityDisplayId
        // Coming back to WalkThor counts as activity, so it never greets you already dimmed.
        AutoDim.wake()
        // Picks up the swipe service being switched on after a trip to Settings.
        SwipeLauncher.refresh(this)
    }

    override fun onPause() {
        AppState.resumedDisplayId = null
        AppState.appMovedAt = android.os.SystemClock.elapsedRealtime()
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        runCatching { display?.displayId?.let { com.nerfherder.walkthor.ui.AppLaunchCard.shown(it) } }
    }

    override fun onStop() {
        runCatching { display?.displayId?.let { com.nerfherder.walkthor.ui.AppLaunchCard.hidden(it) } }
        // A fresh copy of your settings and logs in WalkThor's folder, if you chose one.
        runCatching { com.nerfherder.walkthor.data.DataFolder.saveCopies(this) }
        // Closed on purpose (close, swipe away, back out): stays closed.
        if (isFinishing) Revive.closedOnPurpose(this)
        super.onStop()
    }

    override fun onDestroy() {
        if (AppState.activity?.get() === this) AppState.activity = null
        if (AppState.activityDisplayId == DisplayHelper.currentDisplayId(this)) AppState.activityDisplayId = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        openedAt = android.os.SystemClock.elapsedRealtime()
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri != null) incoming.value = uri
        // Opened by a swipe, or because an emulator just started a game: look at what's playing now.
        if (intent?.getBooleanExtra(EXTRA_FROM_SWIPE, false) == true || intent?.getStringExtra(EXTRA_FROM_EMULATOR) != null) {
            swipeTick.value = System.currentTimeMillis()
        }
    }

    // ---- used by the UI ----------------------------------------------------------------------

    override val incomingFlow get() = incoming
    override val hasOtherScreenFlow get() = hasOtherScreen
    override val swipeTickFlow get() = swipeTick
    override val pollTickFlow get() = pollTick
    override val hostScope get() = lifecycleScope

    /** Closes WalkThor (removing it from the screen it's on). */
    override fun closeApp() = finishAndRemoveTask()

    override fun pickGuide() {
        // Some file managers label .txt guides as octet-stream; the repository checks the content.
        guidePicker.launch(GUIDE_TYPES)
    }

    override fun pickRomFolder() = romFolderPicker.launch(null)
    override fun pickArtFolder() = artFolderPicker.launch(null)
    override fun pickMusicFolder() = musicFolderPicker.launch(null)
    override fun pickDataFolder() = dataFolderPicker.launch(null)

    override fun swapScreen(bookId: String?) = DisplayHelper.moveToOtherScreen(this, bookId)

    // Shoulder buttons (L1/R1), page keys and the D-pad turn pages while a guide is open.
    /** Key that only woke the dimmed screen; its key-up is swallowed too. */
    private var wakeKey = -1

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        com.nerfherder.walkthor.ui.UserIdle.poke()
        // (The touch that brings things back from the clock does only that.)
        if (com.nerfherder.walkthor.ui.AtRest.woke(ev.downTime)) return true
        // Any touch counts as activity for auto-dim (the dim layer itself swallows a waking tap).
        AutoDim.interact()
        return super.dispatchTouchEvent(ev)
    }

    /** The right stick looks around the bubble cloud. */
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        com.nerfherder.walkthor.ui.UserIdle.poke()
        if (com.nerfherder.walkthor.controls.JoyCons.ignore(event)) return true
        com.nerfherder.walkthor.ui.CloudLook.onMotion(event)
        com.nerfherder.walkthor.ui.TriggerKeys.onMotion(event) { dispatchKeyEvent(it) }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        com.nerfherder.walkthor.ui.UserIdle.poke()
        // (So does the press; the volume keys still work.)
        if (event.keyCode !in VOLUME_KEYS && com.nerfherder.walkthor.ui.AtRest.woke(event.downTime)) return true
        // Joined Joy-Cons: only the joined controller counts here, not each Joy-Con as well.
        if (com.nerfherder.walkthor.controls.JoyCons.ignore(event)) return true
        com.nerfherder.walkthor.ui.TriggerKeys.noteKey(event)
        // The A / X / Y / B glyphs on the top screen show the press (see KeyPresses).
        com.nerfherder.walkthor.ui.KeyPresses.note(event)
        // A screen that has to have the controller (the avatar editor).
        com.nerfherder.walkthor.ui.KeyGrab.handler?.let { if (it(event)) return true }
        if (!GameFocus.gameRunning.value && !KeyBus.readerActive) {
            // A pop-up open on this screen takes the press (when it came from the top screen, it
            // would otherwise go to the screen behind the pop-up).
            com.nerfherder.walkthor.ui.PadWindows.top(window.decorView)?.let { popup ->
                com.nerfherder.walkthor.ui.leaveTouchMode(popup)
                return popup.dispatchKeyEvent(event)
            }
            // The controller can only land on rows and buttons once this screen is out of touch mode.
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode in PAD_KEYS) com.nerfherder.walkthor.ui.leaveTouchMode(window.decorView)
        }
        // L1 and R1 move along the tabs with no game running (the guide reader keeps its own).
        if (!KeyBus.readerActive && com.nerfherder.walkthor.ui.MainTabs.shoulder?.invoke(event) == true) {
            AutoDim.interact()
            return true
        }
        if (!KeyBus.readerActive && !GameFocus.gameRunning.value && com.nerfherder.walkthor.ui.MainTabs.shoulder != null) {
            // In Settings and Apps: the first D-pad press puts the controller on the first row.
            val dpad = event.keyCode in listOf(
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            )
            val first = com.nerfherder.walkthor.ui.MainTabs.focusFirst
            // In Settings: the first D-pad press puts the controller on the rail.
            val rail = com.nerfherder.walkthor.ui.RailFocus.request
            if (dpad && rail != null && !com.nerfherder.walkthor.ui.MainTabs.rowFocused && !com.nerfherder.walkthor.ui.RailFocus.focused) {
                AutoDim.interact()
                if (event.action != KeyEvent.ACTION_DOWN) return true
                if (rail()) return true
            }
            // On the rail: right goes into the open section, onto its first setting.
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && rail != null && first != null && com.nerfherder.walkthor.ui.RailFocus.focused) {
                AutoDim.interact()
                if (event.action != KeyEvent.ACTION_DOWN) return true
                if (first()) return true
            }
            if (dpad && first != null && !com.nerfherder.walkthor.ui.MainTabs.rowFocused && !com.nerfherder.walkthor.ui.RailFocus.focused) {
                AutoDim.interact()
                if (event.action != KeyEvent.ACTION_DOWN) return true
                // If there was nothing to land on, the press goes on as usual.
                if (first()) return true
            }
            // A picks whatever the controller is on (Android's own "select" key), on every tab.
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                AutoDim.interact()
                return super.dispatchKeyEvent(
                    KeyEvent(
                        event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_DPAD_CENTER, event.repeatCount,
                        event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
                    ),
                )
            }
        }
        if (event.action == KeyEvent.ACTION_DOWN && AutoDim.interact()) {
            wakeKey = event.keyCode
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == wakeKey) {
            wakeKey = -1
            return true
        }
        if (KeyBus.readerActive) {
            val cmd = when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_PAGE_DOWN -> KeyBus.Command.NEXT
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_PAGE_UP -> KeyBus.Command.PREV
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (KeyBus.textFieldFocused) null else KeyBus.Command.NEXT
                KeyEvent.KEYCODE_DPAD_LEFT -> if (KeyBus.textFieldFocused) null else KeyBus.Command.PREV
                else -> null
            }
            if (cmd != null) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) KeyBus.commands.tryEmit(cmd)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

/** WalkThor's screens with its theme and the auto-dim layer, in the app or the drawer. */
@Composable
internal fun WalkThorRoot(initialBookId: String?, boot: Boolean, host: WalkThorHost) {
    WalkThorTheme {
        val darkPages by PageStyle.dark.collectAsState()
        CompositionLocalProvider(LocalPageColors provides if (darkPages) DarkPages else LightPages) {
            Box(Modifier.fillMaxSize()) {
                WalkThorApp(initialBookId = initialBookId, boot = boot, host = host)
                AutoDimOverlay()
            }
        }
    }
}

@Composable
private fun WalkThorApp(initialBookId: String?, boot: Boolean, host: WalkThorHost) {
    val library: LibraryViewModel = viewModel()
    val context = LocalContext.current
    val books by library.books.collectAsState()
    val importState by library.importState.collectAsState()
    val alwaysBottom by DisplayHelper.alwaysBottom.collectAsState()
    val swipeOn by SwipeLauncher.enabled.collectAsState()
    val swipeNeedsPermission by SwipeLauncher.needsPermission.collectAsState()
    val pending by host.incomingFlow.collectAsState()
    val canSwap by host.hasOtherScreenFlow.collectAsState()
    // Built again mid-game (the drawer's let go while put away, to give the game its memory):
    // back where you were in this game, the same tab and guide.
    val resumeGame = remember { EmulatorWatch.topGame(context)?.pkg?.takeIf { it == DrawerPlace.gamePkg } }
    var openId by rememberSaveable { mutableStateOf(initialBookId ?: resumeGame?.let { DrawerPlace.bookId }) }

    LaunchedEffect(pending) {
        pending?.let {
            host.incomingFlow.value = null
            library.importGuide(it)
        }
    }
    LaunchedEffect(openId) { AppState.openBookId = openId }

    // ---- is a game in front? (one of your emulators, on the game screen) ----
    val frontKnown by EmulatorWatch.frontKnown.collectAsState()
    val emulatorShowing by EmulatorWatch.emulatorShowing.collectAsState()
    val session by EmulatorWatch.session.collectAsState()
    val gameNow = if (frontKnown) emulatorShowing else session != null
    LaunchedEffect(gameNow) { GameFocus.gameRunning.value = gameNow }
    // What the screen goes by: a game that's just started can look gone for a moment as its app
    // passes from one of its screens to the next (Asterwake's do); the game's page stays up through
    // that instead of flashing to the games and back. Over once it's really gone (see
    // Frontend.gameJustStarted) or you close it.
    var gameOn by remember { mutableStateOf(gameNow) }
    LaunchedEffect(gameNow) {
        if (gameNow) { gameOn = true; return@LaunchedEffect }
        while (com.nerfherder.walkthor.ui.Frontend.gameJustStarted()) kotlinx.coroutines.delay(150)
        if (gameOn) com.nerfherder.walkthor.ui.Lights.cameBack()
        gameOn = false
    }

    /** The tab open while you play (Home unless you've pinned another); a guide being read is [openId]. */
    var gameTab by remember { mutableStateOf(resumeGame?.let { GameTab.shownOrNull(DrawerPlace.tab) } ?: GameTab.HOME) }
    /** The library, reached from Home's WalkThor button while a game is in front. */
    var libraryOpen by remember { mutableStateOf(false) }
    /** The open tab was reached from Multi, so Back goes back there. */
    var fromAll by remember { mutableStateOf(false) }
    /** The guide whose opening flourish is playing, and the last guide opened (no flourish again). */
    var introFor by rememberSaveable { mutableStateOf<String?>(null) }
    var lastOpened by rememberSaveable { mutableStateOf<String?>(resumeGame?.let { DrawerPlace.lastOpened }) }
    /** "Add a guide" beside a game in the library: the next imported guide goes with that game. */
    var linkImportTo by remember { mutableStateOf<com.nerfherder.walkthor.data.LaunchedGame?>(null) }
    var pinned by remember { mutableStateOf(GameTab.shownOrNull(GameTabs.openOn(context, PIN_KEY))?.takeIf { it != GameTab.HOME }) }
    /** The game in front's own key, for its own settings (the tab it opens on). */
    fun gameKey(): String? = launchedRom(context)?.id ?: EmulatorWatch.topGame(context)?.pkg
    /** The tab this game opens on: its own choice, else the one for every game, else Home. */
    fun opensOnFor(key: String?): GameTab? =
        key?.let { GameTab.shownOrNull(GameTabs.openOn(context, "game:$it")) }
            ?: GameTab.shownOrNull(GameTabs.openOn(context, PIN_KEY))?.takeIf { it != GameTab.HOME }

    // Where you are, for the game in front, so a rebuilt drawer comes back there.
    LaunchedEffect(gameOn, gameTab, openId, lastOpened) {
        if (!gameOn) return@LaunchedEffect
        EmulatorWatch.topGame(context)?.pkg?.let { pkg ->
            DrawerPlace.gamePkg = pkg; DrawerPlace.tab = gameTab; DrawerPlace.bookId = openId; DrawerPlace.lastOpened = lastOpened
        }
    }
    var resuming by remember { mutableStateOf(resumeGame != null) }

    // A game came to the front: start on Home (or the tab you pinned). Not when this is the drawer
    // built again for the same game: then it's where you were.
    LaunchedEffect(gameOn) {
        if (!gameOn) return@LaunchedEffect
        if (resuming) { resuming = false; return@LaunchedEffect }
        libraryOpen = false
        fromAll = false
        val first = opensOnFor(gameKey()) ?: GameTab.HOME
        // On the Guide tab: the guide for the game WalkThor just started, if it has one.
        val launched = if (first == GameTab.GUIDE) launchedRom(context) else null
        val launchedGuide = launched?.let { com.nerfherder.walkthor.data.GameGuides.pick(context, books, it.asGame()) }
        when {
            launchedGuide != null -> openId = launchedGuide.id
            // A game of yours with no guide yet: the guides to pick from, not another game's.
            launched != null -> { openId = null; gameTab = first }
            first == GameTab.GUIDE && lastOpened != null && books.any { it.id == lastOpened } -> openId = lastOpened
            else -> { openId = null; gameTab = first }
        }
        // A game is starting and may need a lot of memory: let go of cached pages first.
        com.nerfherder.walkthor.data.PdfSource.trimAll()
        runCatching { coil.Coil.imageLoader(context).memoryCache?.clear() }
        AutoDim.wake()
    }

    LaunchedEffect(Unit) {
        library.opened.collect { id ->
            linkImportTo?.let { g -> com.nerfherder.walkthor.data.GameGuides.remember(context, g, id) }
            linkImportTo = null
            openId = id
        }
    }

    // ---- boot screen: a fresh open of the app on its own (not alongside a game) ----
    var booting by rememberSaveable { mutableStateOf(boot && !gameInFront()) }
    var bootFinished by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!booting) return@LaunchedEffect
        delay(BOOT_MIN_MS)
        bootFinished = true
    }

    // Each time a guide is opened, play its intro (see introFor / lastOpened above).
    LaunchedEffect(openId) {
        if (openId != null && openId != lastOpened && !booting) introFor = openId
        if (openId != null) lastOpened = openId
    }
    /** A guide, with its opening flourish playing over it the first time it opens. */
    @Composable
    fun Reader(id: String, onBack: () -> Unit, tabs: TabsState?) {
        Box(Modifier.fillMaxSize()) {
            ReaderScreen(
                bookId = id,
                onBack = onBack,
                onClose = host::closeApp,
                onSwapScreen = if (canSwap) ({ host.swapScreen(id) }) else null,
                tabs = tabs,
            )
            // The opening flourish; the guide loads underneath while it plays.
            val introBook = books.firstOrNull { it.id == introFor }
            if (introBook != null) {
                GuideIntro(
                    book = introBook,
                    cover = remember(introBook.id, introBook.cover) { library.coverFile(introBook) },
                    onDone = { introFor = null },
                )
            }
        }
    }

    // ---- your games (the frontend), with no game running ----
    val frontOn by com.nerfherder.walkthor.ui.Frontend.enabled(context).collectAsState()
    val romLibrary = remember { com.nerfherder.walkthor.data.RomLibrary.get(context) }
    val allRoms by romLibrary.roms.collectAsState()
    LaunchedEffect(Unit) { romLibrary.load() }
    // Shortcuts other apps added to the home screen join your games.
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.PinnedShortcuts.load(context) }
    val pinnedShortcuts by com.nerfherder.walkthor.data.PinnedShortcuts.all.collectAsState()
    val gamesAndShortcuts = remember(allRoms, pinnedShortcuts) { allRoms + com.nerfherder.walkthor.data.PinnedShortcuts.asRoms(pinnedShortcuts) }
    /** The library (guides, settings), reached from the games' WalkThor button. */
    var mainTab by remember { mutableStateOf<com.nerfherder.walkthor.ui.MainTab>(com.nerfherder.walkthor.ui.MainTab.Games) }
    var searchRequests by remember { mutableStateOf(0) }
    // As your home app, WalkThor's screens don't dim while no game is running.
    val homeHold = remember { Any() }
    DisposableEffect(gameOn) {
        val isHome = runCatching {
            context.packageManager.resolveActivity(
                android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME),
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName == context.packageName
        }.getOrDefault(false)
        AutoDim.holdBright(homeHold, !gameOn && isHome)
        onDispose { AutoDim.holdBright(homeHold, false) }
    }
    // With no game running, the top screen is kept up: if something closes it (closing apps from
    // the drawer, say), it comes back within a couple of seconds.
    val keepTopOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(gameOn) {
        if (gameOn) return@LaunchedEffect
        val activity = context as? android.app.Activity ?: return@LaunchedEffect
        keepTopOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                kotlinx.coroutines.delay(400L)
                runCatching { com.nerfherder.walkthor.ui.Frontend.ensureTop(activity) }
            }
        }
    }
    // The accents follow the stick lights, also when you change them on AYN's side: look now and then.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3_000L)
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { StickLights.color(context) } }
        }
    }
    // A game ended: back on your games.
    LaunchedEffect(gameOn) { if (!gameOn) mainTab = com.nerfherder.walkthor.ui.MainTab.Games }

    fun libraryActions(backToGames: (() -> Unit)?) = LibraryActions(
                    onOpen = { openId = it.id },
                    onImport = host::pickGuide,
                    onDelete = library::delete,
                    onRename = library::rename,
                    coverFile = library::coverFile,
                    onToggleAlwaysBottom = { DisplayHelper.setAlwaysBottom(context, it) },
                    onToggleSwipeToOpen = { SwipeLauncher.setEnabled(context, it) },
                    onClose = host::closeApp,
                    onGrantSwipePermission = { SwipeLauncher.requestPermission(context) },
                    hasSwipeConsent = { SwipeLauncher.hasConsent(context) },
                    onSwipeConsent = { SwipeLauncher.setConsent(context, it) },
                    isSwipeServiceOn = { SwipeLauncher.isServiceOn(context) },
                    onOpenAppInfo = { SwipeLauncher.openAppInfo(context) },
                    onSwapScreen = if (canSwap) ({ host.swapScreen(null) }) else null,
                    onLinkRoms = host::pickRomFolder,
                    onAddGuideFor = { game -> linkImportTo = game; host.pickGuide() },
                    onBackToGame = if (gameOn) ({ libraryOpen = false }) else null,
                    onLinkArt = host::pickArtFolder,
                    onLinkMusic = host::pickMusicFolder,
                    onPickDataFolder = host::pickDataFolder,
                    onBackToGames = backToGames,
                )

    val current = openId
    // During a game, the bottom screen's WalkThor is plain black (tap it for Home and the tabs),
    // unless you have the drawer come up when a game starts, or the game uses both screens.
    val drawerOnStart by EmulatorWatch.on.collectAsState()
    var blackRevealed by remember(gameOn) { mutableStateOf(false) }
    val bothScreens = remember(gameOn, emulatorShowing, session) {
        gameOn && runCatching { EmulatorWatch.bothScreensGameShowing(context) }.getOrDefault(false)
    }
    val blackDuringGame = host is MainActivity && gameOn && !libraryOpen && !drawerOnStart && !bothScreens && !blackRevealed &&
        openId == null

    if (blackDuringGame) {
        Box(
            Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) { blackRevealed = true },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.material3.Text("Tap to open WalkThor", color = BookColors.TextMuted.copy(alpha = 0.5f), fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp))
        }
    } else if ((gameOn || host !is MainActivity) && !libraryOpen) {
        // ---- a game is in front (or this is the drawer): Home and the other tabs, along the top ----
        // (Only Home dims while these are up.)
        DisposableEffect(Unit) {
            val holder = Any()
            AutoDim.showingGameScreens(holder, true)
            onDispose { AutoDim.showingGameScreens(holder, false) }
        }
        // What's playing, for the tabs that keep things per game (Mirror's areas, Shots): the app in front.
        val front = remember(session, emulatorShowing) { EmulatorWatch.topGame(context) ?: session }
        val game = remember(front?.pkg, front?.at) {
            front?.let { com.nerfherder.walkthor.data.LaunchedGame(it.name, null, it.name, it.at, emulatorPkg = it.pkg) }
                ?: com.nerfherder.walkthor.data.LaunchedGame("Game", null, null, 0L)
        }
        val lastGuide = books.firstOrNull { it.id == lastOpened }
        /** The game you started from WalkThor, if it's the one playing: Home is then just that game. */
        val launchedHome = remember(front?.pkg, front?.at) { launchedRom(context) }
        val selectedTab = if (current != null) GameTab.GUIDE else gameTab
        fun selectTab(tab: GameTab) {
            AutoDim.wake()
            if (tab == selectedTab && tab != GameTab.GUIDE) return
            // Opened from Multi (or moving between tabs after that): Back returns to Multi.
            fromAll = when {
                tab == GameTab.ALL || tab == GameTab.HOME -> false
                selectedTab == GameTab.ALL -> true
                else -> fromAll
            }
            // The Guide tab opens this game's own guide (where you left off); with none picked yet,
            // the guides to choose one from (it's remembered for this game).
            openId = null
            gameTab = tab
            if (tab == GameTab.GUIDE) {
                com.nerfherder.walkthor.data.GameGuides.pick(context, books, launchedHome?.asGame() ?: game)?.let { b ->
                    lastOpened = b.id // not a fresh open: no opening flourish
                    openId = b.id
                }
            }
        }
        val tabs = TabsState(
            selected = selectedTab,
            pinned = pinned,
            onPin = { tab ->
                // Long-press a tab: the drawer opens on it from now on (again, or Home, to go back to Home).
                val next = if (pinned == tab || tab == GameTab.HOME) null else tab
                GameTabs.setOpenOn(context, PIN_KEY, next)
                pinned = next
                com.nerfherder.walkthor.ScreenMessage.toast(context, "WalkThor will open on ${next?.label ?: "Home"} while you play", Toast.LENGTH_SHORT).show()
            },
            onSelect = ::selectTab,
        )
        SideEffect { GameTabs.state.value = tabs }
        DisposableEffect(Unit) { onDispose { GameTabs.state.value = null } }
        // The mirror's capture keeps running (paused) while you're on other tabs.
        // Multi only needs the capture when it shows the Mirror or Stats panel.
        val multiPanels by com.nerfherder.walkthor.ui.AllLayout.panels(context).collectAsState()
        // Where the display driver gives the frame rate, Stats doesn't need to count captured frames.
        val driverFps by com.nerfherder.walkthor.ui.DriverFps.available.collectAsState()
        val mirrorFrame = rememberMirrorFrame(
            active = current == null && (gameTab == GameTab.MIRROR || gameTab == GameTab.SHOTS ||
                (gameTab == GameTab.ALL && (GameTab.MIRROR in multiPanels || GameTab.SHOTS in multiPanels))),
            counting = driverFps != true && current == null && (gameTab == GameTab.STATS || (gameTab == GameTab.ALL && GameTab.STATS in multiPanels)),
        )
        val toHome = { openId = null; gameTab = GameTab.HOME; fromAll = false }
        // Back from a page: to Home, where the cards are.
        val back = toHome
        val bar: @Composable () -> Unit = {
            GameTabBar(selectedTab, ::selectTab, onBack = back, onClose = host::closeApp)
        }
        com.nerfherder.walkthor.ui.PlayingLook(launchedHome) {
        Box(Modifier.fillMaxSize().background(com.nerfherder.walkthor.ui.backdropOr(BookColors.Ink))) {
          Box(Modifier.fillMaxSize().behindGlass()) {
          // Switching tabs: a quick crossfade (the tab line glides across at the same time).
          androidx.compose.animation.AnimatedContent(
            targetState = current to gameTab,
            transitionSpec = {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))
            },
            label = "gameTab",
          ) { (shownBook, shownTab) ->
            when {
                // (A guide keeps plain black round it.)
                shownBook != null -> androidx.compose.runtime.CompositionLocalProvider(com.nerfherder.walkthor.ui.LocalBackdrop provides false) { Reader(shownBook, onBack = { openId = null; gameTab = GameTab.GUIDE }, tabs = tabs) }
                shownTab == GameTab.ALL -> {
                    BackHandler { toHome() }
                    com.nerfherder.walkthor.ui.AllScreen(
                        game = game,
                        guide = lastGuide,
                        frame = mirrorFrame,
                        onOpen = { t ->
                            if (t == GameTab.GUIDE && lastGuide != null) {
                                fromAll = true
                                lastOpened = lastGuide.id // switching tabs, not opening anew: skip the opening flourish
                                openId = lastGuide.id
                            } else selectTab(t)
                        },
                        onStartCapture = host::requestMirror,
                        topBar = {
                            GameTabBar(
                                selectedTab, ::selectTab, onBack = toHome, onClose = host::closeApp,
                                trailing = { com.nerfherder.walkthor.ui.MultiMenu(onClose = host::closeApp) },
                            )
                        },
                    )
                }
                shownTab == GameTab.DRAWER -> {
                    BackHandler { back() }
                    val key = remember(front?.pkg, front?.at) { gameKey() }
                    var opens by remember(key) { mutableStateOf(opensOnFor(key) ?: GameTab.HOME) }
                    val guideFor = launchedHome?.asGame() ?: game
                    com.nerfherder.walkthor.ui.DrawerTab(
                        gameName = launchedHome?.title ?: front?.name,
                        systemColor = launchedHome?.let { com.nerfherder.walkthor.ui.SystemColors.color(com.nerfherder.walkthor.data.PinnedShortcuts.looksLike(it)) },
                        opensOn = opens.label,
                        guide = remember(books, guideFor) { com.nerfherder.walkthor.data.GameGuides.pick(context, books, guideFor)?.title },
                        onOpensOn = {
                            // Steps through the tabs; this game opens on the one chosen.
                            val all = GameTab.SHOWN
                            val next = all[(all.indexOf(opens) + 1) % all.size]
                            opens = next
                            key?.let { GameTabs.setOpenOn(context, "game:$it", next) }
                        },
                        onGuide = { gameTab = GameTab.GUIDE; openId = null },
                        topBar = bar,
                    )
                }
                shownTab == GameTab.APPS -> {
                    BackHandler { back() }
                    com.nerfherder.walkthor.ui.AppsScreen(topBar = bar)
                }
                shownTab == GameTab.GUIDE -> {
                    BackHandler { back() }
                    Column(Modifier.fillMaxSize()) {
                        bar()
                        // No guide picked for this game yet: the one you choose opens here every time.
                        com.nerfherder.walkthor.ui.GuidePickPanel(
                            books = books,
                            coverFile = library::coverFile,
                            onAddGuide = { linkImportTo = launchedHome?.asGame() ?: game; host.pickGuide() },
                            onPick = { b ->
                                com.nerfherder.walkthor.data.GameGuides.remember(context, launchedHome?.asGame() ?: game, b.id)
                                openId = b.id
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                shownTab == GameTab.MIRROR -> {
                    BackHandler { back() }
                    MirrorScreen(
                        game = game.title,
                        onBack = back,
                        onStartCapture = host::requestMirror,
                        frame = mirrorFrame,
                        topBar = bar,
                    )
                }
                shownTab == GameTab.SHOTS -> {
                    BackHandler { back() }
                    com.nerfherder.walkthor.ui.ShotsScreen(
                        game = game.title,
                        frame = mirrorFrame,
                        onStartCapture = host::requestMirror,
                        topBar = bar,
                    )
                }
                shownTab == GameTab.CAPTIONS -> {
                    BackHandler { back() }
                    com.nerfherder.walkthor.ui.CaptionsScreen(onStartCapture = host::requestMirror, topBar = bar)
                }
                shownTab == GameTab.LEVELS -> {
                    BackHandler { back() }
                    com.nerfherder.walkthor.ui.LevelsScreen(topBar = bar)
                }
                shownTab == GameTab.STATS -> {
                    BackHandler { back() }
                    com.nerfherder.walkthor.ui.StatsScreen(game = game, onStartCapture = host::requestMirror, topBar = bar)
                }
                shownTab == GameTab.FACE -> {
                    BackHandler { back() }
                    ControlsScreen(game = game, onBack = back, topBar = bar)
                }
                else -> {
                    // Home: the same as when no game is running, under the tabs. It's the one that dims.
                    BackHandler { libraryOpen = true }
                    DisposableEffect(Unit) {
                        val holder = Any()
                        AutoDim.showingNowPlaying(holder, true)
                        onDispose { AutoDim.showingNowPlaying(holder, false) }
                    }
                    // Home: the game's art and name, and a card for each page.
                    val guideFor = launchedHome?.asGame() ?: game
                    val guideTitle = remember(books, guideFor) { com.nerfherder.walkthor.data.GameGuides.pick(context, books, guideFor)?.title }
                    val fps by com.nerfherder.walkthor.ui.FpsMeter.history.collectAsState()
                    val listening by com.nerfherder.walkthor.data.Captions.on.collectAsState()
                    com.nerfherder.walkthor.ui.GameCardsHome(
                        title = launchedHome?.title ?: front?.name ?: "Playing",
                        sub = launchedHome?.let { r -> com.nerfherder.walkthor.data.RomLibrary.system(r.system)?.name ?: r.system },
                        emulator = front?.name?.takeIf { launchedHome != null },
                        rom = launchedHome,
                        hints = mapOf(
                            GameTab.DRAWER to "Levels, lights, fan",
                            GameTab.GUIDE to (guideTitle ?: "Pick a guide"),
                            GameTab.MIRROR to "Part of the game",
                            GameTab.STATS to (fps.lastOrNull()?.let { "$it FPS" } ?: "Frame rate, heat"),
                            GameTab.SHOTS to "Pictures, clips",
                            GameTab.CAPTIONS to (if (listening) "Listening" else "Ready"),
                            GameTab.FACE to "What each one is",
                        ),
                        onOpen = ::selectTab,
                        onClose = { com.nerfherder.walkthor.CloseApps.closeGame(context, front?.pkg) },
                        startedAt = front?.at ?: 0L,
                        played = remember(launchedHome?.id) { launchedHome?.let { com.nerfherder.walkthor.data.GamePlays.timeText(com.nerfherder.walkthor.data.GamePlays.playTime(context, it)) } },
                        usualFor = game.title,
                    )
                }
            }
          }
          }
          // On Home and every page (not Apps or a guide): swipe up from the bottom edge for your apps.
          if (gameTab != GameTab.APPS && current == null) {
              com.nerfherder.walkthor.ui.ShelfPullUp(
                  onOpenApp = { pkg -> com.nerfherder.walkthor.ui.AppCatalog.open(context, pkg, here = true) },
                  onAllApps = { selectTab(GameTab.APPS) },
              )
          }
        }
        }
    } else if (current != null) {
        Reader(current, onBack = { openId = null }, tabs = null)
    } else if (!gameOn) {
        // ---- no game running: your games or your apps, all bubbles; Settings opens with Start ----
        DisposableEffect(Unit) { onDispose { com.nerfherder.walkthor.ui.Frontend.hideTopSoon() } }
        val swapScope = rememberCoroutineScope()
        val home = mainTab == com.nerfherder.walkthor.ui.MainTab.Games || mainTab == com.nerfherder.walkthor.ui.MainTab.Apps
        // Left alone for a minute on your games or apps, with WalkThor on both screens: the clock (see AtRest).
        val restAwake by com.nerfherder.walkthor.ui.rememberScreenAwake()
        val leftAlone by com.nerfherder.walkthor.ui.UserIdle.long.collectAsState()
        LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.AtRest.load(context) }
        LaunchedEffect(restAwake, home) { com.nerfherder.walkthor.ui.UserIdle.poke() }
        LaunchedEffect(leftAlone) {
            if (leftAlone && home && restAwake && com.nerfherder.walkthor.ui.AtRest.wanted.value && com.nerfherder.walkthor.ui.Frontend.topVisible &&
                !com.nerfherder.walkthor.data.Avatars.editing.value && com.nerfherder.walkthor.ui.Frontend.launching.value == null
            ) com.nerfherder.walkthor.ui.AtRest.on.value = true
        }
        DisposableEffect(Unit) { onDispose { com.nerfherder.walkthor.ui.AtRest.on.value = false } }
        var lastHome by remember { mutableStateOf<com.nerfherder.walkthor.ui.MainTab>(com.nerfherder.walkthor.ui.MainTab.Games) }
        var lastSettings by remember { mutableStateOf<com.nerfherder.walkthor.ui.MainTab>(com.nerfherder.walkthor.ui.MainTab.Updates) }
        // A setting picked in Settings' Search: its section's tab opens.
        val searchOpen by com.nerfherder.walkthor.ui.SettingsSearch.open.collectAsState()
        LaunchedEffect(searchOpen) {
            val sec = searchOpen ?: return@LaunchedEffect
            if (mainTab is com.nerfherder.walkthor.ui.MainTab.Settings || mainTab == com.nerfherder.walkthor.ui.MainTab.Updates) {
                val t = com.nerfherder.walkthor.ui.MainTab.Settings(sec)
                mainTab = t; lastSettings = t
                com.nerfherder.walkthor.ui.SettingsSearch.open.value = null
            }
        }
        // Games and Apps are two islands: [world] is where you are between them (0 Games, 1 Apps).
        val world = remember { androidx.compose.animation.core.Animatable(if (mainTab == com.nerfherder.walkthor.ui.MainTab.Apps) 1f else 0f) }
        val worldGapRef = remember { floatArrayOf(1f) }
        // The island with the controller: the one you're on, until you've fully arrived at the other.
        val activeIsland = if (mainTab == com.nerfherder.walkthor.ui.MainTab.Apps) com.nerfherder.walkthor.ui.MainTab.Apps else com.nerfherder.walkthor.ui.MainTab.Games
        fun glideTo(target: Float, velocity: Float = 0f) {
            com.nerfherder.walkthor.ui.CloudSwap.busy = true
            com.nerfherder.walkthor.ui.CloudSwap.moving.value = true
            // (The top screen sets off with it.)
            com.nerfherder.walkthor.ui.AppsTop.heading.value = target >= 0.5f
            swapScope.launch {
                var there = false
                try {
                    world.animateTo(target, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing), velocity)
                    mainTab = if (target >= 0.5f) com.nerfherder.walkthor.ui.MainTab.Apps else com.nerfherder.walkthor.ui.MainTab.Games
                    lastHome = mainTab
                    there = true
                } finally {
                    if (!there) com.nerfherder.walkthor.ui.AppsTop.heading.value = null
                    com.nerfherder.walkthor.ui.CloudSwap.busy = false
                    com.nerfherder.walkthor.ui.CloudSwap.moving.value = false
                }
            }
        }
        // Back from Settings: on the island you left.
        LaunchedEffect(mainTab) {
            if (!com.nerfherder.walkthor.ui.CloudSwap.busy && (mainTab == com.nerfherder.walkthor.ui.MainTab.Games || mainTab == com.nerfherder.walkthor.ui.MainTab.Apps)) {
                world.snapTo(if (mainTab == com.nerfherder.walkthor.ui.MainTab.Apps) 1f else 0f)
            }
        }
        fun swapHome() {
            if (com.nerfherder.walkthor.ui.CloudSwap.busy) return
            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
            glideTo(if (mainTab == com.nerfherder.walkthor.ui.MainTab.Apps) 0f else 1f)
        }
        // (Dragging past a cloud's edge no longer carries you to the other island: the buttons do.)
        // Into and out of Settings: a quick fade through black rather than a cut (with Game art's look,
        // through the art to Settings' map: see SettingsBehind).
        val dip = remember { androidx.compose.animation.core.Animatable(0f) }
        val artLook = com.nerfherder.walkthor.ui.quietLook()
        var dipping by remember { mutableStateOf(false) }
        fun throughBlack(change: () -> Unit) {
            if (dipping) return
            dipping = true
            swapScope.launch {
                try {
                    dip.animateTo(1f, androidx.compose.animation.core.tween(150, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                    change()
                    kotlinx.coroutines.delay(32)
                    dip.animateTo(0f, androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                } finally { dip.snapTo(0f); dipping = false }
            }
        }
        fun openSettings() {
            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
            throughBlack { mainTab = lastSettings }
        }
        fun closeSettings() {
            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
            throughBlack { mainTab = lastHome }
        }
        // L1 / R1: Games and Apps. Start: Settings, and back.
        androidx.compose.runtime.SideEffect {
            com.nerfherder.walkthor.ui.MainTabs.shoulder = { e ->
                val shoulder = e.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || e.keyCode == KeyEvent.KEYCODE_BUTTON_R1
                val start = e.keyCode == KeyEvent.KEYCODE_BUTTON_START
                // In Settings, L1 / R1 do nothing (move along the rail with the D-pad, or tap).
                if (!shoulder && !start) false
                else if (shoulder && !home) false
                else {
                    if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                        val tabs = com.nerfherder.walkthor.ui.SettingsTabs
                        when {
                            start -> if (home) openSettings() else closeSettings()
                            home -> swapHome()
                            else -> {
                                val i = tabs.indexOf(mainTab).coerceAtLeast(0) + if (e.keyCode == KeyEvent.KEYCODE_BUTTON_R1) 1 else -1
                                mainTab = tabs[(i + tabs.size) % tabs.size]
                                lastSettings = mainTab
                                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
                            }
                        }
                    }
                    true
                }
            }
        }
        DisposableEffect(Unit) { onDispose { com.nerfherder.walkthor.ui.MainTabs.shoulder = null } }
        // Background music while these are up and WalkThor is on screen (not during a game).
        val musicOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
        DisposableEffect(musicOwner) {
            val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                when (e) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> com.nerfherder.walkthor.data.MenuMusic.showing(context, true)
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> com.nerfherder.walkthor.data.MenuMusic.showing(context, false)
                    else -> {}
                }
            }
            musicOwner.lifecycle.addObserver(obs)
            onDispose {
                musicOwner.lifecycle.removeObserver(obs)
                com.nerfherder.walkthor.data.MenuMusic.showing(context, false)
            }
        }
        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).drawWithContent {
                drawContent()
                val d = dip.value
                // (With Game art's look, what's in front fades instead, and the art behind it gives way to Settings' map.)
                if (d > 0f && !artLook) drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = d))
            },
        ) {
            if (artLook) com.nerfherder.walkthor.ui.SettingsBehind(open = !home, fromGames = lastHome == com.nerfherder.walkthor.ui.MainTab.Games) { dip.value }
            Box(Modifier.fillMaxSize().graphicsLayer { if (artLook) alpha = 1f - dip.value }) {
            when (val tab = mainTab) {
                com.nerfherder.walkthor.ui.MainTab.Games, com.nerfherder.walkthor.ui.MainTab.Apps -> androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Games and Apps: two islands of bubbles in one dotted space. Moving between them
                    // pulls back to show both, glides across, then settles in on the other.
                    val w = constraints.maxWidth.toFloat()
                    val gap = w * 1.3f
                    worldGapRef[0] = gap
                    // Only which islands are there (and which half you're in) is read here, not every step
                    // of the move: reading that would rebuild both islands on every frame.
                    val showGames by remember { androidx.compose.runtime.derivedStateOf { world.value < 0.999f } }
                    val showApps by remember { androidx.compose.runtime.derivedStateOf { world.value > 0.001f } }
                    val onGamesHalf by remember { androidx.compose.runtime.derivedStateOf { world.value < 0.5f } }
                    // (Games and apps no longer zoom and slide between them: one lifts off, the other drops in.)
                    val zoom = 1f
                    val screenH = constraints.maxHeight.toFloat()
                    val gamesAway = remember { com.nerfherder.walkthor.ui.Cascade({ (world.value * 2f).coerceIn(0f, 1f) }, { mainTab == com.nerfherder.walkthor.ui.MainTab.Apps }, { screenH }, { w }) }
                    val appsAway = remember { com.nerfherder.walkthor.ui.Cascade({ ((1f - world.value) * 2f).coerceIn(0f, 1f) }, { mainTab != com.nerfherder.walkthor.ui.MainTab.Apps }, { screenH }, { w }) }
                    fun fadeFor(p: Float): Float { val k = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f); return 1f - k * k * (3f - 2f * k) }
                    val swapMoving = com.nerfherder.walkthor.ui.CloudSwap.moving.value
                    LaunchedEffect(swapMoving) { if (!swapMoving) com.nerfherder.walkthor.ui.Lit.settled() }
                    DisposableEffect(Unit) {
                        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
                        onDispose { com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false }
                    }
                    // Behind the bubbles: the chosen game's art, your picture, or the Lit glow.
                    LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.Backdrop.load(context) }
                    val backdropMode by com.nerfherder.walkthor.ui.Backdrop.mode.collectAsState()
                    val backdropVersion by com.nerfherder.walkthor.ui.Backdrop.version.collectAsState()
                    val spotForBackdrop by com.nerfherder.walkthor.ui.Frontend.spotlight.collectAsState()
                    val folderSlide by com.nerfherder.walkthor.ui.Frontend.folderSlide.collectAsState()
                    val backdrop: Any? = when (backdropMode) {
                        com.nerfherder.walkthor.ui.Backdrop.GAME -> if (!onGamesHalf) null else spotForBackdrop?.let { sp ->
                            // A folder: the art of whichever game its slideshow on the top screen is showing.
                            val f = sp.folder
                            if (f != null && folderSlide?.first == f.id) sp.folderSpots.getOrNull(folderSlide!!.second)?.let { it.hero ?: it.cover } ?: sp.hero ?: sp.cover
                            else sp.hero ?: sp.cover
                        }
                        com.nerfherder.walkthor.ui.Backdrop.PICTURE -> remember(backdropVersion) { com.nerfherder.walkthor.ui.Backdrop.file(context) }.takeIf { it.exists() }
                        else -> null
                    }
                    // Tilting the Thor: the art here moves with the top screen's, the games in front of it the other way.
                    val bottomTilt = com.nerfherder.walkthor.ui.rememberTilt(enabled = backdrop != null)
                    Box(Modifier.fillMaxSize().behindGlass()) { com.nerfherder.walkthor.ui.BackdropPicture(backdrop, bottomTilt, quiet = backdropMode == com.nerfherder.walkthor.ui.Backdrop.GAME) }
                    // Starting a game: its art comes up to full brightness, on both screens.
                    if (backdropMode == com.nerfherder.walkthor.ui.Backdrop.GAME) LightsUp(backdrop, top = false)
                    val lit = backdropMode == com.nerfherder.walkthor.ui.Backdrop.LIT
                    if (lit) com.nerfherder.walkthor.ui.LitBackdrop()
                    // Otherwise (the apps side, or no picture yet): plain true black, no dots.
                    androidx.compose.runtime.CompositionLocalProvider(com.nerfherder.walkthor.ui.LocalLit provides lit) {
                    Box(Modifier.fillMaxSize()) {
                        if (showGames) Box(Modifier.fillMaxSize().graphicsLayer {
                            alpha = fadeFor(gamesAway.island())
                            // In front of the art: a little the other way as you tilt.
                            translationX = -bottomTilt.x.floatValue * 6.dp.toPx()
                            translationY = -bottomTilt.y.floatValue * 4.dp.toPx()
                        }) {
                            androidx.compose.runtime.CompositionLocalProvider(com.nerfherder.walkthor.ui.LocalCascade provides gamesAway) {
                            com.nerfherder.walkthor.ui.FrontendScreen(
                        roms = gamesAndShortcuts,
                        books = books,
                        coverFile = library::coverFile,
                        onOpenGuide = { openId = it.id },
                        onAddGuideFor = { game -> linkImportTo = game; host.pickGuide() },
                        onOpenLibrary = { openSettings() },
                        onOpenApps = { swapHome() },
                        onLinkRoms = host::pickRomFolder,
                        searchRequests = searchRequests,
                            active = activeIsland == com.nerfherder.walkthor.ui.MainTab.Games,
                        )
                            }
                        }
                        if (showApps) Box(Modifier.fillMaxSize().graphicsLayer { alpha = fadeFor(appsAway.island()) }) {
                            androidx.compose.runtime.CompositionLocalProvider(com.nerfherder.walkthor.ui.LocalCascade provides appsAway) {

                        if (activeIsland == com.nerfherder.walkthor.ui.MainTab.Apps) BackHandler { swapHome() }
                        // The top screen shows the app you're on, the way Settings' does.
                        val appsActivity = context as? android.app.Activity
                        DisposableEffect(activeIsland) {
                            if (activeIsland != com.nerfherder.walkthor.ui.MainTab.Apps) return@DisposableEffect onDispose { }
                            com.nerfherder.walkthor.ui.AppsTop.active.value = true
                            com.nerfherder.walkthor.ui.AppsTop.heading.value = null
                            appsActivity?.let { com.nerfherder.walkthor.ui.Frontend.showTop(it, moveDown = false) }
                            onDispose {
                                com.nerfherder.walkthor.ui.AppsTop.active.value = false
                                com.nerfherder.walkthor.ui.AppsTop.heading.value = null
                                com.nerfherder.walkthor.ui.Frontend.hideTopSoon()
                            }
                        }
                        com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, onSwitch = { swapHome() }, onSettings = { openSettings() }, active = activeIsland == com.nerfherder.walkthor.ui.MainTab.Apps)
                            }
                                            }
                    }
                    }
                }
                else -> com.nerfherder.walkthor.ui.SettingsRail(
                    selected = tab,
                    onSelect = {
                        if (it != mainTab) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.TAB)
                        mainTab = it; lastSettings = it
                    },
                    onClose = { closeSettings() },
                ) {
                    BackHandler { closeSettings() }
                    when (tab) {
                        com.nerfherder.walkthor.ui.MainTab.Updates -> {
                        
                        // The top screen sums up what's waiting.
                        val updatesActivity = context as? android.app.Activity
                        DisposableEffect(Unit) {
                            com.nerfherder.walkthor.ui.UpdatesTop.active.value = true
                            updatesActivity?.let { com.nerfherder.walkthor.ui.Frontend.showTop(it, moveDown = false) }
                            onDispose {
                                com.nerfherder.walkthor.ui.UpdatesTop.active.value = false
                                com.nerfherder.walkthor.ui.Frontend.hideTopSoon()
                            }
                        }
                        com.nerfherder.walkthor.ui.UpdatesScreen(header = false)
                    }
                        is com.nerfherder.walkthor.ui.MainTab.Settings -> LibraryScreen(
                        startInSettings = tab.section,
                        settingsOnly = true,
                        settingsInTabs = true,
                        books = books,
                        alwaysBottom = alwaysBottom,
                        swipeToOpen = swipeOn,
                        swipeNeedsPermission = swipeNeedsPermission,
                        actions = libraryActions { closeSettings() },
                    )
                        else -> {}
                    }
                }
            }
            }
        }
    } else {
        // ---- the library, during a game ----
        LibraryScreen(
            books = books,
            alwaysBottom = alwaysBottom,
            swipeToOpen = swipeOn,
            swipeNeedsPermission = swipeNeedsPermission,
            actions = libraryActions(null),
        )
        if (gameOn) BackHandler { libraryOpen = false }
    }

    if (booting) {
        BootScreen(
            light = false,
            status = com.nerfherder.walkthor.ui.BootStatus.Idle,
            finished = bootFinished,
            onSkip = { bootFinished = true },
            onGone = { booting = false },
        )
    }

    ImportDialogs(
        state = importState,
        onCancel = library::cancelImport,
        onDismissError = library::dismissError,
    )
}

/** How long after WalkThor becomes the top app before it hands priority back to the game. */
private const val HAND_BACK_DELAY_MS = 2_500L
/** The same, when WalkThor has just reopened itself (no boot screen to wait for). */
private const val REVIVED_HAND_BACK_DELAY_MS = 1_000L
/** The hand-back tap only happens this soon after WalkThor opens. */
private const val HAND_BACK_WINDOW_MS = 20_000L

/** Shortest the boot screen shows, so it reads as an animation rather than a flicker. */
private const val BOOT_MIN_MS = 1_100L
/** Set once per process. */
private var imageLoaderSet = false

/**
 * WalkThor's image loader, with a small memory cache (covers, icons). Set up by whichever starts
 * first, the app or the service: before, only the app set it, so when the drawer was all that
 * had run, images used the library's default cache, several times the size.
 */
@Synchronized
fun installWalkThorImageLoader(context: android.content.Context) {
    if (imageLoaderSet) return
    imageLoaderSet = true
    val app = context.applicationContext
    coil.Coil.setImageLoader(
        coil.ImageLoader.Builder(app)
            .memoryCache { coil.memory.MemoryCache.Builder(app).maxSizePercent(0.06).build() }
            // Covers and other images without see-through parts at half the memory per pixel.
            .allowRgb565(true)
            .build()
    )
}

/** The pinned tab is the same for every game, kept under this one key. */
private const val PIN_KEY = "any game"

/** Where you were in the drawer during the current game (kept while the drawer itself is let go). */
internal object DrawerPlace {
    @Volatile var gamePkg: String? = null
    @Volatile var tab: GameTab? = null
    @Volatile var bookId: String? = null
    @Volatile var lastOpened: String? = null
}

/**
 * One of your emulators (Settings → Emulators) is in front on the game screen; before anything's
 * been seen there, an emulator session from the service counts.
 */
internal fun gameInFront(): Boolean =
    if (EmulatorWatch.frontKnown.value) EmulatorWatch.emulatorShowing.value else EmulatorWatch.session.value != null

/** The game WalkThor started that's playing now (in the app in front), or null. */
internal fun launchedRom(context: android.content.Context): com.nerfherder.walkthor.data.Rom? {
    val front = EmulatorWatch.topGame(context)?.pkg
    val id = com.nerfherder.walkthor.data.GamePlays.current(context, front) ?: return null
    return com.nerfherder.walkthor.data.RomLibrary.get(context).roms.value.firstOrNull { it.id == id }
        ?: com.nerfherder.walkthor.data.PinnedShortcuts.asRoms(com.nerfherder.walkthor.data.PinnedShortcuts.all.value).firstOrNull { it.id == id }
}

/** Presses that move or pick with the controller. */
/** Keys that always do their own thing. */
internal val VOLUME_KEYS = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER)

private val PAD_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER,
)
