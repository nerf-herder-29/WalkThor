package com.nerfherder.walkthor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Your avatar: a face built from parts (Settings › General › Your avatar), shown at the end of the
 * Games and Apps header and on the top screen as WalkThor starts. Just for fun: it isn't a
 * profile, and nothing about it leaves the Thor. Each part is a choice from a short list; the
 * colours come from the palettes below. Drawn by AvatarFace.
 */
data class Avatar(
    val shape: Int = 0,
    val skin: Int = 2,
    val freckles: Boolean = false,
    val hair: Int = 1,
    val hairColor: Int = 1,
    val eyes: Int = 0,
    val eyeColor: Int = 1,
    val brows: Int = 1,
    val nose: Int = 0,
    val mouth: Int = 0,
    val beard: Int = 0,
    val extra: Int = 3,
    val extraColor: Int = 0,
    val shirt: Int = 0,
    // From the avatar store (bought with coins from achievements; 0 is none).
    val outfit: Int = 0,
    val backdrop: Int = 0,
    val buddy: Int = 0,
    val effect: Int = 0,
) {
    /** As kept in the settings: the numbers in order. */
    fun encode(): String = listOf(shape, skin, if (freckles) 1 else 0, hair, hairColor, eyes, eyeColor, brows, nose, mouth, beard, extra, extraColor, shirt, outfit, backdrop, buddy, effect).joinToString(",")

    companion object {
        fun decode(s: String?): Avatar? = runCatching {
            val n = s!!.split(",").map { it.trim().toInt() }
            // (A face saved before the store has no store items.)
            fun at(i: Int) = n.getOrElse(i) { 0 }
            Avatar(n[0], n[1], n[2] == 1, n[3], n[4], n[5], n[6], n[7], n[8], n[9], n[10], n[11], n[12], n[13], at(14), at(15), at(16), at(17)).clamped()
        }.getOrNull()
    }

    /** Every part inside its list (an older or hand-edited setting can't break the drawing). */
    fun clamped() = copy(
        shape = shape.mod(Avatars.SHAPES.size), skin = skin.mod(Avatars.SKIN.size), hair = hair.mod(Avatars.HAIR.size),
        hairColor = hairColor.mod(Avatars.HAIR_COLORS.size), eyes = eyes.mod(Avatars.EYES.size), eyeColor = eyeColor.mod(Avatars.EYE_COLORS.size),
        brows = brows.mod(Avatars.BROWS.size), nose = nose.mod(Avatars.NOSES.size), mouth = mouth.mod(Avatars.MOUTHS.size),
        beard = beard.mod(Avatars.BEARDS.size), extra = extra.mod(Avatars.EXTRAS.size), extraColor = extraColor.mod(Avatars.EXTRA_COLORS.size),
        shirt = shirt.mod(Avatars.SHIRTS.size), outfit = outfit.mod(Avatars.OUTFITS.size), backdrop = backdrop.mod(Avatars.BACKDROPS.size),
        buddy = buddy.mod(Avatars.BUDDIES.size), effect = effect.mod(Avatars.EFFECTS.size),
    )
}

object Avatars {
    // The parts' names (as shown when building it) and colours.
    val SHAPES = listOf("Oval", "Round", "Long", "Square")
    val SKIN = listOf(0xFFF6DCC6, 0xFFF0C9A8, 0xFFE9B48F, 0xFFD9A27D, 0xFFC68A62, 0xFFA86F4A, 0xFF8D5A3B, 0xFF5E3A26).map { it.toInt() }
    val HAIR = listOf("Short", "Side part", "Long", "Bun", "Curly", "Buzz", "Spiky", "None")
    val HAIR_COLORS = listOf(0xFF120D0B, 0xFF3B2A20, 0xFF6B4A33, 0xFFC78C3C, 0xFFE8D1A0, 0xFFB8332D, 0xFF8A8A94, 0xFFEDEDED, 0xFF3F6FD8, 0xFFD94F8C).map { it.toInt() }
    val EYES = listOf("Open", "Narrow", "Happy", "Wide")
    val EYE_COLORS = listOf(0xFF3A2418, 0xFF4A6B8A, 0xFF3F7A50, 0xFF5A4030, 0xFF6C7A86, 0xFF7A5A2A).map { it.toInt() }
    val BROWS = listOf("Thin", "Thick", "Arched", "Flat")
    val NOSES = listOf("Small", "Long", "Round", "Button")
    val MOUTHS = listOf("Smile", "Grin", "Calm", "Smirk", "Open")
    val BEARDS = listOf("None", "Stubble", "Mustache", "Full", "Goatee")
    // (Kept in this order, as a face is saved by these numbers: new ones go on the end.)
    val EXTRAS = listOf(
        "None", "Glasses", "Round glasses", "Headphones", "Cap", "Beanie", "Crown", "Scarf", "Party hat", "Night cap", "Shades", "Star",
        "Bandana", "Bow", "Flower crown", "Headband", "Wizard hat", "Bunny ears", "Halo", "Retro visor", "Santa hat",
    )
    /** The extras you earn by playing (see AvatarUnlocks): their places in [EXTRAS]. */
    val EARNED_EXTRAS = (6..11).toSet() + setOf(18, 19, 20)
    /** The extras as the editor shows them: the ones to wear straight away, then the ones you earn. */
    val EXTRAS_SHOWN = EXTRAS.indices.filter { it !in EARNED_EXTRAS } + EXTRAS.indices.filter { it in EARNED_EXTRAS }
    val EXTRA_COLORS = listOf(0xFF1D1D22, 0xFFB8332D, 0xFF2A5BD7, 0xFF1FA34A, 0xFFF39800, 0xFF7A4FD6, 0xFFEDEDED, 0xFFD94F8C).map { it.toInt() }
    val SHIRTS = listOf(0xFF2A6F8F, 0xFF55555F, 0xFFD94F8C, 0xFF7A4FD6, 0xFFF39800, 0xFF1FA34A, 0xFFB8332D, 0xFFEDEDED, 0xFF1D1D22, 0xFF2A5BD7).map { it.toInt() }

