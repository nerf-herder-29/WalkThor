package com.nerfherder.walkthor

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** Each screen's brightness (0–1) as WalkThor last set or read it, for the top screen's readout. */
object BrightnessLevels {
    val top = MutableStateFlow<Float?>(null)
    val bottom = MutableStateFlow<Float?>(null)

    /** The current levels, read once (not on the main thread). */
    fun read(c: Context) {
        // (The bottom screen's level can mean starting the Thor's helper: not while memory's critical.)
        if (MemoryWatch.yielding) return
        if (top.value == null) top.value = runCatching { ScreenControls.top(c) }.getOrNull()
        if (bottom.value == null) bottom.value = runCatching { ScreenControls.bottom(c) }.getOrNull()
    }
}
