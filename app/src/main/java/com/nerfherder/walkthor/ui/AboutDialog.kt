package com.nerfherder.walkthor.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

private const val REPO = "https://github.com/nerf-herder-29/WalkThor"

private data class Component(val name: String, val use: String, val license: String)

private val COMPONENTS = listOf(
    Component("PdfBox-Android (port of Apache PDFBox)", "Reading PDF text for search", "Apache License 2.0"),
    Component("Coil", "Showing images", "Apache License 2.0"),
    Component("Vosk & JNA", "Captions: offline speech recognition", "Apache License 2.0"),
    Component("ES-DE’s launch rules", "How to start games in each emulator", "MIT License"),
    Component("HiddenApiBypass (LSPosed)", "Reaching the Thor’s system helper", "Apache License 2.0"),
    Component("Jetpack Compose & AndroidX", "Interface and app framework", "Apache License 2.0"),
    Component("Kotlin & kotlinx.coroutines", "Language runtime, background work", "Apache License 2.0"),
    Component("Space Grotesk", "The app's typeface and icon", "SIL Open Font License 1.1"),
    Component("TimGM6mb sound font (Tim Brechbill, David Bolton)", "The instruments in WalkThor's background music", "GNU GPL 2.0"),
)

/**
 * Shown before swipe-to-open can be switched on: what the accessibility service does, what it
 * accesses, and what it doesn't, with an explicit choice. Required by Google Play for apps that
 * use an accessibility service without being an accessibility tool.
 */
