package com.nerfherder.walkthor.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Opening an app: WalkThor's own launch screen. The screen fades into the app's launch colour
 * with its icon in the middle as WalkThor shows it (not Android's circle), then the app opens
 * over it with Android's own launch screen left plain (no icon of its own), so the icon reads
 * as opening into the app. Only on a screen WalkThor is showing; elsewhere the app just opens.
 */
object AppLaunchCard {
    class Card(val pkg: String, val icon: ImageBitmap?, val fills: Boolean, val color: Color, val displayId: Int)

    val card = MutableStateFlow<Card?>(null)

    /** The screens a WalkThor screen is showing on just now. */
    private val showing = java.util.Collections.synchronizedSet(mutableSetOf<Int>())
    fun shown(displayId: Int) { showing.add(displayId) }
    fun hidden(displayId: Int) {
        showing.remove(displayId)
        if (card.value?.displayId == displayId) card.value = null
    }
    fun isShowing(displayId: Int) = displayId in showing
    fun showingNow(): String = synchronized(showing) { showing.joinToString() }

    /** How long the fade into the card takes before the app is asked to open. */
    const val LEAD_MS = 320L

    /** The colour [pkg]'s own launch screen uses (its splash background), or black. */
    fun splashColor(c: Context, pkg: String): Color = runCatching {
        val launch = c.packageManager.getLaunchIntentForPackage(pkg) ?: return@runCatching null
        @Suppress("DEPRECATION")
        val info = c.packageManager.resolveActivity(launch, 0)?.activityInfo ?: return@runCatching null
        val theme = info.themeResource.takeIf { it != 0 } ?: info.applicationInfo.theme
        val other = c.createPackageContext(pkg, 0).apply { setTheme(theme) }
        val attrs = if (Build.VERSION.SDK_INT >= 31) intArrayOf(android.R.attr.windowSplashScreenBackground, android.R.attr.windowBackground)
            else intArrayOf(0, android.R.attr.windowBackground)
        val a = other.obtainStyledAttributes(attrs)
        try {
            val splash = if (Build.VERSION.SDK_INT >= 31 && a.hasValue(0)) a.getColor(0, 0) else 0
            if (splash != 0) Color(splash)
            else (a.getDrawable(1) as? android.graphics.drawable.ColorDrawable)?.color?.let { Color(it) }
        } finally { a.recycle() }
    }.getOrNull() ?: Color.Black
}

/** The card, on this screen, while an app opens here. Over everything else. */
@Composable
fun AppLaunchOverlay() {
    val context = LocalContext.current
    val here = remember { runCatching { (context as? Activity)?.display?.displayId }.getOrNull() }
    val card by AppLaunchCard.card.collectAsState()
    val c = card?.takeIf { it.displayId == here } ?: return
    val shown = remember(c) { androidx.compose.animation.core.Animatable(0f) }
    val iconOut = remember(c) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(c) {
        shown.animateTo(1f, androidx.compose.animation.core.tween(AppLaunchCard.LEAD_MS.toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing))
        // The app is opening now: the icon gives way to it. The colour stays until the app has
        // covered this screen (WalkThor stops: see hidden), so WalkThor never shows in between.
        iconOut.animateTo(1f, androidx.compose.animation.core.tween(260))
        kotlinx.coroutines.delay(8_000)
        if (AppLaunchCard.card.value === c) AppLaunchCard.card.value = null
    }
    // Out of the app's icon where it is on this screen (the Apps top screen, or the icon that dropped
    // down to choose a screen): its colour opens out from it in a circle, the icon staying put.
    val spot = remember(c) { here?.let { AppDrop.spots[it] }?.takeIf { it.pkg == c.pkg } }
    if (spot != null) {
        val b = spot.bounds
        val density = androidx.compose.ui.platform.LocalDensity.current
        Box(
            Modifier.fillMaxSize().drawBehind {
                val o = b.center
                val far = maxOf(
                    androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f),
                    androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height),
                    compareBy { (it - o).getDistance() },
                ).let { (it - o).getDistance() }
                drawCircle(c.color, radius = b.width / 2f + (far - b.width / 2f) * shown.value, center = o)
            },
        ) {
            val icon = c.icon ?: return@Box
            val shape = if (spot.round) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(with(density) { (b.width * 0.233f).toDp() })
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(b.left.toInt(), b.top.toInt()) }
                    .size(with(density) { b.width.toDp() }, with(density) { b.height.toDp() })
                    .graphicsLayer {
                        val s = 1f + 0.06f * iconOut.value
                        scaleX = s; scaleY = s
                        alpha = 1f - iconOut.value
                    },
            ) {
                Image(icon, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(shape).graphicsLayer {
                    // An older icon (not layered) as it is, scaled to fill.
                    if (!c.fills) { scaleX = 1.12f; scaleY = 1.12f }
                })
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(c.color), contentAlignment = Alignment.Center) {
        val icon = c.icon ?: return@Box
        Box(
            Modifier.size(112.dp).graphicsLayer {
                val s = 0.86f + 0.14f * shown.value + 0.06f * iconOut.value
                scaleX = s; scaleY = s
                alpha = 1f - iconOut.value
            },
        ) {
            // As WalkThor shows it: a layered icon edge to edge in a rounded square; an older one as it is.
            if (c.fills) Image(icon, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)))
            else Image(icon, null, modifier = Modifier.fillMaxSize())
        }
    }
}
