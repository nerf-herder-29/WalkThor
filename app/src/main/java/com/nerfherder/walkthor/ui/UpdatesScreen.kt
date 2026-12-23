package com.nerfherder.walkthor.ui

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.nerfherder.walkthor.data.Updates
import com.nerfherder.walkthor.data.Updates.State

/** Your stick lights' colour, the same accent as everywhere else (white while they're off). */
@Composable
private fun accentColor(): Color = frontAccent()

/**
 * Updates for WalkThor and your emulators, as cards. [header] adds the title, when it was last
 * checked and Check now (the drawer's page has no header of its own to put them in).
 */
@Composable
fun UpdatesScreen(header: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Updates.loadAndMaybeCheck(context) }
    val entries by Updates.entries.collectAsState()
    val checking by Updates.checking.collectAsState()
    val offline by Updates.offline.collectAsState()
    val checkedAt by Updates.checkedAt.collectAsState()
    val progress by Updates.progress.collectAsState()
    var details by remember { mutableStateOf<Updates.Entry?>(null) }
    var settingPage by remember { mutableStateOf<Updates.Entry?>(null) }
    val accent = accentColor()

    Box(modifier.fillMaxSize().onFocusChanged { if (!header) MainTabs.rowFocused = it.hasFocus }) {
    Column(Modifier.fillMaxSize()) {
        val when_ = when {
            checking -> "Checking…"
            checkedAt == 0L -> "Not checked yet"
            else -> "Checked " + ago(checkedAt)
        }
        val waiting = Updates.waiting(entries)
        if (header) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(("$when_ · " + if (waiting == 0) "all up to date" else "$waiting update" + (if (waiting == 1) "" else "s")).uppercase(), color = if (waiting > 0) accent else Color.White.copy(alpha = 0.4f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Text("Updates", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.4).sp)
                }
                PillButton(if (checking) "Checking…" else "Check now") { if (!checking) Updates.check(context) }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(("$when_ · " + if (waiting == 0) "all up to date" else "$waiting update" + (if (waiting == 1) "" else "s")).uppercase(), color = if (waiting > 0) accent else Color.White.copy(alpha = 0.4f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, modifier = Modifier.weight(1f))
                // On the Updates tab, the first D-pad press lands here.
                val first = remember { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.DisposableEffect(Unit) {
                    MainTabs.focusFirst = { runCatching { first.requestFocus() }.isSuccess }
                    onDispose { MainTabs.focusFirst = null; MainTabs.rowFocused = false }
                }
                PillButton(if (checking) "Checking…" else "Check now", modifier = Modifier.focusRequester(first)) { if (!checking) Updates.check(context) }
            }
        }
        if (offline) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Offline" + (if (checkedAt > 0) " · showing what was found ${ago(checkedAt)}" else "") + ". Checks again when you're back online.",
                    color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp, fontWeight = FontWeight.Light,
                )
            }
        }
        // One to a line, as plain rows (no boxes), as in Settings.
        LazyVerticalGrid(
            columns = GridCells.Fixed(1),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(entries, key = { it.pkg }) { e ->
                UpdateCard(e, progress[e.pkg], offline, accent, onOpen = { details = e }, onSetPage = { settingPage = e })
            }
        }
    }

    // Panels drawn over the cards, not separate windows: the drawer has no app window for a
    // dialog to open from, and a panel gets the whole page for the release notes.
    if (!LocalInDrawer.current && (details != null || settingPage != null)) {
        androidx.activity.compose.BackHandler { if (settingPage != null) settingPage = null else details = null }
    }
    details?.let { e -> DetailsPanel(e, offline, accent, onClose = { details = null }, onChangePage = { details = null; settingPage = e }) }
    settingPage?.let { e -> PagePanel(e, onClose = { settingPage = null }) }
    }
}

/** A dimmed backdrop over the page; tapping it closes [onClose]. */
@Composable
private fun Scrim(onClose: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    // A tap on the backdrop closes; the controller can't land on it (only on the panel's buttons).
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) {
        // The controller stays inside the panel while it's open, starting on its first button.
        val first = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(50); runCatching { first.requestFocus() } }
        CompositionLocalProvider(LocalPanelFirst provides first) {
            Box(
                @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
                Modifier.focusProperties { exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }.focusGroup(),
                content = content,
            )
        }
    }
}

