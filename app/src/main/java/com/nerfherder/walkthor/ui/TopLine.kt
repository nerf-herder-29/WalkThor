package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.data.Avatars
import com.nerfherder.walkthor.data.GamePlays
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The top screen's upper line, above the words: the time and the battery at one end of it, your
// avatar standing at the other. And, on the left, the days you've played the game you're on.

/**
 * How far down the line above the words is: clear of an app's icon waiting in the middle, on the Thor's
 * own top screen (about 470 dp tall, so the icon's top is near 130).
 */
internal val TOP_LINE = 98.dp
/** How tall your avatar's picture is, standing on it (it stands a little shorter than that). */
private val STANDS = 99.dp
/** Where its soles are, down its picture. */
private const val SOLES = 0.9625f

/** What your avatar's doing, on top of breathing, blinking and looking where you go (see LiveAvatar). */
class AvatarActs {
    val smile = Animatable(0f)
    val wave = Animatable(0f)
    val swing = Animatable(0f)
    val shrug = Animatable(0f)
    /** 0 awake, 1 asleep. */
    val sleep = Animatable(0f)
    /** Looking up (less than 0) or down. */
    val look = Animatable(0f)
    val bob = Animatable(0f)

    suspend fun hop(high: Float = 10f) {
        bob.animateTo(-high, tween(140 + (high * 3).toInt(), easing = FastOutSlowInEasing))
        bob.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 480f))
    }
    suspend fun beam() { smile.animateTo(1f, tween(240)); delay(900); smile.animateTo(0f, tween(420)) }
    suspend fun shrugs() { shrug.animateTo(1f, tween(260, easing = FastOutSlowInEasing)); delay(380); shrug.animateTo(0f, tween(340, easing = FastOutSlowInEasing)) }
    suspend fun waves() = coroutineScope {
        launch { smile.animateTo(1f, tween(240)) }
        wave.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        repeat(2) { swing.animateTo(1f, tween(170, easing = FastOutSlowInEasing)); swing.animateTo(-1f, tween(190, easing = FastOutSlowInEasing)) }
        swing.animateTo(0f, tween(120))
        launch { smile.animateTo(0f, tween(500)) }
        wave.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
    }
}

/** What's on the top screen, for your avatar to have a feeling about. */
internal class OnNow(val id: String, val favorite: Boolean = false, val unplayed: Boolean = false)

/** Where the thing you chose is: it looks down as it goes, and up (with a hop) as it comes back. */
internal enum class Going { HERE, DOWN, COMING, LANDED }

private object Seen {
    /** Games it's shrugged at (once each while WalkThor's open), when it last did, and the return it last waved for. */
    val shrugged = HashSet<String>()
    var shruggedAt = 0L
    var waved = 0L
    const val APART_MS = 20_000L
    const val LONG_MS = 3_600_000L
}

/**
 * Your avatar, standing. It's calm: each thing it does answers something you did, takes about a
 * second, and waits until you've stopped moving through your games. A smile at a favorite, a shrug
 * at one you've never played; it watches what you chose go down to the bottom screen and come
 * back; it waves as you come back from a game (with a hop or two if you were gone an hour); and
 * left alone, its eyes get heavy until the clock comes up, where it's asleep (see AtRestClock).
 */
@Composable
internal fun StandingAvatar(on: OnNow?, going: Going, place: Int?, height: Dp, modifier: Modifier = Modifier) {
    val me by Avatars.current.collectAsState()
    val motion by Frontend.topMotion.collectAsState()
    val acts = remember { AvatarActs() }
    // How it feels about what you've landed on. (Not the one that was there already.)
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(on?.id) {
        if (first) { first = false; return@LaunchedEffect }
        // (Only just moved on from the last one: as it was.)
        launch { acts.shrug.animateTo(0f, tween(160)) }
        launch { acts.smile.animateTo(0f, tween(160)) }
        delay(1_100)
        if (on == null || !motion) return@LaunchedEffect
        val now = android.os.SystemClock.uptimeMillis()
        if (on.favorite) acts.beam()
        else if (on.unplayed && on.id !in Seen.shrugged && (Seen.shruggedAt == 0L || now - Seen.shruggedAt > Seen.APART_MS)) {
            Seen.shrugged += on.id; Seen.shruggedAt = now
            acts.shrugs()
        }
    }
    LaunchedEffect(going) {
        if (!motion) return@LaunchedEffect
        when (going) {
            Going.HERE -> acts.look.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
            Going.DOWN -> acts.look.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
            Going.COMING -> acts.look.animateTo(-0.5f, tween(520, easing = FastOutSlowInEasing))
            Going.LANDED -> { launch { acts.look.animateTo(0f, tween(300)) }; launch { acts.beam() }; acts.hop() }
        }
    }
    // Back from a game.
    val back by Lights.backAt.collectAsState()
    LaunchedEffect(back) {
        if (back == 0L || back == Seen.waved || !motion || android.os.SystemClock.uptimeMillis() - back > 3_000) return@LaunchedEffect
        Seen.waved = back
        delay(800)
        val long = GamePlays.justPlayed?.let { it.ms >= Seen.LONG_MS && System.currentTimeMillis() - (it.startedAt + it.ms) < 60_000L } == true
        if (long) launch { acts.hop(20f); acts.hop(13f) }
        acts.waves()
    }
    // Nothing pressed for half a minute: its eyes get heavy. Anything at all wakes it, with a start.
    val idle by UserIdle.idle.collectAsState()
    LaunchedEffect(idle) {
        if (idle) { delay(10_000); acts.sleep.animateTo(0.62f, tween(3_000, easing = FastOutSlowInEasing)) }
        else if (acts.sleep.value > 0f) {
            val start = acts.sleep.value > 0.3f && motion
            launch { acts.sleep.animateTo(0f, tween(160)) }
            if (start) acts.hop(8f)
        }
    }
    LiveAvatar(me, height, modifier, rest = -0.3f, place = place, body = true, acts = acts)
}

