package com.nerfherder.walkthor

import android.app.Notification
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * "Open when an emulator starts": opens WalkThor whenever an emulator comes to the front.
 *
 * While it's switched on, WalkThor's accessibility service tells this which app comes to the
 * front. Each time an emulator does (after any other app was in front), a game session starts
 * and WalkThor's drawer opens on the bottom screen with its tabs along the top.
 * The session ends when another app (your frontend, the home screen) comes to the front; apps
 * you open from WalkThor's Apps tab don't count.
 */
object EmulatorWatch {
    /** A game running in [name] (the emulator's app name), since [at]. */
    data class Session(val pkg: String, val name: String, val at: Long)

    val session = MutableStateFlow<Session?>(null)
    /** On and agreed to: the service should listen for apps coming to the front. */
    val active = MutableStateFlow(false)
    /** The setting itself (Settings → Emulators). */
    val on = MutableStateFlow(false)
    /** Bumped whenever new text from the running emulator arrives (so a waiting screen re-checks). */
    val textTick = MutableStateFlow(0)

    private const val PREFS = "emulators"
    private const val KEY_ON = "detect"
    private const val KEY_CONSENT = "consent"
    private const val MAX_SEEN = 24
    private const val MAX_RECENT = 8

    private val seen = ArrayDeque<String>()
    private val emulatorCache = HashMap<String, Boolean>()
    private val labelCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val appCache = HashMap<String, Boolean>()
    /** The last app seen coming to the front, so going back to the same emulator counts as a new launch. */
    private var lastFront: String? = null
    /** Apps WalkThor opened on its own screen (Apps tab), and when: they don't end or restart a game. */
    private val openedHere = HashMap<String, Long>()
    /** WalkThor's Apps tab just opened [pkg] on WalkThor's screen. */
    fun openedByWalkThor(pkg: String) { synchronized(openedHere) { openedHere[pkg] = System.currentTimeMillis() } }
    private fun isOpenedHere(pkg: String) = synchronized(openedHere) {
        openedHere[pkg]?.let { System.currentTimeMillis() - it < OPENED_HERE_MS } == true
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context) = prefs(context).getBoolean(KEY_ON, false)
    fun hasConsent(context: Context) = prefs(context).getBoolean(KEY_CONSENT, false)

