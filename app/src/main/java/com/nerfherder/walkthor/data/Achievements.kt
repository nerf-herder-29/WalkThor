package com.nerfherder.walkthor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar

/**
 * Achievements: small goals met by playing and using WalkThor, each worth coins to spend in the
 * avatar store (Your avatar › Outfit, Backdrop, Buddy, Effect). The extras you earn (see
 * AvatarUnlocks) are achievements too. A new one slides up on the top screen (AchievementToast);
 * they're all listed in the avatar builder's Achievements tab. Kept on the Thor only.
 *
 * Your play so far counts: the first time they're checked, everything already done is earned
 * quietly, with one note on the top screen for all of them.
 */
object Achievements {
    enum class Group(val title: String) { EXTRAS("EXTRAS FOR YOUR AVATAR"), PLAYING("PLAYING"), LIBRARY("YOUR LIBRARY"), WALKTHOR("WALKTHOR") }

    /**
     * One achievement: [title], [how] to earn it (short, for lists), [coins] it gives, its [group],
     * the extra it unlocks ([extra], 0 for none), and [goal] for its progress ("12 of 30"), in [unit].
     */
    enum class A(val key: String, val title: String, val how: String, val coins: Int, val group: Group, val extra: Int = 0, val goal: Int = 1, val unit: String = "") {
        // Extras (the keys are AvatarUnlocks'.)
        CROWN("crown", "Crown", "50 hours in one game", 100, Group.EXTRAS, 6, 50, "h"),
        SCARF("scarf", "Scarf", "Games on 5 systems", 50, Group.EXTRAS, 7, 5, "systems"),
        VISOR("visor", "Retro visor", "Games on 10 systems", 100, Group.EXTRAS, 19, 10, "systems"),
        PARTY("party", "Party hat", "A year with WalkThor", 100, Group.EXTRAS, 8, 365, "days"),
        NIGHTCAP("nightcap", "Night cap", "Play past 2 AM", 25, Group.EXTRAS, 9),
        SHADES("shades", "Shades", "Play 7 days in a row", 50, Group.EXTRAS, 10, 7, "days"),
        HALO("halo", "Halo", "Play 30 days in a row", 150, Group.EXTRAS, 18, 30, "days"),
        STAR("star", "Star", "100 hours in all", 150, Group.EXTRAS, 11, 100, "h"),
        SANTA("santa", "Santa hat", "Play in late December", 25, Group.EXTRAS, 20),
        // Playing.
        FIRST("first", "Press start", "Start a game from WalkThor", 10, Group.PLAYING),
        MARATHON("marathon", "Marathon", "One session of 4 hours", 50, Group.PLAYING, goal = 4, unit = "h"),
        EARLY("early", "Early bird", "Play between 5 and 7 AM", 25, Group.PLAYING),
        DOUBLE("double", "Double feature", "Two games in one night", 10, Group.PLAYING, goal = 2, unit = "games"),
        TRIPLE("triple", "Triple feature", "Three games in one night", 25, Group.PLAYING, goal = 3, unit = "games"),
        WEEKEND("weekend", "Weekend warrior", "6 hours over one weekend", 50, Group.PLAYING, goal = 6, unit = "h"),
        COMEBACK("comeback", "Welcome back", "Play a game you’d left for a year", 25, Group.PLAYING),
        EXPLORER("explorer", "Explorer", "Play 25 different games", 50, Group.PLAYING, goal = 25, unit = "games"),
        CENTURY("century", "Century", "Start 100 games", 50, Group.PLAYING, goal = 100, unit = "starts"),
        THOUSAND("thousand", "A thousand starts", "Start 1,000 games", 100, Group.PLAYING, goal = 1000, unit = "starts"),
        FUMES("fumes", "Running on fumes", "Play down to 5% battery", 25, Group.PLAYING),
        // Your library.
        SHELF("shelf", "Bookshelf", "50 games in your library", 25, Group.LIBRARY, goal = 50, unit = "games"),
        ARCHIVE("archive", "Archivist", "500 games in your library", 75, Group.LIBRARY, goal = 500, unit = "games"),
        FOLDER("folder", "Sorted", "Make a folder", 10, Group.LIBRARY),
        ART("art", "Art director", "Pick your own picture for a game", 10, Group.LIBRARY),
        SHOTS("shots", "Shutterbug", "Take 10 Shots", 25, Group.LIBRARY, goal = 10, unit = "shots"),
        CLIP("clip", "Director", "Save a Clip", 25, Group.LIBRARY),
        // WalkThor.
        LOOK("look", "Looking good", "Make your avatar your own", 10, Group.WALKTHOR),
        SAYIT("sayit", "Said and done", "Use Say it 10 times", 25, Group.WALKTHOR, goal = 10, unit = "times"),
        DRESSUP("dressup", "Dress-up", "Wear 5 different extras", 10, Group.WALKTHOR, goal = 5, unit = "extras"),
        SHOPPER("shopper", "Treat yourself", "Buy something in the avatar store", 10, Group.WALKTHOR),
        SPENDER("spender", "Big spender", "Spend 1,000 coins", 50, Group.WALKTHOR, goal = 1000, unit = "coins"),
        ALL("all", "Completionist", "Earn every other achievement", 250, Group.WALKTHOR, goal = 31, unit = ""),
    }

