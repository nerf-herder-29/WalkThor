package com.nerfherder.walkthor.data

import android.content.Context
import android.provider.DocumentsContract
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What WalkThor knows about a game, for the top screen when there's no description: its system,
 * the emulator it opens in, its file (and size) and when that was added to your folder. For a
 * shortcut, the app it opens in, its version and size, and when that app was installed.
 */
object GameDetails {
    suspend fun of(c: Context, rom: Rom, systemName: String): List<Pair<String, String>> = withContext(Background.dispatcher) {
        val out = ArrayList<Pair<String, String>>()
        out += "System" to systemName
        if (rom.system == PinnedShortcuts.SYSTEM) {
            // A shortcut (a Peanuts Native Switch game, say): the app it opens in, as a game's emulator
            // and file would be, with its version and size, and when it was put on the Thor.
            runCatching {
                PinnedShortcuts.load(c)
                val p = PinnedShortcuts.all.value.firstOrNull { it.key == rom.file } ?: return@runCatching
                out += "Opens in" to p.appLabel
                val pm = c.packageManager
                val info = pm.getPackageInfo(p.pkg, 0)
                val apk = info.applicationInfo?.sourceDir?.let { java.io.File(it) }
                out += "App" to listOfNotNull(
                    info.versionName?.takeIf { it.isNotBlank() && it.length < 24 }?.let { "Version $it" },
                    apk?.length()?.takeIf { it > 0 }?.let { sizeText(it) },
                ).joinToString(" · ").ifEmpty { p.pkg }
                info.firstInstallTime.takeIf { it > 0 }?.let { out += "Added" to dateText(it) }
            }
            return@withContext out
        }
        runCatching {
            val choices = GameLaunch.choices(c, rom.system)
            val id = GameLaunch.preferredFor(c, rom) ?: GameLaunch.preferred(c, rom.system)
            (choices.firstOrNull { it.id == id } ?: choices.firstOrNull())?.let { out += "Opens in" to it.label }
        }
        var file = rom.file
        var added: String? = null
        runCatching {
            val uri = RomLibrary.get(c).document(rom)
            if (uri != null) c.contentResolver.query(
                uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_MIME_TYPE),
                null, null, null,
            )?.use { cur ->
                if (cur.moveToFirst()) {
                    val dir = cur.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (cur.isNull(0)) 0L else cur.getLong(0)
                    if (!dir && size > 0) file += " · " + sizeText(size)
                    val at = if (cur.isNull(1)) 0L else cur.getLong(1)
                    if (at > 0) added = dateText(at)
                }
            }
        }
        out += "File" to file
        added?.let { out += "Added" to it }
        out
    }

    private fun sizeText(b: Long): String = when {
        b >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> String.format(Locale.US, "%.0f MB", b / (1L shl 20).toDouble())
        else -> String.format(Locale.US, "%.0f KB", (b / 1024.0).coerceAtLeast(1.0))
    }

    private fun dateText(at: Long): String {
        val now = System.currentTimeMillis()
        val sameYear = SimpleDateFormat("yyyy", Locale.US).format(Date(at)) == SimpleDateFormat("yyyy", Locale.US).format(Date(now))
        return SimpleDateFormat(if (sameYear) "d MMMM" else "d MMMM yyyy", Locale.getDefault()).format(Date(at))
    }
}
