package com.nerfherder.walkthor

import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch

/**
 * Stick light effects (Settings › General › Stick light effects): the lights take the colour of the
 * system you're on, pulse when a game starts, breathe amber on low battery in a game, fill green when
 * you plug in (and stay green once full), flash for a notification, drain with the close-all
 * countdown and blink twice for a new favorite. Each has its own switch; all are on to start with.
 *
 * Only the lights themselves change. Your colour (what [StickLights.color] and [StickLights.accent]
 * give, which every accent in WalkThor uses: the screens, the keyboard, the trackpad pointer, the
 * countdown, the performance overlay) and AYN's own settings are never touched; when no effect is
 * showing, the lights go back to your colour and brightness. With the lights off (or turned all the
 * way down), there are no effects either.
 */
object LightFx {
    enum class Effect(val key: String) {
        BROWSE("browse"),
        LAUNCH("launch"),
        BATTERY("battery"),
        CHARGING("charging"),
        NOTIFY("notify"),
        COUNTDOWN("countdown"),
        FAVORITE("favorite"),
    }

    private const val PREFS = "light_fx"
    private const val AMBER = 0xFFFF9000.toInt()
    private const val GREEN = 0xFF00FF00.toInt()
    private const val LAUNCH_MS = 1_800L

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isOn(c: Context, e: Effect) = prefs(c).getBoolean(e.key, true)
    fun set(c: Context, e: Effect, on: Boolean) {
        prefs(c).edit().putBoolean(e.key, on).apply()
        poke(c)
    }

