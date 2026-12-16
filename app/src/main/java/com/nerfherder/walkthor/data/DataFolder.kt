package com.nerfherder.walkthor.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * WalkThor's folder: a folder you choose (with Android's folder picker), where WalkThor keeps what
 * you'd want to see, back up or change with a file manager:
 *
 *  - artwork/scraped: the pictures WalkThor downloads for your games, one folder per system;
 *  - artwork/custom: the pictures you chose yourself;
 *  - settings/settings.json: a readable copy of your settings (never your logins);
 *  - logs: WalkThor's diagnostics and memory logs.
 *
 * Artwork lives there (moved in when you choose the folder). Settings stay inside WalkThor too:
 * Android only keeps an app's settings in its own storage, so the folder has a copy, renewed
 * whenever you leave WalkThor. Only folders on the Thor's own storage or an SD card work.
 */
object DataFolder {
    private const val PREFS = "datafolder"
    private const val KEY_TREE = "tree"
    private const val EXTERNAL = "com.android.externalstorage.documents"
    private const val BINARY = "application/octet-stream"
    private const val COPY_EVERY_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Background.dispatcher)
    private val _tree = MutableStateFlow<Uri?>(null)
    /** The folder, if you chose one. */
    val tree: StateFlow<Uri?> = _tree.asStateFlow()
    /** What's happening while art moves in ("Moving artwork: 120 of 800"), or null. */
    val moving = MutableStateFlow<String?>(null)
    @Volatile private var loaded = false
    @Volatile private var copiedAt = 0L
    /** Folders known to exist: tree + path → document id. */
    private val dirs = ConcurrentHashMap<String, String>()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        _tree.value = prefs(c).getString(KEY_TREE, null)?.let(Uri::parse)
            ?.takeIf { t -> c.contentResolver.persistedUriPermissions.any { it.uri == t && it.isWritePermission } }
    }

    fun current(c: Context): Uri? { load(c); return _tree.value }

    /** The folder's name for people ("WalkThor", or "Internal storage › Games › WalkThor"). */
    fun describe(tree: Uri): String = runCatching {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val where = if (id.substringBefore(':') == "primary") "Internal storage" else "SD card"
        val path = id.substringAfter(':')
        if (path.isEmpty()) where else "$where › " + path.replace("/", " › ")
    }.getOrDefault(tree.toString())

    /**
     * You chose [uri]: WalkThor keeps its data there from now on, and what's already somewhere else
     * (inside WalkThor, or a folder you chose before) moves in.
     */
    fun choose(c: Context, uri: Uri) {
        val app = c.applicationContext
        if (uri.authority != EXTERNAL) {
            com.nerfherder.walkthor.ScreenMessage.toast(app, "Choose a folder on the Thor’s own storage or an SD card", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.onFailure {
            com.nerfherder.walkthor.ScreenMessage.toast(app, "WalkThor couldn’t get access to that folder", Toast.LENGTH_LONG).show()
            return
        }
        load(app)
        val old = _tree.value
        if (old == uri) return
        scope.launch {
            moving.value = "Moving artwork…"
            val moved = runCatching { GameArt.get(app).moveInto(app, old, uri) }.getOrDefault(0)
            prefs(app).edit().putString(KEY_TREE, uri.toString()).apply()
            _tree.value = uri
            // The old folder's access isn't needed any more (its files stay where they were, minus the artwork).
            if (old != null) runCatching {
                app.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            moving.value = null
            copiedAt = 0L
            saveCopies(app)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                com.nerfherder.walkthor.ScreenMessage.toast(app, if (moved > 0) "WalkThor’s folder is ready ($moved pictures moved in)" else "WalkThor’s folder is ready", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Opens the folder in the Files app. */
    fun open(c: Context) {
        val t = current(c) ?: return
        val dir = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(dir, DocumentsContract.Document.MIME_TYPE_DIR)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val ok = runCatching { c.startActivity(view) }.isSuccess ||
            runCatching { c.startActivity(Intent(view).setPackage("com.google.android.documentsui")) }.isSuccess ||
            runCatching { c.startActivity(Intent(view).setPackage("com.android.documentsui")) }.isSuccess
        if (!ok) com.nerfherder.walkthor.ScreenMessage.toast(c, "No file manager here can open it. It’s at ${describe(t)}", Toast.LENGTH_LONG).show()
    }

    // ---- files in the folder ----

    /** A picture's place in the folder ("data:artwork/…") as something to load. */
    fun uri(c: Context, ref: String): Uri? {
        val t = current(c) ?: return null
        return uriIn(t, ref.removePrefix("data:"))
    }

    internal fun uriIn(tree: Uri, rel: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree) + "/" + rel)

    private fun exists(c: Context, uri: Uri): Boolean = runCatching {
        c.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    /** The folder at [path] under [tree] (made if it isn't there): its document id. */
    private fun dir(c: Context, tree: Uri, path: String): String? {
        val root = DocumentsContract.getTreeDocumentId(tree)
        if (path.isEmpty()) return root
        dirs["$tree|$path"]?.let { return it }
        var id = root
        var sofar = ""
        for (part in path.split('/').filter { it.isNotEmpty() }) {
            sofar = if (sofar.isEmpty()) part else "$sofar/$part"
            val known = dirs["$tree|$sofar"]
            if (known != null) { id = known; continue }
            val child = "$id/$part"
            id = if (exists(c, DocumentsContract.buildDocumentUriUsingTree(tree, child))) child else {
                val made = DocumentsContract.createDocument(
                    c.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, id), DocumentsContract.Document.MIME_TYPE_DIR, part,
                ) ?: return null
                DocumentsContract.getDocumentId(made)
            }
            dirs["$tree|$sofar"] = id
        }
        return id
    }

    /**
     * Writes [rel] ("artwork/scraped/switch/BOX/Zelda.png") under [tree] from [open], replacing
     * what was there. Returns its reference ("data:" + where it ended up), or null if it failed.
     */
    internal fun put(c: Context, tree: Uri, rel: String, open: () -> InputStream?): String? = runCatching {
        val folder = dir(c, tree, rel.substringBeforeLast('/', "")) ?: return null
        val name = rel.substringAfterLast('/')
        val existing = DocumentsContract.buildDocumentUriUsingTree(tree, "$folder/$name")
        if (exists(c, existing)) DocumentsContract.deleteDocument(c.contentResolver, existing)
        val made = DocumentsContract.createDocument(c.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, folder), BINARY, name) ?: return null
        val ok = open()?.use { input -> c.contentResolver.openOutputStream(made, "w")?.use { input.copyTo(it); true } } == true
        if (!ok) { runCatching { DocumentsContract.deleteDocument(c.contentResolver, made) }; return null }
        "data:" + DocumentsContract.getDocumentId(made).removePrefix(DocumentsContract.getTreeDocumentId(tree) + "/")
    }.getOrNull()

    /** Moves [file] into the folder at [rel], if there's a folder: its new reference, or null (it stays). */
    fun store(c: Context, rel: String, file: File): String? {
        val t = current(c) ?: return null
        val ref = put(c, t, rel, { file.inputStream() }) ?: return null
        file.delete()
        return ref
    }

    /** Deletes a picture: in the folder ("data:…") or inside WalkThor ("file:…"). */
    fun delete(c: Context, ref: String) {
        when {
            ref.startsWith("file:") -> File(ref.removePrefix("file:")).delete()
            ref.startsWith("data:") -> uri(c, ref)?.let { u -> runCatching { DocumentsContract.deleteDocument(c.contentResolver, u) } }
        }
    }

    /** Deletes a whole folder in it ("artwork/scraped"). */
    fun deleteDir(c: Context, rel: String) {
        val t = current(c) ?: return
        runCatching { DocumentsContract.deleteDocument(c.contentResolver, uriIn(t, rel)) }
        dirs.keys.removeAll { it.startsWith("$t|$rel") }
    }

    // ---- copies of settings and logs ----

    /** Keys never copied out: logins. */
    private val SECRET = Regex("(?i)pass|token|secret|apikey|api_key|sgdbkey|devid")

    /**
     * Renews the copies of your settings and logs in the folder (at most once a minute, off the
     * main thread). Called whenever you leave WalkThor. Not while memory is critical.
     */
    fun saveCopies(c: Context) {
        val app = c.applicationContext
        val t = current(app) ?: return
        val now = System.currentTimeMillis()
        if (now - copiedAt < COPY_EVERY_MS) return
        copiedAt = now
        scope.launch {
            if (com.nerfherder.walkthor.MemoryWatch.yielding) return@launch
            runCatching { put(app, t, "settings/settings.json") { settingsJson(app).toByteArray().inputStream() } }
            val files = app.filesDir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }.orEmpty()
            for (f in files) runCatching { put(app, t, "logs/${f.name}") { f.inputStream() } }
        }
    }

    private fun settingsJson(c: Context): String {
        val all = JSONObject()
        val dir = File(c.applicationInfo.dataDir, "shared_prefs")
        val names = dir.listFiles { f -> f.name.endsWith(".xml") }.orEmpty().map { it.name.removeSuffix(".xml") }.sorted()
        for (name in names) {
            // The art scrapers' logins live here on their own.
            if (name == "scraper" || SECRET.containsMatchIn(name)) continue
            val values = runCatching { c.getSharedPreferences(name, Context.MODE_PRIVATE).all }.getOrNull() ?: continue
            val o = JSONObject()
            for ((k, v) in values.toSortedMap()) {
                if (SECRET.containsMatchIn(k)) continue
                o.put(k, if (v is Set<*>) JSONArray(v.map { it.toString() }.sorted()) else v)
            }
            if (o.length() > 0) all.put(name, o)
        }
        return JSONObject()
            .put("about", "A copy of WalkThor's settings, for reference and backup. Logins are never included. WalkThor keeps its working settings inside the app.")
            .put("saved", java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date()))
            .put("settings", all)
            .toString(2)
    }
}
