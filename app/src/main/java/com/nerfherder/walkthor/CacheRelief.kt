package com.nerfherder.walkthor

import android.content.Context
import android.os.SystemClock
import java.io.File

/**
 * "Protect games from memory closes": while a game is in front, clears Android's file cache (spare copies of
 * files kept in memory, which are always safe to throw away) before memory runs so low that
 * Android's memory killer closes the game. The killer kills the biggest thing it can when memory
 * runs short faster than that cache is given back, which in heavy games is usually the game,
 * though most of the memory "in use" was only cache.
 *
 * Every 3 seconds Keeper reads the free memory and the file cache (Active(file) + Inactive(file))
 * from /proc/meminfo, which needs nothing special. Only the clear itself goes through AYN's
 * system helper (as root): one write of 1 to /proc/sys/vm/drop_caches, which drops clean cache
 * only (nothing unsaved, and no files are touched). It clears only when it's worth it, as new
 * cache builds up since the last clear:
 *  - free under 2.5 GB with about 768 MB of new cache;
 *  - free under 1 GB with at least 128 MB;
 *  - free under 384 MB with at least 64 MB, or once anyway if nothing's been cleared for 2 minutes.
 * Small clears (the 384 MB and 1 GB rules) wait 15 seconds after the last clear, unless free memory
 * is under 200 MB: on a 12 GB Thor, Android keeps about 250 to 380 MB truly free by itself, so
 * otherwise the 384 MB rule fired every few seconds for little (and each clear can cost a hitch).
 *
 * The method and these numbers are from asa07-salihg's research into games closed by the memory
 * killer on the AYN Thor Max (DroidDeck issue #3324:
 * https://github.com/Droid-Deck/DroidDeck/issues/3324). Thank you!
 */
internal object CacheRelief {
    private const val MB = 1024L // /proc/meminfo is in kB
    private const val FALLBACK_MS = 120_000L
    /** How long small clears wait after the last one, unless free memory is very low. */
    private const val SMALL_GAP_MS = 15_000L

    /** File cache left after the last clear (kB), or -1 before the first look this game. */
    @Volatile private var base = -1L
    @Volatile private var lastClear = 0L

    private fun offFile(c: Context) = File(c.filesDir, "cache-relief-off")
    fun isOn(c: Context) = !offFile(c).exists()
    fun setOn(c: Context, on: Boolean) {
        runCatching { if (on) offFile(c).delete() else offFile(c).writeText("off") }
    }

    /** A new game: starts counting cache from now. */
    fun gameStarted() {
        base = -1L
        lastClear = SystemClock.uptimeMillis()
    }

    /** Free memory and file cache, in kB; null if they can't be read. */
    private fun read(): Pair<Long, Long>? = runCatching {
        var free = -1L; var active = -1L; var inactive = -1L
        File("/proc/meminfo").forEachLine { l ->
            fun v() = l.substringAfter(':').trim().substringBefore(' ').toLong()
            when {
                l.startsWith("MemFree:") -> free = v()
                l.startsWith("Active(file):") -> active = v()
                l.startsWith("Inactive(file):") -> inactive = v()
            }
        }
        if (free < 0 || active < 0 || inactive < 0) null else free to (active + inactive)
    }.getOrNull()

    /**
     * One look (Keeper, every 3 s while a game's in front and the helper's usable): clears the
     * cache if it's time. What it did, for the memory log, or null if it did nothing.
     */
    fun tick(c: Context): String? {
        if (!isOn(c)) return null
        val (free, cache) = read() ?: return null
        if (base < 0 || cache < base) base = cache
        val grown = cache - base
        val now = SystemClock.uptimeMillis()
        // Small clears: not straight after another one, unless free memory is very low.
        val soon = now - lastClear < SMALL_GAP_MS && free >= 200 * MB
        val why = when {
            soon && free < 2560 * MB && grown < 768 * MB -> return null
            free < 384 * MB && (grown >= 64 * MB || now - lastClear >= FALLBACK_MS) -> "free under 384 MB"
            free < 1024 * MB && grown >= 128 * MB -> "free under 1 GB"
            free < 2560 * MB && grown >= 768 * MB -> "free under 2.5 GB"
            else -> return null
        }
        AynSystem.shell("echo 1 > /proc/sys/vm/drop_caches") ?: return null
        lastClear = now
        val after = read()
        base = after?.second ?: cache
        val freed = after?.let { (it.first - free) / MB }
        return "Cleared the file cache ($why): free ${free / MB} MB" + when {
            after == null || freed == null -> ""
            freed >= 0 -> " → ${after.first / MB} MB (+$freed MB)"
            // The game took more in the same moment.
            else -> " → ${after.first / MB} MB (the game took more in the same moment)"
        }
    }
}
