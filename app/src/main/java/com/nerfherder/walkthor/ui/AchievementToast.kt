package com.nerfherder.walkthor.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.data.Achievements
import com.nerfherder.walkthor.data.Avatars
import kotlinx.coroutines.delay

/** Gold, for coins. */
internal val CoinGold = Color(0xFFF2C230)

/** A coin: gold, lit from the upper left, a W on it. */
@Composable
fun CoinGlyph(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3B0), CoinGold, Color(0xFFB8860B)), center = Offset(r * 0.7f, r * 0.6f), radius = r * 1.5f), r)
            drawCircle(Color(0xFF8A6508), r * 0.84f, style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.1f))
        }
        Text("W", color = Color(0xFF8A6508), fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Black, lineHeight = (size.value * 0.5f).sp)
    }
}

/** Coins: the coin, then the number ("+100" with [plus]). */
@Composable
fun CoinCount(n: Int, size: TextUnit, modifier: Modifier = Modifier, plus: Boolean = false, color: Color = CoinGold, weight: FontWeight = FontWeight.Bold) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CoinGlyph((size.value * 1.05f).dp)
        Text(
            (if (plus) "+" else "") + "%,d".format(n), color = color, fontSize = size, fontWeight = weight, maxLines = 1,
            modifier = Modifier.padding(start = (size.value * 0.35f).dp),
            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, fontFeatureSettings = "tnum"),
        )
    }
}

/** A medal for an achievement that isn't an extra: gold with a star when earned, grey before. */
@Composable
fun AchievementMedal(size: Dp, earned: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        val c = Offset(r, r)
        if (earned) drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3B0), CoinGold, Color(0xFF9A6E08)), center = Offset(r * 0.7f, r * 0.6f), radius = r * 1.5f), r)
        else drawCircle(Color.White.copy(alpha = 0.08f), r)
        drawCircle(if (earned) Color(0xFF8A6508) else Color.White.copy(alpha = 0.18f), r * 0.82f, style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.07f))
        val star = Path().apply {
            for (i in 0 until 10) {
                val rr = if (i % 2 == 0) r * 0.5f else r * 0.21f
                val a = Math.toRadians(-90.0 + i * 36.0)
                val p = Offset(c.x + rr * kotlin.math.cos(a).toFloat(), c.y + rr * kotlin.math.sin(a).toFloat())
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        drawPath(star, if (earned) Color(0xFF8A6508) else Color.White.copy(alpha = 0.3f))
    }
}

/** An achievement's picture: your avatar wearing its extra, or its medal. */
@Composable
fun AchievementIcon(a: Achievements.A?, size: Dp, earned: Boolean, modifier: Modifier = Modifier, live: Boolean = false) {
    val me by Avatars.current.collectAsState()
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (a != null && a.extra != 0) {
            val face = me.copy(extra = a.extra)
            if (live) LiveAvatar(face, size, battery = false, rest = 0.15f, cheer = true)
            else AvatarFace(face, size, if (earned) Modifier else Modifier.graphicsLayer { alpha = 0.35f })
        } else AchievementMedal(size, earned)
    }
}


/**
 * A new achievement, on the top screen: a pill that slides up from the bottom with a bright
 * bloop, its picture (your avatar wearing a new extra, or a medal), its name and how it was
 * earned, and the coins it gave. It stays a few seconds and slides away; the next one follows.
 * With an extra, Y puts it on while it's showing. Only while the top screen is in view.
 */
@Composable
fun AchievementToast() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Achievements.load(context); Avatars.load(context) }
    val queue by Achievements.toasts.collectAsState()
    val editing by Avatars.editing.collectAsState()
    val launching by Frontend.launching.collectAsState()
    val me by Avatars.current.collectAsState()
    // In view: not while a game has the top screen (it waits for you to come back).
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    var inView by remember { mutableStateOf(life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) }
    DisposableEffect(life) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, _ -> inView = life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        life.addObserver(o)
        onDispose { life.removeObserver(o) }
    }
    val next = queue.firstOrNull()
    var showing by remember { mutableStateOf<Achievements.Toast?>(null) }
    var up by remember { mutableStateOf(false) }
    LaunchedEffect(next, inView, launching) {
        if (next == null || !inView || launching != null) return@LaunchedEffect
        delay(400)
        showing = next
        up = true
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.ACHIEVE)
        delay(if (next.count > 1) 6500 else 5500)
        up = false
        delay(450)
        Achievements.shown()
    }
    // With a new extra: Y wears it, while it's up (not while you're building your avatar, which has Y).
    val extra = showing?.a?.extra?.takeIf { it != 0 && up }
    val wear by rememberUpdatedState<() -> Unit> {
        if (extra != null) {
            Avatars.save(context, me.copy(extra = extra))
            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
        }
    }
    if (extra != null && !editing) DisposableEffect(extra) {
        val grab: (android.view.KeyEvent) -> Boolean = { k ->
            if (k.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_Y) { if (k.action == android.view.KeyEvent.ACTION_UP) wear(); true } else false
        }
        KeyGrab.handler = grab
        onDispose { if (KeyGrab.handler === grab) KeyGrab.handler = null }
    }
    Box(Modifier.fillMaxSize().padding(bottom = 30.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            up,
            enter = slideInVertically(spring(dampingRatio = 0.72f, stiffness = 380f)) { it * 2 } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(380)) { it * 2 } + fadeOut(tween(300)),
        ) {
            val t = showing ?: return@AnimatedVisibility
            val accent = frontAccent()
            Row(
                Modifier.shadow(24.dp, RoundedCornerShape(50)).background(Color(0xF50E1216), RoundedCornerShape(50))
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(64.dp).border(2.5.dp, accent, CircleShape).padding(3.dp), contentAlignment = Alignment.Center) {
                    AchievementIcon(t.a, 56.dp, earned = true, live = true)
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(
                        if (t.count > 1) "${t.count} ACHIEVEMENTS UNLOCKED" else "ACHIEVEMENT UNLOCKED",
                        color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.4.sp, maxLines = 1,
                    )
                    Text(
                        buildAnnotatedString {
                            if (t.a == null) {
                                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append("From your play so far") }
                            } else {
                                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(t.a.title) }
                                withStyle(SpanStyle(fontWeight = FontWeight.ExtraLight)) { append(" · " + t.a.how) }
                            }
                        },
                        color = Color.White, fontFamily = DisplayFont, fontSize = 21.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp),
                    )
                    val why = if (t.a == null) "See them all: Y on the Games screen, then Achievements" else t.why
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                        if (why != null) Text(why, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1)
                        if (extra != null) Box(Modifier.padding(start = 14.dp).clickable { wear() }) { Hint("Y", "Wear it") }
                    }
                }
                Box(Modifier.padding(start = 20.dp).width(1.dp).height(40.dp).background(Color.White.copy(alpha = 0.12f)))
                CoinCount(t.coins, 22.sp, Modifier.padding(start = 18.dp), plus = true)
            }
        }
    }
}

