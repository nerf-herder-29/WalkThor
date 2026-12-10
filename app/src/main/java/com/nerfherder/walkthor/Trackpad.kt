package com.nerfherder.walkthor

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Trackpad mode: the whole bottom screen becomes a trackpad for the top one. WalkThor draws a
 * pointer (an arrow in your stick-light colour) on the top screen; sliding a finger moves it, a tap
 * taps there, holding and then sliding drags, and two fingers scroll. Back, Keyboard and Done sit
 * along the bottom.
 *
 * Android lets WalkThor's accessibility service make touches on a screen, not move a real mouse,
 * so it works for anything you'd tap: menus, frontends, browsers, settings. Nothing is recorded.
 */
object Trackpad {
    private val main = Handler(Looper.getMainLooper())
    private var pad: Pair<WindowManager, PadView>? = null
    private var pointer: Pair<WindowManager, PointerView>? = null
    private var pointerParams: WindowManager.LayoutParams? = null
    private var topId = -1
    private var topW = 1
    private var topH = 1
    /** Where the pointer is on the top screen, in its pixels. */
    private var px = 0f
    private var py = 0f

    val on get() = pad != null

    /** The shortcut: trackpad on, or off if it's on. */
    fun toggle(service: SwipeGestureService) = if (on) stop() else start(service)

