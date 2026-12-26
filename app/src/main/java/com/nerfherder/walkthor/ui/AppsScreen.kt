package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.VectorConverter
import kotlinx.coroutines.launch
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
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
data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    /**
     * The icon filling its whole square, edge to edge, for apps with Android's layered (adaptive)
     * icons: the tile's own shape (rounded square, rectangle, circle) becomes the icon's. Null
     * for older icons, which keep their own shape, centred.
     */
    val full: ImageBitmap? = null,
    /** When it was installed and last updated (0 if not known). */
    val added: Long = 0L,
    val updated: Long = 0L,
)

/** An icon read again at the size it's shown large: [fills] its square, or keeps its own shape. */
internal class SharpIcon(val picture: ImageBitmap, val fills: Boolean)

private val sharpIcons = android.util.LruCache<String, SharpIcon>(6)

/**
 * [pkg]'s icon at [size], for the one you're on: the list's are kept smaller, and went soft blown
 * up. Null until it's read (a moment after you stop on it), or if it can't be.
 */
@Composable
internal fun rememberSharpIcon(pkg: String, size: androidx.compose.ui.unit.Dp): SharpIcon? {
    val context = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    var icon by remember(pkg) { mutableStateOf(sharpIcons.get(pkg)) }
    LaunchedEffect(pkg) {
        if (icon != null) return@LaunchedEffect
        kotlinx.coroutines.delay(120)
        icon = withContext(Dispatchers.IO) {
            runCatching {
                val d = context.packageManager.getApplicationIcon(pkg)
                fullBleedIcon(d, px)?.let { SharpIcon(it, true) } ?: SharpIcon(d.toBitmap(px, px).asImageBitmap(), false)
            }.getOrNull()
        }?.also { sharpIcons.put(pkg, it) }
    }
    return icon
}

/** An adaptive icon's layers drawn edge to edge in a square of [size] px; null for other icons. */
internal fun fullBleedIcon(d: android.graphics.drawable.Drawable, size: Int): ImageBitmap? {
    if (d !is android.graphics.drawable.AdaptiveIconDrawable) return null
    return runCatching {
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        // The layers are 108 units with the 72 in the middle meant to show: that middle fills the square.
        val o = size / 4
        d.background?.let { it.setBounds(-o, -o, size + o, size + o); it.draw(canvas) }
        d.foreground?.let { it.setBounds(-o, -o, size + o, size + o); it.draw(canvas) }
        bmp.asImageBitmap()
    }.getOrNull()
}

/**
 * The apps you can open from the Apps tab, and the ones you've pinned. The list is read on demand
 * (when the tab opens) and kept for the session; nothing about your apps leaves the device.
 */
object AppCatalog {
    private const val KEPT = "apps-sharp"
    val apps = MutableStateFlow<List<InstalledApp>?>(null)
    val pinned = MutableStateFlow<List<String>>(emptyList())
    private var pinsLoaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("apps", Context.MODE_PRIVATE)

    fun loadPins(context: Context) {
        if (pinsLoaded) return
        pinsLoaded = true
        pinned.value = prefs(context).getString("pinned", null)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
    }

