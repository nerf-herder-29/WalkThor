package com.nerfherder.walkthor

import android.content.Context
import com.nerfherder.walkthor.data.Rom
import com.nerfherder.walkthor.data.look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Room for heavy games (Switch 2, Switch, PS2, PS3, Wii U, Xbox 360, PC games). In a report from a
 * Thor with 12 GB, a Switch 2 game was closed by Android's memory killer within minutes whenever it
 * started with other apps still in memory (3 to 5 GB free), during a burst where the game took
 * several GB in a second or two; started with about 6.5 GB free, it played on. So, with "Protect
 * games from memory closes" on and AYN's system helper usable:
 *  - [beforeGame]: just before such a game starts, the file cache is cleared and memory compacted
 *    (so the game's big allocations find room);
 *  - it leaves a note for Keeper ([heavyFile]) so the file cache is kept lower all game, and looked
 *    at twice a second for the first minutes, when games load the most (see CacheRelief).
 *
 * And, only if you switch it on ("Keep the game through memory emergencies"), [spareOnScreen]: while
 * a game is in front, Android's memory killer is set to close only apps in the background, never
 * what's on either screen (it ships able to close even the game in its most serious emergencies).
 * Taken off again as the game ends, and whenever WalkThor starts with no game in front.
 */
object MemoryRoom {
    /** Systems whose games load a lot at once. */
    private val HEAVY = setOf("switch", "switch2", "ps2", "ps3", "ps4", "wiiu", "xbox", "xbox360", "windows")

    fun isHeavy(system: String) = system in HEAVY

    /** Keeper's note that the game starting now is a heavy one (and when it started). */
    internal fun heavyFile(c: Context) = File(c.filesDir, "heavy-game")

    /**
     * Just before [rom] starts: for a heavy game, makes room (at most about 2.5 s, so the game
     * isn't kept waiting long). Notes it for Keeper either way.
     */
    suspend fun beforeGame(c: Context, rom: Rom) = withContext(Dispatchers.IO) {
        val heavy = isHeavy(rom.look)
        runCatching { if (heavy) heavyFile(c).writeText(rom.look) else heavyFile(c).delete() }
        if (!heavy || !CacheRelief.isOn(c)) return@withContext
        // On its own thread, waited for at most 2.5 s: the game starts then whatever's left to do.
        val work = Thread({
            runCatching {
                if (!AynSystem.available()) return@Thread
                val before = freeMb()
                // (Short commands: the helper cuts long ones off.)
                AynSystem.shell("sync; echo 3 > /proc/sys/vm/drop_caches")
                AynSystem.shell("echo 1 > /proc/sys/vm/compact_memory")
                // (Apps idling in the background are no longer closed here: Android's "kill all
                // background apps" finishes its kills a moment after it returns, and the game's own
                // app, idling from last time, was closed just as its shortcut started it again.
                // The memory killer closes idle apps first anyway.)
                val after = freeMb()
                MemoryWatch.noteFrom(c, "Made room for a heavy game: cleared the file cache, compacted memory: free $before MB → $after MB")
            }
        }, "WalkThor room for a game")
        work.start()
        runCatching { work.join(2_500) }
    }

    /** Free memory now (MemFree), in MB. */
    private fun freeMb(): Long = runCatching {
        File("/proc/meminfo").useLines { s -> s.first { it.startsWith("MemFree:") } }.substringAfter(':').trim().substringBefore(' ').toLong() / 1024
    }.getOrDefault(-1L)

    // ---- Keep the game through memory emergencies (off unless you switch it on) ----

    private fun onFile(c: Context) = File(c.filesDir, "spare-on-screen")
    /** That it's applied now (so it can be taken off, even after WalkThor was closed mid-game). */
    private fun appliedFile(c: Context) = File(c.filesDir, "spare-on-screen-applied")

    fun spareOn(c: Context) = onFile(c).exists()
    fun setSpareOn(c: Context, on: Boolean) {
        runCatching { if (on) onFile(c).writeText("on") else onFile(c).delete() }
        if (!on) Thread({ spareOnScreen(c, false) }, "WalkThor memory killer").start()
    }

    private fun prop(key: String) = AynSystem.shell("getprop persist.device_config.lmkd_native.$key")?.trim().orEmpty()

    /** Repeats [check] for up to about 3 s (Android copies the change to the memory killer a moment later). */
    private fun waitFor(check: () -> Boolean): Boolean {
        repeat(15) { if (check()) return true; Thread.sleep(200) }
        return false
    }

    /**
     * Sets Android's memory killer (lmkd) to spare what's on screen ([on]), or back as it ships.
     * Three of its settings: its older strategy, a floor of 201 for its most serious emergencies,
     * so only apps ranked 201 or more (the background) are closed (what's on screen is ranked 200
     * or less), and moderate pressure closing nothing. Set 10 seconds after the game's settled. The kernel's own last resort is untouched. A third setting changing
     * makes it read them again. The settings and method are from Thor Guard (iReported504/ayn-thor-guard,
     * MIT), which found them on the Thor. Not on the main thread.
     */
    @Synchronized
    fun spareOnScreen(c: Context, on: Boolean) {
        runCatching {
            if (!AynSystem.available()) return
            if (on) {
                if (!spareOn(c)) return
                // A value's taken out before it's put in: setting what's already there tells nobody.
                AynSystem.shell("device_config delete lmkd_native use_new_strategy; device_config delete lmkd_native critical")
                AynSystem.shell("device_config put lmkd_native use_new_strategy false")
                AynSystem.shell("device_config put lmkd_native critical 201")
                // And its moderate-pressure floor out of reach: in that older strategy, moderate
                // pressure closes anything ranked 800 or more however much is free (that's how a
                // game still starting, ranked 905, was closed with 7 GB free).
                AynSystem.shell("device_config delete lmkd_native medium; device_config put lmkd_native medium 1001")
                val set = waitFor { prop("critical") == "201" && prop("use_new_strategy") == "false" && prop("medium") == "1001" }
                if (!set) { MemoryWatch.noteFrom(c, "Couldn't set the memory killer to spare the game"); return }
                appliedFile(c).writeText("on")
                AynSystem.shell("device_config delete lmkd_native kill_timeout_ms; device_config put lmkd_native kill_timeout_ms 101")
                MemoryWatch.noteFrom(c, "Memory killer set to spare what's on screen while the game plays (closes only the background, and only in its most serious emergencies)")
            } else {
                if (!appliedFile(c).exists()) return
                AynSystem.shell("device_config delete lmkd_native use_new_strategy; device_config delete lmkd_native critical")
                AynSystem.shell("device_config delete lmkd_native medium")
                if (!waitFor { prop("critical").isEmpty() && prop("use_new_strategy").isEmpty() && prop("medium").isEmpty() }) {
                    // Not in the table any more, so taking them out told nobody: put back and taken out again.
                    for (k in listOf("use_new_strategy", "critical", "medium")) {
                        val v = prop(k).takeIf { it.isNotEmpty() } ?: continue
                        AynSystem.shell("device_config put lmkd_native $k $v; device_config delete lmkd_native $k")
                    }
                    waitFor { prop("critical").isEmpty() && prop("use_new_strategy").isEmpty() && prop("medium").isEmpty() }
                }
                AynSystem.shell("device_config delete lmkd_native kill_timeout_ms; device_config put lmkd_native kill_timeout_ms 101")
                AynSystem.shell("device_config delete lmkd_native kill_timeout_ms")
                appliedFile(c).delete()
                MemoryWatch.noteFrom(c, "Memory killer back as it ships")
            }
        }
    }

    /** WalkThor started: if the memory killer was left set (WalkThor closed mid-game) and no game's in front, back as it ships. */
    fun tidyOnStart(c: Context) {
        if (!appliedFile(c).exists()) return
        Thread({
            runCatching { Thread.sleep(8_000) }
            if (!GameFocus.gameRunning.value) spareOnScreen(c, false)
        }, "WalkThor memory killer").start()
    }
}
