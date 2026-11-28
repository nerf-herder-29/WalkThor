package com.nerfherder.walkthor.ui

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.nerfherder.walkthor.AppState
import com.nerfherder.walkthor.DisplayHelper
import com.nerfherder.walkthor.Revive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** An installed app that can be opened from the home screen. */
data class InstalledApp(val packageName: String, val label: String, val icon: ImageBitmap?)

/**
 * The apps you can open from the Apps tab, and the ones you've pinned. The list is read on demand
 * (when the tab opens) and kept for the session; nothing about your apps leaves the device.
 */
object AppCatalog {
    val apps = MutableStateFlow<List<InstalledApp>?>(null)
    val pinned = MutableStateFlow<List<String>>(emptyList())
    private var pinsLoaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("apps", Context.MODE_PRIVATE)

    fun loadPins(context: Context) {
        if (pinsLoaded) return
        pinsLoaded = true
        pinned.value = prefs(context).getString("pinned", null)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
    }

    fun setPinned(context: Context, pkg: String, on: Boolean) {
        val now = pinned.value.filter { it != pkg } + (if (on) listOf(pkg) else emptyList())
        pinned.value = now
        prefs(context).edit().putString("pinned", now.joinToString(",")).apply()
    }

    /** Reads the installed apps (everything with a home-screen icon, except WalkThor). */
    /** Just your pinned apps' icons, for the dock while a game plays (not every app's at once). */
    val pinnedOnly = MutableStateFlow<Map<String, InstalledApp>>(emptyMap())

    suspend fun loadPinnedOnly(context: Context) {
        val wanted = pinned.value.filter { it !in pinnedOnly.value }
        if (wanted.isEmpty()) return
        val loaded = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val size = (56 * context.resources.displayMetrics.density).toInt()
            wanted.mapNotNull { pkg ->
                runCatching {
                    val launch = pm.getLaunchIntentForPackage(pkg) ?: return@runCatching null
                    @Suppress("DEPRECATION")
                    val ri = pm.resolveActivity(launch, 0) ?: return@runCatching null
                    InstalledApp(pkg, ri.loadLabel(pm).toString(), runCatching { ri.loadIcon(pm).toBitmap(size, size).asImageBitmap() }.getOrNull())
                }.getOrNull()
            }
        }
        pinnedOnly.value = pinnedOnly.value + loaded.associateBy { it.packageName }
    }

    suspend fun refresh(context: Context) {
        val list = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val size = (56 * context.resources.displayMetrics.density).toInt()
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, 0)
                .filter { it.activityInfo.packageName != context.packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { ri ->
                    InstalledApp(
                        packageName = ri.activityInfo.packageName,
                        label = ri.loadLabel(pm).toString(),
                        icon = runCatching { ri.loadIcon(pm).toBitmap(size, size).asImageBitmap() }.getOrNull(),
                    )
                }
                .sortedBy { it.label.lowercase() }
        }
        apps.value = list
    }

    /**
     * Opens [pkg] on WalkThor's own screen ([here]) or on the other one. Opening it here puts it
     * over WalkThor, so WalkThor won't reopen itself over it if Android closes WalkThor meanwhile
     * (it carries on as usual once you come back).
     */
    fun open(context: Context, pkg: String, here: Boolean) {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        if (launch == null) {
            Toast.makeText(context, "That app can't be opened", Toast.LENGTH_SHORT).show()
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = context as? Activity
        val target = if (here) {
            AppState.activityDisplayId ?: activity?.let { DisplayHelper.currentDisplayId(it) }
        } else {
            activity?.let { DisplayHelper.gameDisplay(it)?.displayId } ?: DisplayHelper.topDisplay(context)?.displayId
        }
        if (here) {
            Revive.closedOnPurpose(context)
            // It opens beside the game: it doesn't end the game or start a new one.
            com.nerfherder.walkthor.EmulatorWatch.openedByWalkThor(pkg)
        }
        val options = target?.let { ActivityOptions.makeBasic().setLaunchDisplayId(it).toBundle() }
        runCatching { context.startActivity(launch, options) }
            .onFailure { Toast.makeText(context, "Couldn't open that app", Toast.LENGTH_SHORT).show() }
    }

    fun openInfo(context: Context, pkg: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        Revive.closedOnPurpose(context)
        val display = AppState.activityDisplayId
        val options = display?.let { ActivityOptions.makeBasic().setLaunchDisplayId(it).toBundle() }
        runCatching { context.startActivity(intent, options) }
    }
}