    /** Moves pinned [pkg] [by] places along (−1 earlier, 1 later). */
    fun movePin(context: Context, pkg: String, by: Int) {
        val now = pinned.value.toMutableList()
        val i = now.indexOf(pkg)
        val j = (i + by).coerceIn(0, now.size - 1)
        if (i < 0 || i == j) return
        now.removeAt(i); now.add(j, pkg)
        pinned.value = now
        prefs(context).edit().putString("pinned", now.joinToString(",")).apply()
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

    /**
     * The apps as they were last time, from WalkThor's own storage: shown at once when it opens,
     * while the real list is read (which takes a moment). Not on the main thread.
     */
    suspend fun restore(context: Context) = withContext(Dispatchers.IO) {
        if (apps.value != null) return@withContext
        val dir = java.io.File(context.cacheDir, KEPT)
        val list = runCatching {
            java.io.File(dir, "index.tsv").readLines().mapNotNull { line ->
                val p = line.split('\t')
                if (p.size < 2) return@mapNotNull null
                val icon = runCatching { android.graphics.BitmapFactory.decodeFile(java.io.File(dir, p[0] + ".png").path)?.asImageBitmap() }.getOrNull()
                val full = runCatching { java.io.File(dir, p[0] + ".full.png").takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }.getOrNull()
                InstalledApp(p[0], p[1], icon, full, added = p.getOrNull(2)?.toLongOrNull() ?: 0L, updated = p.getOrNull(3)?.toLongOrNull() ?: 0L)
            }
        }.getOrNull()
        if (!list.isNullOrEmpty() && apps.value == null) apps.value = list
    }

    /** Keeps the list (and any icons not kept yet) for [restore]. */
    private fun keep(context: Context, list: List<InstalledApp>) = runCatching {
        val dir = java.io.File(context.cacheDir, KEPT).apply { mkdirs() }
        // (The smaller icons kept before.)
        java.io.File(context.cacheDir, "apps").deleteRecursively()
        list.forEach { a ->
            val f = java.io.File(dir, a.packageName + ".png")
            // (Again if it's been updated since: it may have a new one.)
            if (!f.exists() || f.lastModified() < a.updated) a.icon?.let { bmp -> f.outputStream().use { bmp.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            val full = java.io.File(dir, a.packageName + ".full.png")
            if (!full.exists() || full.lastModified() < a.updated) a.full?.let { bmp -> full.outputStream().use { bmp.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        }
        java.io.File(dir, "index.tsv").writeText(list.joinToString("\n") { it.packageName + "\t" + it.label.replace('\t', ' ').replace('\n', ' ') + "\t" + it.added + "\t" + it.updated })
    }

    @Volatile private var watching = false
    /** Something was installed, updated or removed, and the list hasn't been read since. */
    @Volatile private var stale = false
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

    /** Keeps the list right as apps come and go while WalkThor's open (it was only read when Apps opened). */
    fun watch(context: Context) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        runCatching {
            app.registerReceiver(object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    // (Gone only to be replaced: the new one's right behind.)
                    if (i.action == Intent.ACTION_PACKAGE_REMOVED && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                    stale = true
                    catchUp(app)
                }
            }, filter)
        }
    }

    /** Reads the list again if it's out of date (not while a game's in front: that waits until you're back). */
    fun catchUp(context: Context) {
        if (!stale || apps.value == null || com.nerfherder.walkthor.gameInFront()) return
        stale = false
        scope.launch { refresh(context.applicationContext) }
    }

    suspend fun refresh(context: Context) {
        stale = false
        val list = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val size = (56 * context.resources.displayMetrics.density).toInt()
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, 0)
                .filter { it.activityInfo.packageName != context.packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { ri ->
                    val drawable = runCatching { ri.loadIcon(pm) }.getOrNull()
                    val info = runCatching { pm.getPackageInfo(ri.activityInfo.packageName, 0) }.getOrNull()
                    InstalledApp(
                        packageName = ri.activityInfo.packageName,
                        label = ri.loadLabel(pm).toString(),
                        // (Larger when it's all there is of it: a layered one is shown from [InstalledApp.full].)
                        icon = drawable?.let { d -> (if (d is android.graphics.drawable.AdaptiveIconDrawable) size else size * 7 / 4).let { px -> runCatching { d.toBitmap(px, px).asImageBitmap() }.getOrNull() } },
                        full = drawable?.let { fullBleedIcon(it, size * 9 / 4) },
                        added = info?.firstInstallTime ?: 0L, updated = info?.lastUpdateTime ?: 0L,
                    )
                }
                .sortedBy { it.label.lowercase() }
        }
        // (One updated may have a new icon.)
        val before = apps.value.orEmpty().associate { it.packageName to it.updated }
        list.forEach { if (before[it.packageName] != it.updated) sharpIcons.remove(it.packageName) }
        apps.value = list
        withContext(Dispatchers.IO) { keep(context, list) }
    }

    /**
     * Opens [pkg] on WalkThor's own screen ([here]) or on the other one. Opening it here puts it
     * over WalkThor, so WalkThor won't reopen itself over it if Android closes WalkThor meanwhile
     * (it carries on as usual once you come back).
     */
    fun open(context: Context, pkg: String, here: Boolean) {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        if (launch == null) {
            com.nerfherder.walkthor.ScreenMessage.toast(context, "That app can't be opened", Toast.LENGTH_SHORT).show()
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
        // Fading in (not Android's zoom), over WalkThor's own launch screen when that screen is WalkThor's.
        val topId = DisplayHelper.topDisplay(context)?.displayId
        val card = target != null && (
            AppLaunchCard.isShowing(target) ||
                // (Or as WalkThor knows otherwise: its app showing here, or its top screen showing there.)
                target == AppState.resumedDisplayId ||
                (target == topId && Frontend.topVisible)
            )
        com.nerfherder.walkthor.AynButton.note(
            "open app $pkg on display $target: " + (if (card) "WalkThor's fade and icon" else "no WalkThor screen there (showing ${AppLaunchCard.showingNow()})"),
        )
        val opts = ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out)
        if (target != null) opts.setLaunchDisplayId(target)
        // Android's own launch screen without its icon (a circle): WalkThor's card had the icon.
        if (card && android.os.Build.VERSION.SDK_INT >= 33) opts.setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
        val go = {
            runCatching { context.startActivity(launch, opts.toBundle()) }
                .onFailure { AppLaunchCard.card.value = null; com.nerfherder.walkthor.ScreenMessage.toast(context, "Couldn't open that app", Toast.LENGTH_SHORT).show() }
        }
        if (card) {
            val app = apps.value?.firstOrNull { it.packageName == pkg } ?: pinnedOnly.value[pkg]
            AppLaunchCard.card.value = AppLaunchCard.Card(
                pkg, app?.full ?: app?.icon, fills = app?.full != null, AppLaunchCard.splashColor(context, pkg), target!!,
            )
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ go() }, AppLaunchCard.LEAD_MS)
        } else go()
    }