/** The line above the words, the time and battery on it, and your avatar. [clock]: how much of the time shows. */
@Composable
internal fun BoxScope.TopLine(on: OnNow?, going: Going, place: Int?, clock: () -> Float) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Avatars.load(context) }
    val meShown by Avatars.shown.collectAsState()
    BoxWithConstraints(Modifier.matchParentSize()) {
        // As wide as the words below it (see QuietColumn), and ending where the lower line does.
        val w = (maxWidth - 44.dp) * 0.435f - 11.dp
        Box(Modifier.align(Alignment.TopEnd).padding(end = 55.dp, top = TOP_LINE).width(w).height(1.dp).topHints().background(Color.White.copy(alpha = 0.22f)))
        ClockLine(Modifier.align(Alignment.TopStart).padding(start = maxWidth - 55.dp - w, top = TOP_LINE - 30.dp).topHints().graphicsLayer { alpha = clock() })
        if (meShown) StandingAvatar(on, going, place, STANDS, Modifier.align(Alignment.TopEnd).padding(end = 55.dp, top = TOP_LINE - STANDS * SOLES))
    }
}

/**
 * On the top left: a fine mark for each of the last sixty days you played it ([ids]: a folder's
 * games together), taller the longer you did, today at the end of the line; the latest is the brightest.
 */
@Composable
internal fun BoxScope.PlayMarks(ids: List<String>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val changed by GamePlays.changed.collectAsState()
    val days = remember(ids, changed) { GamePlays.lately(context, ids) }
    val count = days.count { it > 0L }
    val last = days.indexOfLast { it > 0L }
    // (Nothing under an hour looks like a long day, however short the others were.)
    val most = maxOf(days.maxOrNull() ?: 0L, 3_600_000L)
    val ever = remember(ids, changed) { count > 0 || GamePlays.everPlayed(context, ids) }
    Column(modifier.align(Alignment.TopStart).padding(start = 55.dp, top = TOP_LINE - 65.dp).topLine(1)) {
        Box(Modifier.width(290.dp).height(52.dp).drawBehind {
            val floor = size.height - 1.dp.toPx()
            drawRect(Color.White.copy(alpha = 0.3f), Offset(0f, floor), Size(size.width, 1.dp.toPx()))
            val w = 2.dp.toPx()
            days.forEachIndexed { i, ms ->
                if (ms <= 0L) return@forEachIndexed
                val h = (7f + 43f * kotlin.math.sqrt(ms.toFloat() / most)).dp.toPx()
                drawRoundRect(Color.White.copy(alpha = if (i == last) 1f else 0.62f), Offset((size.width - w) * i / (days.size - 1), floor - h), Size(w, h), CornerRadius(w / 2))
            }
        })
        Text(
            when { count == 1 -> "Played 1 of the last ${GamePlays.DAYS} days"; count > 1 -> "Played $count of the last ${GamePlays.DAYS} days"; ever -> "Not played lately"; else -> "Not played yet" },
            color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp, fontWeight = FontWeight.Light, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), blurRadius = 8f)),
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}

/** Beside the clock when the Thor's left alone: asleep on its feet, breathing slowly. */
@Composable
internal fun SleepingAvatar(height: Dp, modifier: Modifier = Modifier) {
    val me by Avatars.current.collectAsState()
    val motion by Frontend.topMotion.collectAsState()
    var breath by remember { mutableStateOf(0f) }
    // (A few times a second is plenty, for something that may be up for hours.)
    if (motion) LaunchedEffect(Unit) {
        var t = 0.0
        while (true) { delay(120); t += 0.12; breath = (0.5 - 0.5 * kotlin.math.cos(t * 2 * Math.PI / 5.2)).toFloat() }
    }
    AvatarBody(me, height, modifier, pose = AvatarPose(turn = -0.15f, breath = breath, sleep = 1f), panel = false)
}
