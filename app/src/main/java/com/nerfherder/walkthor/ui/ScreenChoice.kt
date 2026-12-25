package com.nerfherder.walkthor.ui

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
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
 * Choosing which screen an app opens on: swipe it up or down (it follows your finger), or press up
 * or down (the left stick or the D-pad); holding a way makes that the screen for every app. Tapping
 * the top or bottom half does the same (holding it: for every app).
 */
class ScreenChoiceState {
    /** How far it is from the middle, in pixels (up is less than 0). Read it only as it's drawn: it changes every frame. */
    val y = androidx.compose.runtime.mutableFloatStateOf(0f)
    /** Off the edge of the screen, and how far a press nudges it. */
    var off = 1f
    var nudge = 0f
    var done by mutableStateOf(false)
    /** The app, when it dropped in from the top screen: both screens show it on its way (see AppDrop). */
    var pkg: String? = null
    /** Opening an app that dropped in from the top screen: down opens it right here, out of its icon. */
    var opensHere = false
    /** Just before it opens here: notes where its icon is (for its launch screen). */
    var beforeHere: (() -> Unit)? = null
    private var held = 0
    private var downAt = 0L
    private var moving: kotlinx.coroutines.Job? = null

    /** Under your finger. */
    fun pull(dy: Float) {
        moving?.cancel()
        y.floatValue += dy
    }

    /** Let go of: back to the middle. */
    fun release(scope: CoroutineScope, velocity: Float = 0f) = move(scope) { settle(0f, velocity) }

    private fun move(scope: CoroutineScope, block: suspend () -> Unit) {
        moving?.cancel()
        moving = scope.launch { block() }
    }

    private suspend fun settle(to: Float, velocity: Float) = androidx.compose.animation.core.animate(
        y.floatValue, to, velocity, androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 260f),
    ) { v, _ -> y.floatValue = v }

    /** Off the top or bottom edge, carrying on at the speed your finger left it, faster and faster. */
    suspend fun fly(dir: Int, velocity: Float = 0f) {
        moving?.cancel()
        val from = y.floatValue
        val far = kotlin.math.abs(dir * off - from)
        var ms = 340f
        val quick = (velocity * dir / 1000f).coerceAtLeast(0f)
        if (quick * ms > far) ms = (far / quick).coerceAtLeast(120f)
        val v = minOf(quick, far / ms)
        val a = (far - v * ms) / (ms * ms)
        androidx.compose.animation.core.animate(0f, ms, animationSpec = tween(ms.toInt(), easing = androidx.compose.animation.core.LinearEasing)) { t, _ ->
            y.floatValue = from + dir * (v * t + a * t * t)
        }
    }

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
                move(scope) { settle(dir * nudge, 0f) }
            } else if (k.eventTime - downAt >= HOLD_MS) {
                go(context, dir, true, scope, pick)
            }
            android.view.KeyEvent.ACTION_UP -> if (held == dir) go(context, dir, false, scope, pick)
        }
        return true
    }

    /** On its way: up ([dir] -1) or down (1), at [velocity] (pixels a second) if you swiped it. */
    fun go(context: android.content.Context, dir: Int, always: Boolean, scope: CoroutineScope, pick: (Boolean, Boolean) -> Unit, velocity: Float = 0f) {
        if (done) return
        done = true
        moving?.cancel()
        val sounds = com.nerfherder.walkthor.data.UiSounds
        // The same sound as starting a game.
        sounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.LAUNCH)
        val began = android.os.SystemClock.uptimeMillis()
        suspend fun until(ms: Long) = kotlinx.coroutines.delay((ms - (android.os.SystemClock.uptimeMillis() - began)).coerceAtLeast(0))
        if (opensHere) AppDrop.going.value = pkg?.let { AppDrop.Go(it, up = dir < 0) }
        scope.launch {
            if (opensHere && dir > 0) {
                // Here: it swings back to the middle of this screen, and its launch screen opens out of it.
                settle(0f, velocity)
                until(AppDrop.LIT_MS + 60L)
                beforeHere?.invoke()
            } else if (opensHere) {
                // Up: off the top edge, and in from the bottom of the top screen to the middle (see AppArrives).
                sounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_UP)
                fly(-1, velocity)
                until(AppDrop.ARRIVE_AT + AppDrop.ARRIVE_MS - 120)
                sounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_LAND_DISC)
                until(AppDrop.OPEN_AT)
            } else fly(dir, velocity)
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
    state.pkg = app.packageName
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
        app.label, SystemColors.ANDROID, state, pick, cancel, dropIn = dropIn, color = if (quietLook()) remember(app.packageName) { readable(iconTint(app.icon)) } else null,
        here = { r, round -> displayId?.let { AppDrop.spots[it] = AppDrop.Spot(app.packageName, r, round) } },
    ) {
        AppPicture(app)
    }
}

