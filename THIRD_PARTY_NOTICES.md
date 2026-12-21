# Third-party notices

WalkThor is built with the following open-source software. Each is used unmodified under the
license shown, except Space Grotesk, which is included as fixed-weight instances made from its variable font. The full Apache License 2.0 text is at https://www.apache.org/licenses/LICENSE-2.0.

| Component | Used for | License |
|---|---|---|
| [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) (a port of [Apache PDFBox](https://pdfbox.apache.org/)) | Reading the text of PDF guides for search | Apache License 2.0 |
| [Coil](https://github.com/coil-kt/coil) | Showing cover artwork | Apache License 2.0 |
| [Jetpack Compose & AndroidX](https://developer.android.com/jetpack/androidx) (Activity, Core, Lifecycle, Material 3, Material Icons) | User interface and app framework | Apache License 2.0 |
| [Kotlin](https://kotlinlang.org/) standard library & [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Language runtime and background work | Apache License 2.0 |
| [Vosk](https://github.com/alphacep/vosk-api) (vosk-android) | Captions and Say it: offline speech recognition | Apache License 2.0 |
| [JNA](https://github.com/java-native-access/jna) | Lets Vosk's native code run on Android | Apache License 2.0 (dual-licensed with LGPL 2.1; used under Apache 2.0) |
| [Vosk small English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15) | The speech model for Captions and Say it, downloaded only when you ask | Apache License 2.0 |
| [ES-DE](https://gitlab.com/es-de/emulationstation-de) Android launch rules (`es_find_rules.xml`, `es_systems.xml`) | Which emulators can start each system's games, and how; converted to `app/src/main/assets/launch/es-de.tsv` by `tools/es-de-rules.py` (copyright notice in `assets/launch/es-de-LICENSE.txt`) | MIT License |
| [Thor Guard](https://github.com/iReported504/ayn-thor-guard) | The memory killer settings behind *Keep the game through memory emergencies* (the method, reimplemented; no code copied) | MIT License |
| [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) (LSPosed) | Reaching the Thor's built-in system helper, for the bottom screen's brightness | Apache License 2.0 |
| [TimGM6mb](https://github.com/musescore/musescore-old) sound font (Tim Brechbill, David Bolton) | The instrument sounds in WalkThor's built-in background music (`res/raw/lofi_*.ogg`, rendered from it) | GNU GPL 2.0 ([full text](licenses/GPL-2.0.txt)) |
| [Bitter](https://github.com/solmatas/BitterPro) | The app's typeface (bundled as fixed-weight instances of the variable font, cut to the letters WalkThor uses) | SIL Open Font License 1.1 ([full text](licenses/Bitter-OFL.txt)) |
| [Space Grotesk](https://github.com/floriankarsten/space-grotesk) | The letters of the app icon | SIL Open Font License 1.1 ([full text](licenses/SpaceGrotesk-OFL.txt)) |

PdfBox-Android includes software developed at The Apache Software Foundation
(https://www.apache.org/). See the NOTICE file distributed with
[PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) and
[Apache PDFBox](https://pdfbox.apache.org/) for their attribution notices.

## Data services and research

- **[ScreenScraper](https://www.screenscraper.fr)**, **[SteamGridDB](https://www.steamgriddb.com)** and the
  **[libretro thumbnails](https://github.com/libretro-thumbnails/libretro-thumbnails)**: game artwork and
  descriptions, downloaded only when you ask (none are bundled). The artwork belongs to its creators and
  the contributors to each service.
- **Protect games from memory closes** follows [asa07-salihg](https://github.com/asa07-salihg)'s research in
  [DroidDeck issue #3324](https://github.com/Droid-Deck/DroidDeck/issues/3324) (the method and its thresholds; no
  code was used).

## Trademarks

AYN and Thor are trademarks of their respective owners; Cocoon is the work of its developer.
Nintendo, Sony, Sega, Atari, NEC, SNK and Bandai, and the names of their consoles, are trademarks of their
respective owners. WalkThor's discs, cartridges and game cards are its own drawings of each kind of media,
with no logos or names. Emulators named in WalkThor (Eden, Banana Native, Dolphin, GameNative and the rest)
belong to their developers. WalkThor is an independent project and is not affiliated with or endorsed by
AYN, any console maker, any emulator's developer, the Cocoon developer, or any game publisher. Game names
shown in WalkThor come from your own files.