    /** A note for the top screen: one achievement, or ([count] > 1) all those already earned at once. */
    data class Toast(val a: A?, val why: String?, val coins: Int, val count: Int = 1)

    private const val PREFS = "achievements"
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Earned: key → when. */
    val earned = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** Coins to spend (all earned, less what's been spent). */
    val coins = MutableStateFlow(0)
    /** Store items you own ("outfit:2"); the first of each list is always yours. */
    val owned = MutableStateFlow<Set<String>>(emptySet())
    /** Notes still to show on the top screen, oldest first. */
    val toasts = MutableStateFlow<List<Toast>>(emptyList())
    /** Progress of each (by key), as of the last look. */
    val progress = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** The achievement you're on in the avatar builder (shown large on the top screen), or null. */
    val focus = MutableStateFlow<A?>(null)

    @Volatile private var loaded = false
    /** While earning what was already done (the first look): no notes, one summary after. */
    @Volatile private var quiet = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        earned.value = p.getStringSet("earned", emptySet()).orEmpty().mapNotNull { e ->
            val k = e.substringBefore(':'); val t = e.substringAfter(':', "").toLongOrNull() ?: return@mapNotNull null
            k to t
        }.toMap()
        owned.value = p.getStringSet("owned", emptySet()).orEmpty()
        refreshCoins(c)
        refreshProgress(c)
    }

    private fun refreshCoins(c: Context) {
        val got = A.entries.filter { it.key in earned.value }.sumOf { it.coins }
        coins.value = (got - prefs(c).getInt("spent", 0)).coerceAtLeast(0)
    }

    fun byKey(key: String) = A.entries.firstOrNull { it.key == key }

    /** Earns [a] (once), with [why] for its note. */
    @Synchronized
    fun award(c: Context, a: A, why: String? = null) {
        load(c)
        if (a.key in earned.value) return
        earned.value = earned.value + (a.key to System.currentTimeMillis())
        prefs(c).edit().putStringSet("earned", earned.value.map { "${it.key}:${it.value}" }.toSet()).apply()
        refreshCoins(c)
        if (!quiet) toasts.value = toasts.value + Toast(a, why, a.coins)
        if (a != A.ALL && earned.value.size >= A.entries.size - 1) award(c, A.ALL, "Every achievement there is")
        refreshProgress(c)
    }

    /** The top screen showed the first note. */
    fun shown() { toasts.value = toasts.value.drop(1) }

    // ---- What's been done (kept as counts and flags) ----

    private fun count(c: Context, key: String, by: Int = 1): Int {
        val p = prefs(c)
        val n = p.getInt("n:$key", 0) + by
        p.edit().putInt("n:$key", n).apply()
        return n
    }
    private fun n(c: Context, key: String) = prefs(c).getInt("n:$key", 0)

    /** A game was just started from WalkThor; [last]: when it was played before (0: never). */
    fun launched(c: Context, last: Long) {
        load(c)
        val n = count(c, "launches")
        award(c, A.FIRST)
        if (n >= 100) award(c, A.CENTURY, "Your 100th game started")
        if (n >= 1000) award(c, A.THOUSAND, "Your 1,000th game started")
        if (last > 0 && System.currentTimeMillis() - last >= 365L * DAY) award(c, A.COMEBACK, "Back after more than a year")
        refreshProgress(c)
    }