/** An app filling its shape, as on the Apps screen: a layered icon edge to edge, an older one scaled up to fill. */
@Composable
internal fun AppFill(app: InstalledApp) {
    run {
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
    /** Its own colour, for the words (otherwise yours). */
    color: Color? = null,
    picture: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { com.nerfherder.walkthor.data.UiSounds.warm(context) }
    val accent = color ?: frontAccent()
    androidx.activity.compose.BackHandler { if (!state.done) cancel() }
    // Landing: in from the top edge as it leaves the top screen, with a little settle.
    val enter = remember { Animatable(if (dropIn) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (dropIn) {
            kotlinx.coroutines.delay(AppDrop.LAND_DELAY_MS)
            enter.animateTo(1f, tween(AppDrop.LAND_MS, easing = AppDrop.Land))
        }
    }
    // Your wall of apps, lit up once it's on its way.
    val going by AppDrop.going.collectAsState()
    val mine = state.done && going != null && going?.pkg == state.pkg
    val lit = remember { Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(mine) { if (mine) lit.animateTo(1f, tween(AppDrop.LIT_MS, easing = FastOutSlowInEasing)) }
    /** The names and hint: once it's landed, until it's on its way. (Read as they're drawn, as all that moves here is.) */
    fun words() = AppDrop.ramp(enter.value, 0.6f, 1f) * (1f - (kotlin.math.abs(state.y.floatValue) / (state.off * 0.8f)).coerceIn(0f, 1f)) * (1f - AppDrop.ramp(lit.value, 0f, 0.35f))
    val placed = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    state.beforeHere = {
        placed[0]?.takeIf { it.isAttached }?.let {
            here?.invoke(it.boundsInWindow(), false)
        }
    }
    fun gone(dir: Int) = (dir * state.y.floatValue / state.off).coerceIn(0f, 1f) * (1f - lit.value)
    Box(
        Modifier.fillMaxSize().pointerInput(state) {
            // Swiped, anywhere: it follows your finger, then goes that way, or back to the middle.
            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            fun held() = !state.done && !enter.isRunning && enter.value >= 1f
            detectVerticalDragGestures(
                onDragStart = { tracker.resetTracking() },
                onVerticalDrag = { change, dy ->
                    tracker.addPointerInputChange(change)
                    if (held()) { change.consume(); state.pull(dy) }
                },
                onDragEnd = {
                    if (held()) {
                        val v = tracker.calculateVelocity().y
                        val far = 70.dp.toPx()
                        val y = state.y.floatValue
                        when {
                            v < -900f || (y < -far && v < 300f) -> state.go(context, -1, false, scope, pick, v)
                            v > 900f || (y > far && v > -300f) -> state.go(context, 1, false, scope, pick, v)
                            else -> state.release(scope, v)
                        }
                    }
                },
                onDragCancel = { if (held()) state.release(scope) },
            )
        },
    ) {
        // Your apps dim behind it as it lands, as your games do behind a disc or cartridge.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.62f * enter.value.coerceIn(0f, 1f) }.background(Color.Black))
        // (The texture stays, over the dark.)
        FineTexture(top = false, TextureInk, Modifier.graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) }, strength = 0.6f * TEXTURE)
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
        // As you pull it, that screen's edge glows (none while it sits in the middle).
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(130.dp).graphicsLayer { alpha = 0.6f * gone(-1) }
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(accent, Color.Transparent))),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(130.dp).graphicsLayer { alpha = 0.6f * gone(1) }
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, accent))),
        )
        // Worded and placed as for a game held as its disc or cartridge (the same screen, for an app).
        Text(
            "▲  Top screen", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp).padding(horizontal = 16.dp, vertical = 8.dp).graphicsLayer { alpha = words() },
        )
        Text(
            "Bottom screen  ▼", color = accent.copy(alpha = 0.75f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).padding(horizontal = 16.dp, vertical = 8.dp).graphicsLayer { alpha = words() },
        )
        Text(
            "B puts it back",
            color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).graphicsLayer { alpha = words() },
        )
        // (Over all of that: the wall, and nothing else.)
        if (dropIn) LitWall(top = false) { lit.value }
        // The app, on its way to the screen you chose.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            with(androidx.compose.ui.platform.LocalDensity.current) {
                state.off = (maxHeight / 2 + TOP_ICON / 2 + 16.dp).toPx()
                state.nudge = 34.dp.toPx()
            }
            val above = maxHeight / 2 + 160.dp
            val bob by androidx.compose.animation.core.rememberInfiniteTransition(label = "bob").animateFloat(
                0f, (2 * Math.PI).toFloat(),
                androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(7000, easing = androidx.compose.animation.core.LinearEasing)),
                label = "bob",
            )
            Column(
                Modifier.align(Alignment.Center).graphicsLayer {
                    // Bobbing a little while it waits (still once it's on its way).
                    val waits = 1f - lit.value
                    translationX = 2.dp.toPx() * kotlin.math.cos(bob) * waits
                    translationY = state.y.floatValue + 3.dp.toPx() * kotlin.math.sin(bob * 1.3f) * waits - (above * (1f - enter.value)).toPx()
                    rotationZ = 9f * (1f - enter.value).coerceAtLeast(0f)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The same icon that fell off the top screen, at the same size, whatever the layout.
                Box(
                    Modifier.onGloballyPositioned { placed[0] = it }.size(TOP_ICON),
                ) { picture() }
                // (No name under it: as a game's disc or cartridge, the picture's enough.)
            }
        }
    }
}
