package com.nerfherder.walkthor

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * While a game starts on the top screen, the bottom screen holds still: a picture of WalkThor's
 * bottom screen as the launch ends sits over it, so whatever the game's app puts there for a
 * moment (Asterwake's library) and WalkThor coming back over it aren't seen. It fades once
 * WalkThor's bottom screen is back in front, and never stays more than 10 seconds.
 */
object LaunchCover {
    private var view: View? = null
    private var wm: WindowManager? = null
    private var shot: Bitmap? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val timeout = Runnable { hide() }

    /** A picture of [activity]'s window as it is now, or null. */
    suspend fun snapshot(activity: Activity): Bitmap? = withTimeoutOrNull(400) {
        val window = activity.window ?: return@withTimeoutOrNull null
        val decor = window.decorView
        if (decor.width <= 0 || decor.height <= 0) return@withTimeoutOrNull null
        val bmp = runCatching { Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888) }.getOrNull()
            ?: return@withTimeoutOrNull null
        suspendCancellableCoroutine { cont ->
            runCatching {
                android.view.PixelCopy.request(window, bmp, { result ->
                    if (cont.isActive) cont.resume(if (result == android.view.PixelCopy.SUCCESS) bmp else null)
                }, main)
            }.onFailure { if (cont.isActive) cont.resume(null) }
        }
    }

    /** Covers [displayId] with [picture] (WalkThor's accessibility service draws it). */
    fun show(c: android.content.Context, displayId: Int, picture: Bitmap) {
        main.post {
            hideNow()
            val service = SwipeGestureService.instance?.get() ?: run { picture.recycle(); return@post }
            val display = service.getSystemService(DisplayManager::class.java)?.getDisplay(displayId) ?: run { picture.recycle(); return@post }
            val ctx = service.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
            val w = ctx.getSystemService(WindowManager::class.java) ?: run { picture.recycle(); return@post }
            val v = ImageView(ctx).apply {
                setImageBitmap(picture)
                scaleType = ImageView.ScaleType.FIT_XY
                setBackgroundColor(android.graphics.Color.BLACK)
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE,
            ).apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                title = "WalkThor launch cover"
            }
            if (runCatching { w.addView(v, params) }.isFailure) { picture.recycle(); return@post }
            wm = w; view = v; shot = picture
            main.removeCallbacks(timeout)
            main.postDelayed(timeout, 10_000)
        }
    }

    /** Fades the cover out. */
    fun hide() {
        main.post {
            val v = view ?: return@post
            main.removeCallbacks(timeout)
            v.animate().alpha(0f).setDuration(220).withEndAction { if (view === v) hideNow() }.start()
        }
    }

    private fun hideNow() {
        val v = view ?: return
        runCatching { wm?.removeView(v) }
        view = null; wm = null
        shot?.recycle(); shot = null
    }
}
