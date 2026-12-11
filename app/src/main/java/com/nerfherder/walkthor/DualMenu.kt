package com.nerfherder.walkthor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The dual-screen menu, for games you switch it on for (in the game's X menu): press Start in
 * the game and its menu shows live on the bottom screen while the top screen dims right down;
 * press Start again and the game carries on up top, with the bottom keeping the menu as you left
 * it. Back and forth, every Start.
 *
 * How: WalkThor's accessibility service sees Start go by (it's passed straight on to the game,
 * never kept), and the screen-capture session Mirror uses copies the top screen to the bottom
 * while the menu is open. The copy is set up when the game starts but draws nothing (and costs
 * nothing) until Start; it stops again the moment you go back to the game.
 *
 * The top screen: a still of your last moment of play covers it. Android's screen copy takes in
 * that cover too (Android 13 can't leave it out), so to see the menu underneath, the cover goes
 * see-through for a few frames now and then (just after each button press, and about once a
 * second) while one picture is taken, then comes straight back. That's a "peek".
 */
object DualMenu {
    enum class Mode { OFF, MENU, KEPT }

    /** OFF: not showing; MENU: the menu's live on the bottom screen; KEPT: the last menu, kept. */
    val mode = MutableStateFlow(Mode.OFF)
    /** The newest picture of the menu (with [version] bumped each time one arrives). */
    val frame = MutableStateFlow<Bitmap?>(null)
    val version = MutableStateFlow(0L)
    /** When the menu was last open (for "kept from 2 minutes ago"). */
    val keptAt = MutableStateFlow(0L)
    /** Set while it's waiting on screen-capture permission (the drawer asks for it). */
    val wantsCapture = MutableStateFlow(false)
    /** Why it couldn't start, if it couldn't. */
    val problem = MutableStateFlow<String?>(null)

    /** WalkThor's own screen is showing (set by it). */
    @Volatile var appVisible = false

    /** On for the game in front (it's on for this game, and that game's playing). */
    @Volatile var armed = false
        private set
    private var armedFor: String? = null
    /** The title of the game it's armed for (for its button legend). */
    @Volatile var title: String? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    /** The still covering the top screen, and the window holding it. */
    private var still: android.widget.ImageView? = null
    private var stillWm: android.view.WindowManager? = null
    /** The first picture after Start: your last moment of play (becomes the still). */
    @Volatile private var wantStill = false
    /** A peek is on: the cover's see-through and a picture of the menu is wanted after [peekFrom]. */
    @Volatile private var peeking = false
    @Volatile private var peekFrom = 0L
    private val peekEvery = object : Runnable {
        override fun run() {
            if (mode.value != Mode.MENU) return
            peek()
            main.postDelayed(this, 1_000)
        }
    }
    private var bottomWasOff = false
    /** Three pictures taken in turn, so the one on screen is never being written to. */
    private val pool = arrayOfNulls<Bitmap>(3)
    private var next = 0
    private var lastFrameAt = 0L

    // ---- the switch, per game ----
    private fun prefs(c: Context) = c.getSharedPreferences("dual_menu", Context.MODE_PRIVATE)
    fun enabled(c: Context, gameId: String) = prefs(c).getBoolean(gameId, false)
    fun setEnabled(c: Context, gameId: String, on: Boolean) {
        prefs(c).edit().putBoolean(gameId, on).apply()
        if (armedFor == gameId && !on) arm(c, null, null)
    }

    /**
     * The game in front changed ([gameId] null: none, or not one of yours). Turns the dual-screen
     * menu on for it if it's switched on, and off otherwise.
     */
    fun arm(c: Context, gameId: String?, gameTitle: String?) {
        val app = c.applicationContext
        val on = gameId != null && enabled(app, gameId)
        if (on == armed && gameId == armedFor) return
        if (armed) disarm(app)
        armed = on
        armedFor = gameId.takeIf { on }
        title = gameTitle.takeIf { on }
        problem.value = null
        keyWatch()
        if (on) {
            AynButton.note("dual menu on for $gameTitle")
            if (Mirror.projection.value == null) wantsCapture.value = true
        }
    }

    private fun disarm(c: Context) {
        if (mode.value == Mode.MENU) resumeTop(c)
        mode.value = Mode.OFF
        release()
        frame.value = null
        pool.fill(null)
        wantsCapture.value = false
        armed = false
        armedFor = null
        keyWatch()
    }

    private fun keyWatch() {
        SwipeGestureService.instance?.get()?.let { s ->
            runCatching { s.setKeyWatch(com.nerfherder.walkthor.controls.ControllerInput.watching.value) }
        }
    }

    /** Every controller press goes by here (never kept: the game gets it too). */
    fun onKey(c: Context, e: KeyEvent) {
        if (!armed || e.action != KeyEvent.ACTION_DOWN || e.repeatCount != 0) return
        if (mode.value == Mode.MENU && e.keyCode != KeyEvent.KEYCODE_BUTTON_START) {
            // The menu's changed: look again once it's had a moment to draw.
            main.removeCallbacks(peekSoon); main.postDelayed(peekSoon, 140)
        }
        when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_START -> { popUp = false; main.post { toggle(c.applicationContext) } }
            // In the menu, A on an item opens a little pop-up (Equip, Drop...) and B closes just
            // that; A again picks from it (closing it too). Otherwise B closes the whole menu.
            KeyEvent.KEYCODE_BUTTON_A -> if (mode.value == Mode.MENU) popUp = !popUp
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (mode.value == Mode.MENU) {
                if (popUp) popUp = false else main.post { if (mode.value == Mode.MENU) close(c.applicationContext) }
            }
        }
    }
    private val peekSoon = Runnable { peek() }

    /** A pop-up inside the game's menu is open (from A), so B only closes that. */
    @Volatile private var popUp = false

    /** Leaves the kept menu (back to WalkThor's own pages on the bottom screen). */
    fun putAway() {
        if (mode.value == Mode.KEPT) mode.value = Mode.OFF
    }

    private fun toggle(c: Context) {
        if (mode.value == Mode.MENU) close(c) else open(c)
    }

    private fun open(c: Context) {
        val p = Mirror.projection.value
        if (p == null) {
            problem.value = "WalkThor needs screen capture to show the menu here. Switch on Mirror without asking in Settings (General)."
            wantsCapture.value = true
            mode.value = Mode.MENU
            return
        }
        if (!ensureCapture(c, p)) return
        // The bottom screen on (if it was off for the game), the top dimmed right down.
        SwipeGestureService.instance?.get()?.let { s ->
            bottomWasOff = BottomOff.off.value
            if (bottomWasOff) runCatching { BottomOff.turnOn(s) }
        }
        keptAt.value = SystemClock.elapsedRealtime()
        mode.value = Mode.MENU
        // The first picture is your last moment of play: it becomes the still up top. Then a
        // first look at the menu once it's faded in, and a look about every second after.
        wantStill = true
        peeking = false
        runCatching { display?.surface = reader?.surface }
        main.postDelayed(peekSoon, 450)
        main.postDelayed(peekEvery, 1_450)
        // WalkThor up on the bottom screen to show it (the drawer, if WalkThor itself isn't there).
        if (!appVisible && !Drawer.shown.value) {
            SwipeGestureService.instance?.get()?.let { s ->
                DisplayHelper.bottomDisplay(s)?.let { b -> runCatching { Drawer.show(s, b.displayId, opened = true, fade = true) } }
            }
        }
    }

    private fun close(c: Context) {
        main.removeCallbacks(peekSoon); main.removeCallbacks(peekEvery)
        peeking = false; wantStill = false
        runCatching { display?.surface = null }
        keptAt.value = SystemClock.elapsedRealtime()
        resumeTop(c)
        mode.value = Mode.KEPT
        if (bottomWasOff) {
            bottomWasOff = false
            SwipeGestureService.instance?.get()?.let { s -> runCatching { BottomOff.turnOff(s, game = true, note = false) } }
        }
    }

    private fun resumeTop(c: Context) {
        main.removeCallbacks(peekSoon); main.removeCallbacks(peekEvery)
        hideStill()
    }

    /** Makes the cover see-through for a moment, so the next pictures show the menu under it. */
    private fun peek() {
        if (mode.value != Mode.MENU || wantStill) return
        val v = still
        if (v == null) { peeking = true; peekFrom = SystemClock.uptimeMillis(); return }
        v.alpha = 0f
        peekFrom = SystemClock.uptimeMillis() + 34
        peeking = true
        // Never left see-through for long, whatever happens.
        main.postDelayed({ if (peeking) { peeking = false; still?.alpha = 1f } }, 250)
    }

    /** Puts [bmp] over the whole top screen (on the main thread). */
    private fun showStill(bmp: Bitmap) {
        val s = SwipeGestureService.instance?.get() ?: return
        val top = topDisplay(s) ?: return
        still?.let { it.setImageBitmap(bmp); it.alpha = 1f; return }
        runCatching {
            val ctx = s.createDisplayContext(top).createWindowContext(android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
            val wm = ctx.getSystemService(android.view.WindowManager::class.java)
            val v = android.widget.ImageView(ctx).apply {
                scaleType = android.widget.ImageView.ScaleType.FIT_XY
                setImageBitmap(bmp)
                setBackgroundColor(android.graphics.Color.BLACK)
            }
            val params = android.view.WindowManager.LayoutParams(
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply { title = "WalkThor still" }
            wm.addView(v, params)
            still = v; stillWm = wm
        }.onFailure { AynButton.note("dual menu still failed: ${it.javaClass.simpleName}") }
    }

    private fun hideStill() {
        val v = still ?: return
        runCatching { stillWm?.removeView(v) }
        still = null; stillWm = null
    }

    private fun topDisplay(c: Context): Display? {
        val bottom = runCatching { DisplayHelper.bottomDisplay(c)?.displayId }.getOrNull()
        return c.getSystemService(DisplayManager::class.java)?.displays
            ?.filter { it.displayId != bottom && it.state != Display.STATE_OFF }
            ?.maxByOrNull { it.mode.physicalWidth.toLong() * it.mode.physicalHeight }
    }

    /** The copy of the top screen: made once, at half size, drawing only while the menu's open. */
    private fun ensureCapture(c: Context, p: android.media.projection.MediaProjection): Boolean {
        if (display != null) return true
        return runCatching {
            val dm = c.getSystemService(DisplayManager::class.java)
            val top = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val size = Point()
            @Suppress("DEPRECATION") top.getRealSize(size)
            val w = (size.x / 2) and 1.inv()
            val h = (size.y / 2) and 1.inv()
            val dpi = maxOf(80, c.resources.displayMetrics.densityDpi / 2)
            val t = HandlerThread("WalkThor dual menu").apply { start() }
            val h2 = Handler(t.looper)
            val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
            r.setOnImageAvailableListener({ ir -> takeFrame(ir) }, h2)
            val d = p.createVirtualDisplay("WalkThor dual menu", w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null)
            thread = t; worker = h2; reader = r; display = d
            true
        }.getOrElse {
            problem.value = "Couldn't copy the top screen (${it.javaClass.simpleName})"
            release()
            false
        }
    }

    /** A new picture of the top screen: turned into one of the pool's bitmaps, about 30 a second. */
    private fun takeFrame(r: ImageReader) {
        val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return
        try {
            val now = SystemClock.uptimeMillis()
            // Only two pictures matter: the very first (the still) and one taken while peeking.
            val first = wantStill
            if (!first && !(peeking && now >= peekFrom)) return
            if (now - lastFrameAt < 15) return
            lastFrameAt = now
            val plane = img.planes[0]
            val pixelStride = plane.pixelStride
            val rowWidth = plane.rowStride / pixelStride
            val slot = next
            next = (next + 1) % pool.size
            var bmp = pool[slot]
            if (bmp == null || bmp.width != rowWidth || bmp.height != img.height) {
                bmp = Bitmap.createBitmap(rowWidth, img.height, Bitmap.Config.ARGB_8888)
                pool[slot] = bmp
            }
            plane.buffer.rewind()
            bmp.copyPixelsFromBuffer(plane.buffer)
            val shown = if (rowWidth == img.width) bmp else Bitmap.createBitmap(bmp, 0, 0, img.width, img.height)
            if (first) {
                // Your last moment of play: kept apart (the pool's bitmaps get reused) and put up top.
                wantStill = false
                val copy = shown.copy(Bitmap.Config.ARGB_8888, false)
                main.post { if (mode.value == Mode.MENU) showStill(copy) }
            } else {
                peeking = false
                main.post { still?.alpha = 1f }
                frame.value = shown
                version.value = version.value + 1
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { img.close() }
        }
    }

    private fun release() {
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { thread?.quitSafely() }
        display = null; reader = null; thread = null; worker = null
    }

    /** What the game's menu buttons do, for the games WalkThor knows (shown under the menu). */
    fun legend(title: String?): List<Pair<String, String>> {
        val t = title?.lowercase() ?: return emptyList()
        return if ("breath of the wild" in t) listOf(
            "A" to "Equip / use", "B" to "Back", "X" to "Drop", "Y" to "Sort", "L · R" to "Tabs", "Start" to "Back to game",
        ) else listOf("Start" to "Back to game")
    }
}