    private lateinit var app: Context
    @Volatile private var started = false
    private val ticker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "WalkThor light effects").apply { isDaemon = true } }
    @Volatile private var tick: ScheduledFuture<*>? = null
    private val lock = Any()

    // What's going on (times from SystemClock.elapsedRealtime()).
    @Volatile private var browse: Int? = null
    @Volatile private var browseFrom: Int? = null
    @Volatile private var browseAt = 0L
    @Volatile private var launch: Pair<Int, Long>? = null
    @Volatile private var notify: Pair<Int, Long>? = null
    @Volatile private var favorite = 0L
    @Volatile private var countdown: Pair<Long, Long>? = null
    @Volatile private var battery = -1
    @Volatile private var charging: Boolean? = null
    @Volatile private var plugged = 0L

    /** What the lights were last sent by an effect; null while they show your own colour. */
    @Volatile private var shown: Pair<Int, Float>? = null

    /** True while an effect has the lights (StickLights then leaves the writing to this). */
    val active get() = shown != null

    private fun now() = android.os.SystemClock.elapsedRealtime()

    /** Called once by WalkThor's service: follows games coming and going (for low battery). */
    fun start(c: Context) {
        app = c.applicationContext
        if (started) return
        started = true
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        scope.launch {
            var was = false
            EmulatorWatch.emulatorShowing.collect { now ->
                // Back from a game: the colour of what you're on shows again.
                if (was && !now) held = false
                was = now
                poke(app)
            }
        }
    }

    // ---- what the rest of WalkThor tells it ----

    /** Colours by who asked (the games screen, the apps screen): the last one set shows. */
    private val browseBy = LinkedHashMap<String, Int>()

    /**
     * The games or apps screen ([who]) is on something of this (screen) colour, or null when it's
     * gone, not the one you're on, or has none. Moving to another one ends the hold after a launch.
     */
    fun browsing(c: Context, who: String, color: Int?) {
        val light = color?.let { forLights(it) }
        val next = synchronized(browseBy) {
            val had = browseBy[who]
            if (light == null) browseBy.remove(who) else { browseBy.remove(who); browseBy[who] = light }
            if (light != null && light != had) held = false
            browseBy.values.lastOrNull()
        }
        if (next == null) {
            // Nothing to show: wait a moment before going back to your colour, in case the other
            // screen is about to take over (Games to Apps let go before Apps takes hold, and the
            // lights went to your colour for a split second in between).
            if (browse != null && clearAt == 0L) {
                clearAt = now()
                ticker.schedule({ poke(app) }, CLEAR_WAIT_MS + 20, TimeUnit.MILLISECONDS)
            }
            return
        }
        clearAt = 0L
        if (next == browse) return
        browseFrom = browse
        browse = next
        browseAt = now()
        poke(c)
    }

    /** When browsing let go (0: it hasn't), for [CLEAR_WAIT_MS] before it's let go of. */
    @Volatile private var clearAt = 0L
    private const val CLEAR_WAIT_MS = 350L

    /**
     * After a launch, browsing colours wait (the bottom screen stays up while the game plays on
     * top, and the game isn't always known to be in front straight away) until you move to
     * something else or come back from the game.
     */
    @Volatile private var held = false

    /** A game is starting, from a bubble of this (screen) colour. */
    fun launched(c: Context, color: Int?) {
        launch = (color?.let { forLights(it) } ?: 0) to now()
        held = true
        poke(c)
    }

    /** A notification came in, with the app's colour (0: none). */
    fun notified(c: Context, color: Int) {
        notify = (forLights(color) ?: 0) to now()
        poke(c)
    }

    /** A game became a favorite. */
    fun favorited(c: Context) {
        favorite = now()
        poke(c)
    }

    /** The close-all countdown started ([ms] long), or (null) stopped. */
    fun countdown(c: Context, ms: Long?) {
        countdown = ms?.let { now() to it }
        poke(c)
    }

    /** The close-all countdown and its closing are over (or cancelled). */
    fun countdownOver() {
        if (countdown == null) return
        countdown = null
        if (::app.isInitialized) poke(app)
    }

    /** The battery: its level (0–100) and whether it's charging. */
    fun battery(c: Context, level: Int, charging: Boolean) {
        val was = this.charging
        battery = level
        this.charging = charging
        if (was == false && charging) plugged = now()
        if (was != charging || level <= 15 || level >= 100) poke(c)
    }

    /** Something changed (your colour or brightness, a switch, a wake): work out the lights again. */
    fun poke(c: Context) {
        if (!::app.isInitialized) app = c.applicationContext
        synchronized(lock) {
            if (tick == null || tick!!.isDone) tick = ticker.schedule({ step() }, 0, TimeUnit.MILLISECONDS)
        }
    }

    /** Writes whatever's showing again (after a wake, or AYN redrawing the lights). */
    fun rewrite(c: Context) {
        shown = shown?.let { it.first to -1f } // differs from anything, so it's written
        poke(c)
    }

    // ---- working it out ----

    private fun step() {
        val c = app
        val f = runCatching { frame(c) }.getOrNull()
        val pm = c.getSystemService(android.os.PowerManager::class.java)
        val awake = pm?.isInteractive != false
        when {
            f == null -> if (shown != null) { shown = null; StickLights.restoreBase(c) }
            !awake -> Unit // nothing to see; written again after the wake
            else -> {
                val out = f.color to (Math.round(f.level * 100) / 100f)
                if (out != shown) { shown = out; StickLights.writeEffect(out.first, out.second) }
            }
        }
        synchronized(lock) {
            tick = if (f != null && f.moving && awake) ticker.schedule({ step() }, if (f.quick) 60L else 140L, TimeUnit.MILLISECONDS) else null
        }
    }

    private class Frame(val color: Int, val level: Float, val moving: Boolean, val quick: Boolean)

    /** What the lights should show now, or null for your own colour. */
    private fun frame(c: Context): Frame? {
        if (!StickLights.available() || StickLights.demo) return null
        val base = StickLights.color(c)
        val level = StickLights.level(c)
        if (base == 0 || level <= 0.005f) return null
        val peak = (level + 0.35f).coerceAtMost(1f)
        val t = now()
        val inGame = EmulatorWatch.emulatorShowing.value
        // Browsing let go a while ago and nothing took over: back to your colour now.
        val ca = clearAt
        if (ca != 0L && t - ca >= CLEAR_WAIT_MS) {
            clearAt = 0L
            browseFrom = browse
            browse = null
            browseAt = t
        }

        var color = base
        var lvl = level
        var moving = false
        var quick = false
        var any = false

        // Browsing: the system's colour, eased in from the last one.
        val b = browse
        val launching = launch != null && isOn(c, Effect.LAUNCH)
        if (launching || held) Unit
        else if (isOn(c, Effect.BROWSE) && !inGame && b != null) {
            val k = ((t - browseAt) / 220f).coerceIn(0f, 1f)
            color = mix(browseFrom ?: base, b, k)
            if (k < 1f) { moving = true; quick = true }
            any = true
        } else if (isOn(c, Effect.BROWSE) && browseFrom != null && t - browseAt < 220) {
            // Leaving: back to your colour. (Only with the setting on: off, each game you moved to still
            // set this going, and the lights flashed the last one's colour.)
            color = mix(browseFrom!!, base, (t - browseAt) / 220f)
            moving = true; quick = true; any = true
        }

        // Charging: green once full (while plugged in), and a fill from dark when plugged in.
        if (isOn(c, Effect.CHARGING) && charging == true) {
            if (battery >= 100) { color = GREEN; any = true }
            val since = t - plugged
            if (since < 2_200) {
                val (cc, ll) = if (since < 1_600) GREEN to peak * ease(since / 1_600f)
                else mix(GREEN, color, (since - 1_600) / 600f) to lerp(peak, lvl, (since - 1_600) / 600f)
                color = cc; lvl = ll; moving = true; quick = true; any = true
            }
        }

        // Low battery in a game: a slow amber breath.
        if (isOn(c, Effect.BATTERY) && inGame && charging == false && battery in 0..15) {
            val p = ((t % 3_200) / 3_200f) * 2f * Math.PI.toFloat()
            color = AMBER
            lvl = maxOf(level, 0.35f) * (0.2f + 0.8f * (0.5f - 0.5f * kotlin.math.cos(p)))
            moving = true; any = true
        }

        // Favorite: off and on twice.
        val fav = t - favorite
        if (isOn(c, Effect.FAVORITE) && fav in 0..600) {
            if (fav in 0..120 || fav in 240..360) lvl = 0f else lvl = maxOf(lvl, peak)
            moving = true; quick = true; any = true
        }

        // Notification: two quick flashes in its colour.
        notify?.let { (nc, at) ->
            val s = t - at
            if (isOn(c, Effect.NOTIFY) && s in 0..900) {
                val hump = when {
                    s < 300 -> kotlin.math.sin(s / 300f * Math.PI).toFloat()
                    s < 400 -> 0f
                    s < 700 -> kotlin.math.sin((s - 400) / 300f * Math.PI).toFloat()
                    else -> 0f
                }
                color = if (s < 700) (if (nc != 0) nc else base) else color
                lvl = if (s < 700) lerp(lvl * 0.3f, peak, hump) else lvl
                moving = true; quick = true; any = true
            } else if (s > 900) notify = null
        }

        // A game starting: from the system's colour, a slow fade to yours (at your brightness).
        launch?.let { (lc, at) ->
            val s = t - at
            if (isOn(c, Effect.LAUNCH) && s in 0..LAUNCH_MS) {
                val from = if (lc != 0) lc else color
                color = mix(from, base, ease(s.toFloat() / LAUNCH_MS))
                lvl = level
                moving = true; quick = true; any = true
            } else if (s > LAUNCH_MS) launch = null
        }

        // Close all: the lights drain with the countdown (and stay dark while closing).
        countdown?.let { (at, ms) ->
            if (isOn(c, Effect.COUNTDOWN)) {
                val k = ((t - at).toFloat() / ms).coerceIn(0f, 1f)
                lvl = level * (1f - k)
                if (k < 1f) { moving = true; quick = true }
                any = true
            }
        }

        if (!any) { browseFrom = null; return null }
        return Frame(color, lvl.coerceIn(0f, 1f), moving, quick)
    }

    private fun ease(k: Float) = k.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k.coerceIn(0f, 1f)
    private fun mix(a: Int, b: Int, k: Float): Int {
        val q = k.coerceIn(0f, 1f)
        fun ch(s: Int) = Math.round(((a shr s) and 0xFF) * (1 - q) + ((b shr s) and 0xFF) * q)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /**
     * A colour as the lights should show it, or null for greys (no colour of their own to show).
     * The lights' LEDs make any trace of a second or third colour show strongly (Nintendo's red,
     * with a little blue in it, glows pink), so the colour is made pure: its weakest channel off,
     * its strongest full, and the one between turned down the way WalkThor's own light colours
     * are (screen yellow #FFC21A is #FF9000 on the lights), with tiny traces dropped.
     */
    fun forLights(color: Int): Int? {
        if (color == 0) return null
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        if (hsv[1] < 0.25f) return null
        val pure = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        fun ch(v: Int): Int {
            val k = Math.pow(v / 255.0, 1.8)
            return if (k < 0.06) 0 else Math.round(k * 255).toInt()
        }
        return (0xFF shl 24) or (ch((pure shr 16) and 0xFF) shl 16) or (ch((pure shr 8) and 0xFF) shl 8) or ch(pure and 0xFF)
    }
}
