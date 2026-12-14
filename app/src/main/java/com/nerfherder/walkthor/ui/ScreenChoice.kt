package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Choosing which screen an app opens on: up (the left stick or the D-pad) sends it to the top
 * screen, down to the bottom one; holding either way makes that the screen for every app. Tapping
 * the top or bottom half does the same (holding it: for every app).
 */
class ScreenChoiceState {
    /** -1 flown off the top, 1 off the bottom, 0 in the middle. */
    val offset = Animatable(0f)
    var done by mutableStateOf(false)
    /** Opening an app that dropped in from the top screen: down opens it right here, out of its icon. */
    var opensHere = false
    /** Just before it opens here: notes where its icon is (for its launch screen). */
    var beforeHere: (() -> Unit)? = null
    private var held = 0
    private var downAt = 0L

    /** Takes a press while the choice is up; [pick] (top?, always?) once it's made, [cancel] on B. */
    fun onKey(context: android.content.Context, k: android.view.KeyEvent, scope: CoroutineScope, pick: (Boolean, Boolean) -> Unit, cancel: () -> Unit): Boolean {
        val dir = when (k.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
            android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_BACK -> {
                if (k.action == android.view.KeyEvent.ACTION_UP && !done) cancel()
                return true
            }
            else -> return true // nothing else while choosing
        }
        if (done) return true
        when (k.action) {
            android.view.KeyEvent.ACTION_DOWN -> if (k.repeatCount == 0 || held != dir) {
                held = dir
                downAt = k.eventTime
                scope.launch { offset.animateTo(dir * 0.22f, tween(180, easing = FastOutSlowInEasing)) }
            } else if (k.eventTime - downAt >= HOLD_MS) {
                go(context, dir, true, scope, pick)
            }
            android.view.KeyEvent.ACTION_UP -> if (held == dir) go(context, dir, false, scope, pick)
        }
        return true
    }