@Composable
fun SwipeDisclosureDialog(onAgree: () -> Unit, onDecline: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BookColors.Surface,
        title = { Text("Before you allow accessibility access", fontFamily = DisplayFont) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "WalkThor uses an Android accessibility service, “WalkThor”, for two things: " +
                        "opening WalkThor from the AYN button during games (if you switch that on), and handing your game back Android's top performance priority after " +
                        "WalkThor opens, so the game doesn't slow down.",
                    color = BookColors.Text,
                )
                Spacer(Modifier.height(12.dp))
                Text("What it does on the game's screen", style = EyebrowStyle)
                Text(
                    "While a game is running, a couple of seconds after WalkThor opens (or after you finish typing " +
                        "a search), it taps the very top edge " +
                        "of the game's screen once, in the middle, just as you could yourself. Android gives top " +
                        "priority to the screen you last touched, so this hands it back to the game. Turning off " +
                        "accessibility access stops it too.",
                    color = BookColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text("What it accesses", style = EyebrowStyle)
                Text(
                    "Your button presses, for two things only: the shortcuts you set in Settings → Shortcuts (the AYN " +
                        "button, Back pressed twice or held), and, only if you agree on the " +
                        "Controls screen and only while that screen is open, lighting up the matching buttons. Every " +
                        "press but the AYN button's is passed straight on to your game; none is recorded or stored. " +
                        "And which app is in front on each screen, to tell when a game is running.",
                    color = BookColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text("What it doesn't do", style = EyebrowStyle)
                Text(
                    "It doesn't read what's on your screen or in other apps (beyond the above) and doesn't record what you type. " +
                        "It doesn't collect, store or share any data, and never sends anything it sees anywhere.",
                    color = BookColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "You can turn it off any time from Settings (⋮) or Android's Accessibility settings.",
                    color = BookColors.TextMuted,
                    fontSize = 12.sp,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAgree,
                colors = ButtonDefaults.buttonColors(containerColor = BookColors.ButtonFill, contentColor = BookColors.Text),
                border = androidx.compose.foundation.BorderStroke(1.dp, BookColors.ButtonEdge),
            ) { Text("Agree & continue", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { FocusTextButton(onClick = onDecline) { Text("No thanks", color = BookColors.TextMuted) } },
    )
}

/** Explains "Open when an emulator starts" before it's switched on. */
@Composable
fun EmulatorDisclosureDialog(onAgree: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BookColors.Surface,
        title = { Text("Open when an emulator starts", fontFamily = DisplayFont) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Whenever one of your emulators comes to the front, from any frontend, WalkThor's drawer opens on the " +
                        "bottom screen, with its tabs along the top.",
                    color = BookColors.Text,
                )
                Spacer(Modifier.height(12.dp))
                Text("What it accesses", style = EyebrowStyle)
                Text(
                    "Through WalkThor's accessibility service: which app comes to the front, and nothing else.",
                    color = BookColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text("What it doesn't do", style = EyebrowStyle)
                Text(
                    "It never reads notifications or anything on the game's screen. Nothing is sent anywhere.",
                    color = BookColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Needs accessibility access. Turn it off any time from Settings (⋮).",
                    color = BookColors.TextMuted,
                    fontSize = 12.sp,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAgree,
                colors = ButtonDefaults.buttonColors(containerColor = BookColors.ButtonFill, contentColor = BookColors.Text),
                border = androidx.compose.foundation.BorderStroke(1.dp, BookColors.ButtonEdge),
            ) { Text("Turn on", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { FocusTextButton(onClick = onDismiss) { Text("Not now", color = BookColors.TextMuted) } },
    )
}

/** Version, license, privacy summary, open-source credits and trademark note. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.9f)
                .background(BookColors.Surface, RoundedCornerShape(16.dp))
                .border(1.dp, BookColors.Hairline, RoundedCornerShape(16.dp))
                .padding(18.dp)
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text("About", style = EyebrowStyle)
                Text("WalkThor", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = BookColors.Text)
                Text("Version $version · MIT License · © 2026 nerf-herder-29", color = BookColors.TextMuted, fontSize = 12.sp)

                Section("Privacy")
                Body(
                    "WalkThor doesn't collect or share any data. It only goes online for one thing: downloading the " +
                        "speech model the first time you turn on Captions. Guides, reading positions and game links " +
                        "stay on this device and are removed if you uninstall. " +
                        "It reads only what you point it at: guides you import, and the file names in a ROMs folder you link. The " +
                        "accessibility service responds " +
                        "to the button shortcuts you set (Settings → Shortcuts), and, during a game, taps the top edge " +
                        "of the game's screen once to hand it back top performance priority, only when a game is in front there " +
                        "(so it notes which app is in front on each screen); with Open when an emulator starts " +
                        "on, it uses that to see an emulator start. It never reads other apps' screens or notifications. " +
                        "Mirror and the Stats tab's FPS meter use the top screen's picture only while you use them (Android " +
                        "asks first); the picture is never sent, and saved only as a screenshot when you press the Shots tab's button, or as a clip " +
                        "when you switch clips on (the last seconds are kept in memory only until you press Save). The Stats tab reads the battery, heat, memory " +
                        "and CPU speed from Android, on the device only. Face Buttons can light up the buttons you press, only " +
                        "while that screen is open; presses go straight on to the game and aren't kept. With a shortcut " +
                        "set, it watches presses for that shortcut's buttons only; every other press goes straight on, and none are kept."
                )

                // A saved crash report, if WalkThor has crashed, for sharing in a bug report.
                var crash by remember { mutableStateOf(com.nerfherder.walkthor.CrashLog.file(context)?.lastModified()) }
                crash?.let { at ->
                    Section("Last crash")
                    Body(
                        "WalkThor crashed on " +
                            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(at)) +
                            ". The report stays on this device; share it if you'd like to report the problem."
                    )
                    Row {
                        FocusTextButton(onClick = { com.nerfherder.walkthor.CrashLog.share(context) }) { Text("Share report") }
                        FocusTextButton(onClick = { com.nerfherder.walkthor.CrashLog.clear(context); crash = null }) {
                            Text("Delete", color = BookColors.TextMuted)
                        }
                    }
                }

                // Diagnostics: the performance check readout (moved here from Settings (⋮)).
                Section("Diagnostics")
                // If Android has closed WalkThor to free memory (heavy games), what happened.
                remember { com.nerfherder.walkthor.Revive.lastNote(context) }?.let { Body(it) }
                com.nerfherder.walkthor.CloseApps.lastNote?.let { Body("Close all apps: $it") }
                com.nerfherder.walkthor.Shortcuts.rumbleProblem?.let { Body("Shortcut rumble: $it") }
                com.nerfherder.walkthor.ControllerLock.locked.value?.let { Body("Controller locked to the ${it.label}") }
                com.nerfherder.walkthor.ControllerLock.lastNote?.let { Body("Controller lock: $it") }
                Body("Notifications on the bottom screen: ${com.nerfherder.walkthor.BottomNotifications.lastNote}")
                // Game companions (a mod inside the game talking to WalkThor).
                run {
                    val c by com.nerfherder.walkthor.GameCompanion.status.collectAsState()
                    Body(
                        "Game companion: " + when {
                            c.problem != null -> c.problem!!
                            c.connected -> "connected" + (c.hello?.let { " ($it)" } ?: "") + " \u00B7 ${c.beats} heartbeat${if (c.beats == 1L) "" else "s"}"
                            c.hello != null -> "was connected (${c.hello}), not right now"
                            c.listening -> "none connected yet (listening on this device, port ${com.nerfherder.walkthor.GameCompanion.PORT})"
                            else -> "not listening"
                        }
                    )
                }
                run {
                    var testNote by remember { mutableStateOf<String?>(null) }
                    fun describe(t: com.nerfherder.walkthor.BottomNotifications.Test) = when (t) {
                        com.nerfherder.walkthor.BottomNotifications.Test.SENT -> "Sent. It should drop down on the bottom screen in a moment, and not pop up on the top one"
                        com.nerfherder.walkthor.BottomNotifications.Test.SHOWN_DIRECTLY_OFF -> "Shown straight away: the switch in Settings → Sound is off, so nothing went through Android"
                        com.nerfherder.walkthor.BottomNotifications.Test.SHOWN_DIRECTLY_NO_ACCESS -> "Shown straight away: WalkThor doesn't have notification access yet, so nothing went through Android"
                        com.nerfherder.walkthor.BottomNotifications.Test.NEEDS_PERMISSION -> "WalkThor needs permission to send notifications for the test"
                    }
                    val askPost = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                    ) { ok ->
                        testNote = if (ok) describe(com.nerfherder.walkthor.BottomNotifications.sendTest(context))
                        else "Not allowed, so the test can't go through Android"
                    }
                    FocusTextButton(onClick = {
                        val t = com.nerfherder.walkthor.BottomNotifications.sendTest(context)
                        if (t == com.nerfherder.walkthor.BottomNotifications.Test.NEEDS_PERMISSION && android.os.Build.VERSION.SDK_INT >= 33)
                            askPost.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else testNote = describe(t)
                    }) { Text("Send a test notification") }
                    testNote?.let { Body(it) }
                }
                // What the quick controls on Now playing can do on this device.
                val controls by androidx.compose.runtime.produceState(emptyList<String>()) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nerfherder.walkthor.ScreenControls.report(context) }
                }
                if (controls.isNotEmpty()) {
                    Text("Brightness and FPS", color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                    controls.forEach { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
                }
                // The stick lights' log: every write, check and AYN change, to share when they misbehave.
                if (com.nerfherder.walkthor.StickLights.available()) {
                    var lightsLog by remember { mutableStateOf(com.nerfherder.walkthor.StickLights.logged()) }
                    Text("Stick lights log", color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                    Body("Everything WalkThor and AYN did to the stick lights since WalkThor started (kept in memory only). Close and open the lid, or change colours, then share it.")
                    lightsLog.takeLast(12).forEach { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
                    Row {
                        FocusTextButton(onClick = { lightsLog = com.nerfherder.walkthor.StickLights.logged() }) { Text("Refresh") }
                        FocusTextButton(onClick = {
                            Thread({
                                val text = (com.nerfherder.walkthor.StickLights.probe(context) + "" + com.nerfherder.walkthor.StickLights.logged()).joinToString("\n")
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
                                runCatching { context.startActivity(android.content.Intent.createChooser(send, "Share stick lights log").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }, "WalkThor stick lights share").start()
                        }) { Text("Share log") }
                    }
                }
                // Memory during games: free memory and the bottom screen's apps being closed and restarted.
                var memLog by remember { mutableStateOf(com.nerfherder.walkthor.MemoryWatch.logged()) }
                Text("Memory during games", color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                Body(
                    "While a game is in front, WalkThor notes the free memory every few seconds and, with Force SELinux off, " +
                        "when the bottom screen's apps are closed by Android and start again. Play until the bottom screen " +
                        "flashes, then share this."
                )
                com.nerfherder.walkthor.MemoryWatch.summary()?.let { Body(it) }
                Body("Keeper (keeps the bottom screen's apps protected while WalkThor is closed): ${com.nerfherder.walkthor.MemoryWatch.keeperStatus(context)}")
                memLog.takeLast(14).forEach { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
                Row {
                    FocusTextButton(onClick = { memLog = com.nerfherder.walkthor.MemoryWatch.logged() }) { Text("Refresh") }
                    FocusTextButton(onClick = { Thread({ com.nerfherder.walkthor.MemoryWatch.share(context) }, "WalkThor memory share").start() }) { Text("Share log") }
                    FocusTextButton(onClick = { com.nerfherder.walkthor.MemoryWatch.clear(context); memLog = emptyList() }) { Text("Clear", color = BookColors.TextMuted) }
                }
                // How the last game ended, from the device's own records (saved after each game).
                if (com.nerfherder.walkthor.GameReport.exists(context)) {
                    Body("After each game, WalkThor saves the device's own records of how it ended: what Android's memory killer, the kernel and the emulator reported. Share it after a crash.")
                    FocusTextButton(onClick = { Thread({ com.nerfherder.walkthor.GameReport.share(context) }, "WalkThor game report share").start() }) { Text("Share game report") }
                }
                // If the drawer couldn't open, why (WalkThor opened as an app instead).
                com.nerfherder.walkthor.Drawer.problem.collectAsState().value?.let { Body(it) }
                // Every recent time WalkThor closed, and why (for finding a pattern).
                var closes by remember { mutableStateOf(com.nerfherder.walkthor.ExitHistory.lines(context)) }
                if (closes.isNotEmpty()) {
                    Text("Recent closes", color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                    closes.take(8).forEach { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
                    Row {
                        FocusTextButton(onClick = { com.nerfherder.walkthor.ExitHistory.share(context) }) { Text("Share recent closes") }
                        FocusTextButton(onClick = { com.nerfherder.walkthor.ExitHistory.clear(context); closes = emptyList() }) {
                            Text("Clear", color = BookColors.TextMuted)
                        }
                    }
                }
                // Button test: does the AYN button reach WalkThor?
                val testing by com.nerfherder.walkthor.ButtonTest.running.collectAsState()
                val testSeen by com.nerfherder.walkthor.ButtonTest.seen.collectAsState()
                val testProblem by com.nerfherder.walkthor.ButtonTest.problem.collectAsState()
                Text("Button test", color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                Body(
                    if (testing) "Listening for 30 seconds. Tap the AYN button, then hold it, then close AYN's drawer and come back here."
                    else "Shows which button presses and windows reach WalkThor for 30 seconds, to see whether WalkThor could open from the AYN button. Presses still work as normal."
                )
                testProblem?.let { Text(it, color = Color(0xFFE0A15A), fontSize = 12.sp) }
                testSeen.forEach { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
                // The last few AYN button presses and what WalkThor made of them.
                val aynLog by com.nerfherder.walkthor.AynButton.log.collectAsState()
                aynLog.forEach { Text(it, color = BookColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
                Row {
                    FocusTextButton(onClick = { if (testing) com.nerfherder.walkthor.ButtonTest.stop() else com.nerfherder.walkthor.ButtonTest.start() }) {
                        Text(if (testing) "Stop button test" else "Start button test")
                    }
                    if (!testing && (testSeen.isNotEmpty() || aynLog.isNotEmpty())) FocusTextButton(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, com.nerfherder.walkthor.ButtonTest.report())
                        runCatching { context.startActivity(android.content.Intent.createChooser(send, "Share button test").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Share result") }
                }
                val perfOn by com.nerfherder.walkthor.PerfCheck.enabled.collectAsState()
                Body(
                    "Performance check shows on the dimmed screen whether WalkThor or your game has Android's " +
                        "top priority, and how often WalkThor is drawing. Only needed if a game seems slower with " +
                        "WalkThor open."
                )
                FocusTextButton(onClick = { com.nerfherder.walkthor.PerfCheck.setEnabled(context, !perfOn) }) {
                    Text(if (perfOn) "Turn off performance check" else "Turn on performance check")
                }

                Section("Open-source software")
                COMPONENTS.forEach { c ->
                    Text(c.name, color = BookColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
                    Text("${c.use} · ${c.license}", color = BookColors.TextMuted, fontSize = 12.sp)
                }
                Body(
                    "Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0. PdfBox-Android includes software " +
                        "developed at The Apache Software Foundation (https://www.apache.org/). Space Grotesk is " +
                        "copyright 2020 The Space Grotesk Project Authors (https://github.com/floriankarsten/space-grotesk); " +
                        "SIL Open Font License 1.1: https://openfontlicense.org."
                )

                Section("Thanks")
                Body(
                    "Artwork and descriptions come from ScreenScraper (screenscraper.fr), SteamGridDB " +
                        "(steamgriddb.com) and the libretro thumbnails, made by their communities. " +
                        "Keep big games loaded follows asa07-salihg's research into memory kills on the AYN Thor " +
                        "(github.com/Droid-Deck/DroidDeck/issues/3324). The music's sound font, TimGM6mb, is under " +
                        "the GNU GPL 2.0 (gnu.org/licenses/old-licenses/gpl-2.0)."
                )

                Section("Trademarks")
                Body(
                    "AYN and Thor are trademarks of their respective owners, as are Nintendo, Sony, Sega, Atari, " +
                        "NEC, SNK, Bandai and their consoles' names. WalkThor's discs, cartridges and game cards " +
                        "are its own drawings, with no logos or names. Emulators named in WalkThor belong to their " +
                        "developers. WalkThor is an independent project, not affiliated with or endorsed by AYN, " +
                        "any console maker, any emulator's developer or any game publisher. Guides shown come from " +
                        "your own files and belong to their creators."
                )
            }
            HorizontalDivider(color = BookColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FocusTextButton(onClick = { open("$REPO/blob/main/PRIVACY.md") }) { Text("Privacy policy") }
                FocusTextButton(onClick = { open("$REPO/blob/main/THIRD_PARTY_NOTICES.md") }) { Text("Licences") }
                FocusTextButton(onClick = { open(REPO) }) { Text("Source") }
                Spacer(Modifier.weight(1f))
                FocusTextButton(onClick = onDismiss) { Text("Close", color = BookColors.TextMuted) }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = EyebrowStyle, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, color = BookColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
}