/** How far along [a] is ([n] so far), as a line ("12 of 30 days"); null for one that's done in one go. */
fun progressLine(a: Achievements.A, n: Int): String? =
    if (a.goal <= 1) null else "%,d of %,d".format(n.coerceAtMost(a.goal), a.goal) + if (a.unit.isNotEmpty()) " ${a.unit}" else ""

/**
 * The achievement you're on in the avatar builder's Achievements tab, large on the top screen:
 * its picture (dark with a lock until it's earned), its name, how to earn it, how far along you
 * are, and what it gives.
 */
@Composable
fun AchievementTop() {
    val context = LocalContext.current
    val focus by Achievements.focus.collectAsState()
    val editing by Avatars.editing.collectAsState()
    val earned by Achievements.earned.collectAsState()
    val progress by Achievements.progress.collectAsState()
    var last by remember { mutableStateOf<Achievements.A?>(null) }
    if (focus != null) last = focus
    AnimatedVisibility(focus != null && editing, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) {
        val a = last ?: return@AnimatedVisibility
        val accent = frontAccent()
        val at = earned[a.key]
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(accent.copy(alpha = 0.16f), Color(0xFF070809)), center = Offset(380f, 560f), radius = 1300f)).background(Color(0x99000000))) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val hero = (maxHeight * 0.52f).coerceAtMost(300.dp)
                Column(
                    Modifier.align(Alignment.CenterStart).padding(start = maxWidth * 0.09f).width(hero + 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(hero).border(4.dp, Color.White.copy(alpha = if (at != null) 0.35f else 0.15f), CircleShape).padding(6.dp)) {
                            AchievementIcon(a, hero - 12.dp, earned = at != null, live = at != null)
                        }
                        if (at == null) Box(Modifier.size(56.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.size(24.dp)) {
                                val w = size.width; val h = size.height
                                drawArc(Color.White, 180f, 180f, false, Offset(w * 0.26f, h * 0.06f), androidx.compose.ui.geometry.Size(w * 0.48f, h * 0.7f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.11f))
                                drawRoundRect(Color.White, Offset(w * 0.14f, h * 0.45f), androidx.compose.ui.geometry.Size(w * 0.72f, h * 0.52f), androidx.compose.ui.geometry.CornerRadius(w * 0.1f))
                            }
                        }
                    }
                    Text(
                        if (at != null) "Earned " + java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault()).format(java.util.Date(at)) else "Still to earn",
                        color = if (at != null) accent else Color.White.copy(alpha = 0.5f), fontSize = 14.sp, modifier = Modifier.padding(top = 18.dp),
                    )
                }
                Column(Modifier.align(Alignment.CenterStart).padding(start = maxWidth * 0.54f, end = 48.dp)) {
                    Text("YOUR AVATAR · ACHIEVEMENTS", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, maxLines = 1)
                    Text(thinBold(a.title), color = Color.White, fontFamily = DisplayFont, fontSize = 54.sp, letterSpacing = (-1.4).sp, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                    Text(a.how + ".", color = Color.White.copy(alpha = 0.65f), fontSize = 18.sp, lineHeight = 27.sp, modifier = Modifier.padding(top = 10.dp))
                    val line = progressLine(a, progress[a.key] ?: 0)
                    if (line != null) {
                        Text("SO FAR", color = Color.White.copy(alpha = 0.4f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.6.sp, modifier = Modifier.padding(top = 26.dp))
                        Text(line, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light, maxLines = 1, modifier = Modifier.padding(top = 6.dp),
                            style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, fontFeatureSettings = "tnum"))
                        val f = ((progress[a.key] ?: 0).toFloat() / a.goal).coerceIn(0f, 1f).let { if (at != null) 1f else it }
                        Box(Modifier.padding(top = 12.dp).width(380.dp).height(5.dp).background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(3.dp))) {
                            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(accent, RoundedCornerShape(3.dp)))
                        }
                    }
                    Text("REWARD", color = Color.White.copy(alpha = 0.4f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.6.sp, modifier = Modifier.padding(top = 26.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        CoinCount(a.coins, 26.sp, weight = FontWeight.Light, color = Color.White)
                        if (a.extra != 0) Text("and the ${a.title} for your avatar", color = Color.White.copy(alpha = 0.55f), fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }
}
