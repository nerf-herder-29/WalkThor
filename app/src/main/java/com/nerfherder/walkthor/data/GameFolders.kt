package com.nerfherder.walkthor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A folder of games you made: its name, colour and games (by id, in the order you added them). */
data class GameFolder(val id: String, val name: String, val color: Long, val games: List<String>)

/**
 * Your folders of games. A game in a folder stays in your library too; folders come first, as
 * stacks. Kept on the device only.
 */
object GameFolders {
    /** Folders are shown among your games as these stand-ins (their system is this, their file the folder's id). */
    const val SYSTEM = "walkthor.folder"

    /** The colours a folder can have, in order (a new one takes the next not in use). */
    val COLORS = listOf(
        0xFFE8A33AL to "Amber", 0xFF5FA8E8L to "Sky", 0xFF5FC98AL to "Mint", 0xFFE8668AL to "Rose",
        0xFFA88BEAL to "Lilac", 0xFFE8D25FL to "Lemon", 0xFF4FD1C5L to "Teal", 0xFFE8794AL to "Coral",
    )
    fun colorName(c: Long) = COLORS.firstOrNull { it.first == c }?.second ?: "Colour"

    val all = MutableStateFlow<List<GameFolder>>(emptyList())
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("folders", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        all.value = runCatching {
            val a = JSONArray(prefs(c).getString("list", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val g = o.optJSONArray("games") ?: JSONArray()
                GameFolder(o.getString("id"), o.getString("name"), o.getLong("color"), (0 until g.length()).map { g.getString(it) })
            }
        }.getOrDefault(emptyList())
    }

    private fun save(c: Context, list: List<GameFolder>) {
        all.value = list
        val a = JSONArray()
        list.forEach { f ->
            a.put(JSONObject().put("id", f.id).put("name", f.name).put("color", f.color).put("games", JSONArray(f.games)))
        }
        prefs(c).edit().putString("list", a.toString()).apply()
    }

    fun byId(id: String) = all.value.firstOrNull { it.id == id }
    fun isFolder(rom: Rom) = rom.system == SYSTEM
    fun asRom(f: GameFolder) = Rom(SYSTEM, f.id, f.name)
    /** The folder a stand-in is for. */
    fun of(rom: Rom) = if (isFolder(rom)) byId(rom.file) else null
    /** The folders [romId] is in. */
    fun foldersOf(romId: String) = all.value.filter { romId in it.games }

    /** A new folder holding [games], first after the folders you have. */
    fun create(c: Context, name: String, games: List<String>): GameFolder {
        runCatching { Achievements.madeFolder(c) }
        val used = all.value.map { it.color }.toSet()
        val color = COLORS.firstOrNull { it.first !in used }?.first ?: COLORS[all.value.size % COLORS.size].first
        val f = GameFolder("f" + System.currentTimeMillis().toString(36), name.trim().ifBlank { "New folder" }, color, games.distinct())
        save(c, all.value + f)
        return f
    }
    fun add(c: Context, folderId: String, romId: String) =
        save(c, all.value.map { if (it.id == folderId && romId !in it.games) it.copy(games = it.games + romId) else it })
    fun remove(c: Context, folderId: String, romId: String) =
        save(c, all.value.map { if (it.id == folderId) it.copy(games = it.games - romId) else it })
    fun rename(c: Context, folderId: String, name: String) =
        save(c, all.value.map { if (it.id == folderId) it.copy(name = name.trim().ifBlank { it.name }) else it })
    /** The next colour along for a folder. */
    fun nextColor(c: Context, folderId: String) = save(c, all.value.map { f ->
        if (f.id != folderId) f else {
            val i = COLORS.indexOfFirst { it.first == f.color }
            f.copy(color = COLORS[(i + 1).mod(COLORS.size)].first)
        }
    })
    /** The folder goes; its games stay in your library. */
    fun delete(c: Context, folderId: String) = save(c, all.value.filter { it.id != folderId })

    /**
     * A name for a folder from its games' titles: what they start with in common (a series, as
     * "Zelda" or "Mario Kart"), or the part of one title before a colon or dash.
     */
    fun suggestName(titles: List<String>): String {
        fun clean(t: String) = t.replace(Regex("\\s*[(\\[].*$"), "").replace(Regex("^(The|A)\\s+", RegexOption.IGNORE_CASE), "").trim()
        val words = titles.map { clean(it).split(Regex("\\s+")).filter { w -> w.isNotBlank() } }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return "New folder"
        if (words.size > 1) {
            val common = mutableListOf<String>()
            for (i in words.minOf { it.size }.let { 0 until it }) {
                val w = words[0][i]
                if (words.all { it[i].trimEnd(':', '-', ',').equals(w.trimEnd(':', '-', ','), ignoreCase = true) }) common += w.trimEnd(':', '-', ',') else break
            }
            if (common.isNotEmpty()) return common.joinToString(" ")
        }
        val one = clean(titles.first())
        val cut = one.split(Regex("\\s*[:–—]\\s*|\\s+-\\s+")).first().trim()
        return cut.split(Regex("\\s+")).take(3).joinToString(" ").ifBlank { "New folder" }
    }
}
