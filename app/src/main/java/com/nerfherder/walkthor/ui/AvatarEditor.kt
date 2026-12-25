package com.nerfherder.walkthor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.data.Avatar
import com.nerfherder.walkthor.data.Avatars

/** One part of the avatar to choose: its styles (by name) and colours (either may be empty). */
private class AvatarPart(
    val name: String,
    val styles: List<String>,
    val styleOf: (Avatar) -> Int,
    val withStyle: (Avatar, Int) -> Avatar,
    val colours: List<Int> = emptyList(),
    val colourOf: (Avatar) -> Int = { 0 },
    val withColour: (Avatar, Int) -> Avatar = { a, _ -> a },
    /** From the avatar store: its kind ("outfit") and each style's price (the first is free). */
    val store: String? = null,
    val prices: List<Int> = emptyList(),
)

private fun storePart(name: String, kind: String, items: List<Avatars.StoreItem>, of: (Avatar) -> Int, with: (Avatar, Int) -> Avatar) =
    AvatarPart(name, items.map { it.name }, of, with, store = kind, prices = items.map { it.price })

/** The achievements, in the order they're listed. */
private val ACHIEVEMENTS = com.nerfherder.walkthor.data.Achievements.A.entries.sortedBy { it.group.ordinal }

private val PARTS = listOf(
    AvatarPart("Face", Avatars.SHAPES, { it.shape }, { a, i -> a.copy(shape = i) }),
    AvatarPart("Skin", listOf("Clear", "Freckles"), { if (it.freckles) 1 else 0 }, { a, i -> a.copy(freckles = i == 1) }, Avatars.SKIN, { it.skin }, { a, i -> a.copy(skin = i) }),
    AvatarPart("Hair", Avatars.HAIR, { it.hair }, { a, i -> a.copy(hair = i) }, Avatars.HAIR_COLORS, { it.hairColor }, { a, i -> a.copy(hairColor = i) }),
    AvatarPart("Eyes", Avatars.EYES, { it.eyes }, { a, i -> a.copy(eyes = i) }, Avatars.EYE_COLORS, { it.eyeColor }, { a, i -> a.copy(eyeColor = i) }),
    AvatarPart("Brows", Avatars.BROWS, { it.brows }, { a, i -> a.copy(brows = i) }),
    AvatarPart("Nose", Avatars.NOSES, { it.nose }, { a, i -> a.copy(nose = i) }),
    AvatarPart("Mouth", Avatars.MOUTHS, { it.mouth }, { a, i -> a.copy(mouth = i) }),
    AvatarPart("Beard", Avatars.BEARDS, { it.beard }, { a, i -> a.copy(beard = i) }, Avatars.HAIR_COLORS, { it.hairColor }, { a, i -> a.copy(hairColor = i) }),
    // (Shown in their own order: the ones to wear straight away first, then the ones you earn.)
    AvatarPart("Extras", Avatars.EXTRAS_SHOWN.map { Avatars.EXTRAS[it] }, { Avatars.EXTRAS_SHOWN.indexOf(it.extra).coerceAtLeast(0) }, { a, i -> a.copy(extra = Avatars.EXTRAS_SHOWN[i]) }, Avatars.EXTRA_COLORS, { it.extraColor }, { a, i -> a.copy(extraColor = i) }),
    AvatarPart("Shirt", emptyList(), { 0 }, { a, _ -> a }, Avatars.SHIRTS, { it.shirt }, { a, i -> a.copy(shirt = i) }),
    // The avatar store: bought with coins from achievements, then worn like any other part.
    storePart("Outfit", "outfit", Avatars.OUTFITS, { it.outfit }) { a, i -> a.copy(outfit = i) },
    storePart("Backdrop", "backdrop", Avatars.BACKDROPS, { it.backdrop }) { a, i -> a.copy(backdrop = i) },
    storePart("Buddy", "buddy", Avatars.BUDDIES, { it.buddy }) { a, i -> a.copy(buddy = i) },
    storePart("Effect", "effect", Avatars.EFFECTS, { it.effect }) { a, i -> a.copy(effect = i) },
    AvatarPart("Achievements", emptyList(), { 0 }, { a, _ -> a }),
)