    /** Turns detection on (after the disclosure was agreed to) or off. */
    fun setOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ON, on).apply { if (on) putBoolean(KEY_CONSENT, true) }.apply()
        refresh(context)
    }

    /** Re-reads whether detection should run (after a setting or the Cocoon link changes). */
    fun refresh(context: Context) {
        val now = isOn(context) && hasConsent(context)
        on.value = isOn(context)
        active.value = now
        if (!now) end()
        SwipeGestureService.instance?.get()?.applyEventTypes()
    }

    fun end() {
        session.value = null
        synchronized(seen) { seen.clear() }
    }

    /** Text the running emulator has shown this session (window titles, its notifications). */
    fun seenText(): List<String> = synchronized(seen) { seen.toList() }

    /**
     * From the accessibility service: an app came to the front, or posted a notification.
     * Returns the new session when an emulator just started one (so the service can open WalkThor).
     */
    fun onEvent(context: Context, event: AccessibilityEvent): Session? {
        if (!active.value) return null
        val pkg = event.packageName?.toString() ?: return null
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && onBottom(context, event)) {
            // WalkThor's screen: what shows there doesn't start or end a game.
            return null
        }
        if (pkg == context.packageName) return null
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // System UI, keyboards and overlays aren't apps you switch to; and apps you opened
                // from WalkThor's Apps tab sit on WalkThor's screen, beside the game.
                if (!isApp(context, pkg) || isOpenedHere(pkg)) return null
                val previous = lastFront
                lastFront = pkg
                if (isEmulator(context, pkg)) {
                    val current = session.value
                    // A new launch: a different emulator, or this one again after another app.
                    val started = if (current?.pkg != pkg || previous != pkg) {
                        end()
                        Session(pkg, label(context, pkg), System.currentTimeMillis()).also { session.value = it }
                    } else null
                    return started
                }
                // Another app came to the front (your frontend, the home screen): the game is over.
                if (session.value != null) end()
            }
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                // Only the running emulator's own notifications; everything else is ignored outright.
                if (session.value?.pkg != pkg) return null
                val n = event.parcelableData as? Notification
                val texts = buildList {
                    event.text.forEach { add(it.toString()) }
                    n?.extras?.let { e ->
                        e.getCharSequence(Notification.EXTRA_TITLE)?.let { add(it.toString()) }
                        e.getCharSequence(Notification.EXTRA_TEXT)?.let { add(it.toString()) }
                        e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.let { add(it.toString()) }
                    }
                }
                remember(texts, pkg, context)
            }
        }
        return null
    }

    /** The event happened on the bottom screen (WalkThor's), on a two-screen device. */
    private fun onBottom(context: Context, event: AccessibilityEvent): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 30) return false
        val bottom = runCatching { DisplayHelper.bottomDisplay(context)?.displayId }.getOrNull() ?: return false
        return event.displayId == bottom
    }

    private fun remember(texts: List<String>, pkg: String, context: Context) {
        val name = label(context, pkg)
        val useful = texts.map { it.trim() }.filter { t ->
            t.length in 3..160 && !t.equals(name, ignoreCase = true)
        }
        if (useful.isEmpty()) return
        synchronized(seen) {
            useful.forEach { t ->
                seen.remove(t)
                seen.addLast(t)
                while (seen.size > MAX_SEEN) seen.removeFirst()
            }
        }
        textTick.value++
    }

    /** Apps you marked as emulators (or not), overriding the automatic guess. */
    fun chosen(context: Context): Map<String, Boolean> =
        prefs(context).getStringSet("emuYes", emptySet())!!.associateWith { true } +
            prefs(context).getStringSet("emuNo", emptySet())!!.associateWith { false }

    fun setChosen(context: Context, pkg: String, isEmu: Boolean) {
        val p = prefs(context)
        val yes = p.getStringSet("emuYes", emptySet())!!.toMutableSet()
        val no = p.getStringSet("emuNo", emptySet())!!.toMutableSet()
        yes.remove(pkg); no.remove(pkg)
        if (isEmu != autoEmulator(context, pkg)) (if (isEmu) yes else no).add(pkg)
        p.edit().putStringSet("emuYes", yes).putStringSet("emuNo", no).apply()
        synchronized(emulatorCache) { emulatorCache.clear() }
        appCache.clear()
        // What's in front may count differently now.
        if (frontByDisplay.isNotEmpty()) {
            val bottom = runCatching { DisplayHelper.bottomDisplay(context)?.displayId }.getOrNull()
            val others = frontByDisplay.filterKeys { it != bottom }.values
            gameShowing.value = others.any { isGamePkg(context, it) }
            emulatorShowing.value = others.any { isEmulator(context, it) }
            val screenOn = context.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
            PlayToday.set(context, emulatorShowing.value && screenOn)
        }
    }

    /**
     * Emulators that draw on both screens themselves (3DS and DS): WalkThor knows these by a word
     * in their package or name, and keeps off their bottom screen unless you say otherwise.
     */
    private val BOTH_SCREENS = listOf("azahar", "citra", "lime3ds", "borked3ds", "mandarine", "pablomk7", "melonds", "drastic", "panda3ds", "noods", "seedlessds")

    /** The automatic guess for whether [pkg] uses both screens. */
    fun autoBothScreens(context: Context, pkg: String): Boolean {
        val label = runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")
        val hay = (pkg + " " + label).lowercase().replace(" ", "")
        return BOTH_SCREENS.any { it in hay }
    }

    /**
     * Whether emulator [pkg] uses both screens: then it still counts as a game (play time, memory
     * protection, pausing your home app, the overlay), but WalkThor stays off the bottom screen
     * while it plays: it doesn't open there, black it out, or put its cover over it.
     */
    fun usesBothScreens(context: Context, pkg: String): Boolean {
        val p = prefs(context)
        return if (p.contains("both.$pkg")) p.getBoolean("both.$pkg", false) else autoBothScreens(context, pkg)
    }

    fun setBothScreens(context: Context, pkg: String, on: Boolean) {
        val p = prefs(context).edit()
        if (on == autoBothScreens(context, pkg)) p.remove("both.$pkg") else p.putBoolean("both.$pkg", on)
        p.apply()
    }

    /** A game that uses both screens is in front (on either screen). */
    fun bothScreensGameShowing(context: Context): Boolean =
        frontByDisplay.values.any { isEmulator(context, it) && usesBothScreens(context, it) }

    /** Whether [pkg] is an emulator: your choice if you made one, else a guess from its names. */
    fun isEmulator(context: Context, pkg: String): Boolean = synchronized(emulatorCache) {
        emulatorCache.getOrPut(pkg) { chosen(context)[pkg] ?: autoEmulator(context, pkg) }
    }

    /** The automatic guess, from its package and app name. */
    fun autoEmulator(context: Context, pkg: String): Boolean {
        // A launcher (a frontend set as a home screen) isn't guessed to be one.
        if (pkg in launchers(context)) return false
        val p = pkg.lowercase()
        val l = label(context, pkg).lowercase()
        return KNOWN.any { it in p || it in l } ||
            pkg in com.nerfherder.walkthor.data.EsDeLaunch.packages(context) ||
            "emulator" in p || "emulator" in l ||
            p.split('.', '_').any { it.endsWith("emu") && it.length > 3 }
    }

    /** An app you can switch to (it has a home-screen icon), or an emulator. */
    /** The app last seen coming to the front on each screen (whatever the settings). */
    private val frontByDisplay = java.util.concurrent.ConcurrentHashMap<Int, String>()

    /** From the accessibility service: notes which app came to the front on which screen. */
    fun noteFront(context: Context, event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || android.os.Build.VERSION.SDK_INT < 30) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != context.packageName && !isApp(context, pkg)) return // keyboards, system overlays
        // WalkThor's own little windows over the game (the FPS pill, the bottom screen's cover)
        // aren't WalkThor coming to the front.
        if (pkg == context.packageName && event.className?.toString()?.let { it.startsWith("android.widget.") || it == "android.view.View" } == true) return
        val bottom = runCatching { DisplayHelper.bottomDisplay(context)?.displayId }.getOrNull()
        if (event.displayId != bottom) {
            val wasGame = frontByDisplay[event.displayId]?.let { isGamePkg(context, it) } == true
            if (isGamePkg(context, pkg)) {
                gameCovered = false
            } else {
                // Your frontend came forward over the game just as WalkThor opened or closed (Cocoon
                // does this): the game is still running underneath.
                val walkThorJustMoved = AppState.resumedDisplayId != null ||
                    android.os.SystemClock.elapsedRealtime() - AppState.appMovedAt < 4_000
                gameCovered = if (walkThorJustMoved) gameCovered || wasGame else false
            }
        }
        if (frontByDisplay[event.displayId] != pkg) {
            frontSince[event.displayId] = System.currentTimeMillis()
            // Kept, so that if Android closes WalkThor it still knows what's in front when it's back.
            if (event.displayId != bottom) runCatching {
                prefs(context).edit().putString("topFront", pkg).putInt("topFrontDisplay", event.displayId).putLong("topFrontBoot", bootStamp()).apply()
            }
        }
        frontByDisplay[event.displayId] = pkg
        val others = frontByDisplay.filterKeys { it != bottom }.values
        if (others.isNotEmpty()) {
            frontKnown.value = true
            gameShowing.value = others.any { isGamePkg(context, it) }
            val was = emulatorShowing.value
            emulatorShowing.value = others.any { isEmulator(context, it) }
            GameFocus.gameRunning.value = emulatorShowing.value
            if (emulatorShowing.value) runCatching { com.nerfherder.walkthor.ui.Frontend.noteGameSeen() }
            if (emulatorShowing.value != was) {
                runCatching { MemoryWatch.gameChanged(context, emulatorShowing.value) }
                runCatching { Lean.gameChanged(context, emulatorShowing.value) }
            }
        }
    }

    private val frontSince = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    private fun bootStamp() = (System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()) / 10_000L

    /**
     * WalkThor's service has just started again: Android only says what's in front when that
     * changes, so pick up what was in front on the game screen when WalkThor was last running
     * (since the device started). Without this, nothing that waits for a game (the FPS on the top
     * screen, for one) would know one's still there until you left it and came back.
     */
    fun restoreFront(context: Context) {
        if (frontByDisplay.isNotEmpty()) return
        val p = prefs(context)
        val pkg = p.getString("topFront", null) ?: return
        if (kotlin.math.abs(p.getLong("topFrontBoot", -9L) - bootStamp()) > 1L) return
        frontByDisplay[p.getInt("topFrontDisplay", 0)] = pkg
        frontKnown.value = true
        gameShowing.value = isGamePkg(context, pkg)
        emulatorShowing.value = isEmulator(context, pkg)
    }

    /**
     * The game was taken to have left the screen, but Android says it's still in front (a launcher
     * window appeared on its screen as the launcher restarted): back to playing, as far as WalkThor
     * goes (protection, the bottom screen, the drawer's tabs).
     */
    fun gameStillThere(c: Context, pkg: String) {
        val top = android.view.Display.DEFAULT_DISPLAY // the top screen
        frontByDisplay[top] = pkg
        val was = emulatorShowing.value
        gameShowing.value = true
        emulatorShowing.value = isEmulator(c, pkg) || emulatorShowing.value
        gameCovered = false
        if (!was && emulatorShowing.value) {
            runCatching { MemoryWatch.gameChanged(c, true) }
        }
        SwipeGestureService.instance?.get()?.let { s -> runCatching { BottomOff.gameFront(s) } }
    }

    /**
     * After WalkThor restarts with a game remembered as in front: checks (through AYN's helper,
     * one short command) that it's still running. If it isn't (it closed, or crashed, while
     * WalkThor was down), nothing's in front any more, and what follows a game closing happens:
     * your home app back, the bottom screen on, the game's end in the memory log.
     */
    fun checkRestoredFront(service: android.accessibilityservice.AccessibilityService) {
        val games = frontByDisplay.values.filter { isGamePkg(service, it) }.distinct()
        if (games.isEmpty()) return
        Thread({
            runCatching {
                Thread.sleep(2_500)
                if (!AynSystem.available()) return@runCatching
                val alive = games.any { pkg -> AynSystem.shell("pidof $pkg")?.trim()?.isNotEmpty() == true }
                if (alive) return@runCatching
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching {
                        // Still what was remembered (no newer window seen meanwhile)?
                        if (frontByDisplay.values.none { it in games }) return@runCatching
                        frontByDisplay.entries.removeAll { it.value in games }
                        val was = emulatorShowing.value
                        gameShowing.value = frontByDisplay.values.any { isGamePkg(service, it) }
                        emulatorShowing.value = frontByDisplay.values.any { isEmulator(service, it) }
                        gameCovered = false
                        MemoryWatch.noteFrom(service, "The game had closed while WalkThor was restarting")
                        games.forEach { MemoryWatch.gameEndedUnseen(service, it) }
                        if (was && !emulatorShowing.value) {
                            runCatching { MemoryWatch.gameChanged(service, false) }
                        }
                        runCatching { BottomOff.gameFront(service) }
                    }
                }
            }
        }, "WalkThor game check").start()
    }

    /**
     * The game app in front on the game screen (not the bottom one), and since when, as a session;
     * null when none is (or nothing's been seen there yet).
     */
    fun topGame(context: Context): Session? {
        val bottom = runCatching { DisplayHelper.bottomDisplay(context)?.displayId }.getOrNull()
        val (display, pkg) = frontByDisplay.entries.firstOrNull { it.key != bottom && isGamePkg(context, it.value) }?.toPair() ?: return null
        return Session(pkg, label(context, pkg), frontSince[display] ?: System.currentTimeMillis())
    }

    /** A game was in front on the top screen until your frontend came over it as WalkThor opened. */
    @Volatile var gameCovered = false

    /** The app last seen in front on [displayId], for Diagnostics. */
    fun frontOn(displayId: Int): String? = frontByDisplay[displayId]

    /** The screens [pkg] was last seen in front on. */
    fun screensOf(pkg: String): Set<Int> = frontByDisplay.filterValues { it == pkg }.keys.toSet()

    /** The apps in front on each screen, as last seen. */
    fun fronts(): List<String> = frontByDisplay.values.distinct()

    /** Whether the accessibility service has seen what's in front on the game screen yet. */
    val frontKnown = MutableStateFlow(false)
    /** One of your emulators (Settings → Emulators) is in front on the game screen. */
    val emulatorShowing = MutableStateFlow(false)
    /** A game (not Cocoon, a launcher or WalkThor itself) is in front on the game screen. */
    val gameShowing = MutableStateFlow(false)

    /**
     * Whether a game is in front on [displayId]: an emulator or another game app, not Cocoon, your
     * home screen or another frontend. Null when nothing has been seen there yet.
     */
    fun gameInFront(context: Context, displayId: Int): Boolean? {
        // Not seen yet (the service just started, e.g. after Android closed WalkThor mid-game).
        val pkg = frontByDisplay[displayId] ?: return null
        return isGamePkg(context, pkg)
    }

    @Volatile private var launcherCache: Pair<Long, Set<String>>? = null

    /**
     * Android Settings' stand-in home screen (shown only for a moment while the Thor starts up).
     * It makes Settings look like a home app, which it isn't: Settings opened on a screen is an
     * app you opened, not a home screen left behind.
     */
    fun isFallbackHome(info: android.content.pm.ActivityInfo): Boolean =
        info.name.endsWith("FallbackHome") || info.packageName == "com.android.settings"

    /** Every app that can be a home screen (looked up again at most once a minute). */
    private fun launchers(context: Context): Set<String> {
        val now = android.os.SystemClock.elapsedRealtime()
        launcherCache?.let { (at, set) -> if (now - at < 60_000) return set }
        val set = runCatching {
            context.packageManager.queryIntentActivities(
                android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0,
            ).filterNot { it.activityInfo?.let(::isFallbackHome) == true }.mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
        launcherCache = now to set
        return set
    }

    private fun isGamePkg(context: Context, pkg: String): Boolean {
        if (pkg == context.packageName) return false
        // Any launcher, not just the one set as the default home: the top screen's home app can be
        // a different one (a frontend, say), and a game it's not, unless you've said it's an emulator.
        if (pkg in launchers(context) && chosen(context)[pkg] != true) return false
        if (isEmulator(context, pkg)) return true
        val p = pkg.lowercase()
        val l = label(context, pkg).lowercase()
        return NOT_GAMES.none { it in p || it in l }
    }

    private val NOT_GAMES = listOf(
        "cocoon", "launcher", "frontend", "es-de", "es_de", "esde", "daijish", "beacon", "pegasus", "odin",
        "settings", "systemui", "android.vending", "play store", "files", "documentsui",
    )

    internal fun isApp(context: Context, pkg: String): Boolean = appCache.getOrPut(pkg) {
        // Home apps too: Android's own launcher has no icon of its own to open, but it coming to the
        // front (after a game closes, with your home app paused) is the game no longer being there.
        isEmulator(context, pkg) || pkg in launchers(context) ||
            runCatching { context.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
    }

    private fun label(context: Context, pkg: String): String = labelCache.getOrPut(pkg) {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    /**
     * What you've picked while playing in [pkg], most recent first: "r:<rom id>" for a game from your
     * ROMs folder, "g:<guide id>" for a guide (older entries without a prefix are guides).
     */
    fun recentEntries(context: Context, pkg: String): List<String> =
        prefs(context).getString("recent/$pkg", null)
            // Older lists held only guide ids, separated by commas.
            ?.let { raw -> if ('\u0001' in raw || raw.startsWith("r:") || raw.startsWith("g:")) raw.split('\u0001') else raw.split(',') }
            ?.filter { it.isNotBlank() }
            ?.map { if (it.startsWith("r:") || it.startsWith("g:")) it else "g:$it" } ?: emptyList()

    /** Guide ids you've picked in [pkg], most recent first. */
    fun recentGuides(context: Context, pkg: String): List<String> =
        recentEntries(context, pkg).filter { it.startsWith("g:") }.map { it.drop(2) }

    fun noteGuide(context: Context, pkg: String, bookId: String) = note(context, pkg, "g:$bookId")
    fun noteRom(context: Context, pkg: String, romId: String) = note(context, pkg, "r:$romId")

    private fun note(context: Context, pkg: String, entry: String) {
        val list = (listOf(entry) + recentEntries(context, pkg).filter { it != entry }).take(MAX_RECENT)
        // ROM file names can contain commas, so entries are separated by an unprintable character.
        prefs(context).edit().putString("recent/$pkg", list.joinToString("\u0001")).apply()
    }

    /** Forget a deleted guide everywhere. */
    fun forgetGuide(context: Context, bookId: String) {
        val p = prefs(context)
        val e = p.edit()
        p.all.keys.filter { it.startsWith("recent/") }.forEach { k ->
            val pkg = k.removePrefix("recent/")
            e.putString(k, recentEntries(context, pkg).filter { it != "g:$bookId" }.joinToString("\u0001"))
        }
        e.apply()
    }

    private val KNOWN = listOf(
        "dolphin", "retroarch", "ppsspp", "aethersx2", "nethersx2", "armsx2", "pcsx2", "duckstation", "swanstation",
        "citron", "yuzu", "sudachi", "suyu", "ryujinx", "torzu", "skyline", "citra", "lime3ds", "azahar",
        "melonds", "drastic", "mupen", "m64plus", "flycast", "redream", "vita3k", "cemu", "xenia", "ax360",
        "mgba", "snes9x", "nestopia", "fceumm", "epsxe", "fpse", "mame4droid", "scummvm", "dosbox", "yabasanshiro",
        "gearboy", "my boy", "john gba", "pizza boy", "rpcsx", "shadps4", "winlator", "gamehub", "mobox", "gamenative", "banananative", "banana native", "asterwake", "pluvia", "box64",
        "xendroid", "xenon", "rpcs3", "lemuroid", "emubox", "nostalgia", "kenji", "uzuy", "eggns", "egg ns",
    )
    private const val OPENED_HERE_MS = 6 * 60 * 60 * 1000L
}

/**
 * How long you've played today: the time one of your emulators has been in front on the game
 * screen with the screen on, added up per day (kept on this device only).
 */
object PlayToday {
    private const val PREFS = "play_today"
    @Volatile private var since = 0L

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

    /** An emulator is ([on]) or isn't in front with the screen on. */
    @Synchronized fun set(c: Context, on: Boolean) {
        val now = System.currentTimeMillis()
        if (on && since == 0L) since = now
        if (!on && since != 0L) {
            add(c, now - since)
            since = 0L
        }
    }

    private fun add(c: Context, ms: Long) {
        val p = prefs(c)
        val day = today()
        val before = if (p.getString("day", null) == day) p.getLong("ms", 0L) else 0L
        val total = before + ms.coerceAtLeast(0L)
        // The game started from WalkThor's games, if that's what this was.
        com.nerfherder.walkthor.data.GamePlays.addTime(c, ms)
        val e = p.edit().putString("day", day).putLong("ms", total).putLong("d$day", total)
        // Keep a week and a bit of days for Home's chart; drop older ones.
        val keep = (0..8).map { dayKey(it) }.toSet()
        p.all.keys.filter { it.startsWith("d2") && it.drop(1) !in keep }.forEach { e.remove(it) }
        e.apply()
    }

    /** "yyyyMMdd" for [back] days before today. */
    private fun dayKey(back: Int): String {
        val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -back) }
        return java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(cal.time)
    }

    /**
     * Minutes played on each of the last seven days, oldest first (today last, including the game
     * running now), with each day's weekday initial.
     */
    @Synchronized fun week(c: Context): List<Pair<String, Int>> {
        val p = prefs(c)
        val fmt = java.text.SimpleDateFormat("EEEEE", java.util.Locale.getDefault())
        return (6 downTo 0).map { back ->
            val key = dayKey(back)
            val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -back) }
            val mins = if (back == 0) minutes(c) else {
                // Days from before this was kept per day only have the one "day" entry.
                val ms = p.getLong("d$key", if (p.getString("day", null) == key) p.getLong("ms", 0L) else 0L)
                (ms / 60_000L).toInt()
            }
            fmt.format(cal.time) to mins
        }
    }

    /** Minutes played today so far (including the game running now). */
    @Synchronized fun minutes(c: Context): Int {
        val p = prefs(c)
        val stored = if (p.getString("day", null) == today()) p.getLong("ms", 0L) else 0L
        val running = if (since != 0L) System.currentTimeMillis() - since else 0L
        return ((stored + running) / 60_000L).toInt()
    }
}