/** Taps inside a panel stay there (rather than closing it). */
@Composable
private fun Modifier.keepTaps(): Modifier {
    return this.pointerInput(Unit) { detectTapGestures { } }
}

/** The panel's first button, for the controller to start on. */
private val LocalPanelFirst = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.focus.FocusRequester?> { null }

/** One emulator's newest release: what's new, its page, and Update. */
@Composable
private fun DetailsPanel(e: Updates.Entry, offline: Boolean, accent: Color, onClose: () -> Unit, onChangePage: () -> Unit) {
    val context = LocalContext.current
    Scrim(onClose) {
        Column(
            Modifier
                .padding(14.dp)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(RoundedCornerShape(20.dp))
                .background(BookColors.Surface)
                .border(1.dp, BookColors.Hairline, RoundedCornerShape(20.dp))
                .keepTaps()
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(e.pkg)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.name + (e.latest?.let { " $it" } ?: ""), color = BookColors.Text, fontSize = 20.sp, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            e.installed?.let { "You have $it" },
                            e.published.takeIf { it > 0 }?.let { "released " + ago(it) },
                            e.apkSize.takeIf { it > 0 }?.let { "%.0f MB".format(it / 1_048_576.0) },
                        ).joinToString(" · "),
                        color = BookColors.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                CardButton("Close", BookColors.Text, modifier = LocalPanelFirst.current?.let { Modifier.focusRequester(it) } ?: Modifier) { onClose() }
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(BookColors.Hairline))
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
                Text("WHAT'S NEW", color = accent, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (e.notes.isNullOrBlank()) "This release doesn't say what changed. Its release page may have more." else plainNotes(e.notes),
                    color = BookColors.Text, fontSize = 14.sp, lineHeight = 21.sp,
                )
            }
            // Update first and on the right; the page buttons to its left, or on a line of their own
            // above it when there isn't room for all three (none is ever squeezed or cut off).
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (e.page != null) CardButton("Release page", BookColors.Text) { openPage(context, e.page) }
                if (e.pkg != context.packageName) CardButton("Change page", BookColors.Text) { onChangePage() }
                if (e.state == State.PLAY_STORE) CardButton("Update in Play Store", accent, modifier = Modifier.padding(start = 16.dp)) { onClose(); openPlay(context, e.pkg) }
                if (e.state == State.UPDATE) CardButton(if (offline) "Update (offline)" else "Update", accent, enabled = !offline, modifier = Modifier.padding(start = 16.dp)) { onClose(); Updates.update(context, e) }
            }
        }
    }
}

/** Where an emulator publishes its releases. */
@Composable
private fun PagePanel(e: Updates.Entry, onClose: () -> Unit) {
    val context = LocalContext.current
    var text by remember(e.pkg) { mutableStateOf(e.page ?: "") }
    val valid = text.isBlank() || Updates.normalisePage(text) != null
    Scrim(onClose) {
        Column(
            Modifier
                .padding(14.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(BookColors.Surface)
                .border(1.dp, BookColors.Hairline, RoundedCornerShape(20.dp))
                .keepTaps()
                // Scrolls when the keyboard leaves it little room, so the box stays in reach.
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(18.dp),
        ) {
            Text("${e.name}'s release page", color = BookColors.Text, fontSize = 20.sp, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Paste the link to where ${e.name} publishes its releases: a GitHub page (github.com/owner/project), or a Forgejo or Gitea site's. WalkThor checks its newest release there. (Dolphin's site, dolphin-emu.org, works too.)",
                color = BookColors.TextMuted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("github.com/owner/project") }, modifier = Modifier.fillMaxWidth())
            if (!valid) Text("That doesn't look like a project link (it needs the owner and the project)", color = Color(0xFFE8B25A), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.weight(1f))
                CardButton("Cancel", BookColors.TextMuted, modifier = LocalPanelFirst.current?.let { Modifier.focusRequester(it) } ?: Modifier) { onClose() }
                CardButton(if (text.isBlank()) "Clear" else "Save", BookColors.Text, enabled = valid) { Updates.setPage(context, e.pkg, text); onClose() }
            }
        }
    }
}

/**
 * A tab on the drawer's edge saying what a swipe brings up ([toLeft]: it sits on the left edge,
 * for going back). Tapping it does the same as the swipe. [count] shows as a badge.
 */