    /** Opens [pkg] on the top screen or the bottom one. */
    fun openOn(context: Context, pkg: String, top: Boolean) = open(context, pkg, here = !top)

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
    /** Whether this has the controller (Games and Apps are two islands; only the one you're on does). */
    active: Boolean = true,
) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenHeightDp < 480
    LaunchedEffect(Unit) {
        if (preview == null) {
            AppCatalog.loadPins(context)
            AppCatalog.restore(context)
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
    // Choosing the screen: fresh each time it comes up.
    val choice = remember(whereFor) { ScreenChoiceState() }
    val choiceScope = androidx.compose.runtime.rememberCoroutineScope()
    /** Whether the app you're choosing for fell from the top screen (see AppDrop). */
    var dropping by remember { mutableStateOf(false) }
    fun chosen(app: InstalledApp, top: Boolean, always: Boolean) {
        val dropped = dropping
        // (Opening here out of its icon: the choice stays under its launch screen until that covers it.)
        if (!dropped || top) whereFor = null
        if (always) {
            AppsWhere.set(context, if (top) AppsWhere.TOP else AppsWhere.BOTTOM)
            com.nerfherder.walkthor.ScreenMessage.show("Apps open on the ${if (top) "top" else "bottom"} screen from now on (Settings › Screen to change)", 3_000)
        }
        if (!dropped) {
            AppCatalog.openOn(context, app.packageName, top)
        } else if (top) {
            // It's landed in the middle of the top screen: it opens up there out of it.
            AppCatalog.openOn(context, app.packageName, top = true)
            AppDrop.opened(after = AppLaunchCard.LEAD_MS + 1_500)
        } else {
            // Right here, out of it; it's back in its place on the top screen meanwhile.
            AppDrop.set(app.packageName, AppDrop.Stage.BACK)
            AppCatalog.openOn(context, app.packageName, top = false)
            AppDrop.opened(after = AppLaunchCard.LEAD_MS + 500)
            choiceScope.launch {
                kotlinx.coroutines.delay(AppLaunchCard.LEAD_MS + 250L)
                if (whereFor == app) whereFor = null
            }
        }
    }
    /** B: it goes back up to its place on the top screen. */
    fun cancelChoice() {
        val app = whereFor ?: return
        if (!dropping) { whereFor = null; return }
        // (Off the top edge here, then in from the bottom of the top screen.)
        val state = choice
        state.done = true
        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_UP)
        choiceScope.launch {
            state.fly(-1)
            AppDrop.set(app.packageName, AppDrop.Stage.RISE)
            if (whereFor == app) whereFor = null
        }
    }
    val where by AppsWhere.choice.collectAsState()
    LaunchedEffect(Unit) { AppsWhere.load(context) }
    /** Opens [app] on the screen you always use, or asks which. */
    fun openOrAsk(app: InstalledApp?) {
        app ?: return
        when (where) {
            AppsWhere.TOP -> AppCatalog.openOn(context, app.packageName, top = true)
            AppsWhere.BOTTOM -> AppCatalog.openOn(context, app.packageName, top = false)
            else -> {
                // As a game does: its icon falls off the top screen and lands here to wait for up or down
                // (when the top screen is showing it).
                // A tap on one you weren't on: the top screen shows it straight away, so it can fall
                // from there too (before, it only fell when it was already the one you were on).
                val switched = AppsTop.current.value?.packageName != app.packageName
                if (switched) AppsTop.current.value = app
                dropping = AppsTop.active.value && Frontend.topVisible
                if (dropping) {
                    choiceScope.launch {
                        // (Shown up there first, if it's only just been picked; the choice down here
                        // waits with it, so it still lands as it leaves the top screen.)
                        if (switched) {
                            kotlinx.coroutines.delay(260)
                            if (whereFor != null || menuFor != null) return@launch
                            whereFor = app
                        }
                        if (whereFor != app) return@launch
                        AppDrop.set(app.packageName, AppDrop.Stage.FALL)
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_SLIDE)
                        kotlinx.coroutines.delay(300)
                        if (whereFor != app) return@launch
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_FALL)
                        kotlinx.coroutines.delay(AppDrop.LAND_DELAY_MS + AppDrop.LAND_MS / 2 - 300)
                        if (whereFor != app) return@launch
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.DROP_LAND_DISC)
                    }
                    if (!switched) whereFor = app
                } else whereFor = app
            }
        }
    }

    Column(Modifier.fillMaxSize().behindGlass().then(if (CloudSwap.inWorld.value) Modifier else Modifier.background(backdropOr(BookColors.Ink)))) {
        topBar?.invoke()
        if (all == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Loading your apps…", color = BookColors.TextMuted)
            }
        } else if (askWhere) {
            // ---- the Apps tab: your apps in the same layout as your games (pinned ones first) ----
            val layout by GamesLayout.current.collectAsState()
            val bubbleScale = GamesLayout.bubbleSize.collectAsState().value.scale * bubblesFit()
            LaunchedEffect(Unit) { GamesLayout.load(context) }
            val byPkg = remember(all) { all.associateBy { it.packageName } }
            val list = remember(all, pinnedIds) {
                val pins = pinnedIds.mapNotNull { byPkg[it] }
                pins + all.filter { it.packageName !in pinnedIds }
            }
            var selectedPkg by remember { mutableStateOf<String?>(null) }
            val selected = list.indexOfFirst { it.packageName == selectedPkg }.takeIf { it >= 0 } ?: 0
            LaunchedEffect(selected, list) {
                AppsTop.current.value = list.getOrNull(selected)
                AppsTop.position.value = if (list.isEmpty()) 0 else selected + 1
            }
            // The stick lights go Android green while you're on your apps (awake, in front).
            val fxAwake by rememberScreenAwake()
            val fxLife = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
            var fxResumed by remember { mutableStateOf(fxLife.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) }
            androidx.compose.runtime.DisposableEffect(fxLife) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, _ -> fxResumed = fxLife.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
                fxLife.addObserver(obs)
                onDispose { fxLife.removeObserver(obs); com.nerfherder.walkthor.LightFx.browsing(context, "apps", null) }
            }
            LaunchedEffect(fxAwake, fxResumed, active, preview) {
                com.nerfherder.walkthor.LightFx.browsing(context, "apps", ANDROID_GREEN.takeIf { fxAwake && fxResumed && active && preview == null })
            }
            val appsScreenPx = with(androidx.compose.ui.platform.LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
            fun select(i: Int) {
                list.getOrNull(i)?.let {
                    if (i != selected) com.nerfherder.walkthor.data.UiSounds.play(
                        context, com.nerfherder.walkthor.data.UiSounds.Kind.MOVE,
                        // From where the app sits, between the speakers.
                        Lit.panOf("apps", i, appsScreenPx),
                    )
                    selectedPkg = it.packageName
                }
            }
            // The end of a row: the apps give a little that way and spring back, with a knock (as in the games).
            val bump = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset.VectorConverter) }
            val bumpScope = androidx.compose.runtime.rememberCoroutineScope()
            val bumpPx = with(androidx.compose.ui.platform.LocalDensity.current) { 9.dp.toPx() }
            fun bumpEdge(dx: Int, dy: Int) {
                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.EDGE, Lit.panOf("apps", selected, appsScreenPx))
                bumpScope.launch {
                    bump.snapTo(androidx.compose.ui.geometry.Offset(dx * bumpPx, dy * bumpPx))
                    bump.animateTo(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.animation.core.spring(dampingRatio = 0.32f, stiffness = 700f))
                }
            }
            /** The app [dx], [dy] away in this layout, or null at an edge. */
            fun move(dx: Int, dy: Int): Int? =
                if (layout == GamesLayout.BUBBLES) BubbleLayout.neighbor(selected, list.size, dx, dy)
                else GamesLayout.step(layout, selected, list.size, dx, dy)
            // ---- Say it: hold Select and say an app's name, or a command ----
            var voiceOpen by remember { mutableStateOf(false) }
            var voicePick by remember { mutableStateOf(0) }
            val selectHold = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
            val micAsk = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { ok ->
                com.nerfherder.walkthor.ScreenMessage.toast(context, if (ok) "Ready: hold Select and say an app’s name" else "Say it needs the microphone", Toast.LENGTH_SHORT).show()
            }
            fun startVoice() {
                val mic = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!mic) { runCatching { micAsk.launch(android.Manifest.permission.RECORD_AUDIO) }; return }
                voicePick = 0
                voiceOpen = true
                com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                com.nerfherder.walkthor.data.VoiceSearch.start(context, list.map { it.label }, com.nerfherder.walkthor.data.VoiceCommands.words(emptyList()))
            }
            fun closeVoice() { com.nerfherder.walkthor.data.VoiceSearch.cancel(); voiceOpen = false }
            /** What you said as choices: a command first (if it was one), then the closest apps ("open …" opens it). */
            fun voiceMatches(): List<com.nerfherder.walkthor.data.VoiceSearch.Item> {
                val said = com.nerfherder.walkthor.data.VoiceSearch.heard.value
                val opening = com.nerfherder.walkthor.data.VoiceSearch.words(said).firstOrNull() == "open"
                val name = if (opening) said.trim().substringAfter(' ', "") else said
                val cmd = if (opening) null else com.nerfherder.walkthor.data.VoiceCommands.find(said, emptyList(), games = false)
                val command = cmd?.let { c ->
                    val (title, tag) = com.nerfherder.walkthor.data.VoiceCommands.label(c)
                    com.nerfherder.walkthor.data.VoiceSearch.Item(title, tag) {
                        closeVoice()
                        when (c) {
                            com.nerfherder.walkthor.data.VoiceCommands.Command.Random -> list.indices.randomOrNull()?.let { select(it) }
                            com.nerfherder.walkthor.data.VoiceCommands.Command.ToGames -> onSwitch?.invoke()
                            else -> com.nerfherder.walkthor.data.VoiceCommands.doEverywhere(context, c)
                        }
                    }
                }
                val found = com.nerfherder.walkthor.data.VoiceSearch.best(name, list, if (command != null) 2 else 3) { it.label }.map { app ->
                    com.nerfherder.walkthor.data.VoiceSearch.Item(if (opening) "Open ${app.label}" else app.label, "APP") {
                        closeVoice()
                        val i = list.indexOf(app)
                        if (i >= 0) select(i)
                        if (opening) openOrAsk(app)
                    }
                }
                return listOfNotNull(command) + found
            }
            fun onKey(k: android.view.KeyEvent): Boolean {
                // Saying it: letting go of Select finishes; up and down pick, A does it, B stops.
                if (voiceOpen) {
                    if (k.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_SELECT) {
                        if (k.action == android.view.KeyEvent.ACTION_UP) com.nerfherder.walkthor.data.VoiceSearch.finish()
                        return true
                    }
                    if (k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount == 0) when (k.keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_UP -> voicePick = (voicePick - 1).coerceAtLeast(0)
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> voicePick = (voicePick + 1).coerceAtMost((voiceMatches().size - 1).coerceAtLeast(0))
                        android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER ->
                            voiceMatches().getOrNull(voicePick)?.run?.invoke()
                        android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_BACK -> closeVoice()
                    }
                    return true
                }
                // Select held: Say it.
                if (k.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_SELECT && whereFor == null && menuFor == null) {
                    if (k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount == 0) {
                        selectHold[0]?.cancel()
                        selectHold[0] = choiceScope.launch { kotlinx.coroutines.delay(380); selectHold[0] = null; startVoice() }
                    } else if (k.action == android.view.KeyEvent.ACTION_UP) { selectHold[0]?.cancel(); selectHold[0] = null }
                    return true
                }
                whereFor?.let { app -> return choice.onKey(context, k, choiceScope, { top, always -> chosen(app, top, always) }, { cancelChoice() }) }
                if (menuFor != null) return false
                val keys = setOf(
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_UP,
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_X, android.view.KeyEvent.KEYCODE_BUTTON_Y,
                ) + (if (onSettings != null) setOf(android.view.KeyEvent.KEYCODE_BUTTON_START) else emptySet())
                if (k.action != android.view.KeyEvent.ACTION_DOWN) return k.keyCode in keys
                when (k.keyCode) {
                    // (Off the left edge stays put: L1 / R1 go between games and apps.)
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> move(-1, 0)?.let(::select) ?: run { if (k.repeatCount == 0 && list.isNotEmpty()) bumpEdge(-1, 0) }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> move(1, 0)?.let(::select) ?: run { if (k.repeatCount == 0 && list.isNotEmpty()) bumpEdge(1, 0) }
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> move(0, -1)?.let(::select) ?: run { if (k.repeatCount == 0 && list.isNotEmpty()) bumpEdge(0, -1) }
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> move(0, 1)?.let(::select) ?: run { if (k.repeatCount == 0 && list.isNotEmpty()) bumpEdge(0, 1) }
                    android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER ->
                        if (k.repeatCount == 0) {
                            com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                            openOrAsk(list.getOrNull(selected))
                        }
                    android.view.KeyEvent.KEYCODE_BUTTON_START -> if (k.repeatCount == 0) onSettings?.invoke() ?: return false
                    // Y: your avatar (to change it).
                    android.view.KeyEvent.KEYCODE_BUTTON_Y -> if (k.repeatCount == 0) {
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                        com.nerfherder.walkthor.data.Avatars.editing.value = true
                    }
                    // X: the app's options (as holding it does), which the top screen's hint promises.
                    android.view.KeyEvent.KEYCODE_BUTTON_X -> if (k.repeatCount == 0) list.getOrNull(selected)?.let {
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                        menuFor = it
                    }
                    else -> return false
                }
                return true
            }
            // Presses while the top screen has the controller come here too.
            androidx.compose.runtime.SideEffect { if (active) Frontend.keyHandler = ::onKey }
            val activeNow by androidx.compose.runtime.rememberUpdatedState(active)
            DisposableEffect(Unit) { onDispose { if (activeNow && Frontend.keyHandler != null) Frontend.keyHandler = null } }
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(active) { if (active) runCatching { focus.requestFocus() } }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { onKey(it.nativeKeyEvent) }
                    .focusable()
                    .pinchToResize(layout, context),
            ) {
                SizeNote(Modifier.align(Alignment.TopCenter).padding(top = 14.dp).then(androidx.compose.ui.Modifier.zIndex(5f)))
                // After resting on an app for a second, its name fades in under it, as for games.
                var plateOn by remember { mutableStateOf(false) }
                LaunchedEffect(selected, list.getOrNull(selected)?.packageName) { plateOn = false; kotlinx.coroutines.delay(1_000); plateOn = true }
                val plateAlpha by androidx.compose.animation.core.animateFloatAsState(if (plateOn) 1f else 0f, androidx.compose.animation.core.tween(if (plateOn) 320 else 120), label = "plate")
                val plateApp = list.getOrNull(selected)
                // An app's icon, filling its bubble or tile: a layered (adaptive) icon edge to edge, taking the
                // bubble's or tile's shape; an older one scaled up to fill a bubble, or centred on a dark tile.
                val appPiece: @Composable (Int) -> Unit = { i ->
                    val app = list[i]
                    val full = (if (i == selected && layout != GamesLayout.LIST) rememberSharpIcon(app.packageName, 190.dp)?.takeIf { it.fills }?.picture else null) ?: app.full
                    if (full != null) {
                        androidx.compose.foundation.Image(
                            full, contentDescription = app.label,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (layout == GamesLayout.BUBBLES) Box(Modifier.fillMaxSize().background(Color(0xFF1E1C22))) {
                        // An older icon: scaled up to fill the bubble (its own corners fall outside the circle).
                        app.icon?.let { androidx.compose.foundation.Image(it, contentDescription = app.label, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.12f; scaleY = 1.12f }) }
                    } else if (layout == GamesLayout.SHELF) Box(Modifier.fillMaxSize()) {
                        // (Straight onto its case, in its own shape.)
                        app.icon?.let { androidx.compose.foundation.Image(it, contentDescription = app.label, modifier = Modifier.fillMaxSize()) }
                    } else Box(Modifier.fillMaxSize().background(Color(0xFF1E1C22)), contentAlignment = Alignment.Center) {
                        app.icon?.let { androidx.compose.foundation.Image(it, contentDescription = app.label, modifier = Modifier.fillMaxSize(0.78f)) }
                    }
                }
                // On the Shelf: a case in its icon's colour, with the icon on the front.
                val appCase: @Composable (Int) -> Unit = { i ->
                    list.getOrNull(i)?.let { a -> PlainCase(remember(a.packageName) { iconTint(a.icon) }) { Box(Modifier.align(Alignment.Center).size(116.dp).clip(RoundedCornerShape(30.dp))) { appPiece(i) } } }
                }
                // The finish on your apps (see Finish), in the colour of the one you're on.
                val onIt = list.getOrNull(selected)
                val appColor by androidx.compose.animation.animateColorAsState(remember(onIt?.packageName) { readable(iconTint(onIt?.icon)) }, androidx.compose.animation.core.tween(260), label = "app colour")
                val finish = rememberFinish(appColor)
                androidx.compose.runtime.CompositionLocalProvider(LocalFinish provides finish) {
                Box(Modifier.fillMaxSize().graphicsLayer { translationX = bump.value.x; translationY = bump.value.y }) {
                if (layout != GamesLayout.BUBBLES) GameLayout(
                    layout = layout,
                    spotKey = "apps",
                    count = list.size,
                    selected = selected,
                    facts = GameFacts(
                        title = { i -> list.getOrNull(i)?.label.orEmpty() },
                        // ANDROID in its green, on the same frosted pill as the games' systems.
                        system = { "Android" },
                        played = { null },
                        color = { SystemColors.ANDROID },
                    ),
                    onSelect = ::select,
                    onActivate = {
                        com.nerfherder.walkthor.data.UiSounds.play(context, com.nerfherder.walkthor.data.UiSounds.Kind.PICK)
                        openOrAsk(list.getOrNull(it))
                    },
                    onLongPress = { menuFor = list.getOrNull(it) },
                    ring = frontAccent(),
                    launching = null,
                    liftDown = false,
                    launchPiece = null,
                    modifier = Modifier.fillMaxSize(),
                    // On the Shelf, an app's case is in its icon's colour, with the icon on it.
                    spine = { i -> list.getOrNull(i)?.let { a -> PlainCase(remember(a.packageName) { iconTint(a.icon) }) { Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(28.dp).clip(RoundedCornerShape(7.dp))) { appPiece(i) } } } },
                    spineTop = 36.dp,
                    item = if (layout == GamesLayout.SHELF) appCase else appPiece,
                ) else BubbleCloud(
                    spotKey = "apps",
                    step = 84.dp * bubbleScale,
                    baseSize = 72.dp * bubbleScale,
                    // (Its name is on the floor line along the bottom.)
                    plate = null,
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
                    item = appPiece,
                )
                }
                }
                SelectionRing("apps", layout, ring = frontAccent(), visible = whereFor == null && !CloudSwap.moving.value)
                // Everything else, in one quiet line along the top (not while moving between islands).
                if (onSwitch != null && onSettings != null && !CloudSwap.moving.value && !voiceOpen && whereFor == null) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().graphicsLayer { alpha = 1f - AppDrop.lower.floatValue }) {
                    // (Back as the wall behind your apps dims again: see AppsLightUp.)
                    QuietLine(
                        onApps = true, onSwitch = onSwitch, onSettings = onSettings, onSayIt = { startVoice() },
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 6.dp),
                    )
                }
                // The floor line: the app you're on, along the bottom.
                if (whereFor == null && !CloudSwap.moving.value) list.getOrNull(selected)?.let { a ->
                    FloorLine(if (layout == GamesLayout.LIST && quietLook()) "" else a.label, "Android", "${selected + 1} / ${list.size}", Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = 1f - AppDrop.lower.floatValue }, place = "${selected + 1} of ${list.size}")
                }
                // Say it, fading in over your apps.
                androidx.compose.animation.AnimatedVisibility(
                    visible = voiceOpen, modifier = Modifier.matchParentSize(),
                    enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
                    exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        VoiceOverlay(
                            matches = { voiceMatches() }, pick = voicePick, onClose = { closeVoice() }, prompt = "Say an app’s name",
                            tips = "Try: “open Spotify” · “something random” · “my games” · “lights blue” · “brightness 40”",
                        )
                    }
                }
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

    // Which screen: up (stick or D-pad) for the top one, down for this one; or tap a half.
    // (Over your apps, which dim behind it, and fading away again when it's done.)
    var choosing by remember { mutableStateOf<Triple<InstalledApp, ScreenChoiceState, Boolean>?>(null) }
    whereFor?.let { if (choosing?.first != it || choosing?.second !== choice) choosing = Triple(it, choice, dropping) }
    androidx.compose.animation.AnimatedVisibility(
        visible = whereFor != null,
        enter = if (dropping) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(360)),
    ) {
        choosing?.let { (app, state, dropped) ->
            ScreenChoice(app, state, pick = { top, always -> if (whereFor == app) chosen(app, top, always) }, cancel = { if (whereFor == app) cancelChoice() }, dropIn = dropped)
        }
    }
    // Your avatar's editor (Y, or tapping it on the header), from here while you're on Apps.
    if (active) AvatarEditorHost(from = "APPS")
    // Its page: fading in and out, as a game's does (not popping).
    var menuShown by remember { mutableStateOf<InstalledApp?>(null) }
    if (menuFor != null) menuShown = menuFor
    androidx.compose.animation.AnimatedVisibility(
        visible = menuFor != null,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240)) +
            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(240), initialScale = 0.97f),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)),
    ) { menuShown?.let { app ->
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
    } }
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