    /** One thing in the avatar store: its name and what it costs in coins (the first in each list is "none", free). */
    data class StoreItem(val name: String, val price: Int)
    val OUTFITS = listOf(StoreItem("None", 0), StoreItem("Striped tee", 150), StoreItem("Hoodie", 200), StoreItem("Jersey", 200), StoreItem("Overalls", 250), StoreItem("Varsity", 300), StoreItem("Tux", 500))
    val BACKDROPS = listOf(StoreItem("Your colour", 0), StoreItem("Stripes", 100), StoreItem("Stars", 100), StoreItem("Checks", 150), StoreItem("Bubbles", 200), StoreItem("Sunset", 250), StoreItem("Galaxy", 400))
    val BUDDIES = listOf(StoreItem("None", 0), StoreItem("Slime", 500), StoreItem("Duck", 500), StoreItem("Cat", 600), StoreItem("Ghost", 600), StoreItem("Robot", 700), StoreItem("Dragon", 1000))
    val EFFECTS = listOf(StoreItem("None", 0), StoreItem("Sparkles", 200), StoreItem("Hearts", 300), StoreItem("Music", 300), StoreItem("Fireflies", 350), StoreItem("Rain cloud", 400), StoreItem("Aura", 600))

    private const val PREFS = "avatar"
    val current = MutableStateFlow(Avatar())
    /** The editor is open from the Games or Apps screen (Y, or tapping your avatar on the header). */
    val editing = MutableStateFlow(false)
    /** Whether it shows (on the header and as WalkThor starts). */
    val shown = MutableStateFlow(true)
    @Volatile private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        Avatar.decode(p.getString("face", null))?.let { current.value = it }
        shown.value = p.getBoolean("shown", true)
    }

    fun save(c: Context, a: Avatar) {
        val was = current.value
        current.value = a.clamped()
        // (For the achievements: a face of your own, and the extras you've tried.)
        if (current.value != was) runCatching { Achievements.changedAvatar(c, current.value) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("face", current.value.encode()).apply()
    }

    fun setShown(c: Context, on: Boolean) {
        shown.value = on
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("shown", on).apply()
    }

    /** A face at random (Y while building it), wearing only extras you have. */
    fun random(have: Set<Int> = emptySet()): Avatar {
        val r = kotlin.random.Random
        return Avatar(
            shape = r.nextInt(SHAPES.size), skin = r.nextInt(SKIN.size), freckles = r.nextInt(5) == 0,
            hair = r.nextInt(HAIR.size), hairColor = r.nextInt(HAIR_COLORS.size), eyes = r.nextInt(EYES.size),
            eyeColor = r.nextInt(EYE_COLORS.size), brows = r.nextInt(BROWS.size), nose = r.nextInt(NOSES.size),
            mouth = r.nextInt(MOUTHS.size), beard = if (r.nextInt(3) == 0) 1 + r.nextInt(BEARDS.size - 1) else 0,
            extra = if (r.nextInt(2) == 0) EXTRAS.indices.filter { it !in EARNED_EXTRAS || it in have }.random(r) else 0, extraColor = r.nextInt(EXTRA_COLORS.size),
            shirt = r.nextInt(SHIRTS.size),
        )
    }
}
