package com.nerfherder.walkthor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File

/**
 * What ScreenScraper says about each game, for the top screen: its description, year, developer,
 * genre and number of players. Downloaded with the pictures (Settings › Artwork › Download
 * missing pictures) and kept in WalkThor's own storage. A game ScreenScraper doesn't know is
 * remembered too, so it isn't asked about again.
 */
object GameInfo {
    data class Info(
        val description: String?,
        val year: String?,
        val developer: String?,
        val genre: String?,
        val players: String?,
    ) {
        val isEmpty get() = description == null && year == null && developer == null && genre == null && players == null
    }

    /** Bumped whenever something new is known. */
    val version = MutableStateFlow(0)

    private val known = HashMap<String, Info?>()
    /** Games ScreenScraper has been asked for a picture of their disc or cartridge. */
    private val mediaAsked = HashSet<String>()
    private var loaded = false
    private var dirty = false

    private fun file(c: Context) = File(c.applicationContext.filesDir, "game-info.json")

    @Synchronized
    fun load(c: Context) {
        if (loaded) return
        loaded = true
        runCatching { File(c.applicationContext.filesDir, "game-media-asked.txt").takeIf { it.exists() }?.readLines()?.let { mediaAsked += it } }
        runCatching {
            val f = file(c)
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            for (id in o.keys()) {
                val g = o.optJSONObject(id)
                known[id] = if (g == null) null else Info(
                    g.optString("d").ifEmpty { null }, g.optString("y").ifEmpty { null },
                    g.optString("dev").ifEmpty { null }, g.optString("g").ifEmpty { null }, g.optString("p").ifEmpty { null },
                )
            }
        }
    }

    @Synchronized
    fun get(c: Context, id: String): Info? { load(c); return known[id] }

    /** Whether ScreenScraper has been asked about this game already. */
    @Synchronized
    fun checked(c: Context, id: String): Boolean { load(c); return known.containsKey(id) }

    @Synchronized
    fun mediaChecked(c: Context, id: String): Boolean { load(c); return id in mediaAsked }

    @Synchronized
    fun markMedia(c: Context, id: String) { load(c); if (mediaAsked.add(id)) dirty = true }

    /** Whether Steam's store has been asked about this PC game. */
    @Synchronized
    fun steamChecked(c: Context, id: String): Boolean { load(c); return "steam:$id" in mediaAsked }

    @Synchronized
    fun markSteam(c: Context, id: String) { load(c); if (mediaAsked.add("steam:$id")) dirty = true }

    /** Keeps what's known about [id], adding [info] where nothing is known yet. */
    @Synchronized
    fun merge(c: Context, id: String, info: Info?) {
        load(c)
        val had = known[id]
        if (info == null || info.isEmpty) { if (!known.containsKey(id)) known[id] = null; dirty = true; return }
        known[id] = if (had == null) info else Info(
            had.description ?: info.description, had.year ?: info.year, had.developer ?: info.developer,
            had.genre ?: info.genre, had.players ?: info.players,
        )
        dirty = true
    }

    /** What ScreenScraper said about [id] (null: it doesn't know the game). */
    @Synchronized
    fun put(c: Context, id: String, info: Info?) {
        load(c)
        known[id] = info?.takeIf { !it.isEmpty }
        dirty = true
    }

    /** Writes what's new to storage and lets the screens know. */
    fun flush(c: Context) {
        val text = synchronized(this) {
            if (!dirty) return
            dirty = false
            val o = JSONObject()
            for ((id, i) in known) {
                o.put(id, if (i == null) JSONObject.NULL else JSONObject().apply {
                    i.description?.let { put("d", it) }; i.year?.let { put("y", it) }
                    i.developer?.let { put("dev", it) }; i.genre?.let { put("g", it) }; i.players?.let { put("p", it) }
                })
            }
            o.toString() to mediaAsked.joinToString("\n")
        }.let { (json, asked) ->
            runCatching { File(c.applicationContext.filesDir, "game-media-asked.txt").writeText(asked) }
            json
        }
        runCatching {
            val f = file(c)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            tmp.renameTo(f)
        }
        version.value++
    }

    /** Steam's store page for a game ("data" of appdetails) as an [Info]. */
    fun fromSteam(data: JSONObject): Info {
        val desc = data.optString("short_description").takeIf { it.isNotBlank() }?.let {
            android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
        }
        val year = data.optJSONObject("release_date")?.optString("date")?.let { Regex("(19|20)\\d\\d").find(it)?.value }
        val dev = data.optJSONArray("developers")?.optString(0)?.trim()?.ifEmpty { null }
        val genre = data.optJSONArray("genres")?.optJSONObject(0)?.optString("description")?.trim()?.ifEmpty { null }
        val cats = data.optJSONArray("categories")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("description") } }.orEmpty()
        val players = when {
            cats.any { "Multi-player" in it || "Co-op" in it || "PvP" in it } -> "Multiplayer"
            cats.any { "Single-player" in it } -> "1 player"
            else -> null
        }
        return Info(desc, year, dev, genre, players)
    }

    /** ScreenScraper's game ("jeu") as an [Info], in English where it has a choice. */
    fun fromScreenScraper(jeu: JSONObject): Info {
        fun pick(arr: org.json.JSONArray?, key: String = "langue"): String? {
            if (arr == null) return null
            val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            val best = items.firstOrNull { it.optString(key) == "en" } ?: items.firstOrNull { it.optString(key) in setOf("us", "wor", "eu") }
                ?: items.firstOrNull()
            return best?.optString("text")?.trim()?.ifEmpty { null }
        }
        val desc = pick(jeu.optJSONArray("synopsis"))?.replace(Regex("\\s+"), " ")
        val year = pick(jeu.optJSONArray("dates"), "region")?.let { Regex("(19|20)\\d\\d").find(it)?.value }
        val dev = jeu.optJSONObject("developpeur")?.optString("text")?.trim()?.ifEmpty { null }
            ?: jeu.optJSONObject("editeur")?.optString("text")?.trim()?.ifEmpty { null }
        val genre = jeu.optJSONArray("genres")?.let { g ->
            (0 until g.length()).firstNotNullOfOrNull { i -> pick(g.optJSONObject(i)?.optJSONArray("noms")) }
        }
        val players = jeu.optJSONObject("joueurs")?.optString("text")?.trim()?.ifEmpty { null }?.let { p ->
            when {
                p == "1" -> "1 player"
                Regex("^\\d+$").matches(p) -> "$p players"
                Regex("^\\d+\\s*-\\s*\\d+$").matches(p) -> p.replace(Regex("\\s*-\\s*"), "–") + " players"
                else -> p
            }
        }
        return Info(desc, year, dev, genre, players)
    }
}
