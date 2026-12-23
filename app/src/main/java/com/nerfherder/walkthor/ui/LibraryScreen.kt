package com.nerfherder.walkthor.ui

import androidx.compose.foundation.layout.BoxWithConstraints

import androidx.compose.ui.platform.LocalConfiguration

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults

import kotlin.math.roundToInt
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RadioButton
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.nerfherder.walkthor.ImportState
import com.nerfherder.walkthor.data.Book
import com.nerfherder.walkthor.data.BookType
import kotlinx.coroutines.delay
import java.io.File

internal val coverInks = listOf(
    Color(0xFF5B2328), Color(0xFF1F3550), Color(0xFF214234), Color(0xFF4A3420),
    Color(0xFF3D2547), Color(0xFF1E4146), Color(0xFF51401A), Color(0xFF34302E),
)

/** Everything the library needs from the outside world. */
class LibraryActions(
    val onOpen: (Book) -> Unit,
    val onImport: () -> Unit,
    val onDelete: (Book) -> Unit,
    val onRename: (Book, String) -> Unit,
    val coverFile: (Book) -> File?,
    val onToggleAlwaysBottom: (Boolean) -> Unit,
    val onToggleSwipeToOpen: (Boolean) -> Unit,
    val onClose: () -> Unit,
    val onGrantSwipePermission: () -> Unit,
    val hasSwipeConsent: () -> Boolean,
    val onSwipeConsent: (Boolean) -> Unit,
    val isSwipeServiceOn: () -> Boolean,
    val onOpenAppInfo: () -> Unit,
    val onSwapScreen: (() -> Unit)?,
    /** Pick your ROMs folder (one folder per system). */
    val onLinkRoms: () -> Unit = {},
    /** Add a guide (file picker) and link it to a game. */
    val onAddGuideFor: (com.nerfherder.walkthor.data.LaunchedGame) -> Unit = {},
    /** Reached from the drawer during a game: back to its tabs. */
    val onBackToGame: (() -> Unit)? = null,
    /** Pick a folder of game artwork (ES-DE's, or one laid out the same way). */
    val onLinkArt: () -> Unit = {},
    /** Pick a folder of music to play on your games. */
    val onLinkMusic: () -> Unit = {},
    /** Choose WalkThor's folder. */
    val onPickDataFolder: () -> Unit = {},
    /** Reached from the games screen: back to it. */
    val onBackToGames: (() -> Unit)? = null,
)

/**
 * WalkThor's own screen: your games by system (from your ROMs folder), each with its guide beside
 * it, and your guides as their own section. [previewRoms] and [previewSection] are for screenshots.
 */