@Composable
fun SwipeTab(label: String, toLeft: Boolean, count: Int = 0, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val accent = accentColor()
    val shape = if (toLeft) RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp) else RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
    Column(
        modifier
            .clip(shape)
            .background(BookColors.SurfaceHigh)
            .border(1.dp, BookColors.Hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (toLeft) "‹" else "›", color = BookColors.TextMuted, fontSize = 15.sp, lineHeight = 15.sp)
        Spacer(Modifier.height(4.dp))
        // The label reads downwards along the edge.
        Text(
            label.uppercase(), color = BookColors.TextMuted, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            modifier = Modifier.verticalText(),
        )
        if (count > 0) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.size(16.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                Text("$count", color = Color.Black, fontSize = 9.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Turns text a quarter turn so it reads top to bottom, taking the room it needs that way. */
private fun Modifier.verticalText(): Modifier = this
    .layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity, minHeight = 0, maxHeight = constraints.maxWidth.coerceAtLeast(1)))
        layout(p.height, p.width) { p.place(-(p.width - p.height) / 2, (p.width - p.height) / 2) }
    }
    .rotate(90f)

@Composable
private fun UpdateCard(e: Updates.Entry, progress: Float?, offline: Boolean, accent: Color, onOpen: () -> Unit, onSetPage: () -> Unit) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color.White.copy(alpha = 0.07f) else Color.Transparent)
            .onFocusChanged { focused = it.hasFocus }
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(e.pkg)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, color = Color.White, fontSize = 16.sp, fontWeight = if (focused) FontWeight.Normal else FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when (e.state) {
                        State.UPDATE, State.NO_APK, State.WRONG_SIGNER, State.PLAY_STORE -> "${e.installed ?: "?"} → ${e.latest}"
                        else -> e.installed ?: ""
                    },
                    color = Color.White.copy(alpha = 0.42f), fontSize = 11.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            val warn = Color(0xFFE8B25A)
            when {
                progress != null -> Text(if (progress >= 1f) "Installing…" else "${(progress * 100).toInt()}%", color = accent, fontSize = 12.sp)
                e.state == State.UPDATE -> CardButton(if (offline) "Update (offline)" else "Update", accent, enabled = !offline) { Updates.update(context, e) }
                e.state == State.UP_TO_DATE -> Text("Up to date", color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp, fontWeight = FontWeight.Light)
                e.state == State.PLAY_STORE -> CardButton("Play Store", accent) { openPlay(context, e.pkg) }
                e.state == State.CHECKING -> Text(if (offline) "Not checked (offline)" else "Checking…", color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp, fontWeight = FontWeight.Light)
                e.state == State.NO_PAGE -> CardButton("Set page", Color.White) { onSetPage() }
                e.state == State.PAGE_NOT_FOUND -> CardButton("Change page", warn) { onSetPage() }
                else -> Unit
            }
        }
        // The progress bar, and what's wrong (if anything), under it.
        if (progress != null) Box(Modifier.padding(top = 10.dp, start = 50.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(3.dp).background(accent))
        }
        val problem = when (e.state) {
            State.PAGE_NOT_FOUND -> "Release page not found"
            State.NO_APK -> "No app file in this release: see its page"
            State.WRONG_SIGNER -> "Signed by a different developer: can't update over yours"
            State.FAILED -> "Couldn't check: " + (e.problem ?: "try again later")
            else -> null
        }
        if (problem != null && progress == null) Text(problem, color = Color(0xFFE8B25A), fontSize = 11.sp, fontWeight = FontWeight.Light, maxLines = 2, modifier = Modifier.padding(start = 50.dp, top = 6.dp))
    }
    Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
}

@Composable
private fun CardButton(text: String, color: Color, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        color = if (enabled) color else Color.White.copy(alpha = 0.4f),
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        // One line, always: a button's words never break onto a second line.
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, (if (enabled) color else Color.White).copy(alpha = 0.5f), RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun AppIconImage(pkg: String) {
    val context = LocalContext.current
    val icon: ImageBitmap? = remember(pkg) {
        runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
    if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
    else Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.06f)))
}

private fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 48 * 60 -> "${m / 60} h ago"
        else -> "${m / (60 * 24)} days ago"
    }
}

/** Release notes as plain text: the markdown marks taken out, lists as bullets. */
private fun plainNotes(md: String): String = md.lines().joinToString("\n") { line ->
    line.trimEnd()
        .replace(Regex("^#{1,6}\\s*"), "")
        .replace(Regex("^\\s*[-*+]\\s+"), "• ")
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
}.replace(Regex("\n{3,}"), "\n\n").trim().take(4000)