private const val COLUMNS = 4

/** Buttons that go on past the editor as usual. */
private val PASS_KEYS = setOf(
    android.view.KeyEvent.KEYCODE_VOLUME_UP, android.view.KeyEvent.KEYCODE_VOLUME_DOWN, android.view.KeyEvent.KEYCODE_VOLUME_MUTE, android.view.KeyEvent.KEYCODE_POWER,
)

/** The buttons the editor uses (others, like volume, go on as usual). */
private val EDITOR_KEYS = setOf(
    android.view.KeyEvent.KEYCODE_BUTTON_L1, android.view.KeyEvent.KEYCODE_BUTTON_R1, android.view.KeyEvent.KEYCODE_DPAD_LEFT,
    android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
    android.view.KeyEvent.KEYCODE_BUTTON_Y, android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_BACK,
    android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_BUTTON_X,
)

/**
 * Building your avatar (Y on the Games or Apps screen, over the whole screen): you, head to toe, on the left; on the
 * right the parts in one line (L1 / R1, or tap), that part's styles as little faces and its
 * colours. Moving onto a style or colour puts it on straight away. Y: a face at random. B: done.
 * Also opened by tapping your avatar on the Games or Apps header. The store's parts (Outfit,
 * Backdrop, Buddy, Effect) try a thing on before it's yours; A buys it with your coins. The
 * Achievements tab lists them all, with the one you're on large on the top screen.
 */
