package com.nerfherder.walkthor.data

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Shortcuts other apps add to your home screen (PokeDaisy's "add to home screen" for a game, for
 * example), for when WalkThor is your home app. Each shows up with your games, with its icon as
 * its cover, and starts like any other game.
 */
object PinnedShortcuts {
    /** The pretend system shortcuts are filed under. */
    const val SYSTEM = "shortcut"
    private const val PREFS = "pinned_shortcuts"

    data class Pinned(val key: String, val pkg: String, val id: String, val label: String, val appLabel: String)

    private val _all = MutableStateFlow<List<Pinned>>(emptyList())
    val all: StateFlow<List<Pinned>> = _all.asStateFlow()
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        _all.value = prefs(c).getStringSet("items", emptySet()).orEmpty().mapNotNull { line ->
            line.split('\t').takeIf { it.size == 5 }?.let { Pinned(it[0], it[1], it[2], it[3], it[4]) }
        }.sortedBy { it.label.lowercase() }
        // Icons saved before they filled their whole square: once, again, edge to edge.
        if (!prefs(c).getBoolean("icons_full", false)) Thread({ refreshIcons(c.applicationContext) }, "Shortcut icons").start()
    }

    /**
     * Saves a shortcut's icon. Android's layered (adaptive) icons are drawn edge to edge, so the
     * icon fills its bubble or tile in whatever shape that is (rather than the system's own mask,
     * which left transparent corners); others as they are.
     */
    private fun saveIcon(c: Context, key: String, d: android.graphics.drawable.Drawable) {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (d is android.graphics.drawable.AdaptiveIconDrawable) {
            // The layers are 108 units with the 72 in the middle meant to show: that middle fills the square.
            val o = size / 4
            d.background?.let { it.setBounds(-o, -o, size + o, size + o); it.draw(canvas) }
            d.foreground?.let { it.setBounds(-o, -o, size + o, size + o); it.draw(canvas) }
        } else {
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
        }
        val f = iconFile(c, key)
        f.parentFile?.mkdirs()
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Saves your shortcuts' icons again (edge to edge); needs WalkThor to be the home app. */
    private fun refreshIcons(c: Context) {
        runCatching {
            val la = c.getSystemService(LauncherApps::class.java) ?: return
            if (!la.hasShortcutHostPermission()) return
            for (p in _all.value) runCatching {
                val q = LauncherApps.ShortcutQuery().setPackage(p.pkg).setShortcutIds(listOf(p.id))
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
                val info = la.getShortcuts(q, Process.myUserHandle())?.firstOrNull() ?: return@runCatching
                la.getShortcutIconDrawable(info, c.resources.displayMetrics.densityDpi)?.let { saveIcon(c, p.key, it) }
            }
            prefs(c).edit().putBoolean("icons_full", true).apply()
            // So the pictures are read again.
            GameArt.get(c).refresh()
        }
    }

    private fun save(c: Context, list: List<Pinned>) {
        prefs(c).edit().putStringSet("items", list.map { listOf(it.key, it.pkg, it.id, it.label, it.appLabel).joinToString("\t") }.toSet()).apply()
        _all.value = list.sortedBy { it.label.lowercase() }
    }

    /** A name for the shortcut without dots (it's used like a file name). */
    private fun keyOf(pkg: String, id: String) = "${pkg}_$id".replace(Regex("""[^A-Za-z0-9_-]"""), "_")

    /** The icon's file, its cover. */
    fun iconFile(c: Context, key: String) = File(c.filesDir, "shortcuts/$key.png")

    /** An app asked to add [info] to the home screen: keep it, with its icon. */
    fun add(c: Context, info: ShortcutInfo): Pinned {
        load(c)
        val label = (info.longLabel ?: info.shortLabel)?.toString()?.takeIf { it.isNotBlank() } ?: info.id
        val appLabel = runCatching {
            c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(info.`package`, 0)).toString()
        }.getOrDefault(info.`package`)
        val p = Pinned(keyOf(info.`package`, info.id), info.`package`, info.id, label.replace('\t', ' '), appLabel.replace('\t', ' '))
        runCatching {
            val la = c.getSystemService(LauncherApps::class.java)
            val d = la?.getShortcutIconDrawable(info, c.resources.displayMetrics.densityDpi)
            if (d != null) saveIcon(c, p.key, d)
        }
        save(c, _all.value.filterNot { it.key == p.key } + p)
        return p
    }

    fun remove(c: Context, key: String) {
        load(c)
        val p = _all.value.firstOrNull { it.key == key } ?: return
        runCatching {
            // Tell Android this home screen no longer shows it.
            val la = c.getSystemService(LauncherApps::class.java)
            val still = _all.value.filter { it.pkg == p.pkg && it.key != key }.map { it.id }
            la?.pinShortcuts(p.pkg, still, Process.myUserHandle())
        }
        iconFile(c, key).delete()
        save(c, _all.value.filterNot { it.key == key })
    }

    /**
     * The system a shortcut's games really are, from the app that made it (its name and app ID), so
     * they look like their system's games (ring, label, game card) and get their artwork, while
     * still starting through the shortcut. Switch 2 first: BananaNative, Hokkaido, Swap2-Native and
     * the like make apps of Switch 2 games; Peanuts Native (a BananaNative fork), and Eden and its
     * relatives, of Switch games; 3comp, Pocket Native and other 3DS recompilers (and 3DS
     * emulators' own shortcuts), of 3DS games. Asterwake (another BananaNative fork) runs both Switch
     * 2 and Switch games, so its shortcuts are told apart by the game's title ID in the shortcut's
     * ID ("game-0400…": Switch 2, "game-0100…": Switch), as for any app of that family.
     */
    fun systemOfApp(pkg: String, appLabel: String = "", id: String = ""): String? {
        val k = "$pkg $appLabel".lowercase()
        TITLE_ID.find(id)?.let { m -> return if (m.groupValues[1] == "4") "switch2" else "switch" }
        return when {
            SWITCH2.any { it in k } -> "switch2"
            SWITCH.any { it in k } || pkg.startsWith("dev.nxnative.") -> "switch"
            N3DS.any { it in k } -> "3ds"
            else -> null
        }
    }
    private val SWITCH2 = listOf("banana", "hokkaido", "swap2", "switch 2", "switch2", "nx2", "s2arm", "sx2", "asterwake")
    /** A Switch title ID as BananaNative's family names their shortcuts ("game-0400…"): 04 is Switch 2, 01 Switch. */
    private val TITLE_ID = Regex("""(?i)^game-0([14])[0-9a-f]{14}$""")
    private val SWITCH = listOf("peanut", "eden", "yuzu", "sudachi", "citron", "suyu")
    // ("citra" isn't in "citron": that one's checked first anyway.)
    private val N3DS = listOf("3comp", "3dscomp", "3dsrecomp", "pocket native", "pocketnative", "zakuro", "azahar", "citra", "lime3ds", "borked3ds", "mandarine", "3ds")

    /**
     * How the art sites should know [rom], a shortcut to a game of a real system (a Peanuts Native
     * one: Switch; a 3comp one: 3DS): that system, and its name as a file of it. Null for any other shortcut (and
     * anything that isn't a shortcut). Its pictures are still kept as the shortcut's own.
     */
    fun lookupRom(rom: Rom): Rom? {
        if (rom.system != SYSTEM) return null
        val system = looksLike(rom).takeIf { it != SYSTEM } ?: return null
        val name = rom.title.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().ifEmpty { return null }
        return Rom(system, name + (EXTENSIONS[system] ?: ""), rom.title)
    }
    private val EXTENSIONS = mapOf("switch" to ".nsp", "switch2" to ".nsp", "3ds" to ".3ds")

    /** The system [rom] looks like: its own, or for a shortcut, its games' real one where known. */
    fun looksLike(rom: Rom): String =
        if (rom.system != SYSTEM) rom.system
        else _all.value.firstOrNull { it.key == rom.file }?.let { systemOfApp(it.pkg, it.appLabel, it.id) } ?: SYSTEM

    /** Your shortcuts as games, for the games screen. */
    fun asRoms(list: List<Pinned>): List<Rom> = list.map { Rom(SYSTEM, it.key, it.label) }

    fun find(c: Context, rom: Rom): Pinned? {
        load(c)
        return _all.value.firstOrNull { it.key == rom.file }
    }

    /** Starts the shortcut; returns null if it started, or what went wrong. */
    /** The app [rom]'s shortcut opens. */
    fun appOf(c: Context, rom: Rom): String? = find(c, rom)?.pkg

    fun start(c: Context, rom: Rom, options: Bundle?): String? {
        val p = find(c, rom) ?: return "That shortcut is gone"
        val la = c.getSystemService(LauncherApps::class.java) ?: return "Android's launcher service isn't there"
        if (!la.hasShortcutHostPermission()) return "WalkThor needs to be your home app to open shortcuts"
        return runCatching { la.startShortcut(p.pkg, p.id, null, options, Process.myUserHandle()); null }
            .getOrElse { e -> "${p.appLabel} couldn't open it (${e.javaClass.simpleName}: ${e.message?.take(80)})" }
    }
}

/** The system this game looks like (see [PinnedShortcuts.looksLike]). */
val Rom.look: String get() = PinnedShortcuts.looksLike(this)