    /** A session of [id] ran from [start] to [end]. */
    fun session(c: Context, id: String, start: Long, end: Long) {
        load(c)
        val p = prefs(c)
        val e = p.edit()
        val ms = end - start
        // The longest, in minutes.
        if (ms / 60_000 > p.getInt("longestMin", 0)) e.putInt("longestMin", (ms / 60_000).toInt())
        if (ms >= 4 * HOUR) award(c, A.MARATHON, "Four hours in one go")
        val cal = Calendar.getInstance().apply { timeInMillis = start }
        if (cal.get(Calendar.HOUR_OF_DAY) in 5..6) award(c, A.EARLY, "Playing before 7 AM")
        // A night: 6 PM to 6 AM, named by the day it started.
        val h = cal.get(Calendar.HOUR_OF_DAY)
        if (h >= 18 || h < 6) {
            val night = dayOf(start - 6 * HOUR)
            val was = p.getString("night", "").orEmpty()
            val games = if (was.substringBefore('|') == night.toString()) was.substringAfter('|', "").split(',').filter { it.isNotEmpty() }.toSet() else emptySet()
            val now = games + id.hashCode().toString()
            e.putString("night", "$night|${now.joinToString(",")}")
            e.putInt("bestNight", maxOf(p.getInt("bestNight", 0), now.size))
            if (now.size >= 2) award(c, A.DOUBLE, "Two games in one night")
            if (now.size >= 3) award(c, A.TRIPLE, "Three games in one night")
        }
        // A weekend: Saturday and Sunday, named by the Saturday.
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) {
            val sat = dayOf(start) - if (dow == Calendar.SUNDAY) 1 else 0
            val was = p.getString("weekend", "").orEmpty()
            val total = (if (was.substringBefore('|') == sat.toString()) was.substringAfter('|', "0").toLongOrNull() ?: 0L else 0L) + ms
            e.putString("weekend", "$sat|$total")
            e.putInt("bestWeekendMin", maxOf(p.getInt("bestWeekendMin", 0), (total / 60_000).toInt()))
            if (total >= 6 * HOUR) award(c, A.WEEKEND, "Six hours this weekend")
        }
        e.apply()
        // Down to 5% (or less) by the end of it.
        val level = runCatching {
            val i = c.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val l = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val s = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (l < 0 || s <= 0) 100 else l * 100 / s
        }.getOrDefault(100)
        if (level <= 5) award(c, A.FUMES, "Played down to $level%")
        refreshProgress(c)
    }

    fun madeFolder(c: Context) = award(c, A.FOLDER, "Your first folder")
    fun pickedArt(c: Context) = award(c, A.ART, "A picture of your own")
    fun tookShot(c: Context) { if (count(c, "shots") >= 10) award(c, A.SHOTS, "Ten Shots taken"); refreshProgress(c) }
    fun savedClip(c: Context) = award(c, A.CLIP, "Your first Clip")
    fun saidIt(c: Context) { if (count(c, "sayit") >= 10) award(c, A.SAYIT, "Ten times with Say it"); refreshProgress(c) }

    /** Your avatar changed to [a]. */
    fun changedAvatar(c: Context, a: com.nerfherder.walkthor.data.Avatar) {
        if (a != com.nerfherder.walkthor.data.Avatar()) award(c, A.LOOK, "A face of your own")
        if (a.extra != 0) {
            val p = prefs(c)
            val worn = p.getStringSet("worn", emptySet()).orEmpty() + a.extra.toString()
            p.edit().putStringSet("worn", worn).apply()
            if (worn.size >= 5) award(c, A.DRESSUP, "Five extras tried on")
            refreshProgress(c)
        }
    }

    // ---- The avatar store ----

    fun isOwned(kind: String, i: Int) = i == 0 || "$kind:$i" in owned.value

    /** Buys [kind] [i] for [price] coins; false if there aren't enough. */
    @Synchronized
    fun buy(c: Context, kind: String, i: Int, price: Int): Boolean {
        load(c)
        if (isOwned(kind, i)) return true
        if (coins.value < price) return false
        val p = prefs(c)
        val spent = p.getInt("spent", 0) + price
        owned.value = owned.value + "$kind:$i"
        p.edit().putInt("spent", spent).putStringSet("owned", owned.value).apply()
        refreshCoins(c)
        award(c, A.SHOPPER, "Your first thing from the store")
        if (spent >= 1000) award(c, A.SPENDER, "1,000 coins spent")
        refreshProgress(c)
        return true
    }

    // ---- Looking at the library and play history ----

    /**
     * Looks at your library and play so far ([games]), alongside AvatarUnlocks.check. The first
     * time, all that's already done is earned at once, with one note for the lot.
     */
    fun check(c: Context, games: List<Rom>) {
        load(c)
        val p = prefs(c)
        val first = !p.getBoolean("seeded", false)
        val before = earned.value.keys
        if (first) quiet = true
        try {
            // Extras earned before there were achievements.
            AvatarUnlocks.earned.value.forEach { k -> byKey(k)?.let { award(c, it) } }
            val real = games.filter { !GameFolders.isFolder(it) }
            val played = real.count { GamePlays.playTime(c, it) > 0 || GamePlays.lastPlayed(c, it) > 0 }
            p.edit().putInt("library", real.size).putInt("played", played).apply()
            if (played >= 25) award(c, A.EXPLORER, "25 different games played")
            if (real.size >= 50) award(c, A.SHELF, "50 games in your library")
            if (real.size >= 500) award(c, A.ARCHIVE, "500 games in your library")
            if (GameFolders.all.value.isNotEmpty()) award(c, A.FOLDER)
            if (Avatars.current.value != Avatar()) award(c, A.LOOK)
            // The longest session in the history kept (each game's last few).
            val longest = real.maxOfOrNull { g -> GamePlays.sessions(c, g.id).maxOfOrNull { it.ms } ?: 0L } ?: 0L
            if (longest / 60_000 > p.getInt("longestMin", 0)) p.edit().putInt("longestMin", (longest / 60_000).toInt()).apply()
            if (longest >= 4 * HOUR) award(c, A.MARATHON, "Four hours in one go")
            // Started before (from the play history): counts as a first start.
            if (games.any { GamePlays.lastPlayed(c, it) > 0 }) award(c, A.FIRST)
        } finally {
            if (first) {
                quiet = false
                p.edit().putBoolean("seeded", true).apply()
                val new = A.entries.filter { it.key in earned.value && it.key !in before }
                if (new.size == 1) toasts.value = toasts.value + Toast(new[0], "From your play so far", new[0].coins)
                else if (new.size > 1) toasts.value = toasts.value + Toast(null, null, new.sumOf { it.coins }, new.size)
            }
        }
        refreshProgress(c)
    }

    /** Works out each one's progress for the lists. */
    fun refreshProgress(c: Context) {
        val p = prefs(c)
        val u = AvatarUnlocks.progress(c)
        val installed = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).firstInstallTime }.getOrDefault(System.currentTimeMillis())
        val m = HashMap<String, Int>()
        m[A.CROWN.key] = u.topHours; m[A.STAR.key] = u.totalHours
        m[A.SCARF.key] = u.systems; m[A.VISOR.key] = u.systems
        m[A.SHADES.key] = u.streak; m[A.HALO.key] = u.streak
        m[A.PARTY.key] = ((System.currentTimeMillis() - installed) / DAY).toInt()
        m[A.MARATHON.key] = p.getInt("longestMin", 0) / 60
        m[A.DOUBLE.key] = p.getInt("bestNight", 0); m[A.TRIPLE.key] = p.getInt("bestNight", 0)
        m[A.WEEKEND.key] = p.getInt("bestWeekendMin", 0) / 60
        m[A.EXPLORER.key] = p.getInt("played", 0)
        m[A.CENTURY.key] = n(c, "launches"); m[A.THOUSAND.key] = n(c, "launches")
        m[A.SHELF.key] = p.getInt("library", 0); m[A.ARCHIVE.key] = p.getInt("library", 0)
        m[A.SHOTS.key] = n(c, "shots"); m[A.SAYIT.key] = n(c, "sayit")
        m[A.DRESSUP.key] = p.getStringSet("worn", emptySet()).orEmpty().size
        m[A.SPENDER.key] = p.getInt("spent", 0)
        m[A.ALL.key] = earned.value.keys.count { it != A.ALL.key }
        progress.value = m
    }

    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    private fun dayOf(t: Long): Long = Math.floorDiv(t + java.util.TimeZone.getDefault().getOffset(t), DAY)
}