@Composable
fun AvatarEditor(onDone: () -> Unit, startTab: Int = 2, from: String = "GAMES") {
    val context = LocalContext.current
    val avatar by Avatars.current.collectAsState()
    var tab by remember { mutableIntStateOf(startTab) }
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.AvatarUnlocks.load(context) }
    val earnedNow by com.nerfherder.walkthor.data.AvatarUnlocks.earned.collectAsState()
    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Achievements.load(context); com.nerfherder.walkthor.data.Achievements.refreshProgress(context) }
    val coins by com.nerfherder.walkthor.data.Achievements.coins.collectAsState()
    val owned by com.nerfherder.walkthor.data.Achievements.owned.collectAsState()
    val achieved by com.nerfherder.walkthor.data.Achievements.earned.collectAsState()
    val progress by com.nerfherder.walkthor.data.Achievements.progress.collectAsState()
    /** Trying on something from the store that isn't yours yet (shown large, not kept). */
    var preview by remember { mutableStateOf<Avatar?>(null) }
    /** Faces at random so far (each one: a grin). */
    var grins by remember { mutableIntStateOf(0) }
    /** A held down to buy (so letting go doesn't close). */
    var buying by remember { mutableStateOf(false) }
    // A face at random: with the extras you have, keeping what you've bought from the store on.
    fun surprise() {
        preview = null
        Avatars.save(context, Avatars.random(com.nerfherder.walkthor.data.AvatarUnlocks.wearable()).copy(outfit = avatar.outfit, backdrop = avatar.backdrop, buddy = avatar.buddy, effect = avatar.effect))
    }
    /** Where the controller is: a style (0 until styles.size), then the colours after them. */
    var at by remember { mutableIntStateOf(0) }
    val part = PARTS[tab]
    val onAchievements = part.name == "Achievements"
    fun spots() = if (onAchievements) ACHIEVEMENTS.size else part.styles.size + part.colours.size
    fun onStyle(i: Int) = i < part.styles.size
    // On a new part: on whatever it has now.
    LaunchedEffect(tab) { preview = null; at = if (onAchievements) 0 else if (part.styles.isNotEmpty()) part.styleOf(avatar) else part.colourOf(avatar) }
    // The achievement you're on, large on the top screen.
    LaunchedEffect(tab, at) { com.nerfherder.walkthor.data.Achievements.focus.value = if (onAchievements) ACHIEVEMENTS.getOrNull(at) else null }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.nerfherder.walkthor.data.Achievements.focus.value = null } }
    /** In the store, on something that isn't yours yet. */
    fun unowned(i: Int) = part.store != null && onStyle(i) && !com.nerfherder.walkthor.data.Achievements.isOwned(part.store, i)
    fun buy() {
        val kind = part.store ?: return
        if (com.nerfherder.walkthor.data.Achievements.buy(context, kind, at, part.prices[at])) {
            Avatars.save(context, part.withStyle(avatar, at))
            preview = null
            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.ACHIEVE)
            grins++
        } else com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.EDGE)
    }
    fun put(i: Int) {
        val p = PARTS[tab]
        if (p.name == "Achievements") return
        // Not yours yet: tried on (large), not kept.
        if (p.store != null && i < p.styles.size && !com.nerfherder.walkthor.data.Achievements.isOwned(p.store, i)) { preview = p.withStyle(avatar, i); return }
        preview = null
        // An extra still to earn: it can't be worn yet (its tile says how to earn it).
        if (p.name == "Extras" && i < p.styles.size && com.nerfherder.walkthor.data.AvatarUnlocks.isLocked(Avatars.EXTRAS_SHOWN[i])) return
        val a = if (i < p.styles.size) p.withStyle(avatar, i) else p.withColour(avatar, i - p.styles.size)
        if (a != avatar) Avatars.save(context, a)
    }
    fun move(to: Int) {
        val n = spots()
        if (n == 0) return
        val i = to.coerceIn(0, n - 1)
        if (i != at) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.MOVE)
        at = i
        put(i)
    }
    fun switchTab(d: Int) {
        tab = (tab + d).mod(PARTS.size)
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.MOVE)
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Its presses: from its own window, or handed over by WalkThor's (see KeyGrab).
    val onKey: (android.view.KeyEvent) -> Boolean = keys@{ k ->
                    val isA = k.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A
                    // A in the store, on something not yet yours: it buys it (and doesn't close).
                    if (isA && (buying || (k.action == android.view.KeyEvent.ACTION_DOWN && unowned(at)))) {
                        if (k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount == 0) { buying = true; buy() }
                        if (k.action == android.view.KeyEvent.ACTION_UP) buying = false
                        return@keys true
                    }
                    val closing = k.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B || k.keyCode == android.view.KeyEvent.KEYCODE_BACK || isA
                    // B (or A): done once it's let go, so the letting go doesn't reach the screen behind.
                    if (k.action == android.view.KeyEvent.ACTION_UP && closing) { onDone(); return@keys true }
                    if (k.action != android.view.KeyEvent.ACTION_DOWN) return@keys k.keyCode !in PASS_KEYS
                    val styles = part.styles.size
                    when (k.keyCode) {
                        android.view.KeyEvent.KEYCODE_BUTTON_L1 -> switchTab(-1)
                        android.view.KeyEvent.KEYCODE_BUTTON_R1 -> switchTab(1)
                        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (!onAchievements) move(at - 1)
                        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> if (!onAchievements) move(at + 1)
                        android.view.KeyEvent.KEYCODE_DPAD_UP -> when {
                            onAchievements -> move(at - 1)
                            !onStyle(at) && styles > 0 -> move(minOf(styles - 1, ((styles - 1) / COLUMNS) * COLUMNS + minOf(at - styles, COLUMNS - 1)))
                            onStyle(at) && at >= COLUMNS -> move(at - COLUMNS)
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> when {
                            onAchievements -> move(at + 1)
                            onStyle(at) && at + COLUMNS < styles -> move(at + COLUMNS)
                            onStyle(at) && part.colours.isNotEmpty() -> move(styles + minOf(at % COLUMNS, part.colours.size - 1))
                        }
                        android.view.KeyEvent.KEYCODE_BUTTON_Y -> if (k.repeatCount == 0) {
                            grins++
                            surprise()
                            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                        }
                        android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_BACK, android.view.KeyEvent.KEYCODE_BUTTON_A -> Unit
                        // (Volume and power go on as usual; every other button stays here.)
                        android.view.KeyEvent.KEYCODE_VOLUME_UP, android.view.KeyEvent.KEYCODE_VOLUME_DOWN, android.view.KeyEvent.KEYCODE_VOLUME_MUTE, android.view.KeyEvent.KEYCODE_POWER -> return@keys false
                        else -> Unit
                    }
                    true
    }
    val latestKey by androidx.compose.runtime.rememberUpdatedState(onKey)
    androidx.compose.runtime.DisposableEffect(Unit) {
        val grab: (android.view.KeyEvent) -> Boolean = { latestKey(it) }
        KeyGrab.handler = grab
        onDispose { if (KeyGrab.handler === grab) KeyGrab.handler = null }
    }

    // The whole screen (over the header too), taking every touch so nothing reaches what's behind.
    run {
        androidx.activity.compose.BackHandler { onDone() }
        Box(
            Modifier.fillMaxSize().background(Color(0xFF08080A))
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                .focusRequester(focus)
                .onPreviewKeyEvent { e -> onKey(e.nativeKeyEvent) }
                .focusable(),
        ) {
            val accent = frontAccent()
            FineTexture(top = false, TextureInk, strength = TEXTURE)
            // Stacked: the title, then you and the parts (taking whatever room is left), then the
            // buttons. Nothing is placed by fixed offsets, so a larger text or display size can't
            // push anything off the edges; everything in the middle is sized to the room it has.
            val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
            Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 20.dp, top = 14.dp, bottom = 10.dp)) {
                Text("$from › YOUR AVATAR", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(thinBold("Your avatar"), color = Color.White, fontFamily = DisplayFont, fontSize = 26.sp, letterSpacing = (-0.6).sp, maxLines = 1, modifier = Modifier.weight(1f))
                    // Your coins (from achievements), for the store.
                    CoinCount(coins, 17.sp)
                }
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                    val left = (maxWidth * 0.3f).coerceIn(104.dp, 190.dp)
                    val gap = (maxWidth * 0.03f).coerceIn(10.dp, 20.dp)
                    val right = maxWidth - left - gap
                    val cell = ((right - 24.dp) / COLUMNS).coerceIn(48.dp, 78.dp)
                    val rows = ((part.styles.size + COLUMNS - 1) / COLUMNS).coerceAtLeast(1)
                    val captions = if (part.name == "Extras" || part.store != null) 2 else 1
                    // You, whole: as tall as the room allows (and no wider than the column).
                    val bigFace = minOf((left - 8.dp) * 2, maxHeight - (30f * fs + 20f).dp).coerceAtLeast(120.dp)
                    Row(Modifier.fillMaxSize()) {
                        // You, large.
                        Column(Modifier.width(left).padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            // Turning slowly on its stand; a hop with each change, a grin with a face at random.
                            LiveAvatar(preview ?: avatar, bigFace, battery = false, sway = true, hopOnChange = true, grin = grins, body = true)
                            // Trying it on: what it costs.
                            val trying = preview
                            if (trying != null && part.store != null && onStyle(at)) {
                                Text("Trying it on", color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                                CoinCount(part.prices[at], 13.sp, Modifier.padding(top = 2.dp), color = if (coins >= part.prices[at]) CoinGold else CoinGold.copy(alpha = 0.45f))
                            }
                        }
                        Spacer(Modifier.width(gap))
                        // The parts line, the label and the colours take what they need; the style tiles
                        // are sized to exactly the room that leaves (measured, not guessed).
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            // The parts in one line, as Games and Apps are: L1 and R1 at the ends.
                            val tabs = rememberLazyListState()
                            LaunchedEffect(tab) { tabs.animateScrollToItem((tab - 1).coerceAtLeast(0)) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KeyGlyph("L1") { switchTab(-1) }
                                LazyRow(state = tabs, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    itemsIndexed(PARTS) { i, p ->
                                        Text(
                                            p.name, maxLines = 1,
                                            color = if (i == tab) Color.White else Color.White.copy(alpha = 0.4f),
                                            fontSize = 14.sp, fontWeight = if (i == tab) FontWeight.SemiBold else FontWeight.Light,
                                            modifier = Modifier.clickable { tab = i },
                                        )
                                    }
                                }
                                KeyGlyph("R1") { switchTab(1) }
                            }
                            if (onAchievements) AchievementList(at, achieved, progress, accent, Modifier.weight(1f).fillMaxWidth()) { i -> at = i }
                            if (part.styles.isNotEmpty()) {
                                Text(
                                    if (part.name == "Extras") "STYLE · ${earnedNow.size} OF ${com.nerfherder.walkthor.data.AvatarUnlocks.Unlock.entries.size} EARNED"
                                    else if (part.store != null) "STORE · YOURS: ${part.styles.indices.count { com.nerfherder.walkthor.data.Achievements.isOwned(part.store, it) } - 1} OF ${part.styles.size - 1}" else "STYLE",
                                    color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 5.dp),
                                )
                                // The tiles' faces get the height that's left once their text is measured (a sample
                                // tile's name, and an extra's "how to earn it", at this text size), so nothing's cut.
                                val gridScroll = androidx.compose.foundation.rememberScrollState()
                                var gridRowPx by remember { mutableIntStateOf(0) }
                                var gridOver by remember { mutableStateOf(false) }
                                LaunchedEffect(at, tab, gridOver) { if (gridOver && onStyle(at)) gridScroll.animateScrollTo(gridRowPx * (at / COLUMNS)) }
                                val styleGrid: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { tileFace ->
                                Column {
                                part.styles.chunked(COLUMNS).forEachIndexed { line, names ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                                        names.forEachIndexed { j, name ->
                                            val i = line * COLUMNS + j
                                            val chosen = part.styleOf(avatar) == i
                                            val here = at == i
                                            // (An extra: which one, by its number.)
                                            val id = if (part.name == "Extras") Avatars.EXTRAS_SHOWN[i] else i
                                            val locked = part.name == "Extras" && id in com.nerfherder.walkthor.data.Avatars.EARNED_EXTRAS &&
                                                com.nerfherder.walkthor.data.AvatarUnlocks.unlockFor(id)?.key !in earnedNow
                                            Column(
                                                Modifier.width(cell).clickable { at = i; put(i) }
                                                    .background(if (here) Color.White.copy(alpha = 0.08f) else Color.Transparent, RoundedCornerShape(12.dp))
                                                    .border(if (chosen) 2.dp else 0.dp, if (chosen) accent else Color.Transparent, RoundedCornerShape(12.dp))
                                                    .padding(vertical = 4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    // Still to earn: dark, with a lock.
                                                    AvatarFace(
                                                        part.withStyle(avatar, i), tileFace,
                                                        if (locked) Modifier.graphicsLayer { alpha = 0.3f } else Modifier,
                                                    )
                                                    if (locked) Padlock(Modifier.size(tileFace * 0.32f))
                                                }
                                                Text(
                                                    name, color = Color.White.copy(alpha = if (chosen) 0.9f else if (locked) 0.4f else 0.5f), fontSize = 9.sp, maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp),
                                                )
                                                // From the store: its price, or that it's yours.
                                                if (part.store != null) {
                                                    val mine = i == 0 || "${part.store}:$i" in owned
                                                    if (mine) Text(if (i == 0) "" else "Yours", color = accent, fontSize = 7.sp, maxLines = 1)
                                                    else CoinCount(part.prices[i], 7.sp, color = if (coins >= part.prices[i]) CoinGold else CoinGold.copy(alpha = 0.45f))
                                                }
                                                // How to earn it, or that you have.
                                                com.nerfherder.walkthor.data.AvatarUnlocks.unlockFor(id)?.takeIf { part.name == "Extras" }?.let { u ->
                                                    Text(
                                                        if (locked) u.how else "Earned", color = if (locked) Color.White.copy(alpha = 0.4f) else accent,
                                                        fontSize = 7.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                }
                                }
                                androidx.compose.ui.layout.SubcomposeLayout(Modifier.weight(1f).fillMaxWidth()) { c ->
                                    val probe = subcompose("probe") {
                                        Column(Modifier.padding(vertical = 4.dp)) {
                                            Text("Probe", fontSize = 9.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                                            if (captions > 1) Text("Probe", fontSize = 7.sp, maxLines = 1)
                                        }
                                    }.first().measure(androidx.compose.ui.unit.Constraints())
                                    val perRow = probe.height + 6.dp.roundToPx() // (and the gap under each line)
                                    val byHeight = (c.maxHeight - perRow * rows) / rows
                                    // (Never smaller than a face you can make out: past that, it scrolls instead.)
                                    val face = minOf((cell * 0.72f).roundToPx(), byHeight).coerceAtLeast(minOf(36.dp.roundToPx(), (cell * 0.72f).roundToPx()))
                                    val grid = subcompose("grid") { styleGrid(face.toDp()) }.first().measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                                    // Still too tall (very large text on a short screen): it scrolls, keeping the line you're on in view.
                                    gridRowPx = grid.height / rows
                                    gridOver = grid.height > c.maxHeight
                                    val shown = if (gridOver) subcompose("scroll") {
                                        Box(Modifier.verticalScroll(gridScroll)) { styleGrid(face.toDp()) }
                                    }.first().measure(c.copy(minHeight = 0)) else grid
                                    // (Filling its room, the tiles at the top of it.)
                                    layout(c.maxWidth, c.maxHeight) { shown.place(0, 0) }
                                }
                            }
                            if (part.colours.isNotEmpty()) {
                                Text("COLOUR", color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                                // In a line that scrolls when there are more than fit, keeping the one you're on in view.
                                val swatches = rememberLazyListState()
                                LaunchedEffect(at, tab) { if (!onStyle(at)) swatches.animateScrollToItem((at - part.styles.size - 3).coerceAtLeast(0)) }
                                LazyRow(state = swatches, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    itemsIndexed(part.colours) { j, c ->
                                        val i = part.styles.size + j
                                        val chosen = part.colourOf(avatar) == j
                                        Box(
                                            Modifier.size(28.dp)
                                                .border(if (chosen || at == i) 2.dp else 0.dp, if (at == i) Color.White else if (chosen) Color.White.copy(alpha = 0.5f) else Color.Transparent, CircleShape)
                                                .padding(4.dp).background(Color(c), CircleShape).clickable { at = i; put(i) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // The buttons, as glyphs (as on the top screen), along the bottom.
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KeyGlyph("L1") { switchTab(-1) }; Spacer(Modifier.width(4.dp)); KeyGlyph("R1") { switchTab(1) }
                        Text("Part", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                    }
                    if (unowned(at)) Box(Modifier.clickable { buy() }) { Hint("A", if (coins >= part.prices[at]) "Buy" else "Need more coins") }
                    Box(Modifier.clickable { grins++; surprise() }) { Hint("Y", "Surprise me") }
                    Box(Modifier.clickable { onDone() }) { Hint("B", "Done") }
                }
            }
        }
    }
}

/** A bordered L1 / R1 glyph, as on the Games and Apps header (it shows the press too). */
@Composable
private fun KeyGlyph(label: String, onClick: () -> Unit) {
    Box(Modifier.clickable(onClick = onClick)) { PressGlyph(label, fontSize = 9.sp, dim = 0.7f) }
}

/** The editor, when it's been opened from the Games or Apps screen (Y, or tapping your avatar). */
@Composable
fun AvatarEditorHost(from: String = "GAMES") {
    val editing by Avatars.editing.collectAsState()
    // Fading in and out over the whole screen.
    androidx.compose.animation.AnimatedVisibility(
        editing, modifier = Modifier.fillMaxSize(),
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)),
    ) { AvatarEditor(onDone = { Avatars.editing.value = false }, from = from) }
}

/** A small padlock (on an extra still to earn). */
@Composable
private fun Padlock(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        val body = androidx.compose.ui.geometry.Rect(w * 0.12f, h * 0.45f, w * 0.88f, h * 0.98f)
        drawArc(Color.White.copy(alpha = 0.85f), 180f, 180f, false, androidx.compose.ui.geometry.Offset(w * 0.26f, h * 0.06f), androidx.compose.ui.geometry.Size(w * 0.48f, h * 0.7f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.11f))
        drawLine(Color.White.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(w * 0.26f, h * 0.41f), androidx.compose.ui.geometry.Offset(w * 0.26f, h * 0.5f), w * 0.11f)
        drawLine(Color.White.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(w * 0.74f, h * 0.41f), androidx.compose.ui.geometry.Offset(w * 0.74f, h * 0.5f), w * 0.11f)
        drawRoundRect(Color.White.copy(alpha = 0.9f), body.topLeft, body.size, androidx.compose.ui.geometry.CornerRadius(w * 0.12f))
        drawCircle(Color(0xFF08080A), w * 0.07f, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.7f))
    }
}

/**
 * Every achievement, in its groups: its picture, name, how to earn it (and how far along you
 * are), and its coins, with the date for the ones you have. [at]: the one you're on.
 */
@Composable
private fun AchievementList(
    at: Int, earned: Map<String, Long>, progress: Map<String, Int>, accent: Color, modifier: Modifier, onPick: (Int) -> Unit,
) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // (Rows and group headings together: where each achievement's row is.)
    val rows = remember {
        buildList {
            var g: com.nerfherder.walkthor.data.Achievements.Group? = null
            ACHIEVEMENTS.forEachIndexed { i, a -> if (a.group != g) { g = a.group; add(-1 - a.group.ordinal) }; add(i) }
        }
    }
    LaunchedEffect(at) { list.animateScrollToItem((rows.indexOf(at) - 2).coerceAtLeast(0)) }
    val date = remember { java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()) }
    Column(modifier) {
        Text(
            "ACHIEVEMENTS · ${earned.size} OF ${ACHIEVEMENTS.size} EARNED", color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1,
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
        )
        androidx.compose.foundation.lazy.LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(rows.size) { k ->
                val r = rows[k]
                if (r < 0) {
                    Text(
                        com.nerfherder.walkthor.data.Achievements.Group.entries[-1 - r].title, color = Color.White.copy(alpha = 0.4f), fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                } else {
                    val a = ACHIEVEMENTS[r]
                    val got = earned[a.key]
                    val n = progress[a.key] ?: 0
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(r) }
                            .background(if (r == at) Color.White.copy(alpha = 0.07f) else Color.Transparent, RoundedCornerShape(10.dp))
                            .border(if (r == at) 1.5.dp else 0.dp, if (r == at) accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AchievementIcon(a, 30.dp, earned = got != null)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(a.title, color = Color.White.copy(alpha = if (got != null) 1f else 0.75f), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            val line = progressLine(a, n)?.takeIf { got == null }
                            Text(a.how + (line?.let { " · $it" } ?: ""), color = Color.White.copy(alpha = 0.45f), fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (line != null) Box(Modifier.padding(top = 3.dp).width(90.dp).height(3.dp).background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(2.dp))) {
                                Box(Modifier.fillMaxWidth((n.toFloat() / a.goal).coerceIn(0f, 1f)).fillMaxHeight().background(accent, RoundedCornerShape(2.dp)))
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
                            CoinCount(a.coins, 11.sp, color = if (got != null) CoinGold else CoinGold.copy(alpha = 0.5f))
                            if (got != null) Text("✓ " + date.format(java.util.Date(got)), color = accent, fontSize = 8.sp, lineHeight = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
