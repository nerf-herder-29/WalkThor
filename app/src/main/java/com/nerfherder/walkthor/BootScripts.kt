package com.nerfherder.walkthor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Your own shell scripts, run once each time the Thor starts (Settings › General › Scripts on
 * boot). Each runs as root through AYN's system helper, the one behind AYN's own "Run Script as
 * Root", so it needs Force SELinux off, as the Thor ships.
 *
 * You pick a .sh file with Files; WalkThor keeps a copy in its own storage (the helper can't read
 * your files through Android's picker) and copies it again before each run, so an edit to your file
 * is what runs next time. What a script prints goes to a log beside the copy; its last line shows
 * in Settings.
 */
object BootScripts {
    class Script(val id: String, val name: String, val uri: String, val on: Boolean)

    val scripts = MutableStateFlow<List<Script>>(emptyList())
    /** Bumped when a script has run (so Settings reads the logs again). */
    val ran = MutableStateFlow(0)

    private fun prefs(c: Context) = c.getSharedPreferences("boot_scripts", Context.MODE_PRIVATE)
    private fun dir(c: Context) = java.io.File(c.filesDir, "boot").apply { mkdirs(); setReadable(true, false); setExecutable(true, false) }
    private fun copyOf(c: Context, id: String) = java.io.File(dir(c), "$id.sh")
    private fun logOf(c: Context, id: String) = java.io.File(dir(c), "$id.log")

    fun load(c: Context) {
        val arr = runCatching { JSONArray(prefs(c).getString("list", "[]")) }.getOrNull() ?: JSONArray()
        scripts.value = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Script(o.optString("id"), o.optString("name"), o.optString("uri"), o.optBoolean("on", true))
        }.filter { it.id.matches(ID) }
    }

    private fun save(c: Context, list: List<Script>) {
        scripts.value = list
        prefs(c).edit().putString("list", JSONArray(list.map {
            JSONObject().put("id", it.id).put("name", it.name).put("uri", it.uri).put("on", it.on)
        }).toString()).apply()
    }

    /** WalkThor makes each script's name on disk itself (so nothing of yours goes in a command). */
    private val ID = Regex("^[0-9a-f]{12}$")

    /** Adds the script at [uri] (from the picker). Null if it worked; otherwise why not. Not on the main thread. */
    fun add(c: Context, uri: Uri): String? {
        val name = runCatching {
            c.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "script.sh"
        if (!name.endsWith(".sh", ignoreCase = true)) return "That isn’t a .sh file"
        runCatching { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val id = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        if (!refresh(c, id, uri.toString())) return "Couldn’t read that file"
        load(c)
        save(c, scripts.value + Script(id, name, uri.toString(), on = true))
        return null
    }

    fun remove(c: Context, s: Script) {
        runCatching { copyOf(c, s.id).delete(); logOf(c, s.id).delete(); java.io.File(dir(c), "run-${s.id}.sh").delete() }
        runCatching { c.contentResolver.releasePersistableUriPermission(Uri.parse(s.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        save(c, scripts.value.filter { it.id != s.id })
    }

    fun setOn(c: Context, s: Script, on: Boolean) =
        save(c, scripts.value.map { if (it.id == s.id) Script(it.id, it.name, it.uri, on) else it })

    /**
     * Copies your file (as it is now) over WalkThor's copy, with Windows line endings made Unix ones
     * (a script saved on a PC otherwise fails on every line). Keeps the last copy if your file can't
     * be read (moved, or its card out). Whether there's a copy to run.
     */
    private fun refresh(c: Context, id: String, uri: String): Boolean {
        val text = runCatching {
            c.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        val copy = copyOf(c, id)
        if (text != null) runCatching {
            copy.writeText(text.replace("\r\n", "\n"))
            copy.setReadable(true, false)
        }
        return copy.exists()
    }

    /** Runs [s] now, in the background as root. Whether it started. Not on the main thread. */
    fun run(c: Context, s: Script): Boolean {
        if (!s.id.matches(ID) || !refresh(c, s.id, s.uri)) return false
        if (!AynSystem.available()) return false
        val d = dir(c).absolutePath
        if ("'" in d) return false
        val log = logOf(c, s.id).absolutePath
        // The helper cuts off long commands, so the start goes in a little runner beside it, and
        // the helper is only asked to run that. The script carries on after the helper's done.
        val runner = java.io.File(dir(c), "run-${s.id}.sh")
        runCatching {
            runner.writeText(
                "cd '$d'\n" +
                    "echo \"Started \$(date)\" >'$log'\n" +
                    "setsid sh '$d/${s.id}.sh' </dev/null >>'$log' 2>&1 &\n" +
                    "sleep 1\n" +
                    "chmod 644 '$log'\n",
            )
            runner.setReadable(true, false)
        }.onFailure { return false }
        val ok = AynSystem.shell("sh '${runner.absolutePath}'") != null
        if (ok) prefs(c).edit().putLong("at:${s.id}", System.currentTimeMillis()).apply()
        ran.value++
        return ok
    }

    /** When [s] last ran, if it has. */
    fun lastRun(c: Context, s: Script): Long = prefs(c).getLong("at:${s.id}", 0L)

    /** The last thing [s] printed (its log's last line), if anything. */
    fun lastLine(c: Context, s: Script): String? =
        runCatching { logOf(c, s.id).readLines().lastOrNull { it.isNotBlank() }?.trim()?.take(160) }.getOrNull()

    /** This start of the Thor (Android counts them). */
    private fun bootCount(c: Context): Int =
        runCatching { android.provider.Settings.Global.getInt(c.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(-1)

    @Volatile private var starting = false

    /**
     * Runs the scripts that are on, once per start of the Thor: called when the Thor finishes
     * starting and when WalkThor's service comes up (whichever is first). Waits a little for AYN's
     * helper, which starts with the Thor too.
     */
    fun onBoot(c: Context) {
        val app = c.applicationContext
        val boot = bootCount(app)
        if (boot < 0 || prefs(app).getInt("boot", -2) == boot || starting) return
        load(app)
        if (scripts.value.none { it.on }) { prefs(app).edit().putInt("boot", boot).apply(); return }
        starting = true
        Thread({
            try {
                // Up to three minutes for the helper.
                var tries = 0
                while (!AynSystem.available() && tries++ < 36) Thread.sleep(5_000)
                if (!AynSystem.available()) return@Thread
                prefs(app).edit().putInt("boot", boot).apply()
                scripts.value.filter { it.on }.forEach { s ->
                    val ok = run(app, s)
                    runCatching { AynButton.note("Boot script ${s.name}: " + if (ok) "started" else "couldn’t start") }
                }
            } finally { starting = false }
        }, "WalkThor boot scripts").apply { isDaemon = true }.start()
    }

    /** The Thor has finished starting. */
    class OnBoot : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_BOOT_COMPLETED) onBoot(c)
        }
    }
}