@Composable
fun LibraryScreen(
    books: List<Book>,
    alwaysBottom: Boolean,
    swipeToOpen: Boolean,
    swipeNeedsPermission: Boolean,
    actions: LibraryActions,
    previewRoms: List<com.nerfherder.walkthor.data.Rom>? = null,
    previewSection: String? = null,
    startInSettings: SettingsSection? = null,
    /** Only Settings (no game list under it): leaving Settings leaves this screen. */
    settingsOnly: Boolean = false,
    /** The main tabs show the sections: Settings draws no tabs of its own and shows [startInSettings]. */
    settingsInTabs: Boolean = false,
) {
    var explainSwipe by remember { mutableStateOf(false) }
    var showDisclosure by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showSetup by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(startInSettings != null) }
    // Your ROMs folder's games, by system, with your guides as their own section.
    val libContext = LocalContext.current
    val romLibrary = remember { com.nerfherder.walkthor.data.RomLibrary.get(libContext) }
    val loadedRoms by romLibrary.roms.collectAsState()
    val roms = previewRoms ?: loadedRoms
    LaunchedEffect(Unit) { if (previewRoms == null) romLibrary.load() }
    var chosenSection by remember { mutableStateOf(previewSection ?: LibrarySection.load(libContext)) }
    // A system folder that's gone (relinked, rescanned): back to all games.
    val section = chosenSection.takeIf { s ->
        s == LibrarySection.ALL || s == LibrarySection.GUIDES || s == LibrarySection.UPDATES || roms.any { com.nerfherder.walkthor.data.PinnedShortcuts.looksLike(it) == s }
    } ?: LibrarySection.ALL
    val showGames = roms.isNotEmpty() && section != LibrarySection.GUIDES && section != LibrarySection.UPDATES
    // Turning accessibility access on always goes through the disclosure first.
    fun startSwipeSetup() {
        if (!actions.hasSwipeConsent()) { showDisclosure = true; return }
        actions.onToggleSwipeToOpen(true)
        if (!actions.isSwipeServiceOn()) explainSwipe = true
    }
    val context = LocalContext.current
    var showEmulatorDisclosure by remember { mutableStateOf(false) }
    /** Detection needs the accessibility service: set that up too if it isn't yet. */
    fun turnOnEmulators() {
        com.nerfherder.walkthor.EmulatorWatch.setOn(context, true)
        if (!swipeToOpen || swipeNeedsPermission) startSwipeSetup()
    }

    val narrowHeader = LocalConfiguration.current.screenWidthDp < 560
    // Very narrow: the time and battery move to a bottom bar (as in the reader) to give the title room.
    val statusAtBottom = LocalConfiguration.current.screenWidthDp < 480
    Box(Modifier.fillMaxSize()) {
    if (!settingsOnly) Column(Modifier.fillMaxSize().background(BookColors.Ink)) {
        // ---- header -----------------------------------------------------------------------
        Row(
            Modifier.fillMaxWidth().padding(start = if (actions.onBackToGame != null || actions.onBackToGames != null) 6.dp else 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.onBackToGame?.let { back ->
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to the drawer", tint = BookColors.TextMuted)
                }
            }
            if (actions.onBackToGame == null) actions.onBackToGames?.let { back ->
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to your games", tint = BookColors.TextMuted)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        narrowHeader -> "WalkThor"
                        showGames -> "${roms.size} game${if (roms.size == 1) "" else "s"} · ${books.size} guide${if (books.size == 1) "" else "s"}"
                        else -> "${books.size} guide${if (books.size == 1) "" else "s"}"
                    },
                    style = EyebrowStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    if (showGames) "Games" else "Guides",
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp,
                    color = BookColors.Text,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (!statusAtBottom) StatusClock(Modifier.padding(end = if (narrowHeader) 6.dp else 14.dp))
            Button(
                onClick = actions.onImport,
                colors = ButtonDefaults.buttonColors(containerColor = BookColors.ButtonFill, contentColor = BookColors.Text),
                border = androidx.compose.foundation.BorderStroke(1.dp, BookColors.ButtonEdge),
                contentPadding = if (narrowHeader) PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                else PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                // On narrow screens the button is just "+", so the header never crowds out the list.
                Icon(Icons.Filled.Add, contentDescription = if (narrowHeader) "Add guide" else null, modifier = Modifier.size(18.dp))
                if (!narrowHeader) {
                    Spacer(Modifier.width(6.dp))
                    Text("Add guide", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
            IconButton(onClick = { settingsOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Settings", tint = BookColors.TextMuted)
            }
        }
        if (swipeToOpen && swipeNeedsPermission) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .background(BookColors.Surface, RoundedCornerShape(10.dp))
                    .border(1.dp, BookColors.Brass.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (actions.hasSwipeConsent()) "Accessibility access: switch on “WalkThor” in Accessibility settings."
                    else "Accessibility access needs your OK before it can run.",
                    color = BookColors.Text,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                FocusTextButton(onClick = { startSwipeSetup() }) { Text("Set up") }
            }
        }
        HorizontalDivider(color = BookColors.Hairline, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

        Row(Modifier.weight(1f)) {
          // Always there now: Guides and Updates, and your systems once a ROMs folder is linked.
          LibraryRail(roms, books.size, section) { chosenSection = it; LibrarySection.save(libContext, it) }
          Box(Modifier.width(1.dp).fillMaxHeight().background(BookColors.Hairline))
          Box(Modifier.weight(1f)) {
            if (section == LibrarySection.UPDATES) {
                UpdatesScreen(header = false)
            } else if (showGames) {
                GamesList(
                    roms = if (section == LibrarySection.ALL) roms else roms.filter { com.nerfherder.walkthor.data.PinnedShortcuts.looksLike(it) == section },
                    books = books,
                    showSystem = section == LibrarySection.ALL,
                    actions = actions,
                )
            } else if (books.isEmpty()) {
                EmptyShelf(actions.onImport, roms.isNotEmpty(), actions.onLinkRoms, onSetupGuide = { showSetup = true })
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 118.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(books, key = { it.id }) { book ->
                        ShelfItem(book, actions)
                    }
                }
            }
          }
        }
        if (statusAtBottom) {
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                StatusClock(Modifier.padding(start = 4.dp, end = 16.dp))
            }
        }
    }
    if (settingsOpen) {
        SettingsScreen(
            alwaysBottom, swipeToOpen, actions,
            startSection = startInSettings ?: SettingsSection.GENERAL,
            inTabs = settingsInTabs,
            onToggleSwipe = { on -> if (on) startSwipeSetup() else actions.onToggleSwipeToOpen(false) },
            onAbout = { showAbout = true },
            onSetupGuide = { showSetup = true },
            onToggleEmulators = { on ->
                if (!on) com.nerfherder.walkthor.EmulatorWatch.setOn(context, false)
                else if (!com.nerfherder.walkthor.EmulatorWatch.hasConsent(context)) showEmulatorDisclosure = true
                else turnOnEmulators()
            },
            onDismiss = {
                val back = actions.onBackToGames
                if (settingsOnly && back != null) back() else settingsOpen = false
            },
        )
    }
    }

    if (showDisclosure) {
        SwipeDisclosureDialog(
            onAgree = {
                showDisclosure = false
                actions.onSwipeConsent(true)
                actions.onToggleSwipeToOpen(true)
                if (!actions.isSwipeServiceOn()) explainSwipe = true
            },
            onDecline = { showDisclosure = false; actions.onSwipeConsent(false) },
            onDismiss = { showDisclosure = false },
        )
    }
    if (showAbout) AboutDialog(onDismiss = { showAbout = false })
    if (showEmulatorDisclosure) {
        EmulatorDisclosureDialog(
            onAgree = { showEmulatorDisclosure = false; turnOnEmulators() },
            onDismiss = { showEmulatorDisclosure = false },
        )
    }
    if (showSetup) {
        SetupGuideDialog(
            state = SetupState(
                hasGuides = books.isNotEmpty(),
                romsLinked = roms.isNotEmpty(),
                swipeReady = swipeToOpen && !swipeNeedsPermission,
                homeApp = remember { com.nerfherder.walkthor.Shortcuts.isHomeApp(context) },
                artLinked = com.nerfherder.walkthor.data.GameArt.get(context).folder.collectAsState().value != null,
            ),
            onAddGuide = actions.onImport,
            onLinkRoms = { showSetup = false; actions.onLinkRoms() },
            onSetUpSwipe = { showSetup = false; startSwipeSetup() },
            onDismiss = { showSetup = false },
            onSetHome = {
                showSetup = false
                runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            onLinkArt = { showSetup = false; actions.onLinkArt() },
        )
    }

    if (explainSwipe) {
        AlertDialog(
            onDismissRequest = { explainSwipe = false },
            containerColor = BookColors.Surface,
            title = { Text("Allow accessibility access", fontFamily = DisplayFont) },
            text = {
                Column {
                    Text(
                        "Android only lets an app open over other apps, respond to buttons while a game is in front, or hand " +
                            "a game back its speed, through an accessibility service, so WalkThor has a small one. It " +
                            "doesn't read anything on your screen.",
                        color = BookColors.TextMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "1. Tap Open settings.\n2. Find “WalkThor” (it may be under Downloaded apps) and switch it on.",
                        color = BookColors.Text,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "If Android says it's a restricted setting: tap App info, then ⋮ → Allow restricted settings, and try again.",
                        color = BookColors.TextMuted,
                        fontSize = 12.sp,
                    )
                }
            },
            confirmButton = {
                FocusTextButton(onClick = { explainSwipe = false; actions.onGrantSwipePermission() }) { Text("Open settings") }
            },
            dismissButton = {
                Row {
                    FocusTextButton(onClick = { actions.onOpenAppInfo() }) { Text("App info") }
                    FocusTextButton(onClick = { explainSwipe = false }) { Text("Later") }
                }
            },
        )
    }
}

@Composable
private fun SettingsScreen(
    alwaysBottom: Boolean,
    swipeToOpen: Boolean,
    actions: LibraryActions,
    startSection: SettingsSection,
    onToggleSwipe: (Boolean) -> Unit,
    onAbout: () -> Unit,
    onSetupGuide: () -> Unit,
    onToggleEmulators: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    inTabs: Boolean = false,
) {
    var pickDim by remember { mutableStateOf(false) }
    var showEmulators by remember { mutableStateOf(false) }
    var chosenSection by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startSection) }
    // A setting picked in Search: its section opens (outside the main tabs; there, they switch).
    val searchOpen by SettingsSearch.open.collectAsState()
    LaunchedEffect(searchOpen) { searchOpen?.let { if (!inTabs) { chosenSection = it; SettingsSearch.open.value = null } } }
    // In the main tabs, the tab chosen there is the section.
    val section = if (inTabs) startSection else chosenSection
    val menuScope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current
    val dimDelay by AutoDim.delayMs.collectAsState()
    val dimLevel by AutoDim.level.collectAsState()
    val detecting by com.nerfherder.walkthor.EmulatorWatch.on.collectAsState()
    // Your ROMs folder: the games in your library.
    val romLib = remember { com.nerfherder.walkthor.data.RomLibrary.get(context) }
    val romFolder by romLib.folder.collectAsState()
    val roms by romLib.roms.collectAsState()
    LaunchedEffect(Unit) { romLib.load() }
    androidx.activity.compose.BackHandler(onBack = onDismiss)

    SettingsFrame(
        section = section,
        onSection = { chosenSection = it },
        showBar = !inTabs,
        version = com.nerfherder.walkthor.BuildConfig.VERSION_NAME,
        onBack = onDismiss,
        onClose = { onDismiss(); actions.onClose() },
    ) {
        when (section) {
            SettingsSection.SEARCH -> SettingsSearchPanel()
            SettingsSection.GENERAL -> {
                SettingsGroup("Access") {
                    SettingSwitch(
                        "Accessibility access",
                        "For the drawer, the button shortcuts, the performance overlay and the keyboard, and it keeps games at full speed",
                        checked = swipeToOpen,
                        divider = false,
                    ) { onToggleSwipe(it) }
                    var ownKeyboard by remember { mutableStateOf(com.nerfherder.walkthor.keyboard.WalkThorKeyboard.isDefault(context)) }
                    SettingSwitch(
                        "WalkThor keyboard",
                        "In place of AYN's, everywhere: numbers and letters filling the bottom screen, with the action key in your stick-light colour",
                        checked = ownKeyboard,
                    ) { want -> com.nerfherder.walkthor.keyboard.WalkThorKeyboard.use(context, want) { ownKeyboard = it } }
                    val hasLights = remember { com.nerfherder.walkthor.StickLights.available() }
                    var lightsOn by remember { mutableStateOf(com.nerfherder.walkthor.StickLights.isOn(context)) }
                    SettingSwitch(
                        "Stick lights",
                        if (hasLights) "The lights around the sticks. Their colour and brightness are in the drawer"
                        else "This device's stick lights can't be reached",
                        checked = lightsOn && hasLights,
                    ) { if (hasLights) { lightsOn = it; com.nerfherder.walkthor.StickLights.setOn(context, it) } }
                    val mirrorScope = androidx.compose.runtime.rememberCoroutineScope()
                    var mirrorAgreed by remember { mutableStateOf(com.nerfherder.walkthor.Mirror.agreedForGood(context)) }
                    SettingSwitch(
                        "Mirror without asking",
                        "Agree to Android\u2019s screen capture once, here, so Mirror, Shots and Captions start straight away in games instead of asking every time. Needs Force SELinux off in AYN\u2019s settings",
                        checked = mirrorAgreed,
                    ) { want ->
                        mirrorScope.launch {
                            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nerfherder.walkthor.Mirror.setAgreedForGood(context, want) }
                            mirrorAgreed = com.nerfherder.walkthor.Mirror.agreedForGood(context)
                            if (!ok) com.nerfherder.walkthor.ScreenMessage.toast(
                                context, "Couldn\u2019t change that: AYN\u2019s system helper didn\u2019t answer (is Force SELinux on?)", android.widget.Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    var keysOn by remember { mutableStateOf(com.nerfherder.walkthor.controls.ControlPrefs.keysConsent(context)) }
                    SettingSwitch(
                        "Light up button presses",
                        "On the Buttons page in a game, the button you press lights up. WalkThor\u2019s accessibility service sees each controller press there and passes it straight on; nothing is recorded or sent",
                        checked = keysOn,
                    ) { keysOn = it; com.nerfherder.walkthor.controls.ControlPrefs.setKeysConsent(context, it) }
                    // Captions' own speech recognizer: downloaded once, here, then offline.
                    val model by com.nerfherder.walkthor.data.SpeechModel.state.collectAsState()
                    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.SpeechModel.refresh(context) }
                    val modelScope = androidx.compose.runtime.rememberCoroutineScope()
                    val m = model
                    SettingSwitch(
                        "Captions speech model",
                        when (m) {
                            is com.nerfherder.walkthor.data.SpeechModel.State.Downloading -> "Downloading\u2026 ${m.percent}%"
                            is com.nerfherder.walkthor.data.SpeechModel.State.Unpacking -> "Unpacking\u2026"
                            is com.nerfherder.walkthor.data.SpeechModel.State.Failed -> m.message
                            is com.nerfherder.walkthor.data.SpeechModel.State.Ready -> "Downloaded. Captions work offline, starting as soon as you open them"
                            else -> "A one-time download (${com.nerfherder.walkthor.data.SpeechModel.SIZE_LABEL}, English) so Captions work offline, starting as soon as you open them"
                        },
                        checked = m is com.nerfherder.walkthor.data.SpeechModel.State.Ready || m is com.nerfherder.walkthor.data.SpeechModel.State.Downloading || m is com.nerfherder.walkthor.data.SpeechModel.State.Unpacking,
                    ) { want ->
                        if (want) modelScope.launch { com.nerfherder.walkthor.data.SpeechModel.download(context) }
                        else { com.nerfherder.walkthor.data.Captions.stop(); com.nerfherder.walkthor.data.SpeechModel.delete(context) }
                    }
                }
                SettingsGroup("Your avatar") {
                    // A face built from parts, just for fun (see AvatarEditor).
                    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.Avatars.load(context) }
                    // (It's built from the Games or Apps screen: Y, or tap it on the header.)
                    val avatarShown by com.nerfherder.walkthor.data.Avatars.shown.collectAsState()
                    SettingSwitch(
                        "Show your avatar",
                        "On the Games and Apps header, by the clock on the top screen and as WalkThor starts. Press Y on the Games or Apps screen to dress it up",
                        checked = avatarShown,
                    ) { com.nerfherder.walkthor.data.Avatars.setShown(context, it) }
                }
                SettingsGroup("Stick light effects") {
                    // Only the lights change: your colour, and every accent that follows it, stay put.
                    val hasLights = remember { com.nerfherder.walkthor.StickLights.available() }
                    val noLights = "This device\u2019s stick lights can\u2019t be reached"
                    var fxBrowse by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.BROWSE)) }
                    SettingSwitch(
                        "System colours as you browse",
                        if (hasLights) "On the games screen, the lights take the colour of the game’s art (or, with Lit or your own picture behind your games, of its system); a folder’s own colour; on your apps, Android green" else noLights,
                        checked = fxBrowse && hasLights,
                        divider = false,
                    ) { if (hasLights) { fxBrowse = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.BROWSE, it) } }
                    var fxLaunch by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.LAUNCH)) }
                    SettingSwitch(
                        "Fade when a game starts",
                        if (hasLights) "From the system’s colour, a slow fade back to yours as the game starts" else noLights,
                        checked = fxLaunch && hasLights,
                        divider = true,
                    ) { if (hasLights) { fxLaunch = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.LAUNCH, it) } }
                    var fxBattery by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.BATTERY)) }
                    SettingSwitch(
                        "Low battery",
                        if (hasLights) "At 15% or less during a game, the lights slowly breathe amber until you plug in" else noLights,
                        checked = fxBattery && hasLights,
                        divider = true,
                    ) { if (hasLights) { fxBattery = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.BATTERY, it) } }
                    var fxCharging by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.CHARGING)) }
                    SettingSwitch(
                        "Charging",
                        if (hasLights) "When you plug in, the lights fill up in green, and they stay green once the battery’s full" else noLights,
                        checked = fxCharging && hasLights,
                        divider = true,
                    ) { if (hasLights) { fxCharging = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.CHARGING, it) } }
                    var fxNotify by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.NOTIFY)) }
                    SettingSwitch(
                        "Notifications",
                        if (hasLights) "A short double flash in the app’s colour when a notification comes in. Needs Notifications on the bottom screen" else noLights,
                        checked = fxNotify && hasLights,
                        divider = true,
                    ) { if (hasLights) { fxNotify = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.NOTIFY, it) } }
                    var fxCountdown by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.COUNTDOWN)) }
                    SettingSwitch(
                        "Close all countdown",
                        if (hasLights) "The lights drain along with the countdown before everything closes" else noLights,
                        checked = fxCountdown && hasLights,
                        divider = true,
                    ) { if (hasLights) { fxCountdown = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.COUNTDOWN, it) } }
                    var fxFavorite by remember { mutableStateOf(com.nerfherder.walkthor.LightFx.isOn(context, com.nerfherder.walkthor.LightFx.Effect.FAVORITE)) }
                    SettingSwitch(
                        "Favorites",
                        if (hasLights) "A quick double blink when you add a game to Favorites" else noLights,
                        checked = fxFavorite && hasLights,
                        divider = true,
                    ) { if (hasLights) { fxFavorite = it; com.nerfherder.walkthor.LightFx.set(context, com.nerfherder.walkthor.LightFx.Effect.FAVORITE, it) } }
                }
                SettingsGroup("WalkThor’s folder") {
                    val dataTree by com.nerfherder.walkthor.data.DataFolder.tree.collectAsState()
                    val dataMoving by com.nerfherder.walkthor.data.DataFolder.moving.collectAsState()
                    LaunchedEffect(Unit) { com.nerfherder.walkthor.data.DataFolder.load(context) }
                    val tree = dataTree
                    if (tree != null) {
                        SettingRow(
                            "WalkThor’s folder",
                            dataMoving ?: com.nerfherder.walkthor.data.DataFolder.describe(tree),
                            value = "Artwork (downloaded and your own), a copy of your settings without your logins, and WalkThor’s logs. Open it with Files to see, back up or change them.",
                            divider = false,
                            buttons = {
                                PillButton("Open") { com.nerfherder.walkthor.data.DataFolder.open(context) }
                                PillButton("Change", quiet = true) { actions.onPickDataFolder() }
                            },
                        )
                    } else {
                        SettingRow(
                            "WalkThor’s folder",
                            dataMoving ?: "Keep WalkThor’s artwork, a copy of its settings and its logs in a folder you can open with Files",
                            value = "Choose or make a folder (Internal storage › WalkThor, say). The artwork WalkThor has moves there; your logins never do.",
                            divider = false,
                            buttons = { PillButton("Choose…") { actions.onPickDataFolder() } },
                        )
                    }
                }
                SettingsGroup("If Android closes WalkThor") {
                    var reopen by remember { mutableStateOf(com.nerfherder.walkthor.Revive.enabled(context)) }
                    SettingSwitch(
                        "Bring WalkThor back",
                        "If it was up when Android closed it, it comes back within a few seconds",
                        checked = reopen,
                        divider = false,
                    ) { reopen = it; com.nerfherder.walkthor.Revive.setEnabled(context, it) }
                }
                SettingsGroup("Scripts on boot") {
                    // Your own .sh files, run as root each time the Thor starts.
                    val boot = com.nerfherder.walkthor.BootScripts
                    LaunchedEffect(Unit) { boot.load(context) }
                    val bootList by boot.scripts.collectAsState()
                    val bootRan by boot.ran.collectAsState()
                    val bootScope = androidx.compose.runtime.rememberCoroutineScope()
                    val pickScript = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                    ) { uri ->
                        if (uri != null) bootScope.launch {
                            val why = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { boot.add(context, uri) }
                            if (why != null) com.nerfherder.walkthor.ScreenMessage.toast(context, why, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    bootList.forEachIndexed { i, sc ->
                        val last = remember(sc.id, bootRan) { boot.lastRun(context, sc) }
                        val said = remember(sc.id, bootRan) { boot.lastLine(context, sc) }
                        SettingRow(
                            sc.name,
                            (if (sc.on) "Runs each time the Thor starts" else "Off: won’t run at start") +
                                (if (last > 0) " · last ran " + (com.nerfherder.walkthor.data.GamePlays.whenText(last) ?: "") else "") +
                                (said?.let { "\nLast said: $it" } ?: ""),
                            value = if (sc.on) "On" else "Off",
                            divider = i > 0,
                            wideButtons = true,
                            buttons = {
                                PillButton(if (sc.on) "On" else "Off", quiet = !sc.on) { boot.setOn(context, sc, !sc.on) }
                                PillButton("Run now", quiet = true) {
                                    bootScope.launch {
                                        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { boot.run(context, sc) }
                                        com.nerfherder.walkthor.ScreenMessage.toast(
                                            context,
                                            if (ok) "Started ${sc.name}" else "Couldn’t start it: AYN’s system helper isn’t usable (Force SELinux needs to be off)",
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                        kotlinx.coroutines.delay(2_000)
                                        boot.ran.value++
                                    }
                                }
                                PillButton("Remove", quiet = true) { boot.remove(context, sc) }
                            },
                        )
                    }
                    SettingRow(
                        if (bootList.isEmpty()) "Add a script" else "Add another",
                        "Choose a .sh file with Files. It runs as root, once, each time the Thor starts",
                        divider = bootList.isNotEmpty(),
                        buttons = { PillButton("Choose…") { runCatching { pickScript.launch(arrayOf("*/*")) } } },
                    )
                }
                SettingsNote("Scripts run through AYN’s system helper (the one behind AYN’s Run Script as Root), so they have full control of the Thor: only add ones you trust. They need Force SELinux off, as the Thor ships. WalkThor runs the latest version of your file each time, a little after the Thor starts.")
            }
            SettingsSection.SHORTCUTS -> {
                var pickFor by remember { mutableStateOf<com.nerfherder.walkthor.Shortcuts.Trigger?>(null) }
                // Bumped on each change so the rows re-read what's set.
                var version by remember { mutableStateOf(0) }
                if (!swipeToOpen) SettingsNote("Shortcuts need accessibility access switched on (Settings → General).")
                SettingsGroup("Buttons") {
                    com.nerfherder.walkthor.Shortcuts.Trigger.entries.forEachIndexed { i, t ->
                        val action = remember(version, t) { com.nerfherder.walkthor.Shortcuts.get(context, t) }
                        val usable = remember(version, t) { com.nerfherder.walkthor.Shortcuts.usable(context, t) }
                        SettingLink(
                            t.label,
                            if (usable) t.detail else "Goes to AYN while the AYN button's press is left to AYN's own drawer",
                            value = if (usable) action.label else "AYN's",
                            divider = i > 0,
                        ) { if (swipeToOpen && usable) pickFor = t }
                    }
                }
                SettingsGroup("Trackpad") {
                    var withBrowser by remember { mutableStateOf(com.nerfherder.walkthor.BrowserPad.enabled(context)) }
                    SettingSwitch(
                        "Open the trackpad with a browser",
                        "When a web browser comes up on the top screen, the bottom screen becomes its trackpad, and goes back when you leave the browser",
                        checked = withBrowser,
                        divider = false,
                    ) { withBrowser = it; com.nerfherder.walkthor.BrowserPad.setEnabled(context, it) }
                }
                SettingsGroup("Feedback") {
                    var rumble by remember { mutableStateOf(com.nerfherder.walkthor.Shortcuts.rumbleOn(context)) }
                    SettingSwitch(
                        "Rumble when a shortcut is used",
                        "A short buzz, so you know the press was taken",
                        checked = rumble,
                        divider = false,
                    ) { rumble = it; com.nerfherder.walkthor.Shortcuts.setRumble(context, it); if (it) com.nerfherder.walkthor.Shortcuts.rumble(context) }
                }
                SettingsNote(
                    "Close all apps closes every app you have open, the game included (anything unsaved is lost). " +
                        "Next performance mode and Next fan mode need Force SELinux switched off in AYN's settings. " +
                        "Save the last seconds needs Keep the last switched on in Shots. " +
                        "While a combination with Back is set, Back is sent to the app when you let go of it, and while Back is held the game gets no controls at all, so a combination only does its shortcut. " +
                        "Show / hide the keyboard works with the WalkThor keyboard, once a text box is picked. " +
                        "Brightness up and down change the screen Home's brightness control is set to (top, bottom or both)."
                )
                pickFor?.let { t ->
                    val current = com.nerfherder.walkthor.Shortcuts.get(context, t)
                    AlertDialog(
                        onDismissRequest = { pickFor = null },
                        containerColor = BookColors.Surface,
                        title = { Text(t.label, fontFamily = DisplayFont) },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                com.nerfherder.walkthor.Shortcuts.actionsFor(t).forEach { a ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                com.nerfherder.walkthor.Shortcuts.set(context, t, a)
                                                version++
                                                pickFor = null
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(
                                            selected = a == current,
                                            onClick = null,
                                            colors = RadioButtonDefaults.colors(selectedColor = BookColors.Text, unselectedColor = BookColors.TextMuted),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        )
                                        Text(a.label, color = BookColors.Text, fontSize = 15.sp)
                                    }
                                }
                            }
                        },
                        confirmButton = { FocusTextButton(onClick = { pickFor = null }) { Text("Cancel") } },
                    )
                }
            }
            SettingsSection.SCREEN -> {
                SettingsGroup("Games") {
                    LaunchedEffect(Unit) { GamesWhere.load(context) }
                    val gamesWhere by GamesWhere.choice.collectAsState()
                    SettingRow(
                        "Open games on",
                        "Ask: A turns the game into its disc or cartridge, then push up for the top screen or down for the bottom one (B puts it back). Top or Bottom start it straight away.",
                        value = GamesWhere.label(gamesWhere),
                        buttons = {
                            listOf("Ask" to GamesWhere.ASK, "Top" to GamesWhere.TOP, "Bottom" to GamesWhere.BOTTOM).forEach { (label, v) ->
                                PillButton(label, quiet = gamesWhere != v) { GamesWhere.set(context, v) }
                            }
                        },
                    )
                    var relief by remember { mutableStateOf(com.nerfherder.walkthor.CacheRelief.isOn(context)) }
                    SettingSwitch(
                        "Protect games from memory closes",
                        "While a game plays, clears Android’s spare file cache before memory runs out, so games aren’t closed for memory. Before a game starts, it also makes room: clears the cache and compacts memory. Needs Force SELinux off (how the Thor ships). From asa07-salihg’s research",
                        checked = relief,
                    ) { relief = it; com.nerfherder.walkthor.CacheRelief.setOn(context, it) }
                    var spare by remember { mutableStateOf(com.nerfherder.walkthor.MemoryRoom.spareOn(context)) }
                    SettingSwitch(
                        "Keep the game through memory emergencies",
                        "Once a game has settled (10 seconds in), Android’s memory killer closes only apps in the background, and only in its most serious emergencies, never what’s on either screen (as it ships, those emergencies can close the game). Put back as it ships when the game ends. If memory truly runs out, the Thor may stall for a moment instead. Needs Force SELinux off. The method is from Thor Guard",
                        checked = spare,
                        divider = false,
                    ) { spare = it; com.nerfherder.walkthor.MemoryRoom.setSpareOn(context, it) }
                }
                SettingsGroup("Apps") {
                    LaunchedEffect(Unit) { AppsWhere.load(context) }
                    val appsWhere by AppsWhere.choice.collectAsState()
                    SettingRow(
                        "Open apps on",
                        "Which screen an app opens on from the Apps tab",
                        value = AppsWhere.label(appsWhere),
                        divider = false,
                        buttons = {
                            listOf("Ask" to AppsWhere.ASK, "Top" to AppsWhere.TOP, "Bottom" to AppsWhere.BOTTOM).forEach { (label, v) ->
                                PillButton(label, quiet = appsWhere != v) { AppsWhere.set(context, v) }
                            }
                        },
                    )
                }
                SettingsGroup("Bottom screen") {
                    SettingLink("Auto-dim", "Home dims after this long while you play", value = AutoDim.label(dimDelay), divider = false) { pickDim = true }
                    var gameOff by remember { mutableStateOf(com.nerfherder.walkthor.BottomOff.gameEnabled(context)) }
                    SettingSwitch(
                        "Bottom screen off during games",
                        if (swipeToOpen) "Turns off when a game starts, and back on when it closes. Open the drawer to use WalkThor meanwhile"
                        else "Needs accessibility access switched on",
                        checked = gameOff && swipeToOpen,
                    ) { if (swipeToOpen) { gameOff = it; com.nerfherder.walkthor.BottomOff.setGameEnabled(context, it) } }
                    // With the bottom screen staying on: which page it lands on when a game starts.
                    if (!(gameOff && swipeToOpen)) {
                        var landOn by remember { mutableStateOf(GameTab.shownOrNull(GameTabs.openOn(context, GameTabs.EVERY_GAME)) ?: GameTab.HOME) }
                        SettingRow(
                            "Opens on in games",
                            "Where the bottom screen lands when a game starts. A game\u2019s own choice (in its Drawer page) comes first",
                            value = landOn.label,
                            wideButtons = true,
                            buttons = {
                                GameTab.SHOWN.forEach { t ->
                                    PillButton(t.label, quiet = t != landOn) {
                                        landOn = t
                                        GameTabs.setOpenOn(context, GameTabs.EVERY_GAME, t.takeIf { it != GameTab.HOME })
                                    }
                                }
                            },
                        )
                    }
                }
                SettingsGroup("Performance overlay") {
                    var topFps by remember { mutableStateOf(com.nerfherder.walkthor.TopFps.enabled(context)) }
                    SettingSwitch(
                        "Performance overlay",
                        if (swipeToOpen) "While a game is in front: its frame rate and a graph of it, with CPU, GPU, battery and RAM taking turns underneath every 5 seconds" else "Needs accessibility access switched on",
                        checked = topFps && swipeToOpen,
                        divider = false,
                    ) { if (swipeToOpen) { topFps = it; com.nerfherder.walkthor.TopFps.setEnabled(context, it) } }
                    if (topFps && swipeToOpen) {
                        var fpsScreen by remember { mutableStateOf(com.nerfherder.walkthor.TopFps.screen(context)) }
                        SettingRow(
                            "Shows on",
                            null,
                            buttons = {
                                com.nerfherder.walkthor.TopFps.Screen.entries.forEach { sc ->
                                    PillButton(sc.label, quiet = sc != fpsScreen) { fpsScreen = sc; com.nerfherder.walkthor.TopFps.setScreen(context, sc) }
                                }
                            },
                        )
                        var corner by remember { mutableStateOf(com.nerfherder.walkthor.TopFps.corner(context)) }
                        SettingRow(
                            "Corner",
                            null,
                            wideButtons = true,
                            buttons = {
                                com.nerfherder.walkthor.TopFps.Corner.entries.forEach { c ->
                                    PillButton(c.label, quiet = c != corner) { corner = c; com.nerfherder.walkthor.TopFps.setCorner(context, c) }
                                }
                            },
                        )
                    }
                }
            }
            SettingsSection.EMULATORS -> {
                // Which emulator each system's games start in, from the games screen.
                val systems = remember(roms) { roms.map { it.system }.distinct().mapNotNull { com.nerfherder.walkthor.data.RomLibrary.system(it) }.sortedBy { it.name } }
                if (systems.isNotEmpty()) {
                    var picking by remember { mutableStateOf<com.nerfherder.walkthor.data.GameSystem?>(null) }
                    var choiceVersion by remember { mutableStateOf(0) }
                    SettingsGroup("Starting games") {
                        systems.forEachIndexed { i, sys ->
                            val options = remember(sys.key) { com.nerfherder.walkthor.data.GameLaunch.choices(context, sys.key) }
                            val chosen = remember(sys.key, choiceVersion) { com.nerfherder.walkthor.data.GameLaunch.preferred(context, sys.key) }
                            val now = options.firstOrNull { it.id == chosen }?.label
                                ?: options.firstOrNull()?.label?.let { "$it (WalkThor’s pick)" }
                                ?: "No emulator found"
                            SettingLink(sys.name, now, value = null, divider = i > 0) { if (options.isNotEmpty()) picking = sys }
                        }
                    }
                    picking?.let { sys ->
                        val options = remember(sys.key) { com.nerfherder.walkthor.data.GameLaunch.choices(context, sys.key) }
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { picking = null },
                            confirmButton = { FocusTextButton(onClick = { picking = null }) { Text("Cancel") } },
                            title = { Text("${sys.name} games start in") },
                            text = {
                                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                                    FocusTextButton(onClick = {
                                        com.nerfherder.walkthor.data.GameLaunch.setPreferred(context, sys.key, null); choiceVersion++; picking = null
                                    }) { Text("Let WalkThor pick") }
                                    options.forEach { o ->
                                        FocusTextButton(onClick = {
                                            com.nerfherder.walkthor.data.GameLaunch.setPreferred(context, sys.key, o.id); choiceVersion++; picking = null
                                        }) { Text(o.label) }
                                    }
                                }
                            },
                        )
                    }
                }
                SettingsGroup("Emulators") {
                    SettingSwitch(
                        "Open when an emulator starts",
                        "The drawer comes up by itself when a game starts, from any frontend (not for emulators set to Both screens)",
                        checked = detecting,
                        divider = false,
                    ) { onToggleEmulators(it) }
                    // Always here: which apps are emulators also decides when the drawer has its tabs.
                    SettingLink("Choose emulators", "The apps that count as games. Tick any WalkThor doesn't know") { showEmulators = true }
                }
                SettingsNote("While one of these is in front, the drawer has its tabs along the top and play time counts. To start one game in a different emulator from the rest of its system, press X on it (or hold it) and choose Start it in.")
            }
            SettingsSection.GUIDES -> {
                SettingsGroup("ROMs folder") {
                    if (romFolder != null) {
                        val systems = roms.map { it.system }.distinct().size
                        SettingRow(
                            "ROMs folder",
                            "${roms.size} games" + if (systems > 1) " in $systems systems" else "",
                            divider = false,
                            buttons = {
                                PillButton("Rescan") { menuScope.launch { romLib.scan() } }
                                PillButton("Change") { actions.onLinkRoms() }
                                PillButton("Unlink", quiet = true) { romLib.unlink() }
                            },
                        )
                    } else {
                        SettingRow(
                            "ROMs folder",
                            "The folder with one folder per system (3ds, gba, switch…): your games, listed by system",
                            divider = false,
                            buttons = { PillButton("Link…") { actions.onLinkRoms() } },
                        )
                    }
                }
                SettingsNote("WalkThor only reads the names in that folder, never the games themselves. To add a guide to a game, press X on it (or hold it) on your games.")
                var topOn by remember { mutableStateOf(com.nerfherder.walkthor.ui.Frontend.topOn(context)) }
                SettingsGroup("Games screen") {
                    // How your games are laid out.
                    LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.GamesLayout.load(context) }
                    val gamesLayout by com.nerfherder.walkthor.ui.GamesLayout.current.collectAsState()
                    SettingRow(
                        "Layout",
                        gamesLayout.detail,
                        value = gamesLayout.label,
                        divider = false,
                        buttons = {
                            com.nerfherder.walkthor.ui.GamesLayout.entries.forEach { l ->
                                PillButton(l.label, quiet = gamesLayout != l) { com.nerfherder.walkthor.ui.GamesLayout.set(context, l) }
                            }
                        },
                    )
                    // How big the bubbles are, and the grid's squares (bigger: fewer rows).
                    val bubbleSize by com.nerfherder.walkthor.ui.GamesLayout.bubbleSize.collectAsState()
                    SettingRow(
                        "Bubble size",
                        "How big your games and apps are in Bubbles",
                        value = bubbleSize.label,
                        buttons = {
                            com.nerfherder.walkthor.ui.LayoutSize.entries.forEach { v ->
                                PillButton(v.label, quiet = bubbleSize != v) { com.nerfherder.walkthor.ui.GamesLayout.setBubbleSize(context, v) }
                            }
                        },
                    )
                    val gridSize by com.nerfherder.walkthor.ui.GamesLayout.gridSize.collectAsState()
                    SettingRow(
                        "Grid size",
                        "How big the squares are in Grid: Small fits four rows, Medium three, Large two",
                        value = gridSize.label,
                        buttons = {
                            com.nerfherder.walkthor.ui.LayoutSize.entries.forEach { v ->
                                PillButton(v.label, quiet = gridSize != v) { com.nerfherder.walkthor.ui.GamesLayout.setGridSize(context, v) }
                            }
                        },
                    )
                    val hiddenIds = remember(com.nerfherder.walkthor.data.GamePlays.changed.collectAsState().value) {
                        com.nerfherder.walkthor.data.GamePlays.hidden(context)
                    }
                    var showHidden by remember { mutableStateOf(false) }
                    SettingRow(
                        "Hidden games",
                        if (hiddenIds.isEmpty()) "None. To hide one, press X on it (or hold it) and choose Hide this game" else "${hiddenIds.size} hidden from your games",
                        buttons = if (hiddenIds.isEmpty()) null else ({ PillButton("Show…") { showHidden = true } }),
                    )
                    if (showHidden) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showHidden = false },
                            confirmButton = { FocusTextButton(onClick = { showHidden = false }) { Text("Done") } },
                            dismissButton = {
                                FocusTextButton(onClick = {
                                    com.nerfherder.walkthor.data.GamePlays.showAll(context); showHidden = false
                                }) { Text("Show all") }
                            },
                            title = { Text("Hidden games") },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState())) {
                                    hiddenIds.sorted().forEach { id ->
                                        val name = roms.firstOrNull { it.id == id }?.title ?: id.substringAfter('/')
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(name, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                            FocusTextButton(onClick = {
                                                com.nerfherder.walkthor.data.GamePlays.setHidden(context, id, false)
                                            }) { Text("Show") }
                                        }
                                    }
                                }
                            },
                        )
                    }
                    SettingSwitch(
                        "The chosen game on the top screen",
                        "Its picture, title and play time, big, while you choose",
                        checked = topOn,
                    ) { com.nerfherder.walkthor.ui.Frontend.setTopOn(context, it); topOn = it }
                    run {
                        LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.Backdrop.load(context) }
                        val backdrop by com.nerfherder.walkthor.ui.Backdrop.mode.collectAsState()
                        val pickScope = androidx.compose.runtime.rememberCoroutineScope()
                        val pickPicture = androidx.activity.compose.rememberLauncherForActivityResult(
                            androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                        ) { uri ->
                            if (uri != null) pickScope.launch {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nerfherder.walkthor.ui.Backdrop.setPicture(context, uri) }
                            }
                        }
                        SettingRow(
                            "Behind your games",
                            "Game art: the art of the game you’re on, very dim behind both screens, with its colour for the highlights and less on screen. Your picture: one that stays the same, on the bottom screen. Lit: true black, with a halo round the one you’re on in its system’s colour",
                            value = com.nerfherder.walkthor.ui.Backdrop.LABELS[backdrop],
                            buttons = {
                                com.nerfherder.walkthor.ui.Backdrop.LABELS.forEachIndexed { i, label ->
                                    // (The dots are no longer offered.)
                                    if (i == com.nerfherder.walkthor.ui.Backdrop.DOTS) return@forEachIndexed
                                    PillButton(label, quiet = backdrop != i) {
                                        if (i == com.nerfherder.walkthor.ui.Backdrop.PICTURE && !com.nerfherder.walkthor.ui.Backdrop.hasPicture(context)) {
                                            runCatching { pickPicture.launch(arrayOf("image/*")) }
                                        } else com.nerfherder.walkthor.ui.Backdrop.setMode(context, i)
                                    }
                                }
                            },
                        )
                        if (backdrop == com.nerfherder.walkthor.ui.Backdrop.PICTURE) SettingLink(
                            "Your picture",
                            "Choose a different one from your files",
                        ) { runCatching { pickPicture.launch(arrayOf("image/*")) } }
                    }
                    // How your games are finished, with Game art behind them (see Finish).
                    if (com.nerfherder.walkthor.ui.quietLook()) {
                        LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.Finish.load(context) }
                        val light by com.nerfherder.walkthor.ui.Finish.light.collectAsState()
                        SettingSwitch(
                            "Light from above",
                            "The top screen lights up the bottom one in the game’s colour: your games catch it along the top and cast soft shadows, less and less towards the bottom",
                            checked = light,
                        ) { com.nerfherder.walkthor.ui.Finish.set(context, com.nerfherder.walkthor.ui.Finish.light, it) }
                        val polished by com.nerfherder.walkthor.ui.Finish.polished.collectAsState()
                        SettingSwitch(
                            "Polished pieces",
                            "Your games as thick glass with a metal edge. A disc on the top screen gets a rainbow that turns as you tilt the Thor",
                            checked = polished,
                        ) { com.nerfherder.walkthor.ui.Finish.set(context, com.nerfherder.walkthor.ui.Finish.polished, it) }
                        val one by com.nerfherder.walkthor.ui.Finish.oneColor.collectAsState()
                        SettingSwitch(
                            "One colour",
                            "Every game but the one you’re on takes its colour, so only that one is in full colour",
                            checked = one,
                        ) { com.nerfherder.walkthor.ui.Finish.set(context, com.nerfherder.walkthor.ui.Finish.oneColor, it) }
                    }
                    run {
                        LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.Frontend.loadArrange(context) }
                        val arrange by com.nerfherder.walkthor.ui.Frontend.arrange.collectAsState()
                        SettingRow(
                            "Arrange your games",
                            "Which games sit around the one you’re on. On the Games tab, L3 changes it and R3 jumps to the next letter or system, and L2 / R2 step through the games in it",
                            value = arrange.label,
                            buttons = {
                                com.nerfherder.walkthor.ui.Arrange.entries.forEach { a ->
                                    PillButton(a.label, quiet = arrange != a) { com.nerfherder.walkthor.ui.Frontend.setArrange(context, a) }
                                }
                            },
                        )
                    }
                    run {
                        LaunchedEffect(Unit) { com.nerfherder.walkthor.ui.Frontend.loadTopMotion(context) }
                        val topMotion by com.nerfherder.walkthor.ui.Frontend.topMotion.collectAsState()
                        SettingSwitch(
                            "Depth when you tilt",
                            "Tilting the Thor moves the game’s art on both screens one way and its logo and your games the other, like looking into the picture. Off keeps them still",
                            checked = topMotion,
                        ) { com.nerfherder.walkthor.ui.Frontend.setTopMotion(context, it) }
                    }
                    run {
                        LaunchedEffect(Unit) { AtRest.load(context) }
                        val rest by AtRest.wanted.collectAsState()
                        SettingSwitch(
                            "Clock when left alone",
                            "After a minute without a press or a touch on your games or apps, the top screen shows a large clock over the game’s art and the bottom one goes almost black. Any button or a touch brings everything back",
                            checked = rest,
                        ) { AtRest.set(context, it) }
                    }
                }
                SettingsNote("Pictures for your games (icons, boxes, heroes, logos) are on the Artwork tab.")
            }
            SettingsSection.ARTWORK -> {
                val artLib = remember { com.nerfherder.walkthor.data.GameArt.get(context) }
                val artFolder by artLib.folder.collectAsState()
                val artScanning by artLib.scanning.collectAsState()
                val artVersion by artLib.version.collectAsState()
                LaunchedEffect(Unit) { artLib.load() }
                SettingsGroup("Artwork") {
                    val covered = remember(roms, artVersion) { artLib.covered(roms) }
                    if (artFolder != null) {
                        SettingRow(
                            "Art folder",
                            artScanning ?: (artLib.lastScan ?: "Read") + ". Covers for $covered of ${roms.size} games.",
                            // In full on the top screen: why games are missing covers.
                            value = remember(roms, artVersion) { artLib.explain(roms) },
                            buttons = {
                                PillButton("Rescan") { menuScope.launch { artLib.scan() } }
                                PillButton("Change") { actions.onLinkArt() }
                                PillButton("Unlink", quiet = true) { artLib.unlink() }
                            },
                        )
                    } else {
                        SettingRow(
                            "Art folder",
                            "Covers and pictures you already have: Cocoon’s data folder, ES-DE’s folder, or any folder with one folder per system",
                            buttons = { PillButton("Link…") { actions.onLinkArt() } },
                        )
                    }
                    val scraping by com.nerfherder.walkthor.data.ArtScraper.progress.collectAsState()
                    val scraped by com.nerfherder.walkthor.data.ArtScraper.result.collectAsState()
                    // SteamGridDB and ScreenScraper, with your keys.
                    var editAccounts by remember { mutableStateOf(false) }
                    var accountsVersion by remember { mutableStateOf(0) }
                    val accountsText = remember(accountsVersion) {
                        val a = com.nerfherder.walkthor.data.ArtAccounts
                        listOfNotNull(
                            "SteamGridDB".takeIf { a.hasSteamGridDb(context) },
                            "ScreenScraper".takeIf { a.hasScreenScraper(context) },
                        ).joinToString(" and ").ifEmpty { null }
                    }
                    SettingRow(
                        "Art site accounts",
                        accountsText?.let { "Using $it for icons, boxes, heroes and logos" }
                            ?: "A free SteamGridDB key finds square icons, boxes, heroes and logos for every game, Switch and PC too",
                        buttons = { PillButton(if (accountsText == null) "Add…" else "Change…") { editAccounts = true } },
                    )
                    if (editAccounts) {
                        val a = com.nerfherder.walkthor.data.ArtAccounts
                        var sgdb by remember { mutableStateOf(a.sgdbKey(context)) }
                        var ssUser by remember { mutableStateOf(a.ssUser(context)) }
                        var ssPass by remember { mutableStateOf(a.ssPassword(context)) }
                        var devId by remember { mutableStateOf(a.ssDevIdOwn(context)) }
                        var devPass by remember { mutableStateOf(a.ssDevPasswordOwn(context)) }
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { editAccounts = false },
                            confirmButton = {
                                FocusTextButton(onClick = {
                                    a.save(context, sgdb, ssUser, ssPass, devId, devPass)
                                    accountsVersion++
                                    editAccounts = false
                                }) { Text("Save") }
                            },
                            dismissButton = { FocusTextButton(onClick = { editAccounts = false }) { Text("Cancel") } },
                            title = { Text("Art site accounts") },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("SteamGridDB: make a free account, then copy your API key from steamgriddb.com/profile/preferences/api.", fontSize = 13.sp)
                                    androidx.compose.material3.OutlinedTextField(sgdb, { sgdb = it }, label = { Text("SteamGridDB API key") }, singleLine = true)
                                    Text(
                                        "ScreenScraper (screenscraper.fr): your own account is optional, and raises how many games a day it answers." +
                                            if (a.builtInScreenScraper) "" else " This copy of WalkThor has no developer login of its own, so add yours too.",
                                        fontSize = 13.sp,
                                    )
                                    androidx.compose.material3.OutlinedTextField(ssUser, { ssUser = it }, label = { Text("ScreenScraper username") }, singleLine = true)
                                    androidx.compose.material3.OutlinedTextField(
                                        ssPass, { ssPass = it }, label = { Text("ScreenScraper password") }, singleLine = true,
                                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                    )
                                    if (!a.builtInScreenScraper || devId.isNotEmpty()) {
                                        androidx.compose.material3.OutlinedTextField(devId, { devId = it }, label = { Text("Developer id (optional)") }, singleLine = true)
                                        androidx.compose.material3.OutlinedTextField(
                                            devPass, { devPass = it }, label = { Text("Developer password (optional)") }, singleLine = true,
                                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                        )
                                    }
                                    Text("Kept on this device only.", fontSize = 12.sp, color = BookColors.TextMuted)
                                }
                            },
                        )
                    }
                    SettingRow(
                        "Download missing pictures and descriptions",
                        scraping ?: scraped ?: "Icons, boxes, heroes and logos for games that have none: from your art site accounts first, then the free libretro collection (and Steam for PC games). With ScreenScraper, each game’s description, year, developer, genre and players too, for the top screen. Kept on this device.",
                        buttons = {
                            if (scraping != null) {
                                PillButton("Stop") { com.nerfherder.walkthor.data.ArtScraper.stop() }
                            } else {
                                PillButton("Download") {
                                    // Your shortcuts too: the ones to games of a real system are looked up as those.
                                    com.nerfherder.walkthor.data.PinnedShortcuts.load(context)
                                    val shortcuts = com.nerfherder.walkthor.data.PinnedShortcuts.asRoms(com.nerfherder.walkthor.data.PinnedShortcuts.all.value)
                                    com.nerfherder.walkthor.data.ArtScraper.start(context, roms + shortcuts, heroes = true)
                                }
                                if (artLib.scrapedCount > 0) PillButton("Delete downloads", quiet = true) { artLib.clearScraped() }
                            }
                        },
                    )
                }
                SettingsNote("Games without a picture get a made-up cover. Pictures are matched to games by name, from the folders they sit in (a system folder, a covers or screenshots folder) or a folder named after the game.")
            }
            SettingsSection.SOUND -> {
                var boost by remember { mutableStateOf(com.nerfherder.walkthor.SoundBoost.boost(context)) }
                var tone by remember { mutableStateOf(com.nerfherder.walkthor.SoundBoost.tone(context)) }
                var problem by remember { mutableStateOf(com.nerfherder.walkthor.SoundBoost.problem) }
                fun change(b: Int = boost, t: com.nerfherder.walkthor.SoundBoost.Tone = tone) {
                    boost = b; tone = t
                    com.nerfherder.walkthor.SoundBoost.set(context, b, t)
                    problem = com.nerfherder.walkthor.SoundBoost.problem
                }
                SettingsGroup("Speakers and headphones") {
                    SettingRow(
                        "Boost",
                        "Louder than the top of the volume. Loud moments are held back so they don’t crackle",
                        value = if (boost == 0) "Off" else "+$boost dB",
                        divider = false,
                        buttons = {
                            com.nerfherder.walkthor.SoundBoost.boosts.forEach { b ->
                                PillButton(if (b == 0) "Off" else "+$b dB", quiet = boost != b) { change(b = b) }
                            }
                        },
                    )
                    SettingRow(
                        "Tone",
                        tone.detail,
                        value = tone.label,
                        buttons = {
                            com.nerfherder.walkthor.SoundBoost.Tone.entries.forEach { t ->
                                PillButton(t.label, quiet = tone != t) { change(t = t) }
                            }
                        },
                    )
                }
                problem?.let { SettingsNote(it) }
                SettingsNote("For everything the Thor plays: games, emulators, music. It stays set after a restart. A few apps play sound in a way it doesn’t reach. Turn the boost down if the speakers sound strained.")
                SettingsGroup("WalkThor’s sounds and music") {
                    var uiSounds by remember { mutableStateOf(com.nerfherder.walkthor.data.UiSounds.enabled(context)) }
                    SettingSwitch(
                        "Sounds",
                        "Soft taps as you move between games, a soft note when you change tabs or pick something, and a gentle swell when a game starts",
                        checked = uiSounds,
                        divider = false,
                    ) { uiSounds = it; com.nerfherder.walkthor.data.UiSounds.setEnabled(context, it) }
                    var rumble by remember { mutableStateOf(com.nerfherder.walkthor.data.Haptics.enabled(context)) }
                    SettingSwitch(
                        "Rumble",
                        "Little rumbles as you move between games and pick one, a bump as a disc or cartridge lands, a firmer one as a game starts, and a tap on each key of the WalkThor keyboard",
                        checked = rumble,
                    ) {
                        rumble = it
                        com.nerfherder.walkthor.data.Haptics.setEnabled(context, it)
                        if (it) com.nerfherder.walkthor.data.Haptics.play(context, com.nerfherder.walkthor.data.Haptics.Kind.PICK)
                    }
                    // Background music on your games.
                    val music = com.nerfherder.walkthor.data.MenuMusic
                    LaunchedEffect(Unit) { music.load(context) }
                    val musicFolder by music.folder.collectAsState()
                    val musicOn by music.on.collectAsState()
                    val musicVolume by music.volume.collectAsState()
                    val tracks by androidx.compose.runtime.produceState<Int?>(null, musicFolder) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { music.count(context) }.getOrNull() }
                    }
                    SettingSwitch(
                        "Background music",
                        when {
                            musicFolder == null -> "WalkThor’s own soft lo-fi while your games are on screen. Stops when a game starts or another app plays music"
                            tracks == 0 -> "No music files found in your folder, so WalkThor’s own music plays"
                            tracks != null -> "$tracks tracks from your folder, shuffled. Stops when a game starts or another app plays music"
                            else -> "Reading your music…"
                        },
                        checked = musicOn,
                    ) { want -> music.setOn(context, want) }
                    if (musicOn) SettingRow(
                        "Volume",
                        "How loud the music plays",
                        value = "${(musicVolume * 100).toInt()}%",
                        buttons = {
                            listOf("Quiet" to 0.2f, "Medium" to 0.4f, "Loud" to 0.7f).forEach { (label, v) ->
                                PillButton(label, quiet = kotlin.math.abs(musicVolume - v) > 0.05f) { music.setVolume(context, v) }
                            }
                        },
                    )
                    SettingRow(
                        "Your own music",
                        if (musicFolder == null) "Play a folder of your music instead, or a theme’s music folder (such as one of Cocoon’s themes)" else "Plays instead of WalkThor’s own music",
                        buttons = {
                            if (musicFolder != null) {
                                PillButton("Change") { actions.onLinkMusic() }
                                PillButton("Unlink", quiet = true) { music.unlink(context) }
                            } else {
                                PillButton("Link…") { actions.onLinkMusic() }
                            }
                        },
                    )
                }
                SettingsGroup("Notifications") {
                    var bottomNotes by remember { mutableStateOf(com.nerfherder.walkthor.BottomNotifications.enabled(context)) }
                    // Notification access is given in Android's settings: checked again on coming back.
                    var noteAccess by remember { mutableStateOf(com.nerfherder.walkthor.BottomNotifications.hasAccess(context)) }
                    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lifecycle) {
                        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                noteAccess = com.nerfherder.walkthor.BottomNotifications.hasAccess(context)
                                com.nerfherder.walkthor.BottomNotifications.apply(context)
                            }
                        }
                        lifecycle.lifecycle.addObserver(obs)
                        onDispose { lifecycle.lifecycle.removeObserver(obs) }
                    }
                    SettingSwitch(
                        "Notifications on the bottom screen",
                        when {
                            bottomNotes && !noteAccess -> "Needs notification access for WalkThor: tap to allow it"
                            else -> "Android's pop-ups drop down on the bottom screen instead of over your game. Needs Force SELinux off. Switch it off before uninstalling WalkThor"
                        },
                        checked = bottomNotes,
                        divider = false,
                    ) { on ->
                        if (on && bottomNotes && !noteAccess) com.nerfherder.walkthor.BottomNotifications.openAccess(context)
                        bottomNotes = on
                        com.nerfherder.walkthor.BottomNotifications.setEnabled(context, on)
                    }
                }
            }
            SettingsSection.SPEED -> {
                var level by remember { mutableStateOf(com.nerfherder.walkthor.Underclock.level(context)) }
                var clusters by remember { mutableStateOf(emptyList<com.nerfherder.walkthor.Underclock.Cluster>()) }
                var now by remember { mutableStateOf(emptyList<Long?>()) }
                var failed by remember { mutableStateOf(false) }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                androidx.compose.runtime.LaunchedEffect(level) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val cl = com.nerfherder.walkthor.Underclock.clusters()
                        clusters = cl
                        now = cl.map { com.nerfherder.walkthor.Underclock.nowOf(it) }
                    }
                }
                fun ghz(khz: Long?) = khz?.let { "%.2f GHz".format(it / 1_000_000f) } ?: "—"
                SettingsGroup("CPU underclock") {
                    SettingRow(
                        "Underclock",
                        level.detail,
                        value = level.label,
                        divider = false,
                        buttons = {
                            com.nerfherder.walkthor.Underclock.Level.entries.forEach { l ->
                                PillButton(l.label, quiet = level != l) {
                                    level = l
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        failed = !com.nerfherder.walkthor.Underclock.set(context, l)
                                        val cl = com.nerfherder.walkthor.Underclock.clusters()
                                        clusters = cl
                                        now = cl.map { com.nerfherder.walkthor.Underclock.nowOf(it) }
                                    }
                                }
                            }
                        },
                    )
                    clusters.forEachIndexed { i, cl ->
                        SettingRow(
                            cl.name,
                            "Top speed ${ghz(cl.target(level))} of ${ghz(cl.max)}",
                            value = "Now " + ghz(now.getOrNull(i)),
                        )
                    }
                }
                if (failed) SettingsNote("WalkThor couldn’t change the CPU’s speed: AYN’s system helper isn’t usable (Force SELinux needs to be off, as the Thor ships).")
                SettingsNote("Only the CPU’s top speed is capped: the GPU isn’t touched, nor how the CPU speeds up and slows down. Less heat and longer battery, at some speed in heavy games. It stays set after a restart, and is put back if anything raises it (AYN’s performance modes can).")
            }
            SettingsSection.CONNECTIVITY -> ConnectivityPanel()
            SettingsSection.ABOUT -> {
                SettingsGroup(null) {
                    SettingLink("How to set up WalkThor", divider = false) { onSetupGuide() }
                    SettingLink("About & licences") { onAbout() }
                }
            }
        }
    }
    if (showEmulators) EmulatorsDialog(onDismiss = { showEmulators = false })
    if (pickDim) {
        AlertDialog(
            onDismissRequest = { pickDim = false; AutoDim.previewing.value = false },
            containerColor = BookColors.Surface,
            title = { Text("Auto-dim", fontFamily = DisplayFont) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Fade the screen nearly to black after this long without a touch or button press. Any touch wakes it.",
                        color = BookColors.TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    Text("Dim after", style = EyebrowStyle, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                    // One compact row of choices, so the whole dialog fits the short bottom screen.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutoDim.OPTIONS.forEach { ms ->
                            FilterChip(
                                selected = dimDelay == ms,
                                onClick = { AutoDim.setDelay(context, ms) },
                                label = { Text(AutoDim.shortLabel(ms)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = BookColors.SurfaceHigh,
                                    labelColor = BookColors.Text,
                                    selectedContainerColor = BookColors.ButtonFill,
                                    selectedLabelColor = BookColors.Text,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = dimDelay == ms,
                                    borderColor = Color.Transparent,
                                    selectedBorderColor = BookColors.ButtonEdge,
                                    selectedBorderWidth = 1.dp,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("How dark", style = EyebrowStyle)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(
                            value = dimLevel,
                            onValueChange = { AutoDim.previewing.value = true; AutoDim.setLevel(context, it) },
                            onValueChangeFinished = { AutoDim.previewing.value = false },
                            valueRange = AutoDim.MIN_LEVEL..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = BookColors.Text,
                                activeTrackColor = BookColors.Text,
                                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${(dimLevel * 100).roundToInt()}%",
                            color = BookColors.Text,
                            fontSize = 13.sp,
                            modifier = Modifier.width(44.dp).padding(start = 8.dp),
                        )
                    }
                    Text(
                        if (dimLevel >= 0.995f) "Fully black: only the tabs and the time stay lit."
                        else "The tabs and the time always stay at full brightness.",
                        color = BookColors.TextMuted,
                        fontSize = 12.sp,
                    )
                }
            },
            confirmButton = { FocusTextButton(onClick = { pickDim = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun EmptyShelf(onImport: () -> Unit, romsLinked: Boolean, onLinkRoms: () -> Unit, onSetupGuide: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (romsLinked) "No guides yet" else "Nothing here yet", fontFamily = DisplayFont, fontSize = 22.sp, color = BookColors.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            if (romsLinked) "Add a PDF or TXT walkthrough and it becomes a book you can flip through and search."
            else "Link your ROMs folder to list your games by system, and add a PDF or TXT walkthrough for any of them.",
            textAlign = TextAlign.Center,
            color = BookColors.TextMuted,
            modifier = Modifier.width(360.dp),
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!romsLinked) {
                Button(
                    onClick = onLinkRoms,
                    colors = ButtonDefaults.buttonColors(containerColor = BookColors.ButtonFill, contentColor = BookColors.Text),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BookColors.ButtonEdge),
                ) { Text("Link ROMs folder", fontWeight = FontWeight.SemiBold) }
                OutlinedButton(onClick = onImport) { Text("Add guide", color = BookColors.Text) }
            } else {
                Button(
                    onClick = onImport,
                    colors = ButtonDefaults.buttonColors(containerColor = BookColors.ButtonFill, contentColor = BookColors.Text),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BookColors.ButtonEdge),
                ) { Text("Add guide", fontWeight = FontWeight.SemiBold) }
            }
        }
        FocusTextButton(onClick = onSetupGuide, modifier = Modifier.padding(top = 6.dp)) { Text("How to set up WalkThor") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfItem(book: Book, actions: LibraryActions) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val cover = remember(book.cover) { actions.coverFile(book) }

    Column {
        GuideTile(
            book = book,
            cover = cover,
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = { actions.onOpen(book) }, onLongClick = { menu = true }),
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    book.title,
                    color = BookColors.Text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp,
                )
                run {
                    val kind = if (book.type == BookType.PDF) "PDF" else "TXT"
                    Text(
                        // The type is on the card's tag; here, where you are in it.
                        if (book.pageCount > 0) "p. ${book.lastPage + 1} of ${book.pageCount}" else kind,
                        color = BookColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = DisplayFont,
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Options", tint = BookColors.TextMuted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Remove guide") }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(book.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename guide") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = { FocusTextButton(onClick = { renaming = false; actions.onRename(book, text) }) { Text("Save") } },
            dismissButton = { FocusTextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove “${book.title}”?") },
            text = { Text("WalkThor's copy of this guide will be deleted. Your original file isn't touched.") },
            confirmButton = { FocusTextButton(onClick = { confirmDelete = false; actions.onDelete(book) }) { Text("Remove") } },
            dismissButton = { FocusTextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/**
 * A guide on the shelf: a rounded card filled edge to edge with its artwork (or, without art, a
 * soft colour gradient with the guide's title), a small TXT/PDF tag in the corner and a thin
 * reading-progress line along the bottom. Small tiles (e.g. beside a guide's name) drop the tag
 * and title and just show the art or colour.
 */
@Composable
internal fun GuideTile(book: Book, cover: File?, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val k = (maxWidth / 130.dp).coerceIn(0.35f, 1f)
        val small = maxWidth < 80.dp
        val shape = RoundedCornerShape(if (small) 6.dp else 10.dp)
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(BookColors.Surface)
        ) {
            val resting by AutoDim.resting.collectAsState()
            if (cover != null && !resting) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                GeneratedCover(book, k, showTitle = !small)
            }
            if (!small) {
                Text(
                    if (book.type == BookType.PDF) "PDF" else "TXT",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = DisplayFont,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            // Reading progress along the bottom edge.
            if (book.pageCount > 0 && !small) {
                val frac = ((book.lastPage + 1).toFloat() / book.pageCount).coerceIn(0f, 1f)
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.5f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(frac).height(3.dp).background(Color(0xFFF5F5FA)))
            }
            // A faint edge so dark art still reads as a card on the black shelf.
            Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.08f), shape))
        }
    }
}

/** A cloth-bound cover with a brass double rule, for guides without artwork. */
@Composable
private fun GeneratedCover(book: Book, k: Float, showTitle: Boolean) {
    val ink = coverInks[(book.title.hashCode() and Int.MAX_VALUE) % coverInks.size]
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(ink, Color.White, 0.14f), ink, Color(0xFF0D0D10)))),
    ) {
        if (showTitle) {
            Text(
                book.title,
                color = BookColors.Text,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp * k,
                lineHeight = 17.sp * k,
                letterSpacing = (-0.2).sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp * k, end = 10.dp * k, bottom = 12.dp * k),
            )
        }
    }
}


@Composable
fun ImportDialogs(
    state: ImportState?,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    workingTitle: String = "Adding guide",
    failedTitle: String = "Couldn't add guide",
) {
    when (state) {
        is ImportState.Working -> AlertDialog(
            onDismissRequest = {},
            containerColor = BookColors.Surface,
            title = { Text(workingTitle, fontFamily = DisplayFont) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = BookColors.Brass, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(state.message, color = BookColors.TextMuted)
                }
            },
            confirmButton = {},
            dismissButton = { FocusTextButton(onClick = onCancel) { Text("Cancel") } },
        )
        is ImportState.Failed -> AlertDialog(
            onDismissRequest = onDismissError,
            containerColor = BookColors.Surface,
            title = { Text(failedTitle, fontFamily = DisplayFont) },
            text = { Text(state.message, color = BookColors.TextMuted) },
            confirmButton = { FocusTextButton(onClick = onDismissError) { Text("OK") } },
        )
        null -> Unit
    }
}
