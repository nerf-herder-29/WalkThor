package com.nerfherder.walkthor.data

import android.content.Context

/**
 * What Say it understands besides names: "play my last game", "something random", "my
 * favorites", a system ("GameCube games"), "all my games", "lights blue" (a stick light colour,
 * or "lights off"), "brightness 40" (or up / down), and on Apps "open …" and "my games". Each is
 * offered as the top choice under what you said; A does it.
 */
object VoiceCommands {
    sealed class Command {
        data object PlayLast : Command()
        data object Random : Command()
        data object Favorites : Command()
        data object AllGames : Command()
        data object ToGames : Command()
        data class System(val key: String, val name: String) : Command()
        data class Lights(val index: Int, val name: String) : Command()
        data class Brightness(val percent: Int) : Command()
    }

    /** Colour words, to places in the stick lights' colours (StickLights.COLORS). */
    private val COLOURS = linkedMapOf(
        "teal" to 0, "cyan" to 0, "white" to 1, "red" to 2, "orange" to 3, "yellow" to 4, "amber" to 4, "gold" to 4,
        "green" to 5, "blue" to 6, "purple" to 7, "violet" to 7, "pink" to 8, "off" to 9,
    )
    private val NUMBER_WORDS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90, "hundred" to 100,
    )

    /** The words to listen for, besides names (for WalkThor's own speech model). */
    fun words(systemNames: List<String>): List<String> =
        listOf(
            "play my last game", "last game", "something random", "random", "my favorites", "favorites", "all my games", "all games",
            "my games", "games", "lights", "brightness", "up", "down", "open", "percent", "show", "surprise me",
        ) + COLOURS.keys + NUMBER_WORDS.keys + systemNames.map { it.lowercase() }

    /** A number said as digits or words ("forty five", "45", "one hundred"). */
    private fun number(ws: List<String>): Int? {
        ws.firstNotNullOfOrNull { it.toIntOrNull() }?.let { return it }
        var total = 0; var any = false
        for (w in ws) {
            val n = NUMBER_WORDS[w] ?: continue
            any = true
            total = if (n == 100) maxOf(total, 1) * 100 else total + n
        }
        return total.takeIf { any }
    }

    /**
     * The command in [said], if there is one. [systems]: (key, name) of the systems in your
     * library; [games]: on the games screen (or Apps).
     */
    fun find(said: String, systems: List<Pair<String, String>>, games: Boolean): Command? {
        val ws = VoiceSearch.words(said)
        if (ws.isEmpty()) return null
        fun has(vararg w: String) = w.any { it in ws }
        if (has("brightness", "bright")) {
            number(ws)?.let { return Command.Brightness(it.coerceIn(5, 100)) }
            if (has("up")) return Command.Brightness(-1)
            if (has("down")) return Command.Brightness(-2)
        }
        if (has("lights", "light")) {
            COLOURS.entries.firstOrNull { it.key in ws }?.let { return Command.Lights(it.value, it.key) }
        }
        if (has("random", "surprise") || (has("something") && ws.size <= 3)) return Command.Random
        if (!games) {
            if (has("games", "game")) return Command.ToGames
            return null
        }
        if (has("last") && has("game", "played", "play")) return Command.PlayLast
        if (has("continue")) return Command.PlayLast
        if (has("favorites", "favourites", "favorite", "favourite")) return Command.Favorites
        if (has("all", "everything") && (has("games") || ws.size <= 2)) return Command.AllGames
        // A system: every word of its name heard (the longest such name, so "Game Boy Advance" beats "Game Boy").
        val sw = ws.map { VoiceSearch.norm(it) }.toSet()
        systems.map { (k, n) -> Triple(k, n, VoiceSearch.words(n).map { VoiceSearch.norm(it) }) }
            .filter { (_, _, nw) -> nw.isNotEmpty() && nw.all { it in sw } }
            .maxByOrNull { it.third.size }
            ?.let { (k, n, _) -> return Command.System(k, n) }
        return null
    }

    /** How a command reads as a choice: (what, small capitals beside it). */
    fun label(cmd: Command): Pair<String, String> = when (cmd) {
        Command.PlayLast -> "Play my last game" to "COMMAND"
        Command.Random -> "Something random" to "COMMAND"
        Command.Favorites -> "Show my favorites" to "COMMAND"
        Command.AllGames -> "Show all my games" to "COMMAND"
        Command.ToGames -> "Go to my games" to "COMMAND"
        is Command.System -> "Show ${cmd.name} games" to "COMMAND"
        is Command.Lights -> (if (cmd.index == 9) "Stick lights off" else "Stick lights ${cmd.name}") to "COMMAND"
        is Command.Brightness -> (when (cmd.percent) { -1 -> "Brighter"; -2 -> "Dimmer"; else -> "Brightness ${cmd.percent}%" }) to "COMMAND"
    }

    /** Does the commands that aren't about the screen you're on (the lights, the brightness). */
    fun doEverywhere(c: Context, cmd: Command): Boolean {
        when (cmd) {
            is Command.Lights -> {
                com.nerfherder.walkthor.StickLights.setColor(c, com.nerfherder.walkthor.StickLights.COLORS[cmd.index])
            }
            is Command.Brightness -> {
                val now = runCatching { com.nerfherder.walkthor.ScreenControls.top(c) }.getOrDefault(0.5f)
                val level = when (cmd.percent) { -1 -> now + 0.2f; -2 -> now - 0.2f; else -> cmd.percent / 100f }.coerceIn(0.05f, 1f)
                runCatching { com.nerfherder.walkthor.ScreenControls.setTop(c, level) }
                runCatching { com.nerfherder.walkthor.ScreenControls.setBottom(c, level) }
            }
            else -> return false
        }
        return true
    }
}
