package com.nerfherder.walkthor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar

/**
 * The extras your avatar earns by playing: a crown when one game passes 50 hours, a scarf for
 * games on five systems, a party hat after a year with WalkThor, a night cap for playing past
 * 2 AM, shades for seven days in a row, and a star for 100 hours in all. Then a halo for 30 days in a row, a retro visor for games on ten systems, and a Santa hat
 * for playing in the last two weeks of December. Earned once, kept for
 * good. Each new one is celebrated on the top screen (as achievements: see AchievementToast). What's already in
 * your play history counts; the late night and the days in a row count from when they're noticed.
 */
object AvatarUnlocks {
    enum class Unlock(val key: String, val extra: Int, val title: String, val how: String) {
        CROWN("crown", 6, "Crown", "50 h in one game"),
        SCARF("scarf", 7, "Scarf", "Games on 5 systems"),
        PARTY("party", 8, "Party hat", "A year with WalkThor"),
        NIGHTCAP("nightcap", 9, "Night cap", "Play past 2 AM"),
        SHADES("shades", 10, "Shades", "Play 7 days in a row"),
        STAR("star", 11, "Star", "100 h in all"),
        HALO("halo", 18, "Halo", "Play 30 days in a row"),
        VISOR("visor", 19, "Retro visor", "Games on 10 systems"),
        SANTA("santa", 20, "Santa hat", "Play in late December"),
    }

    private const val PREFS = "avatar_unlocks"
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** What you've earned (by key). */
    val earned = MutableStateFlow<Set<String>>(emptySet())
    @Volatile private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        earned.value = prefs(c).getStringSet("earned", emptySet()).orEmpty()
    }

    /** Extras in [Avatars.EXTRAS] you can wear (the regular ones, and the earned ones). */
    fun wearable(): Set<Int> = Unlock.entries.filter { it.key in earned.value }.map { it.extra }.toSet()

    fun isLocked(extra: Int) = extra in Avatars.EARNED_EXTRAS && extra !in wearable()

    fun unlockFor(extra: Int) = Unlock.entries.firstOrNull { it.extra == extra }

    private fun earn(c: Context, u: Unlock, why: String) {
        if (u.key in earned.value) return
        earned.value = earned.value + u.key
        prefs(c).edit().putStringSet("earned", earned.value).apply()
        // (Celebrated as an achievement, with its coins: see Achievements and AchievementToast.)
        Achievements.byKey(u.key)?.let { Achievements.award(c, it, why) }
    }

    /** How far along the extras are, for the achievements' progress. */
    data class Progress(val topHours: Int, val totalHours: Int, val systems: Int, val streak: Int)

    fun progress(c: Context): Progress {
        val p = prefs(c)
        return Progress(p.getInt("topHours", 0), p.getInt("totalHours", 0), p.getInt("systems", 0), streak(c))
    }

    /** Looks at your play so far ([games]: your library, for names and systems). */
    fun check(c: Context, games: List<Rom>) {
        load(c)
        val hour = 3_600_000L
        val times = games.map { it to GamePlays.playTime(c, it) }
        times.maxByOrNull { it.second }?.takeIf { it.second >= 50 * hour }?.let { (g, _) -> earn(c, Unlock.CROWN, "${g.title} passed 50 hours") }
        val systems = games.filter { GamePlays.playTime(c, it) > 0 || GamePlays.lastPlayed(c, it) > 0 }.map { it.look }.distinct()
        if (systems.size >= 5) earn(c, Unlock.SCARF, "You’ve played games on ${systems.size} systems")
        if (systems.size >= 10) earn(c, Unlock.VISOR, "Games on ${systems.size} systems")
        if (times.sumOf { it.second } >= 100 * hour) earn(c, Unlock.STAR, "100 hours of games, all told")
        val installed = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).firstInstallTime }.getOrDefault(System.currentTimeMillis())
        if (System.currentTimeMillis() - installed >= 365L * 24 * hour) earn(c, Unlock.PARTY, "A year with WalkThor")
        val p = prefs(c)
        p.edit().putInt("topHours", ((times.maxOfOrNull { it.second } ?: 0L) / hour).toInt())
            .putInt("totalHours", (times.sumOf { it.second } / hour).toInt()).putInt("systems", systems.size).apply()
        if (p.getBoolean("lateNight", false)) earn(c, Unlock.NIGHTCAP, "Playing past 2 AM")
        val run = streak(c)
        if (run >= 7) earn(c, Unlock.SHADES, "Seven days of games in a row")
        if (run >= 30) earn(c, Unlock.HALO, "Thirty days of games in a row")
        if (p.getBoolean("holidays", false)) earn(c, Unlock.SANTA, "Playing over the holidays")
        // And the rest of the achievements.
        Achievements.check(c, games)
    }

    /** A session of play just ended (from [start] until now): its days, and whether it went past 2 AM. */
    fun played(c: Context, start: Long, end: Long = System.currentTimeMillis()) {
        if (end <= start) return
        val p = prefs(c)
        val e = p.edit()
        val cal = Calendar.getInstance()
        // Past 2 AM (and before 5): any minute of it, checked every quarter of an hour, and at the end.
        var t = start
        var late = p.getBoolean("lateNight", false)
        while (t <= end && !late) {
            cal.timeInMillis = t
            if (cal.get(Calendar.HOUR_OF_DAY) in 2..4) late = true
            t += 15 * 60_000L
        }
        cal.timeInMillis = end
        if (cal.get(Calendar.HOUR_OF_DAY) in 2..4) late = true
        if (late) e.putBoolean("lateNight", true)
        // In the last two weeks of December (the 18th on).
        for (x in listOf(start, end)) {
            cal.timeInMillis = x
            if (cal.get(Calendar.MONTH) == Calendar.DECEMBER && cal.get(Calendar.DAY_OF_MONTH) >= 18) e.putBoolean("holidays", true)
        }
        // The days it touched (the last few weeks of them are kept).
        val days = p.getStringSet("days", emptySet()).orEmpty().toMutableSet()
        days += dayOf(start); days += dayOf(end)
        e.putStringSet("days", days.mapNotNull { it.toIntOrNull() }.sortedDescending().take(40).map { it.toString() }.toSet())
        e.apply()
    }

    private fun dayOf(t: Long): String = (Math.floorDiv(t + java.util.TimeZone.getDefault().getOffset(t), 86_400_000L)).toString()

    /** The longest run of days in a row with play. */
    internal fun streak(c: Context): Int {
        val days = prefs(c).getStringSet("days", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.sorted()
        var best = 0; var run = 0; var last = Long.MIN_VALUE
        for (d in days) { run = if (d == last + 1) run + 1 else 1; last = d; best = maxOf(best, run) }
        return best
    }
}
