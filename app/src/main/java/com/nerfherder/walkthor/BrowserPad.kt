package com.nerfherder.walkthor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityEvent

/**
 * "Open the trackpad with a browser": when a web browser comes to the front on the top screen, the
 * bottom screen becomes its trackpad; when something else takes the top screen, the trackpad goes
 * (only if it was opened this way). Only which app is in front is looked at, never what's in it.
 */
object BrowserPad {
    private fun prefs(c: Context) = c.getSharedPreferences("trackpad", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("with_browser", false)
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("with_browser", on).apply()
        if (!on) lastTop = null
    }

    /** The app last seen in front on the top screen (changes only are acted on). */
    @Volatile private var lastTop: String? = null
    /** Whether the trackpad that's up was opened for a browser. */
    @Volatile private var opened = false
    private var browsers: Set<String>? = null

    /** Apps that open web links (asked once). */
    private fun browsers(c: Context): Set<String> = browsers ?: runCatching {
        val pm = c.packageManager
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        pm.queryIntentActivities(i, android.content.pm.PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet()).also { browsers = it }

    /** From the accessibility service: an app came to the front somewhere. */
    fun onFront(service: SwipeGestureService, event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || android.os.Build.VERSION.SDK_INT < 30) return
        if (!enabled(service)) return
        val pkg = event.packageName?.toString() ?: return
        // WalkThor's own windows (the trackpad and its pointer among them) and keyboards don't count.
        if (pkg == service.packageName || !EmulatorWatch.isApp(service, pkg)) return
        val bottom = runCatching { DisplayHelper.bottomDisplay(service)?.displayId }.getOrNull() ?: return
        if (event.displayId == bottom) return
        if (pkg == lastTop) return
        lastTop = pkg
        if (pkg in browsers(service)) {
            if (!Trackpad.on) { Trackpad.start(service); opened = Trackpad.on }
        } else if (opened) {
            opened = false
            if (Trackpad.on) Trackpad.stop()
        }
    }
}