/**
 * The Apps tab: your pinned apps, then every app, with a search box. Tap to open an app on this
 * screen; press and hold for more (open on the top screen, pin, app info).
 */
@Composable
fun AppsScreen(
    topBar: (@Composable () -> Unit)? = null,
    /** A tap asks which screen to open the app on (with no game running). */
    askWhere: Boolean = false,
    /** Fixed apps for screenshots. */
    preview: List<InstalledApp>? = null,
    /** Back to your games (L1 / R1, or the quiet line), and Settings (Start): with no game running. */
    onSwitch: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenHeightDp < 480
    LaunchedEffect(Unit) {
        if (preview == null) {
            AppCatalog.loadPins(context)
            AppCatalog.refresh(context)
        }
    }
    val loaded by AppCatalog.apps.collectAsState()
    val all = preview ?: loaded
    val pinnedIds by AppCatalog.pinned.collectAsState()
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<InstalledApp?>(null) }
    /** The app you tapped, while you pick which screen it opens on. */
    var whereFor by remember { mutableStateOf<InstalledApp?>(null) }
    val where by AppsWhere.choice.collectAsState()
    LaunchedEffect(Unit) { AppsWhere.load(context) }
    /** Opens [app] on the screen you always use, or asks which. */
    fun openOrAsk(app: InstalledApp?) {
        app ?: return
        when (where) {
            AppsWhere.TOP -> AppCatalog.open(context, app.packageName, here = false)
            AppsWhere.BOTTOM -> AppCatalog.open(context, app.packageName, here = true)
            else -> whereFor = app
        }
    }

    Column(Modifier.fillMaxSize().background(backdropOr(BookColors.Ink))) {
        topBar?.invoke()
        if (all == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Loading your apps…", color = BookColors.TextMuted)
            }
        } else if (askWhere) {
            // ---- the Apps tab: your apps as a cloud of round bubbles (pinned ones first) ----
            val byPkg = remember(all) { all.associateBy { it.packageName } }
            val list = remember(all, pinnedIds) {
                val pins = pinnedIds.mapNotNull { byPkg[it] }
                pins + all.filter { it.packageName !in pinnedIds }
            }
            var selectedPkg by remember { mutableStateOf<String?>(null) }
            val selected = list.indexOfFirst { it.packageName == selectedPkg }.takeIf { it >= 0 } ?: 0
            LaunchedEffect(selected, list) { AppsTop.current.value = list.getOrNull(selected) }
            fun select(i: Int) {
                list.getOrNull(i)?.let {
                    if (i != selected) com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.MOVE)
                    selectedPkg = it.packageName
                }
            }
            fun onKey(k: android.view.KeyEvent): Boolean {
                if (whereFor != null || menuFor != null) return false
                val keys = setOf(
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_UP,
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_X,
                ) + (if (onSettings != null) setOf(android.view.KeyEvent.KEYCODE_BUTTON_START) else emptySet())
                if (k.action != android.view.KeyEvent.ACTION_DOWN) return k.keyCode in keys
                when (k.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> BubbleLayout.neighbor(selected, list.size, -1, 0)?.let(::select)
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> BubbleLayout.neighbor(selected, list.size, 1, 0)?.let(::select)
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> BubbleLayout.neighbor(selected, list.size, 0, -1)?.let(::select)
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> BubbleLayout.neighbor(selected, list.size, 0, 1)?.let(::select)
                    android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER ->
                        if (k.repeatCount == 0) {
                            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                            openOrAsk(list.getOrNull(selected))
                        }
                    android.view.KeyEvent.KEYCODE_BUTTON_X -> if (k.repeatCount == 0) menuFor = list.getOrNull(selected)
                    android.view.KeyEvent.KEYCODE_BUTTON_START -> if (k.repeatCount == 0) onSettings?.invoke() ?: return false
                    else -> return false
                }
                return true
            }
            // Presses while the top screen has the controller come here too.
            androidx.compose.runtime.SideEffect { Frontend.keyHandler = ::onKey }
            DisposableEffect(Unit) { onDispose { if (Frontend.keyHandler != null) Frontend.keyHandler = null } }
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { onKey(it.nativeKeyEvent) }
                    .focusable(),
            ) {
                BubbleCloud(
                    count = list.size,
                    selected = selected,
                    onSelect = ::select,
                    onActivate = {
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                        openOrAsk(list.getOrNull(it))
                    },
                    onLongPress = { menuFor = list.getOrNull(it) },
                    ring = frontAccent(),
                    // Apps: Android's green ring.
                    ringColor = { SystemColors.ANDROID },
                ) { i ->
                    val app = list[i]
                    Box(Modifier.fillMaxSize().background(Color(0xFF1E1C22)), contentAlignment = Alignment.Center) {
                        app.icon?.let { androidx.compose.foundation.Image(it, contentDescription = app.label, modifier = Modifier.fillMaxSize(0.78f)) }
                    }
                }
                list.getOrNull(selected)?.let { app ->
                    Text(
                        app.label,
                        color = Color.White, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        maxLines = 1, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC07080B))))
                            .padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = if (onSwitch != null) 34.dp else 10.dp),
                    )
                }
                // Everything else, in one quiet line at the bottom.
                if (onSwitch != null && onSettings != null) QuietLine(
                    onApps = true, onSwitch = onSwitch, onSettings = onSettings,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 4.dp),
                )
            }
        } else {
            val byPkg = remember(all) { all.associateBy { it.packageName } }
            val pinnedApps = pinnedIds.mapNotNull { byPkg[it] }
            val shown = if (query.isBlank()) all else all.filter { it.label.contains(query.trim(), ignoreCase = true) }
            val first = remember { androidx.compose.ui.focus.FocusRequester() }
            DisposableEffect(Unit) {
                MainTabs.focusFirst = { runCatching { first.requestFocus() }.isSuccess }
                onDispose { MainTabs.focusFirst = null; MainTabs.rowFocused = false }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(if (compact) 76.dp else 92.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp).focusRequester(first),
                verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        Modifier.padding(top = if (compact) 8.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (query.isBlank()) "Pinned" else "Results",
                            style = EyebrowStyle,
                            modifier = Modifier.weight(1f),
                        )
                        SearchBox(query, { query = it }, Modifier.width(if (compact) 180.dp else 220.dp))
                    }
                }
                if (query.isBlank()) {
                    if (pinnedApps.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "Press and hold an app below to pin it here.",
                                color = BookColors.TextMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                    } else {
                        items(pinnedApps, key = { "pin:" + it.packageName }) { app ->
                            AppIcon(app, compact, onOpen = { if (askWhere) openOrAsk(app) else AppCatalog.open(context, app.packageName, here = true) }, onHold = { menuFor = app })
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                            Text("All apps", style = EyebrowStyle, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
                items(shown, key = { it.packageName }) { app ->
                    AppIcon(app, compact, onOpen = { if (askWhere) openOrAsk(app) else AppCatalog.open(context, app.packageName, here = true) }, onHold = { menuFor = app })
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
            }
            Text(
                "Tap to open on this screen  ·  Hold for more",
                color = BookColors.TextMuted.copy(alpha = 0.8f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 8.dp),
            )
        }
    }

    whereFor?.let { app ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { whereFor = null },
            title = { androidx.compose.material3.Text("Open ${app.label} on") },
            text = {
                androidx.compose.foundation.layout.Column {
                    FocusTextButton(onClick = { whereFor = null; AppCatalog.open(context, app.packageName, here = false) }) {
                        androidx.compose.material3.Text("The top screen")
                    }
                    FocusTextButton(onClick = { whereFor = null; AppCatalog.open(context, app.packageName, here = true) }) {
                        androidx.compose.material3.Text("The bottom screen")
                    }
                    // Or settle it for every app (change it back in Settings › Screen).
                    FocusTextButton(onClick = {
                        whereFor = null; AppsWhere.set(context, AppsWhere.TOP); AppCatalog.open(context, app.packageName, here = false)
                    }) { androidx.compose.material3.Text("Always the top screen") }
                    FocusTextButton(onClick = {
                        whereFor = null; AppsWhere.set(context, AppsWhere.BOTTOM); AppCatalog.open(context, app.packageName, here = true)
                    }) { androidx.compose.material3.Text("Always the bottom screen") }
                }
            },
            confirmButton = { FocusTextButton(onClick = { whereFor = null }) { androidx.compose.material3.Text("Cancel") } },
        )
    }
    menuFor?.let { app ->
        val isPinned = app.packageName in pinnedIds
        AppMenu(
            app = app,
            pinned = isPinned,
            onDismiss = { menuFor = null },
            onOpenHere = { menuFor = null; AppCatalog.open(context, app.packageName, here = true) },
            onOpenTop = { menuFor = null; AppCatalog.open(context, app.packageName, here = false) },
            onTogglePin = { menuFor = null; AppCatalog.setPinned(context, app.packageName, !isPinned) },
            onInfo = { menuFor = null; AppCatalog.openInfo(context, app.packageName) },
        )
    }
}

