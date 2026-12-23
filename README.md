# WalkThor

A dual-screen home screen and game frontend for the **AYN Thor**. Your games are on the bottom screen;
the top screen shows the one you're on, large, with its art, its system and how long you've played it.
Press A and it starts in its emulator on the top screen, while the bottom screen keeps its guide, a live
minimap, stats, screenshots and your apps a tap away. There's an avatar to dress up too, with
achievements to earn along the way.

> **WalkThor is an independent, unofficial project.** It is not affiliated with, endorsed by or
> supported by AYN, any emulator's developers, or any game publisher. It comes with no games, BIOS
> files or guides: everything it shows comes from your own files.

## Screenshots

Rendered at the Thor's screen sizes by the test suite, with fictional sample games.

| Top screen | Bottom screen |
|---|---|
| ![The top screen on a game: its disc, name, description, play time and details](docs/screenshots/41-frontend-top.png) | ![The games screen: your games as a cloud of bubbles](docs/screenshots/40-frontend-bottom.png) |
| ![The top screen on an app](docs/screenshots/50-apps-top.png) | ![The apps screen, in the same layout as your games](docs/screenshots/48-apps-home.png) |
| ![Building your avatar: head to toe, with its parts and colours](docs/screenshots/check-avatar-editor.png) | ![The avatar's achievements, with what each pays in coins](docs/screenshots/check-avatar-achievements.png) |
| ![While you play: the drawer, with brightness, volume, stick lights and your pinned apps](docs/screenshots/26-drawer-home.png) | ![The Stats page while you play: frame rate, battery, heat, memory and CPU](docs/screenshots/13-stats.png) |
| ![A text guide while you play](docs/screenshots/03b-reader-tabs.png) | ![Mirror: part of the game's screen, live on the bottom screen](docs/screenshots/11-mirror.png) |
| ![The top screen in Settings: what the setting you're on does](docs/screenshots/42-settings-top.png) | ![Settings › Updates: your emulators' versions and an Update button](docs/screenshots/44-updates-tab.png) |

## Setting up

1. **Install** `app-release.apk` from the [latest release](https://github.com/nerf-herder-29/WalkThor/releases/latest)
   (allow "Install unknown apps" for your browser or file manager). To get updates automatically, add this
   repository to [Obtainium](https://github.com/ImranR98/Obtainium), or use WalkThor's own Settings › Updates.
2. **Allow accessibility access** when WalkThor asks. Button shortcuts, the drawer during a game, knowing when a
   game is running, the performance overlay and the keyboard all run through it. WalkThor explains what it does
   first, then Android asks you to switch it on.
3. **Make WalkThor your home screen:** Android's Settings › Apps › Default apps › Home app › WalkThor. Then the
   Home button takes you to your games, games start on the top screen with WalkThor below, and apps can add their
   game shortcuts to WalkThor.
4. **Link your ROMs folder** (Settings › Library): the folder with one folder per system, named the way
   [ES-DE](https://es-de.org) names them (`gba`, `psx`, `ps2`, `n3ds`, `c64` and so on). WalkThor reads only the
   names, to list your games.
5. **Link your art folder** (optional, Settings › Artwork): covers, backgrounds and logos you already have, such
   as ES-DE's or Cocoon's. *Download missing pictures and descriptions* fills in the rest, and you can pick your
   own picture for any game.
6. **Check your emulators** (Settings › Emulators › Starting games): for each system, every emulator you have that
   WalkThor can start, and which one it uses.
7. **Add guides** (optional): press X on a game and choose *Add a guide*, or *Open with* / *Share* a PDF or TXT.

Every step is also in the app under Settings › About › *How to set up WalkThor*, with a tick for each step that's
done.

### The controls

| | On the Games screen |
|---|---|
| D-pad / left stick | Move between games |
| A | Play |
| X | Options: favourite, hide, pictures, its guide, and *Start it in…* to pick an emulator for that game |
| Y | Your avatar: dress it up, the avatar store and your achievements |
| Select | Search by typing (B clears it). **Hold** it to *Say it*: say a game's name, a system, or a command |
| Start | Settings (and back) |
| L1 / R1 | Games and Apps |
| L2 / R2 | The previous or next game in the same letter or system (hold to keep going) |
| L3 | Arrange your games: A to Z or by system |
| R3 | The next letter or system, round and round |
| Back + Select | Put the Thor to sleep |

The Apps screen works the same way. Everything in WalkThor, Settings and every pop-up included, works with the
controller, and the button hints on screen light up as you press them.

## Features

### Your games
- **Five layouts** for the games screen: a cloud of **Bubbles**, a **Shelf** of cases, a sideways **Grid**, a
  **List** with play times, or a **Wheel**. Behind them, the art of the game you're on, very dim, across
  both screens. Light them from above in its colour, make them polished glass, or put the rest in one colour.
- **The top screen** shows the game you're on like a magazine page: its disc or cartridge, its name, a
  description, how long you've played it and when, a bar of recent sessions, and its year, genre, players and
  developer. It tilts slightly with the Thor (this can be switched off).
- **Say it:** hold Select and say a game's name (or "play my last game", "something random", "my favorites",
  "PS2 games", "lights blue", "brightness up"). On the Apps screen, say an app's name.
- **Starts games in 100+ emulators.** WalkThor's own tested launchers (Eden, Dolphin, ARMSX2, GameNative,
  PokeDaisy) come first, then every Android emulator [ES-DE](https://es-de.org) knows how to start, from its
  published launch rules: standalone emulators and RetroArch with each of its cores. Choose the emulator per
  system, or per game.
- **Well over 100 systems**, using ES-DE's folder names.
- **Shortcuts from emulators:** when WalkThor is your home screen, an emulator's *Add to home screen* adds the game
  to your games, and a game that only starts that way (Banana Native's, say) starts from its shortcut.
- **Pictures** from your own art folder (any layout, ES-DE and Cocoon included), downloaded from SteamGridDB (with
  your free key), ScreenScraper, the libretro thumbnails, or picked by you, per game.
- **Folders, favourites, hidden games, search,** and play time for every game.
- **Stick lights** in your accent colour, or the colour of the system you're on, fading when a game starts,
  glowing amber on low battery and green while charging (each effect can be switched off).
- **Background music:** WalkThor's own soft lo-fi tracks, or a folder of yours, while you choose. It fades out when
  a game starts. Soft sounds and rumble as you move, too (all can be switched off).

### Your avatar
- **Build a face from parts** (press Y): face, skin, hair, eyes, brows, nose, mouth, beard, extras and shirt,
  each in its own colours, on a full-screen builder that shows you head to toe.
- **It's alive:** it breathes, blinks, glances where you move, cheers when a game starts, and sits in a circle by
  the top screen's clock. Its ring shows the battery, green to red, and it slowly tires as the battery runs down.
- **Achievements:** 32 small goals, from a four-hour session to 100 starts or a game you'd left for a year. Each
  pays coins, and nine of them earn extras for your avatar (a crown, a halo, a retro visor and more). A new one
  slides up on the top screen, Xbox-style. What you've already played counts.
- **The avatar store:** spend your coins on outfits, backdrops, a buddy at your avatar's feet, and effects.
- It's just for fun: not a profile, and you can hide it (Settings › General).

### While you play
- **The bottom screen goes black** during a game (tap it to wake it), unless the game uses both screens or you
  set the drawer to open when a game starts.
- **Home** shows the game you started, in its art, with **Drawer** (brightness, volume, stick lights, fan, this
  game's settings), **Guide** (opens on that game's guide), **Mirror** (part of the top screen, like a minimap,
  live on the bottom screen), **Stats** (frame rate, battery draw and time left, heat, memory), **Shots**
  (screenshots and clips), **Captions** (what's said in the game, as text, recognised on the device), **Buttons**,
  and **Close game**. Swipe up from the bottom edge for your pinned apps.
- **Button shortcuts** (Settings › Shortcuts): the AYN button's press, double press and hold, Back pressed twice,
  and Back held with a D-pad direction, L1, R1, L2, R2 or Select. Open the drawer, dim or turn off the bottom screen,
  close all apps, screenshot, save the last seconds of play, performance overlay, stick lights, sleep, brightness,
  volume, fan modes, and more.
- **Performance overlay:** frame rate with a graph, CPU and GPU heat and load, battery draw and RAM, in a corner of
  either screen.
- **Keeps your game at full speed:** WalkThor never takes Android's top-app priority from the game, and comes back
  by itself if a heavy game makes Android close it.
- **Protect games from memory closes** (Settings › Screen, on by default): while a game plays, WalkThor clears
  Android's spare file cache before memory runs out, so heavy games (PC games, Switch, PS2) aren't closed by
  Android's memory killer. It uses AYN's own system helper and needs Force SELinux off, as the Thor ships. Based on
  [asa07-salihg's research](https://github.com/Droid-Deck/DroidDeck/issues/3324).

### Apps, Updates and Connectivity
- **Apps:** every app in the same layout as your games, with its own top screen. Open one on the top or bottom
  screen, or always the same one; X for its options.
- **Updates** (Settings): each emulator's installed version, the newest release and what's new, and an Update
  button that downloads it and installs it. WalkThor knows where many emulators publish their releases (GitHub,
  Dolphin's and PokeDaisy's own sites); for others, paste the release page once.
- **Connectivity** (Settings): Wi-Fi, Bluetooth and your controllers in one place. Join a network, pair headphones or controllers without leaving WalkThor, see which controller a press came from,
  and use a **pair of Joy-Cons as the Thor's own controls**. They join by themselves when both connect, so every
  emulator already set up for the Thor just works with them, with Home as the Thor's Back button and adjustable
  stick sensitivity. **Any other Bluetooth or USB controller** can join the same way, with its face buttons by
  letter or by position. This uses the system helper built into the Thor's firmware, so it needs the Thor's
  *Force SELinux* setting off.

### Guides
- **PDF and TXT guides** with a 3D page turn, single page or two-page spread, a zoomable reading lens, a magnifier,
  search with highlights, and your place remembered in each. TXT guides are laid out at 80 columns, so ASCII
  tables line up.
- Guides are matched to your games by title, and copied into WalkThor so the originals can be moved or deleted.

## Getting the APK

Download `app-release.apk` from the [latest release](https://github.com/nerf-herder-29/WalkThor/releases/latest)
and sideload it, or add this repository to [Obtainium](https://github.com/ImranR98/Obtainium).

Every push is built by GitHub Actions (`.github/workflows/build.yml`), and the screenshots above are re-rendered
by `.github/workflows/screenshots.yml`. Each version's notes are in `release-notes/`.

## If something goes wrong

- **A game won't start:** Settings › Emulators › Starting games shows which emulators WalkThor can use for that
  system. Some emulators need permission to your ROMs folder set up inside the emulator first.
- **Anything else:** after a game closes, WalkThor saves a game report (Settings › About › *About & licences* ›
  Diagnostics › *Share game report*). Attach it to an [issue](https://github.com/nerf-herder-29/WalkThor/issues).
- **Joy-Cons:** Settings › Connectivity › *Check* shows how the Thor sees them; share it with an issue.

## How it was made

WalkThor was built with a lot of help from AI (Claude). The features, design decisions and testing on a real Thor
are the author's; most of the code was written with AI assistance. All of it is here to read.

## Building locally

Requires JDK 17 and the Android SDK (API 35).

```sh
./gradlew assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

`tools/es-de-rules.py <path to an ES-DE checkout>` regenerates the emulator launch rules
(`app/src/main/assets/launch/es-de.tsv`) and the extra systems (`data/MoreSystems.kt`) from ES-DE's own files.
`tools/settings_index.py` regenerates the index behind Settings › Search.

## How it's built

| Area | Approach |
|---|---|
| UI | Kotlin + Jetpack Compose (Material 3) |
| Two screens | The games run on the top display; WalkThor's main activity on the bottom one, and a second activity on the top one for the spotlight, launched with `ActivityOptions.setLaunchDisplayId` |
| Starting games | Explicit intents per emulator; ES-DE's Android launch rules read at runtime and filled in with the game's document URI or path |
| Pictures | Any folder layout scanned once and indexed by cleaned-up title, with fuzzy matching; downloads cached on the device |
| Avatar | Drawn with Compose `Canvas` from its parts, lit and shaded, with no image files |
| Say it, Captions | Vosk on the device (a speech model downloaded once, on request), or Android's speech recognizer |
| Joy-Cons | A small program run as `app_process` through the Thor's system helper reads both Joy-Cons' raw reports and feeds the Thor's own controller's input device |
| PDF / TXT guides | Android's `PdfRenderer` with PdfBox-Android for search; `StaticLayout` pagination for TXT |
| Mirror, Stats, Shots | `MediaProjection` into a `VirtualDisplay` + `ImageReader`, paused while another page is open |

Source layout:

```
app/src/main/java/com/nerfherder/walkthor/
  MainActivity.kt          the bottom screen: Games, Apps, Settings, the game's pages, keeping the game's priority
  FrontendTopActivity.kt   the top screen while you choose
  SwipeLaunch.kt           accessibility service: the drawer, button presses, which app is in front
  Shortcuts.kt             button shortcuts and what they do
  AynSystem.kt             the Thor's system helper
  controls/                face buttons, controllers, Joy-Cons (JoyCons, JoyConJoin), Bluetooth pairing
  data/                    ROMs and systems, starting games (GameLaunch, EsDeLaunch), pictures, play time,
                           updates, music, guides, the avatar and achievements, Say it
  ui/                      the frontend (Frontend, GameLayouts, BubbleCloud), the top screens, settings,
                           the game's pages, the reader, the avatar (AvatarFace, AvatarEditor)
```

## Notes / known limits

- Scanned PDFs without a text layer display fine but can't be searched (no OCR).
- Password-protected PDFs aren't supported.
- Joy-Cons pass on their buttons and sticks; Capture, motion and rumble aren't passed on yet.

## Privacy

WalkThor doesn't collect or share any data: no accounts, analytics or ads. It goes online only to check for
updates, to download pictures you ask for, and to download the speech model for Captions and Say it. See
[PRIVACY.md](PRIVACY.md).

## Licence and credits

- **Licence:** MIT, see [LICENSE](LICENSE). Open-source components and their licences are listed in
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and in the app under Settings › About › *About & licences*.
- **Emulator launch rules** come from [ES-DE](https://es-de.org) (MIT licence).
- **Protect games from memory closes** is based on [asa07-salihg](https://github.com/asa07-salihg)'s research into games
  closed by Android's memory killer on the AYN Thor, in
  [DroidDeck issue #3324](https://github.com/Droid-Deck/DroidDeck/issues/3324): when to clear the file cache, and
  the thresholds WalkThor uses. Thank you!
- **Keep the game through memory emergencies** uses the memory killer settings found by
  [Thor Guard](https://github.com/iReported504/ayn-thor-guard) (iReported504, MIT licence). Thank you!
- **Artwork and descriptions** come from [ScreenScraper](https://www.screenscraper.fr) (its community's database),
  [SteamGridDB](https://www.steamgriddb.com) (its community's artwork) and the
  [libretro thumbnails](https://github.com/libretro-thumbnails/libretro-thumbnails), each downloaded to your Thor
  only when you ask, with your own account where one's needed. Thanks to everyone who contributes to them.
- **Background music** is WalkThor's own, played with the [TimGM6mb](https://github.com/musescore/musescore-old)
  sound font by Tim Brechbill and David Bolton (GPL 2.0).
- **The typeface** is [Bitter](https://github.com/solmatas/BitterPro) by Sol Matas and the Bitter Project Authors
  (SIL Open Font License 1.1). **The app icon's letters** are [Space Grotesk](https://github.com/floriankarsten/space-grotesk)
  by Florian Karsten and the Space Grotesk Project Authors (SIL Open Font License 1.1).
- **No content is bundled.** No games, BIOS files or guides. Keep it that way: guides belong to their authors.
