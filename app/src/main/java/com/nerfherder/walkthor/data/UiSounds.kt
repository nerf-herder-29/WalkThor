package com.nerfherder.walkthor.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.nerfherder.walkthor.R

/**
 * The games screen's little sounds ("Whisper"): a low, round tap as you move between bubbles, a
 * soft rising pair of notes for a new tab, one soft note when you pick something (an app, a
 * game's options), and a slow, gentle swell when a game starts. Quiet, played as game sounds so
 * the volume buttons set them, and they can be turned off on the Library tab.
 */
object UiSounds {
    enum class Kind {
        MOVE, TAB, PICK, LAUNCH,
        /** A game's disc or cartridge coming down to the bottom screen, and going on from there. */
        DROP_SLIDE, DROP_FALL, DROP_LAND_DISC, DROP_LAND_CART, DROP_UP, DROP_DOWN,
        /** The end of a row or list: a soft knock. */
        EDGE,
        /** Moving into another system's games (sorted by system), or a folder's. */
        SECTION,
    }

    private var pool: SoundPool? = null
    private val ids = HashMap<Kind, Int>()
    private var lastMove = 0L

    private fun prefs(c: Context) = c.getSharedPreferences("ui_sounds", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("on", on).apply()

    private fun ready(c: Context): SoundPool {
        pool?.let { return it }
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build()
        val app = c.applicationContext
        ids[Kind.MOVE] = p.load(app, R.raw.ui_tick, 1)
        ids[Kind.TAB] = p.load(app, R.raw.ui_tab, 1)
        ids[Kind.PICK] = p.load(app, R.raw.ui_select, 1)
        ids[Kind.LAUNCH] = p.load(app, R.raw.ui_launch, 1)
        ids[Kind.DROP_SLIDE] = p.load(app, R.raw.drop_slide, 1)
        ids[Kind.DROP_FALL] = p.load(app, R.raw.drop_fall, 1)
        ids[Kind.DROP_LAND_DISC] = p.load(app, R.raw.drop_land_disc, 1)
        ids[Kind.DROP_LAND_CART] = p.load(app, R.raw.drop_land_cart, 1)
        ids[Kind.DROP_UP] = p.load(app, R.raw.drop_send_up, 1)
        ids[Kind.DROP_DOWN] = p.load(app, R.raw.drop_send_down, 1)
        ids[Kind.EDGE] = p.load(app, R.raw.ui_knock, 1)
        // The usual move sound, a little lower (not the Games/Apps switch sound: that felt like leaving).
        ids[Kind.SECTION] = p.load(app, R.raw.ui_tick, 1)
        pool = p
        return p
    }

    /** Loads the sounds ahead (the first one would otherwise be silent while it loads). */
    fun warm(c: Context) { if (enabled(c)) runCatching { ready(c) } }

    /**
     * Plays [kind], placed between the Thor's speakers by [pan]: -1 the left, 0 the middle, 1 the
     * right (where the game it's about sits). Kept gentle: never all in one speaker.
     */
    fun play(c: Context, kind: Kind, pan: Float = 0f) {
        // Its rumble (its own switch, so it can be on with the sounds off).
        Haptics.forSound(c, kind)
        if (!enabled(c)) return
        // Holding the D-pad down: not a tap for every bubble that flies past.
        if (kind == Kind.MOVE) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastMove < 90) return
            lastMove = now
        }
        runCatching {
            val p = ready(c)
            val id = ids[kind] ?: return
            // About as loud as the background music (they were lost underneath it).
            val vol = when (kind) {
                Kind.MOVE -> 0.3f; Kind.SECTION -> 0.32f; Kind.TAB -> 0.33f; Kind.PICK -> 0.6f; Kind.LAUNCH -> 0.85f
                Kind.DROP_SLIDE -> 0.45f; Kind.DROP_FALL -> 0.5f; Kind.DROP_UP, Kind.DROP_DOWN -> 0.4f
                Kind.DROP_LAND_DISC, Kind.DROP_LAND_CART -> 0.75f
                Kind.EDGE -> 0.5f
            }
            val k = (pan.coerceIn(-1f, 1f) * 0.75f)
            val left = vol * kotlin.math.sqrt((1f - k) / 2f) * 1.414f
            val right = vol * kotlin.math.sqrt((1f + k) / 2f) * 1.414f
            p.play(id, left.coerceAtMost(1f), right.coerceAtMost(1f), 1, 0, if (kind == Kind.SECTION) 0.84f else 1f)
        }
    }
}