@Composable
internal fun SearchBox(query: String, onChange: (String) -> Unit, modifier: Modifier, hint: String = "Search apps") {
    Row(
        modifier
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = BookColors.TextMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(hint, color = BookColors.TextMuted, fontSize = 13.sp)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = AppFont.family, color = BookColors.Text, fontSize = 13.sp),
                cursorBrush = SolidColor(BookColors.Text),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** One app: its icon over its name. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AppIcon(app: InstalledApp, compact: Boolean, onOpen: () -> Unit, onHold: (() -> Unit)?) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var appFocused by remember { mutableStateOf(false) }
    Column(
        Modifier
            // The top screen shows the app you touch or move to.
            .pointerInput(app.packageName) {
                awaitEachGesture {
                    awaitFirstDown(
                        requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                    )
                    AppsTop.current.value = app
                }
            }
            .onFocusChanged {
                appFocused = it.hasFocus
                MainTabs.rowFocused = it.hasFocus
                if (it.hasFocus) AppsTop.current.value = app
            }
            .border(2.dp, if (appFocused) frontAccent() else Color.Transparent, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onHold?.let { hold ->
                    {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        hold()
                    }
                },
                onClick = onOpen,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val s = if (compact) 40.dp else 52.dp
        if (app.icon != null) Image(app.icon, contentDescription = null, modifier = Modifier.size(s))
        else Box(Modifier.size(s).background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp)))
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            color = BookColors.Text,
            fontSize = if (compact) 11.sp else 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun AppMenu(
    app: InstalledApp,
    pinned: Boolean,
    onDismiss: () -> Unit,
    onOpenHere: () -> Unit,
    onOpenTop: () -> Unit,
    onTogglePin: () -> Unit,
    onInfo: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(300.dp)
                .background(Color(0xFF0B0B0D), RoundedCornerShape(18.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (app.icon != null) Image(app.icon, contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(app.label, color = BookColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (pinned) Text("Pinned", style = EyebrowStyle)
                }
            }
            Spacer(Modifier.height(8.dp))
            MenuRow("Open on this screen", onOpenHere)
            MenuRow("Open on the top screen", onOpenTop)
            MenuRow(if (pinned) "Unpin" else "Pin", onTogglePin)
            MenuRow("App info", onInfo, muted = true)
        }
    }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit, muted: Boolean = false) {
    TakePadPresses()
    Column(Modifier.fillMaxWidth().pressWithA(onClick = onClick).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        Text(
            text,
            color = if (muted) BookColors.TextMuted else BookColors.Text,
            fontSize = 15.sp,
            modifier = Modifier.padding(vertical = 13.dp, horizontal = 4.dp),
        )
    }
}

/** Which screen the Apps tab opens apps on: asked each time, or always the same one. */
object AppsWhere {
    const val ASK = "ask"
    const val TOP = "top"
    const val BOTTOM = "bottom"
    val choice = kotlinx.coroutines.flow.MutableStateFlow(ASK)
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("apps", android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) { choice.value = prefs(c).getString("where", ASK) ?: ASK }
    fun set(c: android.content.Context, v: String) { prefs(c).edit().putString("where", v).apply(); choice.value = v }
    fun label(v: String) = when (v) { TOP -> "Top screen"; BOTTOM -> "Bottom screen"; else -> "Ask each time" }
}
