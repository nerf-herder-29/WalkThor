# Third-party notices

WalkThor is built with the following open-source software. Each is used unmodified under the
license shown, except Space Grotesk, which is included as fixed-weight instances made from its variable font. The full Apache License 2.0 text is at https://www.apache.org/licenses/LICENSE-2.0.

| Component | Used for | License |
|---|---|---|
| [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) (a port of [Apache PDFBox](https://pdfbox.apache.org/)) | Reading the text of PDF guides for search | Apache License 2.0 |
| [Coil](https://github.com/coil-kt/coil) | Showing cover artwork | Apache License 2.0 |
| [Jetpack Compose & AndroidX](https://developer.android.com/jetpack/androidx) (Activity, Core, Lifecycle, Material 3, Material Icons) | User interface and app framework | Apache License 2.0 |
| [Kotlin](https://kotlinlang.org/) standard library & [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Language runtime and background work | Apache License 2.0 |
| [Vosk](https://github.com/alphacep/vosk-api) (vosk-android) | Captions: offline speech recognition | Apache License 2.0 |
| [JNA](https://github.com/java-native-access/jna) | Lets Vosk's native code run on Android | Apache License 2.0 (dual-licensed with LGPL 2.1; used under Apache 2.0) |
| [Vosk small English model](https://alphacephei.com/vosk/models) (vosk-model-small-en-us-0.15) | Captions' speech model, downloaded only when you ask | Apache License 2.0 |
| [ES-DE](https://gitlab.com/es-de/emulationstation-de) Android launch rules (`es_find_rules.xml`, `es_systems.xml`) | Which emulators can start each system's games, and how; converted to `app/src/main/assets/launch/es-de.tsv` by `tools/es-de-rules.py` (copyright notice in `assets/launch/es-de-LICENSE.txt`) | MIT License |
| [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) (LSPosed) | Reaching the Thor's built-in system helper, for the bottom screen's brightness | Apache License 2.0 |
| [TimGM6mb](https://github.com/musescore/musescore-old) sound font (Tim Brechbill, David Bolton) | The instrument sounds in WalkThor's built-in background music (`res/raw/lofi_*.ogg`, rendered from it) | GNU GPL 2.0 ([full text](licenses/GPL-2.0.txt)) |
| [Space Grotesk](https://github.com/floriankarsten/space-grotesk) | The app's typeface (bundled as fixed-weight instances) | SIL Open Font License 1.1 ([full text](licenses/SpaceGrotesk-OFL.txt)) |

PdfBox-Android includes software developed at The Apache Software Foundation
(https://www.apache.org/). See the NOTICE file distributed with
[PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) and
[Apache PDFBox](https://pdfbox.apache.org/) for their attribution notices.

## Trademarks

AYN and Thor are trademarks of their respective owners; Cocoon is the work of its developer.
WalkThor is an independent project and is not affiliated with or endorsed by AYN, the Cocoon
developer, or any game publisher. Game names shown in WalkThor come from your own files.