/**
 * An app's page (X, or holding it): the same page as a game's, with its icon on the left over
 * "Android" and its name, and what you can do with it as a list on the right.
 */
@Composable
internal fun AppMenu(
    app: InstalledApp,
    pinned: Boolean,
    onDismiss: () -> Unit,
    onOpenHere: () -> Unit,
    onOpenTop: () -> Unit,
    onTogglePin: () -> Unit,
    onInfo: () -> Unit,
) {
    GameMenuPage(
        title = app.label,
        systemName = if (pinned) "Android · in your dock" else "Android",
        systemColor = SystemColors.ANDROID,
        cover = null, hero = null,
        items = listOf(
            GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Open on this screen", action = onOpenHere),
            GameMenuItem(androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp, "Open on the top screen", action = onOpenTop),
            GameMenuItem(
                androidx.compose.material.icons.Icons.Filled.Star,
                if (pinned) "Take out of your dock" else "Pin to your dock",
                if (quietLook()) null else if (pinned) "It stays in All apps" else "Kept at the front of your apps",
                action = onTogglePin,
            ),
            GameMenuItem(androidx.compose.material.icons.Icons.Filled.Info, "App info", if (quietLook()) "storage, permissions" else "Android\u2019s page for it: storage, permissions, notifications", action = onInfo),
        ),
        onClose = onDismiss,
        // In the shape your apps are in (a bubble, a cover, a square…), as on the games' page.
        innerPicture = { AppFill(app) },
    )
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

/** Android's green, for the stick lights on the apps screen (the same as Android shortcuts' ring). */
private const val ANDROID_GREEN = 0xFF3DDC84.toInt()
