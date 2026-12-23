package com.nerfherder.walkthor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Wi-Fi, for Settings' Connectivity tab: on or off, the network you're on, the ones nearby, and
 * joining one. Asked of Android through AYN's system helper (its `wifi` command), and only while
 * that tab is open: an app of its own would have to ask for your location to see the networks
 * nearby, and WalkThor never does. Nothing is kept or sent, and a password you type goes straight
 * to Android. Where the helper can't be used, the tab opens Android's own Wi-Fi screen instead.
 */
object Wifi {
    enum class Lock { OPEN, OWE, WPA2, WPA3, OTHER }

    /** A network: [level] is its signal, 0 to 3. */
    data class Net(val name: String, val level: Int, val fast: Boolean, val lock: Lock, val saved: Boolean = false)

    /** [reachable] false: Android can't be asked from here. */
    data class State(val reachable: Boolean, val on: Boolean = false, val current: Net? = null, val nearby: List<Net> = emptyList())

    /** What `cmd wifi status` says. */
    data class Status(val on: Boolean, val name: String?, val rssi: Int?, val mhz: Int?)

    val state = MutableStateFlow<State?>(null)
    /** What's happening ("Joining Home…"), or how it went; null for nothing to say. */
    val note = MutableStateFlow<String?>(null)
    @Volatile private var lastScan = 0L

    internal fun level(rssi: Int) = when { rssi >= -58 -> 3; rssi >= -68 -> 2; rssi >= -78 -> 1; else -> 0 }

    /** Null when that isn't an answer (the command's missing, or refused). */
    internal fun parseStatus(lines: List<String>): Status? {
        val on = when {
            lines.any { it.trim().startsWith("Wifi is enabled", true) } -> true
            lines.any { it.trim().startsWith("Wifi is disabled", true) } -> false
            else -> return null
        }
        val name = lines.firstNotNullOfOrNull { Regex("^\\s*Wifi is connected to \"(.*)\"\\s*$").find(it)?.groupValues?.get(1) }
        val info = if (name == null) null else lines.firstOrNull { "RSSI:" in it }
        return Status(
            on, name,
            info?.let { Regex("RSSI:\\s*(-?\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() },
            info?.let { Regex("Frequency:\\s*(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() },
        )
    }

    internal fun lockOf(flags: String) = when {
        "EAP" in flags || "WEP" in flags || "WAPI" in flags -> Lock.OTHER
        "PSK" in flags -> Lock.WPA2
        "SAE" in flags -> Lock.WPA3
        "OWE" in flags -> Lock.OWE
        else -> Lock.OPEN
    }

    private val SCAN = Regex("^\\s*(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\\s+(\\d+)\\s+(-?\\d+)\\S*\\s+\\S+\\s+(.*?)\\s*(\\[.*)?$")

    /** `cmd wifi list-scan-results`: each network once (its strongest), strongest first; hidden ones left out. */
    internal fun parseScan(lines: List<String>): List<Net> = lines.mapNotNull { line ->
        val m = SCAN.find(line) ?: return@mapNotNull null
        val name = m.groupValues[3].trim()
        val rssi = m.groupValues[2].toInt()
        if (name.isEmpty()) null else rssi to Net(name, level(rssi), m.groupValues[1].toInt() > 4000, lockOf(m.groupValues[4]))
    }.sortedByDescending { it.first }.map { it.second }.distinctBy { it.name }

    /** `cmd wifi list-networks`: the saved ones' numbers, by name. */
    internal fun parseSaved(lines: List<String>): Map<String, Int> = lines.mapNotNull { line ->
        val m = Regex("^\\s*(\\d+)\\s+(.*?)\\s{2,}\\S.*$").find(line) ?: return@mapNotNull null
        m.groupValues[2].trim() to m.groupValues[1].toInt()
    }.toMap()

    private fun ask(what: String) = AynSystem.shellLines("cmd wifi $what").orEmpty()

    /** Asks how things stand now, and looks for networks again every half a minute. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val status = if (AynSystem.available()) parseStatus(ask("status")) else null
        if (status == null) {
            if (state.value == null) state.value = State(reachable = false)
            return@withContext
        }
        if (!status.on) { state.value = State(true); return@withContext }
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastScan == 0L || now - lastScan > 30_000) { lastScan = now; ask("start-scan") }
        val saved = parseSaved(ask("list-networks"))
        val seen = parseScan(ask("list-scan-results")).map { it.copy(saved = it.name in saved) }
        val current = status.name?.let { n ->
            val s = seen.firstOrNull { it.name == n }
            Net(n, status.rssi?.let(::level) ?: s?.level ?: 2, (status.mhz ?: 0) > 4000, s?.lock ?: Lock.WPA2, saved = true)
        }
        state.value = State(true, true, current, seen.filter { it.name != current?.name }.take(12))
    }

    suspend fun setOn(on: Boolean) {
        note.value = null
        state.value = state.value?.copy(on = on, current = null, nearby = emptyList())
        withContext(Dispatchers.IO) { AynSystem.shell("svc wifi " + if (on) "enable" else "disable") }
        if (on) lastScan = 0L
        delay(1500)
        refresh()
    }

    private fun quoted(s: String) = "'" + s.replace("'", "'\\''") + "'"

    /** What to run to join [net]. */
    internal fun joinCommand(net: Net, password: String?): String {
        val kind = when (net.lock) { Lock.OPEN -> "open"; Lock.OWE -> "owe"; Lock.WPA3 -> "wpa3"; else -> "wpa2" }
        return "cmd wifi connect-network ${quoted(net.name)} $kind" + (password?.let { " " + quoted(it) } ?: "")
    }

    /** Joins [net], with its [password] if it has one, and waits to see whether that worked. */
    suspend fun join(c: Context, net: Net, password: String?) = withContext(Dispatchers.IO) {
        note.value = "Joining ${net.name}…"
        val before = parseSaved(ask("list-networks"))
        // (By way of a little file in WalkThor's own storage, deleted straight after: the helper cuts
        // long commands off.)
        val script = File(c.filesDir, "wifi-join.sh")
        try {
            script.writeText(joinCommand(net, password) + "\n")
            AynSystem.shellLines("sh ${script.absolutePath}")
        } finally { script.delete() }
        repeat(12) {
            delay(1000)
            if (parseStatus(ask("status"))?.name == net.name) { note.value = null; refresh(); return@withContext }
        }
        // It didn't: a wrong password isn't left behind as a saved network.
        if (net.name !in before) parseSaved(ask("list-networks"))[net.name]?.let { ask("forget-network $it") }
        note.value = "Couldn’t join ${net.name}." + if (password != null) " Check the password and try again." else ""
        refresh()
    }
}
