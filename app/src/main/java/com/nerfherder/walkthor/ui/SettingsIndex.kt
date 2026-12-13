package com.nerfherder.walkthor.ui

// Made by tools/settings_index.py from the settings' rows. Don't edit by hand.

/** Every setting, for Settings' Search: where it lives, its name and the line under it. */
object SettingsIndex {
    data class Entry(val section: SettingsSection, val group: String?, val title: String, val subtitle: String?)

    val all: List<Entry> = listOf(
    SettingsIndex.Entry(SettingsSection.GENERAL, "Access", "Accessibility access", "For the drawer, the button shortcuts, the performance overlay and the keyboard, and it keeps games at full speed"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "WalkThor’s folder", "WalkThor’s folder", "Artwork, a copy of your settings and logs in a folder you can open with Files"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "Access", "WalkThor keyboard", "In place of AYN's, everywhere: numbers and letters filling the bottom screen, with the action key in your stick-light colour"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "Access", "Stick lights", "The lights around the sticks. Their colour and brightness are in the drawer"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "Access", "Light up button presses", "On the Buttons page in a game, the button you press lights up"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "Access", "Captions speech model", "A one-time download so Captions work offline, starting as soon as you open them"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "Access", "Mirror without asking", "Agree to Android\u2019s screen capture once, here, so Mirror, Shots and Captions start straight away in games instead of asking every time"),
    SettingsIndex.Entry(SettingsSection.GENERAL, "If Android closes WalkThor", "Bring WalkThor back", "If it was up when Android closed it, it comes back within a few seconds"),
    SettingsIndex.Entry(SettingsSection.SHORTCUTS, "Trackpad", "Open the trackpad with a browser", "When a web browser comes up on the top screen, the bottom screen becomes its trackpad, and goes back when you leave the browser"),
    SettingsIndex.Entry(SettingsSection.SHORTCUTS, "Feedback", "Rumble when a shortcut is used", "A short buzz, so you know the press was taken"),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Games", "Open games on", "Ask: A turns the game into its disc or cartridge, then push up for the top screen or down for the bottom one (B puts it back). Top or Bottom start it straight away."),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Games", "Keep big games loaded", "While a game plays, clears Android’s spare file cache before memory runs out, so heavy games aren’t closed for memory. Needs Force SELinux off (how the Thor ships). From asa07-salihg’s research"),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Apps", "Open apps on", "Which screen an app opens on from the Apps tab"),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Bottom screen", "Bottom screen off during games", "Turns off when a game starts, and back on when it closes. Open the drawer to use WalkThor meanwhile"),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Performance overlay", "Performance overlay", "While a game is in front: its frame rate and a graph of it, with CPU, GPU, battery and RAM taking turns underneath every 5 seconds"),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Performance overlay", "Shows on", null),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Performance overlay", "Corner", null),
    SettingsIndex.Entry(SettingsSection.SCREEN, "Bottom screen", "Opens on in games", "Where the bottom screen lands when a game starts"),
    SettingsIndex.Entry(SettingsSection.EMULATORS, "Emulators", "Open when an emulator starts", "The drawer comes up by itself when a game starts, from any frontend (not for emulators set to Both screens)"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "ROMs folder", "ROMs folder", "The folder with one folder per system (3ds, gba, switch…): your games, listed by system"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Layout", null),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Bubble size", "How big your games and apps are in Bubbles"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Grid size", "How big the squares are in Grid: Small fits four rows, Medium three, Large two"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Hidden games", "None. To hide one, press X on it (or hold it) and choose Hide this game"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "The chosen game on the top screen", "Its picture, title and play time, big, while you choose"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Behind your games", "On the bottom screen: the art of the game you’re on (changing as you move), a picture you choose that stays the same, or Lit: true black, with a halo round the one you’re on in its system’s colour"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Arrange your games", "Which games sit around the one you’re on. On the Games tab, L3 changes it and R3 jumps to the next letter or system, and L2 / R2 step through the games in it"),
    SettingsIndex.Entry(SettingsSection.GUIDES, "Games screen", "Depth when you tilt", "Tilting the Thor moves the game’s art on both screens one way and its logo and your games the other. Nothing moves on its own"),
    SettingsIndex.Entry(SettingsSection.ARTWORK, "Artwork", "Art folder", "Covers and pictures you already have: Cocoon’s data folder, ES-DE’s folder, or any folder with one folder per system"),
    SettingsIndex.Entry(SettingsSection.ARTWORK, "Artwork", "Art site accounts", null),
    SettingsIndex.Entry(SettingsSection.ARTWORK, "Artwork", "Download missing pictures and descriptions", null),
    SettingsIndex.Entry(SettingsSection.SOUND, "Speakers and headphones", "Boost", "Louder than the top of the volume. Loud moments are held back so they don’t crackle"),
    SettingsIndex.Entry(SettingsSection.SOUND, "Speakers and headphones", "Tone", null),
    SettingsIndex.Entry(SettingsSection.SOUND, "WalkThor’s sounds and music", "Sounds", "Soft taps as you move between games, a soft note when you change tabs or pick something, and a gentle swell when a game starts"),
    SettingsIndex.Entry(SettingsSection.SOUND, "WalkThor’s sounds and music", "Rumble", "Little rumbles as you move between games and pick one, a bump as a disc or cartridge lands, a firmer one as a game starts, and a tap on each key of the WalkThor keyboard"),
    SettingsIndex.Entry(SettingsSection.SOUND, "WalkThor’s sounds and music", "Background music", null),
    SettingsIndex.Entry(SettingsSection.SOUND, "WalkThor’s sounds and music", "Volume", "How loud the music plays"),
    SettingsIndex.Entry(SettingsSection.SOUND, "WalkThor’s sounds and music", "Your own music", "Play a folder of your music instead, or a theme’s music folder (such as one of Cocoon’s themes)"),
    SettingsIndex.Entry(SettingsSection.SOUND, "Notifications", "Notifications on the bottom screen", null),
    SettingsIndex.Entry(SettingsSection.SPEED, "CPU underclock", "Underclock", null),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Joy-Cons", "Joy-Cons are the Thor’s controller", null),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Joy-Cons", "Join them by themselves", "Whenever a left and a right Joy-Con are both connected"),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Joy-Cons", "Stick sensitivity", "How quickly the Joy-Con sticks reach all the way. Gentle suits small sticks best"),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Joy-Cons", "Rumble", "When a game rumbles the Thor, the Joy-Cons rumble too"),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Other controllers", "Join it by itself", "Whenever a controller connects, unless one is joined already"),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Other controllers", "Face buttons", "By where they sit: the bottom button is the Thor’s bottom button, B, whatever its letter"),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Pair a controller", "Find controllers", "Looking… hold a Joy-Con’s small sync button (on its rail) until its lights run"),
    SettingsIndex.Entry(SettingsSection.CONTROLLERS, "Check", "Check Joy-Con support", "How this Thor sees Joy-Cons, to share if joining doesn’t work"),
    )
}
