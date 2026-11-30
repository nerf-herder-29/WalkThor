package com.nerfherder.walkthor

import android.content.Context
import java.io.File

/**
 * CPU underclocking: caps the CPU's top speed, nothing else. For each of the CPU's clusters it
 * lowers the highest speed it may run at (scaling_max_freq) by a little (S) up to a lot (XL), to
 * the nearest speed the chip offers. Left alone: the GPU, the lowest speeds, and how the CPU
 * speeds up and slows down. Through AYN's system helper (needs Force SELinux off, as the Thor
 * ships). Kept after a restart: WalkThor's service puts it back when it starts (after a reboot
 * too) and every 30 seconds, if anything raised the cap since (AYN's performance modes can). It
 * never raises a cap that something else set lower.
 */
object Underclock {
    enum class Level(val label: String, val cut: Float, val detail: String) {
        OFF("Off", 0f, "Stock: the CPU runs at full speed"),
        S("S", 0.10f, "A minor underclock: the CPU's top speed about 10% lower"),
        M("M", 0.20f, "The CPU's top speed about 20% lower"),
        L("L", 0.30f, "The CPU's top speed about 30% lower"),
        XL("XL", 0.40f, "The largest: the CPU's top speed about 40% lower"),
    }

    /** One cluster of CPU cores that share a speed (on the Thor: efficiency, performance, prime). */
    data class Cluster(val policy: File, val cores: Int, val max: Long, val speeds: List<Long>) {
        fun target(level: Level): Long {
            if (level == Level.OFF) return max
            val goal = (max * (1f - level.cut)).toLong()
            return speeds.filter { it <= goal }.maxOrNull() ?: goal
        }
        fun now(): Long? = runCatching { File(policy, "scaling_max_freq").readText().trim().toLong() }.getOrNull()
        val name: String get() = when {
            cores <= 1 -> "Prime core"
            else -> "$cores cores"
        }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("underclock", Context.MODE_PRIVATE)
    fun level(c: Context): Level = runCatching { Level.valueOf(prefs(c).getString("level", null) ?: "OFF") }.getOrDefault(Level.OFF)

    fun clusters(): List<Cluster> = runCatching {
        File("/sys/devices/system/cpu/cpufreq").listFiles { f -> f.name.startsWith("policy") }.orEmpty()
            .sortedBy { it.name.removePrefix("policy").toIntOrNull() ?: 0 }
            .mapNotNull { p ->
                val max = runCatching { File(p, "cpuinfo_max_freq").readText().trim().toLong() }.getOrNull() ?: return@mapNotNull null
                val speeds = runCatching { File(p, "scaling_available_frequencies").readText().trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() } }.getOrDefault(emptyList())
                val cores = runCatching { File(p, "related_cpus").readText().trim().split(Regex("\\s+")).size }.getOrDefault(1)
                Cluster(p, cores, max, speeds)
            }
    }.getOrDefault(emptyList())

    private fun write(cluster: Cluster, khz: Long): Boolean =
        AynSystem.shell("echo $khz > ${cluster.policy.path}/scaling_max_freq") != null

    /** Chose [level]: sets each cluster's cap to it now (raising it, if it's a smaller cut). Not on the main thread. */
    fun set(c: Context, level: Level): Boolean {
        prefs(c).edit().putString("level", level.name).apply()
        var ok = true
        for (cl in clusters()) if (!write(cl, cl.target(level))) ok = false
        MemoryWatch.noteFrom(c, "CPU underclock: ${level.label}" + if (ok) "" else " (the system helper isn't usable)")
        return ok
    }

    /** Puts the chosen cap back where something raised it; never raises one. Not on the main thread. */
    fun keep(c: Context) {
        val level = level(c)
        if (level == Level.OFF) return
        for (cl in clusters()) {
            val target = cl.target(level)
            val now = cl.now() ?: continue
            if (now > target) write(cl, target)
        }
    }

    @Volatile private var watching = false

    /** From WalkThor's service starting (at boot too): keeps the chosen cap from now on. */
    fun start(c: Context) {
        if (watching) return
        watching = true
        val app = c.applicationContext
        Thread({
            while (true) {
                runCatching { keep(app) }
                try { Thread.sleep(30_000) } catch (_: InterruptedException) { return@Thread }
            }
        }, "WalkThor underclock").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }
}
