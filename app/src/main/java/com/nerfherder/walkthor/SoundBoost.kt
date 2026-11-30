package com.nerfherder.walkthor

import android.content.Context
import android.media.audiofx.DynamicsProcessing

/**
 * Sound boost and quality for everything the Thor plays: louder than the top of the volume, a
 * tone (an equaliser), and a limiter so loud moments don't crackle. One of Android's own effects
 * on the Thor's whole output, held by WalkThor's service while it runs (put back when it starts,
 * after a reboot too). A few apps play sound in ways it doesn't reach.
 */
object SoundBoost {
    /** A tone: gains (dB) for 120 Hz, 500 Hz, 2 kHz, 6 kHz and up. */
    enum class Tone(val label: String, val gains: FloatArray, val detail: String) {
        FLAT("Flat", floatArrayOf(0f, 0f, 0f, 0f, 0f), "As the game made it"),
        CLEAR("Clear", floatArrayOf(-1f, -1f, 2f, 3f, 2f), "Voices and detail stand out"),
        BASS("Bass", floatArrayOf(5f, 2f, 0f, 0f, 0f), "Fuller low end, which small speakers lose"),
        WARM("Warm", floatArrayOf(3f, 2f, 0f, -1f, -2f), "Softer and rounder, less sharp"),
    }
    val boosts = listOf(0, 3, 6, 9)
    private val cutoffs = floatArrayOf(120f, 500f, 2000f, 6000f, 20000f)

    private fun prefs(c: Context) = c.getSharedPreferences("sound_boost", Context.MODE_PRIVATE)
    fun boost(c: Context): Int = prefs(c).getInt("boost", 0)
    fun tone(c: Context): Tone = runCatching { Tone.valueOf(prefs(c).getString("tone", null) ?: "FLAT") }.getOrDefault(Tone.FLAT)
    fun set(c: Context, boost: Int = boost(c), tone: Tone = tone(c)) {
        prefs(c).edit().putInt("boost", boost).putString("tone", tone.name).apply()
        apply(c)
    }

    private var effect: DynamicsProcessing? = null
    /** Whether it's working, for Settings: null when it's off. */
    @Volatile var problem: String? = null; private set

    /** Puts the chosen boost and tone on the Thor's output, or takes them off. */
    @Synchronized
    fun apply(c: Context) {
        val boost = boost(c)
        val tone = tone(c)
        runCatching { effect?.release() }
        effect = null
        problem = null
        if (boost == 0 && tone == Tone.FLAT) return
        runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, cutoffs.size, false, 0, false, 0, true,
            ).build()
            val eq = DynamicsProcessing.Eq(true, true, cutoffs.size)
            for (i in cutoffs.indices) eq.setBand(i, DynamicsProcessing.EqBand(true, cutoffs[i], tone.gains[i]))
            config.setPreEqAllChannelsTo(eq)
            // Catches peaks just under full scale, so the boost doesn't clip.
            config.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
            config.setInputGainAllChannelsTo(boost.toFloat())
            // Session 0: the Thor's whole output.
            effect = DynamicsProcessing(1000, 0, config).also { it.enabled = true }
        }.onFailure { problem = "Android didn't let WalkThor change the Thor's sound (${it.javaClass.simpleName})" }
    }
}
