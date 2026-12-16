package com.nerfherder.walkthor

import android.content.Context
import java.io.File

/**
 * CPU underclocking: caps the CPU's top speed, nothing else. For each of the CPU's clusters it
 * lowers the highest speed it may run at (scaling_max_freq) by a little (S) up to a lot (XL), to
 * the nearest speed the chip offers. Left alone: the GPU, the lowest speeds, and how the CPU
 * speeds up and slows down. Through AYN's system helper (needs Force SELinux off, as the Thor
 * ships). Kept after a restart: WalkThor's service puts it back when it starts (after a reboot
 * too) and every 30 seconds (every 3 while a game's in front), if anything raised the cap since (AYN's performance modes can). It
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
        /** The cores' real names, e.g. "Cortex-X3 (prime core)", from what the chip reports. */
        val name: String get() {
            val ids = runCatching { File(policy, "related_cpus").readText().trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() } }.getOrDefault(emptyList())
            val models = ids.mapNotNull { coreModels[it] }.distinct()
            val role = when {
                cores <= 1 -> "prime core"
                policy == firstPolicy -> "$cores efficiency cores"
                else -> "$cores performance cores"
            }
            return if (models.isEmpty()) role.replaceFirstChar { it.uppercase() }
            else models.joinToString(" and ") + " ($role)"
        }
    }

    private val firstPolicy: File? by lazy {
        File("/sys/devices/system/cpu/cpufreq").listFiles { f -> f.name.startsWith("policy") }?.minByOrNull { it.name.removePrefix("policy").toIntOrNull() ?: 0 }
    }

    /** Each core's model (Arm's part numbers in /proc/cpuinfo), by core number. */
    private val coreModels: Map<Int, String> by lazy {
        val parts = mapOf(
            "0xd46" to "Cortex-A510", "0xd80" to "Cortex-A520", "0xd4d" to "Cortex-A715", "0xd47" to "Cortex-A710",
            "0xd81" to "Cortex-A720", "0xd4e" to "Cortex-X3", "0xd48" to "Cortex-X2", "0xd82" to "Cortex-X4",
            "0xd05" to "Cortex-A55", "0xd0d" to "Cortex-A77", "0xd41" to "Cortex-A78", "0xd44" to "Cortex-X1",
        )
        val out = mutableMapOf<Int, String>()
        var core = -1
        runCatching {
            File("/proc/cpuinfo").forEachLine { l ->
                when {
                    l.startsWith("processor") -> core = l.substringAfter(':').trim().toIntOrNull() ?: -1
                    l.startsWith("CPU part") && core >= 0 -> parts[l.substringAfter(':').trim().lowercase()]?.let { out[core] = it }
                }
            }
        }
        out
    }

    /** The highest top-speed limit set now (kHz), for the Stats tab; null when off or unreadable. */
    fun limitNow(c: Context): Long? {
        if (level(c) == Level.OFF) return null
        return clusters().mapNotNull { it.now() }.maxOrNull()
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

    /**
     * Sets [cluster]'s top speed, then (unless [lock] is off, as for Off) makes the setting
     * read-only so only root can change it: Qualcomm's performance service put the CPU's top
     * speeds back to full whenever a game started.
     */
    private fun write(cluster: Cluster, khz: Long, lock: Boolean = true): Boolean {
        val f = "${cluster.policy.path}/scaling_max_freq"
        return AynSystem.shell("chmod 644 $f; echo $khz > $f" + if (lock) "; chmod 444 $f" else "") != null
    }

    /** [cluster]'s top speed read through the helper, where WalkThor can't read it itself. */
    private fun helperNow(cluster: Cluster): Long? =
        AynSystem.shellLines("cat ${cluster.policy.path}/scaling_max_freq")?.firstOrNull()?.trim()?.toLongOrNull()
    fun nowOf(cluster: Cluster): Long? = cluster.now() ?: helperNow(cluster)

    /** Chose [level]: sets each cluster's cap to it now (raising it, if it's a smaller cut). Not on the main thread. */
    fun set(c: Context, level: Level): Boolean {
        prefs(c).edit().putString("level", level.name).apply()
        var ok = true
        val didnt = mutableListOf<String>()
        for (cl in clusters()) {
            val target = cl.target(level)
            if (!write(cl, target, lock = level != Level.OFF)) { ok = false; continue }
            // Read back: the cap may not have taken.
            val now = nowOf(cl)
            if (now != null && now != target) didnt += "${cl.policy.name} at ${now / 1000} MHz, not ${target / 1000}"
        }
        MemoryWatch.noteFrom(
            c,
            "CPU underclock: ${level.label}" + when {
                !ok -> " (the system helper isn't usable)"
                didnt.isNotEmpty() -> " (didn't take: ${didnt.joinToString("; ")})"
                else -> " (top speeds " + clusters().joinToString(", ") { "${it.policy.name} ${(nowOf(it) ?: 0) / 1000} MHz" } + ")"
            },
        )
        runCatching { announce(c, level, ok) }
        return ok
    }

    const val CHANNEL = "underclock"
    private const val NOTE_ID = 7301

    /** A notification saying what the CPU's top speeds are now (or that it couldn't change them). */
    private fun announce(c: Context, level: Level, ok: Boolean) {
        val app = c.applicationContext
        val title = when {
            !ok -> "Couldn’t change the CPU underclock"
            level == Level.OFF -> "CPU underclock off"
            else -> "CPU underclock: ${level.label}"
        }
        val text = if (!ok) "AYN’s system helper isn’t usable (Force SELinux needs to be off)."
        else {
            val speeds = clusters().joinToString(" · ") { cl -> "%.2f".format((cl.now() ?: cl.target(level)) / 1_000_000f) }
            if (level == Level.OFF) "Back to full speed: $speeds GHz" else "Top speeds about ${(level.cut * 100).toInt()}% lower: $speeds GHz"
        }
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        val allowed = android.os.Build.VERSION.SDK_INT < 33 ||
            app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (nm == null || !allowed || !nm.areNotificationsEnabled()) {
            // Notifications not allowed: a quick message instead.
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                com.nerfherder.walkthor.ScreenMessage.toast(app, "$title. $text", android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }
        nm.createNotificationChannel(
            android.app.NotificationChannel(CHANNEL, "CPU underclock", android.app.NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When you change the CPU underclock in Settings › Speed"
            },
        )
        val n = android.app.Notification.Builder(app, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(8_000)
            .build()
        nm.notify(NOTE_ID, n)
    }

    /** Puts the chosen cap back where something raised it; never raises one. Not on the main thread. */
    fun keep(c: Context) {
        val level = level(c)
        if (level == Level.OFF) return
        checks++
        for (cl in clusters()) {
            val target = cl.target(level)
            // Can't read it directly: through the helper, but only every 30 seconds or so.
            val now = cl.now() ?: (if (checks % 10 == 0) helperNow(cl) else null) ?: continue
            if (now <= target) continue
            write(cl, target)
            val after = nowOf(cl)
            raises.merge(cl.policy.name, 1, Int::plus)
            // Noted (once a minute each, with how often), so the memory log shows what's raising it.
            val t = android.os.SystemClock.elapsedRealtime()
            if (t - (lastNote[cl.policy.name] ?: 0L) > 60_000L) {
                lastNote[cl.policy.name] = t
                val times = raises.remove(cl.policy.name) ?: 1
                val game = if (EmulatorWatch.gameShowing.value) " (a game in front)" else ""
                MemoryWatch.noteFrom(
                    c,
                    "CPU underclock: something raised ${cl.policy.name}'s top speed to ${now / 1000} MHz$game" +
                        (if (times > 1) ", $times times since the last note" else "") + "; " +
                        if (after != null && after <= target) "put back to ${target / 1000} MHz" else "couldn't put it back (now ${(after ?: 0) / 1000} MHz)",
                )
            }
        }
    }
    @Volatile private var checks = 0
    private val raises = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val lastNote = java.util.concurrent.ConcurrentHashMap<String, Long>()

    @Volatile private var watching = false

    /** From WalkThor's service starting (at boot too): keeps the chosen cap from now on. */
    fun start(c: Context) {
        if (watching) return
        watching = true
        val app = c.applicationContext
        Thread({
            while (true) {
                runCatching { keep(app) }
                // Often while a game's in front (games are when something's most likely to raise it).
                val wait = if (EmulatorWatch.gameShowing.value) 3_000L else 30_000L
                try { Thread.sleep(wait) } catch (_: InterruptedException) { return@Thread }
            }
        }, "WalkThor underclock").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }
}