    fun start(service: SwipeGestureService) {
        if (on) return
        if (Build.VERSION.SDK_INT < 30) { ScreenMessage.show("The trackpad needs Android 11 or newer"); return }
        val dm = service.getSystemService(DisplayManager::class.java) ?: return
        val bottom = DisplayHelper.bottomDisplay(service)
        val top = dm.displays.filter { (it.flags and Display.FLAG_PRIVATE) == 0 && it.displayId != bottom?.displayId }
            .maxByOrNull { it.mode.physicalWidth.toLong() * it.mode.physicalHeight }
        if (bottom == null || top == null) { ScreenMessage.show("The trackpad needs both screens on"); return }
        runCatching { Drawer.hide() }
        topId = top.displayId
        runCatching {
            val ctx = service.createDisplayContext(top).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
            val wm = ctx.getSystemService(WindowManager::class.java)!!
            // The screen as it's shown now (turned on its side, the top one is wider than tall),
            // not the panel's upright size that the display itself reports.
            measure(wm)
            px = topW / 2f; py = topH / 2f
            val v = PointerView(ctx)
            val p = WindowManager.LayoutParams(
                v.sizePx, v.sizePx, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                setTitle("WalkThor pointer")
            }
            wm.addView(v, p)
            pointer = wm to v
            pointerParams = p
            movePointer()
        }
        runCatching {
            val ctx = service.createDisplayContext(bottom).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
            val wm = ctx.getSystemService(WindowManager::class.java)!!
            val v = PadView(ctx, service)
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                // Not focusable: touching the pad doesn't take the controller from the top screen.
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE,
            ).apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                setTitle("WalkThor trackpad")
            }
            wm.addView(v, p)
            pad = wm to v
        }.onFailure { stop(); ScreenMessage.show("Couldn't open the trackpad"); return }
        ScreenMessage.show("Trackpad on", 1_500)
    }

    fun stop() {
        pad?.let { (wm, v) -> runCatching { wm.removeViewImmediate(v) } }
        pointer?.let { (wm, v) -> runCatching { wm.removeViewImmediate(v) } }
        pad = null; pointer = null; pointerParams = null
    }

    /** The top screen's size as it's shown now. */
    private fun measure(wm: WindowManager) {
        val b = wm.maximumWindowMetrics.bounds
        if (b.width() > 0 && b.height() > 0) { topW = b.width(); topH = b.height() }
        px = px.coerceIn(0f, topW - 1f); py = py.coerceIn(0f, topH - 1f)
    }

    private fun movePointer() {
        val (wm, v) = pointer ?: return
        val p = pointerParams ?: return
        // The arrow's tip is the point; the view is drawn with the tip a little in from its corner.
        p.x = (px - v.tip).roundToInt(); p.y = (py - v.tip).roundToInt()
        runCatching { wm.updateViewLayout(v, p) }
    }

    // ---- touches on the top screen ----

    private fun tap(service: AccessibilityService) {
        val path = Path().apply { moveTo(px, py) }
        dispatch(service, GestureDescription.StrokeDescription(path, 0, 50))
    }

    private fun dispatch(service: AccessibilityService, stroke: GestureDescription.StrokeDescription, done: (() -> Unit)? = null) {
        val g = GestureDescription.Builder().addStroke(stroke).setDisplayId(topId).build()
        val cb = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { done?.invoke() }
            override fun onCancelled(gestureDescription: GestureDescription?) { done?.invoke() }
        }
        if (!runCatching { service.dispatchGesture(g, cb, main) }.getOrDefault(false)) done?.invoke()
    }

    // A drag (or a two-finger scroll): one long touch on the top screen, carried on piece by
    // piece as the fingers move. It follows (tx, ty): the pointer for a drag, a point that runs
    // ahead of the fingers for a scroll.
    private var drag: GestureDescription.StrokeDescription? = null
    private var dragFrom = 0f to 0f
    private var dragBusy = false
    private var dragEnding = false
    private var tx = 0f
    private var ty = 0f
    /** Where the touch flicks to as it lets go (a scroll thrown on). */
    private var fling = 0f to 0f
    /** Called once the touch has let go. */
    private var afterEnd: (() -> Unit)? = null

    private fun dragStart(service: AccessibilityService, x: Float, y: Float) {
        tx = x; ty = y
        dragFrom = x to y
        dragEnding = false
        fling = 0f to 0f
        val s = GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 40, true)
        drag = s
        dragBusy = true
        dispatch(service, s) { dragBusy = false; dragNext(service) }
    }

    /** Sends the next piece of the touch, if it's moved (or it's time to let go). */
    private fun dragNext(service: AccessibilityService) {
        val s = drag ?: return
        if (dragBusy) return
        val (fx, fy) = dragFrom
        val moved = hypot(tx - fx, ty - fy) >= 1f
        if (!moved && !dragEnding) return
        var toX = if (moved) tx else fx + 0.5f
        var toY = if (moved) ty else fy
        var ms = 30L
        if (dragEnding && (fling.first != 0f || fling.second != 0f)) {
            // Let go mid-flick: the last stretch is quick, so the app throws the page on.
            toX = (toX + fling.first).coerceIn(1f, topW - 2f)
            toY = (toY + fling.second).coerceIn(1f, topH - 2f)
            ms = 40L
        }
        val path = Path().apply { moveTo(fx, fy); lineTo(toX, toY) }
        val next = runCatching { s.continueStroke(path, 0, ms, !dragEnding) }.getOrNull() ?: run { drag = null; afterEnd?.invoke(); afterEnd = null; return }
        dragFrom = toX to toY
        val ending = dragEnding
        drag = if (ending) null else next
        dragBusy = true
        dispatch(service, next) {
            dragBusy = false
            if (ending) { afterEnd?.invoke(); afterEnd = null } else dragNext(service)
        }
    }

    private fun dragEnd(service: AccessibilityService, flingX: Float = 0f, flingY: Float = 0f, then: (() -> Unit)? = null) {
        if (drag == null) { then?.invoke(); return }
        dragEnding = true
        fling = flingX to flingY
        afterEnd = then
        dragNext(service)
    }

    /** The arrow on the top screen. */
    private class PointerView(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        val sizePx = (34 * d).roundToInt()
        val tip = 3 * d
        private val accent = runCatching {
            StickLights.color(context).let { if (it == 0) Color.rgb(237, 230, 218) else StickLights.swatch(it) or 0xFF000000.toInt() }
        }.getOrDefault(Color.rgb(237, 230, 218))
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = Color.BLACK; strokeJoin = Paint.Join.ROUND
        }
        private val arrow = Path().apply {
            val s = d * 1.35f
            fun p(x: Float, y: Float) = tip + x * s to tip + y * s
            val pts = listOf(p(0f, 0f), p(0f, 16f), p(4.5f, 12f), p(7.5f, 19.5f), p(10.5f, 18.2f), p(7.6f, 11f), p(13.5f, 11f))
            moveTo(pts[0].first, pts[0].second)
            pts.drop(1).forEach { lineTo(it.first, it.second) }
            close()
        }
        override fun getAccessibilityClassName(): CharSequence = "android.view.View"
        // The screen turned: measured again, so the pointer can still reach every edge.
        override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
            super.onConfigurationChanged(newConfig)
            pointer?.first?.let { measure(it); movePointer() }
        }
        override fun onDraw(canvas: Canvas) {
            canvas.drawPath(arrow, fill)
            canvas.drawPath(arrow, edge)
        }
    }

    /** The bottom screen: the pad itself, with Back, Keyboard and Done along the bottom. */
    private class PadView(context: Context, private val service: SwipeGestureService) : View(context) {
        private val ink = Color.rgb(237, 230, 218)
        private val accent = runCatching {
            StickLights.color(context).let { if (it == 0) ink else StickLights.swatch(it) or 0xFF000000.toInt() }
        }.getOrDefault(ink)
        private fun paint(weight: Int, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = WalkThorFont.get(context, weight); this.color = color }
        private val title = paint(600, accent).apply { letterSpacing = 0.25f }
        private val hint = paint(400, Color.rgb(163, 154, 142))
        private val chipText = paint(600, ink).apply { textAlign = Paint.Align.CENTER }
        private val chipEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val chipFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(26, 255, 255, 255) }
        private val touch = Paint(Paint.ANTI_ALIAS_FLAG)
        private val chips = listOf("Back", "Keyboard", "Done")
        private val chipBoxes = List(chips.size) { RectF() }

        private var u = 1f
        private var fingerX = -1f
        private var fingerY = -1f

        override fun getAccessibilityClassName(): CharSequence = "android.view.View"

        private val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.argb(128, 255, 255, 255) }
        private val faint = paint(400, Color.rgb(62, 59, 64)).apply { textAlign = Paint.Align.CENTER }
        private val label = paint(600, Color.rgb(94, 89, 82)).apply { textAlign = Paint.Align.CENTER; letterSpacing = 0.14f }
        /** The pad's own area, marked by its four corners. */
        private val padBox = RectF()
        /** Once you've used it, the hint in the middle stays away. */
        private var hintSeen = context.getSharedPreferences("trackpad", Context.MODE_PRIVATE).getBoolean("hint_seen", false)

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            u = minOf(w, h) / 100f
            chipText.textSize = u * 2.0f
            chipText.letterSpacing = 0.14f
            label.textSize = u * 1.7f
            faint.textSize = u * 2.0f
            corner.strokeWidth = u * 0.28f
            // Back, Keyboard, (TRACKPAD), Done: words spread along the bottom, each with room to tap.
            val bottomY = h - u * 3.5f
            val rowH = u * 7f
            val left = u * 4.6f
            val right = w - u * 4.6f
            val slots = 4
            val slotW = (right - left) / slots
            // Words at the slots' left, middle-left, middle-right and right edges, like the mockup.
            val centers = listOf(left + slotW * 0.3f, left + slotW * 1.3f, 0f, right - slotW * 0.3f)
            chips.indices.forEach { i ->
                val cx = centers[if (i == 2) 3 else i]
                val half = chipText.measureText(chips[i].uppercase()) / 2 + u * 2.4f
                chipBoxes[i].set(cx - half, bottomY - rowH, cx + half, bottomY)
            }
            padBox.set(u * 4.6f, u * 4.6f, w - u * 4.6f, bottomY - rowH - u * 3f)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.BLACK)
            // The pad's four corners.
            val r = u * 2.2f
            val arm = u * 3.6f
            val b = padBox
            val path = Path().apply {
                moveTo(b.left, b.top + arm); lineTo(b.left, b.top + r); arcTo(RectF(b.left, b.top, b.left + 2 * r, b.top + 2 * r), 180f, 90f); lineTo(b.left + arm, b.top)
                moveTo(b.right - arm, b.top); lineTo(b.right - r, b.top); arcTo(RectF(b.right - 2 * r, b.top, b.right, b.top + 2 * r), 270f, 90f); lineTo(b.right, b.top + arm)
                moveTo(b.right, b.bottom - arm); lineTo(b.right, b.bottom - r); arcTo(RectF(b.right - 2 * r, b.bottom - 2 * r, b.right, b.bottom), 0f, 90f); lineTo(b.right - arm, b.bottom)
                moveTo(b.left + arm, b.bottom); lineTo(b.left + r, b.bottom); arcTo(RectF(b.left, b.bottom - 2 * r, b.left + 2 * r, b.bottom), 90f, 90f); lineTo(b.left, b.bottom - arm)
            }
            canvas.drawPath(path, corner)
            if (!hintSeen) canvas.drawText(
                "Slide to move \u00B7 tap \u00B7 hold to drag \u00B7 two fingers to scroll", b.centerX(), b.centerY(), faint,
            )
            // Your finger: a soft glow in your colour.
            if (fingerX >= 0) {
                val rr = u * 6f
                touch.style = Paint.Style.FILL
                touch.shader = android.graphics.RadialGradient(
                    fingerX, fingerY, rr,
                    intArrayOf((accent and 0x00FFFFFF) or 0x55000000, (accent and 0x00FFFFFF) or 0x10000000, accent and 0x00FFFFFF),
                    floatArrayOf(0f, 0.6f, 1f), android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(fingerX, fingerY, rr, touch)
                touch.shader = null
            }
            // The words along the bottom, and TRACKPAD quietly between them.
            chips.forEachIndexed { i, text ->
                val box = chipBoxes[i]
                chipText.color = if (text == "Done") accent else ink
                canvas.drawText(text.uppercase(), box.centerX(), box.centerY() - (chipText.descent() + chipText.ascent()) / 2, chipText)
            }
            val left = u * 4.6f
            val slotW = (width - 2 * left) / 4
            val ly = chipBoxes[0].centerY() - (label.descent() + label.ascent()) / 2
            canvas.drawText("TRACKPAD", left + slotW * 2.6f, ly, label)
        }

        // What the finger's doing.
        private var downAt = 0L
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var lastT = 0L
        private var moved = false
        private var dragging = false
        private var twoFinger = false
        private var chip = -1
        private val slop get() = u * 1.2f
        private val holdForDrag = Runnable {
            if (!moved && !twoFinger && chip < 0) { dragging = true; dragStart(service, px, py); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
        }
        /** The last few moves of a scroll (time, dx, dy), for how fast it was going when let go. */
        private val recent = ArrayDeque<Triple<Long, Float, Float>>()
        /** How much further the top screen's page moves than the fingers do. */
        private val scrollGain get() = 2.2f * topH / maxOf(1, height)

        private fun scrollStart() {
            recent.clear()
            dragStart(service, px, py)
        }

        /** Let go of the scroll, thrown on if the fingers were still moving. */
        private fun scrollEnd() {
            val now = SystemClock.uptimeMillis()
            val last = recent.filter { now - it.first <= 100 }
            val span = if (last.size >= 2) (last.last().first - last.first().first).coerceAtLeast(16) else 0L
            var fx = 0f; var fy = 0f
            if (span > 0) {
                val vx = last.sumOf { it.second.toDouble() }.toFloat() / span
                val vy = last.sumOf { it.third.toDouble() }.toFloat() / span
                // Only a real flick (faster than about a third of a pixel a millisecond) throws it.
                if (hypot(vx, vy) > 0.35f) {
                    val far = topH * 0.6f
                    fx = (vx * 90f * scrollGain).coerceIn(-far, far)
                    fy = (vy * 90f * scrollGain).coerceIn(-far, far)
                }
            }
            recent.clear()
            dragEnd(service, fx, fy)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downAt = SystemClock.uptimeMillis(); downX = e.x; downY = e.y
                    lastX = e.x; lastY = e.y; lastT = downAt
                    moved = false; dragging = false; twoFinger = false
                    chip = chipBoxes.indexOfFirst { it.contains(e.x, e.y) }
                    if (chip < 0) { fingerX = e.x; fingerY = e.y; postDelayed(holdForDrag, 350) }
                    invalidate()
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (chip < 0 && !dragging && !twoFinger) {
                        twoFinger = true; removeCallbacks(holdForDrag)
                        lastX = avgX(e); lastY = avgY(e)
                        scrollStart()
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (chip >= 0) return true
                    if (twoFinger) {
                        if (e.pointerCount < 2) return true
                        val x = avgX(e); val y = avgY(e)
                        val dx = x - lastX; val dy = y - lastY
                        lastX = x; lastY = y
                        recent.addLast(Triple(SystemClock.uptimeMillis(), dx, dy))
                        while (recent.size > 12) recent.removeFirst()
                        // The touch on the top screen follows the fingers, live, further than they go.
                        val nx = tx + dx * scrollGain
                        val ny = ty + dy * scrollGain
                        val edge = u * 2f
                        if (nx < edge || ny < edge || nx > topW - edge || ny > topH - edge) {
                            // Run out of screen: let go and carry on from the pointer, so a long scroll keeps going.
                            if (drag != null && !dragEnding) dragEnd(service, then = { if (twoFinger) dragStart(service, px, py) })
                        } else {
                            tx = nx; ty = ny
                            dragNext(service)
                        }
                        return true
                    }
                    val dx = e.x - lastX; val dy = e.y - lastY
                    val t = SystemClock.uptimeMillis()
                    if (!moved && hypot(e.x - downX, e.y - downY) > slop) {
                        moved = true; if (!dragging) removeCallbacks(holdForDrag)
                        if (!hintSeen) { hintSeen = true; context.getSharedPreferences("trackpad", Context.MODE_PRIVATE).edit().putBoolean("hint_seen", true).apply() }
                    }
                    if (moved || dragging) {
                        // Faster flicks go further, so the whole top screen's in reach with one swipe.
                        val speed = hypot(dx, dy) / maxOf(1L, t - lastT) / u
                        val gain = (topW.toFloat() / width) * (1f + (speed * 0.9f).coerceAtMost(2.2f))
                        px = (px + dx * gain).coerceIn(0f, topW - 1f)
                        py = (py + dy * gain).coerceIn(0f, topH - 1f)
                        movePointer()
                        if (dragging) { tx = px; ty = py; dragNext(service) }
                    }
                    lastX = e.x; lastY = e.y; lastT = t
                    fingerX = e.x; fingerY = e.y
                    invalidate()
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    // A finger lifted: the scroll's over (the other finger doesn't move the pointer until it's lifted too).
                    if (twoFinger && drag != null && !dragEnding) scrollEnd()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(holdForDrag)
                    val up = e.actionMasked == MotionEvent.ACTION_UP
                    when {
                        chip >= 0 -> if (up && chipBoxes[chip].contains(e.x, e.y)) press(chips[chip])
                        dragging -> dragEnd(service)
                        twoFinger -> if (drag != null && !dragEnding) scrollEnd()
                        up && !moved && !twoFinger && SystemClock.uptimeMillis() - downAt < 350 -> tap(service)
                    }
                    chip = -1; fingerX = -1f; dragging = false; twoFinger = false
                    invalidate()
                }
            }
            return true
        }

        private fun avgX(e: MotionEvent) = (0 until e.pointerCount).sumOf { e.getX(it).toDouble() }.toFloat() / e.pointerCount
        private fun avgY(e: MotionEvent) = (0 until e.pointerCount).sumOf { e.getY(it).toDouble() }.toFloat() / e.pointerCount

        private fun press(label: String) {
            if (com.nerfherder.walkthor.data.Haptics.enabled(context)) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            when (label) {
                "Back" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                "Keyboard" -> ScreenMessage.show(
                    when (com.nerfherder.walkthor.keyboard.WalkThorKeyboard.toggle(service.applicationContext)) {
                        com.nerfherder.walkthor.keyboard.WalkThorKeyboard.Companion.Toggle.SHOWN -> "Keyboard up"
                        com.nerfherder.walkthor.keyboard.WalkThorKeyboard.Companion.Toggle.HIDDEN -> "Keyboard put away"
                        com.nerfherder.walkthor.keyboard.WalkThorKeyboard.Companion.Toggle.NO_TEXT_BOX -> "Tap a text box first, then press Keyboard"
                        com.nerfherder.walkthor.keyboard.WalkThorKeyboard.Companion.Toggle.NOT_IN_USE -> "Choose the WalkThor keyboard first (Settings → General)"
                    }, 2_000,
                )
                "Done" -> { stop(); ScreenMessage.show("Trackpad off", 1_500) }
            }
        }
    }
}