private fun openPage(context: android.content.Context, page: String) {
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(Updates.releasesUrl(page))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** [pkg]'s page in the Play Store app (or on the Play website, without it). */
private fun openPlay(context: android.content.Context, pkg: String) {
    val flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg")).setPackage("com.android.vending").addFlags(flags))
    }.recoverCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(flags))
    }
}

/** The Updates tab is open with no game running: the top screen sums up your emulators' updates. */
object UpdatesTop {
    val active = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** The top screen while the Updates tab is open: what's waiting, then every emulator at a glance. */
@Composable
fun UpdatesExplainer() = GameAccent { UpdatesTopBody() }

@Composable
private fun UpdatesTopBody() {
    val quiet = quietLook()
    val entries by Updates.entries.collectAsState()
    val checking by Updates.checking.collectAsState()
    val checkedAt by Updates.checkedAt.collectAsState()
    val offline by Updates.offline.collectAsState()
    val waiting = Updates.waiting(entries)
    val accent = accentColor()
    // Split, as in Settings: a soft glow in your accent on the left, the list on the right.
    Box(Modifier.fillMaxSize().background(if (quiet) Color.Black else Color(0xFF08080A))) {
        if (quiet) SettingsTopArt()
        else Box(
            Modifier.fillMaxSize().drawBehind {
                // (Not before it has a size: a gradient can't have no radius.)
                if (size.width < 2f) return@drawBehind
                val c = androidx.compose.ui.geometry.Offset(size.width * 0.22f, size.height * 0.55f)
                drawRect(
                    androidx.compose.ui.graphics.Brush.radialGradient(
                        0f to accent.copy(alpha = 0.22f), 1f to Color.Transparent, center = c, radius = size.width * 0.42f,
                    ),
                )
            },
        )
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f), contentAlignment = Alignment.Center) {
            UpdatesIcon(Color.White.copy(alpha = if (quiet) 0.32f else 0.08f), Modifier.size(150.dp))
        }
        Column(
            Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.46f)
                .padding(end = 55.dp, top = 96.dp, bottom = 46.dp),
        ) {
            Text(
                ("Updates · " + when {
                    checking -> "Checking…"
                    offline -> "Offline"
                    checkedAt == 0L -> "Not checked yet"
                    else -> "Checked " + ago(checkedAt)
                }).let { if (quiet) it.substringAfter(" · ") else it.uppercase() },
                color = accent, fontSize = if (quiet) 15.sp else 11.sp, fontWeight = if (quiet) FontWeight.SemiBold else FontWeight.Bold, letterSpacing = if (quiet) 0.sp else 2.2.sp, maxLines = 1,
            )
            Text(
                when {
                    entries.isEmpty() -> "Nothing to check yet"
                    waiting == 0 -> "All up to date"
                    waiting == 1 -> "1 update waiting"
                    else -> "$waiting updates waiting"
                },
                color = Color.White, fontSize = 42.sp, lineHeight = 44.sp, fontWeight = if (quiet) FontWeight.ExtraBold else FontWeight.ExtraLight, letterSpacing = (-0.5).sp,
                modifier = Modifier.padding(top = 10.dp),
            )
            // Waiting ones first, then the rest: as many as fit.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 18.dp).clipToBounds()) {
                val fit = (maxHeight / 30.dp).toInt().coerceIn(1, 10)
                Column {
                    entries.sortedBy { if (it.state == State.UPDATE) 0 else 1 }.take(fit).forEach { e ->
                        Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (e.state == State.UPDATE) accent else Color.White.copy(alpha = 0.15f)))
                            Spacer(Modifier.width(12.dp))
                            Text(e.name, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            val v = when (e.state) {
                                State.UPDATE -> listOfNotNull(e.installed, e.latest).joinToString(" → ")
                                else -> e.installed ?: ""
                            }
                            if (v.isNotEmpty()) Text("   $v", color = Color.White.copy(alpha = 0.4f), fontSize = 13.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (!quiet) Text("Tap one on the bottom screen for its release notes and to install it.", color = Color.White.copy(alpha = 0.4f), fontSize = 13.sp, fontWeight = FontWeight.Light)
        }
        if (quiet) TopHintLine(listOf(HintKey("B", "Back"), HintKey("A", "Release notes")))
    }
}
