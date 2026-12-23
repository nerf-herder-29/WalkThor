package com.nerfherder.walkthor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

// How the top screen moves, with Game art's look: a game or app you land on comes on (see
// Entrance), and going between games and apps turns one over into the other (see Turn).

private fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun soft(x: Float) = x * x * (3f - 2f * x)
private fun inOut(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (2f - 2f * x).let { it * it * it } / 2f
private fun landing(x: Float) = 1f - (1f - x).let { it * it * it }
private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k

/**
 * Landing on a game or an app: its logo (or name) alone, large, in the middle over its art, for
 * as long as you're still moving. Once you've settled on it (see [SETTLE_MS]), its disc, cartridge or icon comes out from behind it to the left as the logo goes to its place
 * on the right; then the words under it, a line at a time. [t] is the seconds since it began.
 *
 * With [iconFirst] (an app), the other way about: its icon alone in the middle, never its name on its
 * own; once you've settled it moves over to the left, and its name comes out from behind it.
 */
internal class Entrance(run: Boolean, val iconFirst: Boolean = false) {
    val t = mutableFloatStateOf(if (run) 0f else END)
    /** Its logo is there to be shown (the entrance waits for it, a moment at most). */
    var ready by mutableStateOf(false)

    fun logoAlpha() = if (iconFirst) soft(part(t.floatValue, 0.34f, 0.60f)) else soft(part(t.floatValue, 0f, 0.18f))
    fun logoPlace() = inOut(part(t.floatValue, 0.20f, if (iconFirst) 0.80f else 0.76f))
    fun pieceAlpha() = if (iconFirst) soft(part(t.floatValue, 0f, 0.16f)) else soft(part(t.floatValue, 0.22f, 0.34f))
    fun piecePlace() = inOut(part(t.floatValue, 0.20f, 0.80f))
    /** The dark behind the words: none while the art has the screen. */
    fun shade() = soft(part(t.floatValue, 0.22f, 0.78f))
    fun line(i: Int) = landing(part(t.floatValue, 0.70f + i * 0.07f, 1.0f + i * 0.07f))

    companion object {
        const val END = 1.4f
        /** Where it waits, its logo up and nothing else moving yet, and for how long. */
        const val HOLD = 0.19f
        const val SETTLE_MS = 600L
    }
}

internal val LocalEntrance = compositionLocalOf<Entrance?> { null }

/** Whether games and apps come on and turn over: always, unless Android's "Remove animations" is on. */
@Composable
internal fun topMoves(): Boolean {
    val context = LocalContext.current
    return remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}

/** This page's entrance, if [run] when it first shows. Starting what's on it, or [skip], ends it at once. */
@Composable
internal fun rememberEntrance(run: Boolean, skip: Boolean, iconFirst: Boolean = false): Entrance {
    val e = remember { Entrance(run, iconFirst) }
    LaunchedEffect(skip) {
        if (skip) { e.t.floatValue = Entrance.END; return@LaunchedEffect }
        if (e.t.floatValue >= Entrance.END) return@LaunchedEffect
        withTimeoutOrNull(350) { snapshotFlow { e.ready }.first { it } }
        // Its logo comes up, and waits there: moving on to another game in that time starts that one's instead.
        if (e.t.floatValue < Entrance.HOLD) {
            animate(e.t.floatValue, Entrance.HOLD, animationSpec = tween(((Entrance.HOLD - e.t.floatValue) * 1000).toInt(), easing = LinearEasing)) { v, _ -> e.t.floatValue = v }
            kotlinx.coroutines.delay(Entrance.SETTLE_MS)
        }
        val from = e.t.floatValue
        animate(from, Entrance.END, animationSpec = tween(((Entrance.END - from) * 1000).toInt(), easing = LinearEasing)) { v, _ -> e.t.floatValue = v }
    }
    return e
}

/**
 * Between games and apps: the disc spins round and the app's icon is on its back (or the other
 * way), while the words tip away and the new ones tip in. For the page leaving or arriving, with
 * [p] running 0 to 1; [forward] going to apps.
 */
internal class Turn(val arriving: Boolean, val forward: Boolean, val p: () -> Float) {
    /** How far round, in degrees: a little past half a turn, then back to it. */
    fun angle(): Float { val p = p(); return if (p < 0.8f) 191f * soft(p / 0.8f) else 180f + 11f * (1f - soft((p - 0.8f) / 0.2f)) }
    // (The one arriving only comes up once the disc is edge on, so its art doesn't wash over it.)
    fun art() = if (arriving) soft(part(p(), 0.36f, 0.8f)) else 1f - soft(part(p(), 0.2f, 0.7f))
    fun hints() = if (arriving) soft(part(p(), 0.58f, 1f)) else 1f - soft(part(p(), 0f, 0.42f))
}

internal val LocalTurn = compositionLocalOf<Turn?> { null }
internal const val TURN_MS = 900
/** How far off a turning piece is seen from (about 1,100 dp, whatever the screen): nearer, it bulges. */
private const val FAR = 15.3f

/** Where the games' piece and the apps' icon stand, so one can turn into the other in the same spot. */
private object TurnSpots {
    var game: Offset? = null
    var app: Offset? = null
}

private class TopPlace { var box by mutableStateOf(Rect.Zero); var root by mutableStateOf(Size.Zero) }

private fun Modifier.found(s: TopPlace) = onGloballyPositioned { c ->
    s.box = Rect(c.positionInRoot(), c.size.toSize())
    s.root = c.findRootCoordinates().size.toSize()
}

/** The disc, cartridge or icon on the left. [app]: an app's icon. [rolls]: it's round, so it rolls out. */
@Composable
internal fun Modifier.topPiece(app: Boolean, rolls: Boolean = false): Modifier {
    val e = LocalEntrance.current
    val turn = LocalTurn.current
    val s = remember { TopPlace() }
    return this.found(s).graphicsLayer {
        if (s.box.isEmpty) return@graphicsLayer
        val at = s.box.center
        if (app) TurnSpots.app = at else TurnSpots.game = at
        if (turn != null) {
            val a = turn.angle()
            val way = if (turn.forward) 1f else -1f
            rotationY = way * (if (turn.arriving) a - 180f else a)
            alpha = if ((a >= 90f) == turn.arriving) 1f else 0f
            cameraDistance = FAR * density
            val big = 1f + 0.1f * kotlin.math.sin(Math.PI.toFloat() * (a / 180f).coerceIn(0f, 1f))
            scaleX = big; scaleY = big
            // Each moves on to where the other stands.
            val other = if (app) TurnSpots.game else TurnSpots.app
            if (other != null) {
                val k = (a / 180f).coerceIn(0f, 1f).let { if (turn.arriving) 1f - it else it }
                translationX = (other.x - at.x) * k; translationY = (other.y - at.y) * k
            }
        } else if (e != null && e.t.floatValue < Entrance.END) {
            val k = e.piecePlace()
            translationX = (s.root.width / 2f - at.x) * (1f - k)
            translationY = (s.root.height * (if (e.iconFirst) 0.48f else 0.51f) - at.y) * (1f - k)
            // (An icon waits in the middle at its own size.)
            scaleX = mix(if (e.iconFirst) 0.94f + 0.06f * e.pieceAlpha() else 0.74f, 1f, k); scaleY = scaleX
            if (rolls) rotationZ = 160f * (1f - k)
            alpha = e.pieceAlpha()
        }
    }
}

/** Its reflection: there once it's landed. */
@Composable
internal fun Modifier.topReflection(): Modifier {
    val e = LocalEntrance.current
    val turn = LocalTurn.current
    return graphicsLayer {
        if (turn != null) { val a = turn.angle(); alpha = if (turn.arriving) part(a, 110f, 178f) else 1f - part(a, 0f, 80f) }
        else if (e != null && e.t.floatValue < Entrance.END) alpha = part(e.piecePlace(), 0.85f, 1f)
    }
}

private fun GraphicsLayerScope.tip(turn: Turn, i: Int) {
    val p = turn.p()
    cameraDistance = FAR * density
    if (turn.arriving) {
        val f = landing(part(p, 0.48f + i * 0.05f, 0.80f + i * 0.045f))
        rotationX = -70f * (1f - f); translationY = 16.dp.toPx() * (1f - f); alpha = f
    } else {
        val f = part(p, 0.02f + i * 0.04f, 0.30f + i * 0.04f).let { it * it * it }
        rotationX = 70f * f; translationY = -16.dp.toPx() * f; alpha = 1f - f
    }
}

/** The logo or name on the right. [wide]: how much of its width is really written on, in pixels. */
@Composable
internal fun Modifier.topTitle(wide: () -> Float): Modifier {
    val e = LocalEntrance.current
    val turn = LocalTurn.current
    val s = remember { TopPlace() }
    return this.found(s).graphicsLayer {
        if (turn != null) { tip(turn, 1); return@graphicsLayer }
        if (e == null || e.t.floatValue >= Entrance.END || s.box.isEmpty) return@graphicsLayer
        val w = wide().takeIf { it > 0f }?.coerceAtMost(s.box.width) ?: s.box.width
        val k = e.logoPlace()
        // Grows from the middle of what's written, which goes to the middle of the screen.
        transformOrigin = TransformOrigin(w / 2f / s.box.width, 0.5f)
        translationX = (s.root.width / 2f - (s.box.left + w / 2f)) * (1f - k)
        translationY = (s.root.height * (if (e.iconFirst) 0.48f else 0.51f) - s.box.center.y) * (1f - k)
        // (From behind the icon: small, growing as it comes out.)
        scaleX = mix(if (e.iconFirst) 0.5f else 1.28f, 1f, k); scaleY = scaleX
        alpha = e.logoAlpha()
    }
}

/** The words with it, a line ([i]) at a time. */
@Composable
internal fun Modifier.topLine(i: Int): Modifier {
    val e = LocalEntrance.current
    val turn = LocalTurn.current
    return graphicsLayer {
        if (turn != null) tip(turn, i)
        else if (e != null && e.t.floatValue < Entrance.END) { val f = e.line(i); alpha = f; translationY = 14.dp.toPx() * (1f - f) }
    }
}

/** The art and what's drawn over it: fades across as games turn into apps. */
@Composable
internal fun Modifier.topArt(): Modifier {
    val turn = LocalTurn.current ?: return this
    return graphicsLayer { alpha = turn.art() }
}

/** The dark on the right, behind the words ([gone]: the other way about, there only until it comes). */
@Composable
internal fun Modifier.topShade(gone: Boolean = false): Modifier {
    val e = LocalEntrance.current ?: return this
    return graphicsLayer { alpha = e.shade().let { if (gone) 1f - it else it } }
}

/** The line of buttons, as games turn into apps. */
@Composable
internal fun Modifier.topHints(): Modifier {
    val turn = LocalTurn.current ?: return this
    return graphicsLayer { alpha = turn.hints() }
}

/** How one game or app gives way to the next: covered as the new one's art comes up, or a plain fade. */
internal fun nextFade(entering: Boolean) = if (entering) 180 else 380

/**
 * The top screen's pages ([mode]: games, apps, settings…). Moving between them, the new one fades
 * in over the old (which stays until it's covered), never cutting or dipping to black. Between
 * games and apps, with Game art's look, one turns over into the other instead (see Turn).
 */
@Composable
internal fun TopPages(mode: String, page: @Composable (String) -> Unit) {
    val moves = quietLook() && topMoves()
    fun turns(a: String, b: String) = moves && ((a == "games" && b == "apps") || (a == "apps" && b == "games"))
    val change = updateTransition(mode, label = "topMode")
    change.AnimatedContent(
        transitionSpec = {
            if (turns(initialState, targetState)) (fadeIn(tween(1)) togetherWith fadeOut(tween(1, delayMillis = TURN_MS))).apply { targetContentZIndex = 1f }
            else (fadeIn(tween(420, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(1, delayMillis = 420))).apply { targetContentZIndex = 1f }
        },
    ) { m ->
        // How far this page is through coming (0 to 1) or going (1 to 2).
        val going by transition.animateFloat(transitionSpec = { tween(TURN_MS, easing = LinearEasing) }, label = "turn") {
            when (it) { EnterExitState.PreEnter -> 0f; EnterExitState.Visible -> 1f; EnterExitState.PostExit -> 2f }
        }
        val from = change.segment.initialState; val to = change.segment.targetState
        val turning = change.isRunning && turns(from, to) && (m == from || m == to)
        val turn = remember(turning, from, to) {
            if (turning) Turn(arriving = m == to, forward = to == "apps") { (if (m == to) going else going - 1f).coerceIn(0f, 1f) } else null
        }
        // (Each on black, so it covers what was there as it fades in; while turning, both show.)
        Box(Modifier.fillMaxSize().background(if (turning) Color.Transparent else Color.Black)) {
            CompositionLocalProvider(LocalTurn provides turn) { page(m) }
        }
    }
}