    fun go(context: android.content.Context, dir: Int, always: Boolean, scope: CoroutineScope, pick: (Boolean, Boolean) -> Unit) {
        if (done) return
        done = true
        // The same sound as starting a game.
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.LAUNCH)
        scope.launch {
            if (opensHere && dir > 0) {
                // Here: it settles in the middle, and its launch screen opens out of it.
                offset.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                beforeHere?.invoke()
            } else if (opensHere) {
                // Up: off the top edge, on its way back to the top screen.
                offset.animateTo(dir * 1f, tween(300, easing = androidx.compose.animation.core.FastOutLinearInEasing))
            } else {
                offset.animateTo(dir * 1f, tween(260, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            }
            pick(dir < 0, always)
        }
    }

    companion object { const val HOLD_MS = 700L }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScreenChoice(app: InstalledApp, state: ScreenChoiceState, pick: (Boolean, Boolean) -> Unit, cancel: () -> Unit, dropIn: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val displayId = remember { runCatching { (context as? android.app.Activity)?.display?.displayId }.getOrNull() }
    state.opensHere = dropIn
    androidx.compose.runtime.DisposableEffect(app.packageName) {
        onDispose {
            displayId?.let { id -> if (AppDrop.spots[id]?.pkg == app.packageName) AppDrop.spots.remove(id) }
            // Gone without choosing (WalkThor left, say): back in its place on the top screen.
            if (AppDrop.now.value?.let { it.pkg == app.packageName && it.stage == AppDrop.Stage.FALL } == true) {
                AppDrop.set(app.packageName, AppDrop.Stage.BACK)
            }
        }
    }
    ScreenChoice(
        app.label, SystemColors.ANDROID, state, pick, cancel, dropIn = dropIn,
        here = { r, round -> displayId?.let { AppDrop.spots[it] = AppDrop.Spot(app.packageName, r, round) } },
    ) {
        // Filling its shape, as on the Apps screen: a layered icon edge to edge, an older one scaled up to fill.
        val full = app.full
        if (full != null) {
            androidx.compose.foundation.Image(
                full, contentDescription = app.label,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        } else Box(Modifier.fillMaxSize().background(Color(0xFF1E1C22))) {
            app.icon?.let {
                androidx.compose.foundation.Image(
                    it, contentDescription = app.label, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.12f; scaleY = 1.12f },
                )
            }
        }
    }
}

/** The same, for anything: [title] under its [picture], in a ring of [ringColor]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScreenChoice(
    title: String,
    ringColor: Color,
    state: ScreenChoiceState,
    pick: (Boolean, Boolean) -> Unit,
    cancel: () -> Unit,
    /** It comes down from the top screen (an app whose icon fell off it) and lands here. */
    dropIn: Boolean = false,
    /** Where its picture is, just before it opens here. */
    here: ((androidx.compose.ui.geometry.Rect, Boolean) -> Unit)? = null,
    picture: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { com.nerfherder.walkthor.data.UiSounds.warm(context) }
    val accent = frontAccent()
    androidx.activity.compose.BackHandler { if (!state.done) cancel() }
    val off = state.offset.value
    // Landing: in from the top edge as it leaves the top screen, with a little settle.
    val enter = remember { Animatable(if (dropIn) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (dropIn) {
            kotlinx.coroutines.delay(AppDrop.LAND_DELAY_MS)
            enter.animateTo(1f, tween(AppDrop.LAND_MS, easing = AppDrop.Land))
        }
    }
    /** The names and hint, once it's landed. */
    val landed = AppDrop.ramp(enter.value, 0.6f, 1f)
    val placed = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val layoutNow by GamesLayout.current.collectAsState()
    state.beforeHere = {
        placed[0]?.takeIf { it.isAttached }?.let {
            here?.invoke(it.boundsInWindow(), layoutNow == GamesLayout.BUBBLES || layoutNow == GamesLayout.WHEEL)
        }
    }
    val up = (-off).coerceIn(0f, 1f)
    val down = off.coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxSize().background(Color.Black),
    ) {
        // The two halves: tap one (hold it: for every app).
        Column(Modifier.fillMaxSize()) {
            listOf(-1, 1).forEach { dir ->
                Box(
                    Modifier.fillMaxWidth().weight(1f).combinedClickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClick = { state.go(context, dir, false, scope, pick) },
                        onLongClick = { state.go(context, dir, true, scope, pick) },
                    ),
                )
            }
        }
        // Once it's on its way, that screen's edge glows (none while it sits in the middle).
        if (up > 0f) Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(130.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(accent.copy(alpha = 0.6f * up), Color.Transparent))),
        )
        if (down > 0f) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(130.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.6f * down)))),
        )
        Text(
            "▲  Top screen", color = if (down > 0f) Color(0xFFA39A8E) else accent, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 26.dp).graphicsLayer { alpha = landed },
        )
        Text(
            "Bottom screen  ▼", color = if (down > 0f) accent else Color(0xFFA39A8E), fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 46.dp).graphicsLayer { alpha = landed },
        )
        Text(
            "Push up or down  ·  hold to always use that screen  ·  B cancels",
            color = Color(0xFF6D665E), fontSize = 11.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).graphicsLayer { alpha = landed },
        )
        // The app, flying off towards the screen you chose.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            // It fades away as it goes, towards the screen's name.
            val travel = if (dropIn) maxHeight / 2 + 160.dp else maxHeight / 2 - 60.dp
            val above = maxHeight / 2 + 160.dp
            val bob by androidx.compose.animation.core.rememberInfiniteTransition(label = "bob").animateFloat(
                0f, (2 * Math.PI).toFloat(),
                androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(7000, easing = androidx.compose.animation.core.LinearEasing)),
                label = "bob",
            )
            Column(
                Modifier.align(Alignment.Center).graphicsLayer {
                    // Still bobbing a little, as in the cloud.
                    translationX = 2.dp.toPx() * kotlin.math.cos(bob)
                    translationY = (travel * off).toPx() + 3.dp.toPx() * kotlin.math.sin(bob * 1.3f) - (above * (1f - enter.value)).toPx()
                    rotationZ = 9f * (1f - enter.value).coerceAtLeast(0f)
                    if (dropIn) {
                        // Whole all the way: it's on its way back up, not fading.
                        val s = 1f + 0.05f * (-off).coerceAtLeast(0f)
                        scaleX = s; scaleY = s
                    } else {
                        val s = 1f - 0.2f * kotlin.math.abs(off)
                        scaleX = s; scaleY = s
                        alpha = (1f - (kotlin.math.abs(off) - 0.22f).coerceAtLeast(0f) / 0.78f).coerceIn(0f, 1f)
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // As in the cloud: its ring (Android's green, or the game's system), and yours just outside it.
                // Shaped as your games and apps are: a bubble, a cover, a square…
                val layout by GamesLayout.current.collectAsState()
                val inside: @Composable () -> Unit = {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1E1C22)), contentAlignment = Alignment.Center) { picture() }
                }
                // Your accent as corner brackets just outside, as on your games and apps.
                val lit = LocalLit.current
                fun Modifier.marked(corner: androidx.compose.ui.unit.Dp, round: Boolean = false) = drawWithContent {
                    // With Lit: the same halo as on your games, in its system's colour, behind it.
                    if (lit) {
                        val r = size.minDimension * 1.33f
                        val c = center
                        scale(1f, 1.15f, pivot = c) {
                            drawCircle(
                                androidx.compose.ui.graphics.Brush.radialGradient(
                                    0f to ringColor.copy(alpha = 0.55f), 0.6f to ringColor.copy(alpha = 0.16f), 1f to Color.Transparent,
                                    center = c, radius = r,
                                ),
                                radius = r, center = c,
                            )
                        }
                    }
                    drawContent()
                    cornerBrackets(
                        androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), accent, if (round) 0f else 5.dp.toPx(),
                        (corner + 6.dp).toPx(), round = round,
                    )
                }
                Box(Modifier.onGloballyPositioned { placed[0] = it }) {
                when (layout) {
                    GamesLayout.BUBBLES, GamesLayout.WHEEL -> Box(
                        // (No outline, as the games and apps have now: the picture fills the circle.)
                        Modifier.size(122.dp).marked(0.dp, round = true).padding(5.dp).clip(CircleShape),
                    ) { inside() }
                    GamesLayout.SHELF -> SystemFrame(ringColor, null, 10.dp, false, accent, Modifier.width(100.dp).aspectRatio(0.71f).marked(10.dp)) { inside() }
                    GamesLayout.LIST -> SystemFrame(ringColor, null, 18.dp, false, accent, Modifier.size(112.dp).marked(18.dp)) { inside() }
                    GamesLayout.GRID -> SystemFrame(ringColor, null, 8.dp, false, accent, Modifier.size(112.dp).marked(8.dp)) { inside() }
                }
                }
                Text(
                    title, color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 12.dp).graphicsLayer { alpha = (1f - kotlin.math.abs(off) * 2f) * landed },
                )
            }
        }
    }
}
