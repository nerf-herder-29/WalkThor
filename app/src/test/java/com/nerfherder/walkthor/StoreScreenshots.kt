package com.nerfherder.walkthor

import com.nerfherder.walkthor.ui.behindGlass
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.ui.VoiceOverlay
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asAndroidBitmap
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.nerfherder.walkthor.ui.SettingsSearchPanel
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.nerfherder.walkthor.data.Book
import com.nerfherder.walkthor.data.BookRepository
import com.nerfherder.walkthor.data.BookType
import com.nerfherder.walkthor.data.LaunchedGame
import com.nerfherder.walkthor.ui.AutoDim
import com.nerfherder.walkthor.ui.BootScreen
import com.nerfherder.walkthor.ui.BootStatus
import com.nerfherder.walkthor.ui.DarkPages
import com.nerfherder.walkthor.ui.LibraryActions
import com.nerfherder.walkthor.ui.LibraryScreen
import com.nerfherder.walkthor.ui.LocalPageColors
import com.nerfherder.walkthor.ui.ReaderScreen
import com.nerfherder.walkthor.ui.WalkThorTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.os.Looper
import java.time.Duration
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders WalkThor's screens at the Thor bottom screen's 1240×1080 for sharing (README, posts).
 * Uses a fictional sample guide and generated covers. Output: app/build/screenshots/.
 * Run: ./gradlew testDebugUnitTest --tests "*StoreScreenshots*"
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi")
class StoreScreenshots {

    @get:Rule val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun shot(name: String) {
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/$name.png")
    }

    /** Lets the view model's debounce and background work finish (they run on real time and the main looper). */
    private fun settle() {
        repeat(12) {
            compose.mainClock.advanceTimeBy(150)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
            Thread.sleep(80)
        }
        compose.waitForIdle()
    }

    @Before
    fun setUp() {
        // A believable battery reading for the status corner.
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, 78)
                .putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        )
    }

    /** [hero] is left from when the game's tabs sat over its art; it no longer changes anything. */
    private fun content(
        hero: String? = null,
        body: @Composable () -> Unit,
    ) {
        val behind = hero?.let { Uri.parse(it) }?.also { preload(it) }
        compose.setContent {
            com.nerfherder.walkthor.ui.GameTabs.indicatorX = Float.NaN
            WalkThorTheme {
                CompositionLocalProvider(LocalPageColors provides DarkPages) {
                    // ([hero]: a page while that game plays, over its art.)
                    if (behind != null) com.nerfherder.walkthor.ui.PlayingLook(null, previewArt = behind) { body() } else body()
                }
            }
        }
    }

    private val shelf = listOf(
        "Lanterns of Emberfall - Complete Walkthrough",
        "Starfall Tactics - Unit & Class Guide",
        "Moss & Marrow 100% Guide",
        "Kingdom of Glass FAQ",
        "Neon Drift Racing - All Shortcuts",
        "The Sunken Archive Walkthrough",
        "Paper Knights - Side Quests",
        "Hollow Tide Boss Guide",
    ).mapIndexed { i, t -> Book("sample$i", t, if (i % 3 == 1) BookType.PDF else BookType.TXT, "x", 0L) }

    private fun actions() = LibraryActions(
        onOpen = {}, onImport = {}, onDelete = {}, onRename = { _, _ -> }, coverFile = { null },
        onToggleAlwaysBottom = {}, onToggleSwipeToOpen = {},
        onClose = {}, onGrantSwipePermission = {}, hasSwipeConsent = { true }, onSwipeConsent = {},
        isSwipeServiceOn = { true }, onOpenAppInfo = {}, onSwapScreen = {},
    )

    @Composable
    private fun Library() = LibraryScreen(
        books = shelf,
        alwaysBottom = true,
        swipeToOpen = true,
        swipeNeedsPermission = false,
        actions = actions(),
    )

    @Test
    fun library() {
        content { Library() }
        shot("02-library")
    }

    @Test
    fun libraryGames() {
        sampleRoms()
        com.nerfherder.walkthor.ui.LibrarySection.save(app, com.nerfherder.walkthor.ui.LibrarySection.ALL)
        content { Library() }
        settle()
        shot("02b-library-games")
        compose.onNodeWithText("GameCube").performClick()
        settle()
        shot("02c-library-system")
        compose.onAllNodesWithText("+ Add a guide").onFirst().performClick()
        settle()
        shot("02d-library-add-guide")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun libraryGamesDense() {
        sampleRoms()
        com.nerfherder.walkthor.ui.LibrarySection.save(app, com.nerfherder.walkthor.ui.LibrarySection.ALL)
        content { Library() }
        settle()
        shot("check-library-games-dense")
    }

    @Test
    fun promoLibrary() {
        val games = listOf(
            Triple("gc", "Lanterns of Emberfall", listOf(0xFF1B2A4A, 0xFF6B2E1F, 0xFFFFC56B)),
            Triple("gc", "Starfall Tactics", listOf(0xFF2A1046, 0xFF0D0D1A, 0xFFB98AFF)),
            Triple("wii", "Moss & Marrow", listOf(0xFF15362A, 0xFF0B140F, 0xFF7FE08A)),
            Triple("wii", "Kingdom of Glass", listOf(0xFF20435A, 0xFF0A1620, 0xFFBFE7F2)),
            Triple("gc", "Neon Drift Racing", listOf(0xFF3A145C, 0xFF12051F, 0xFFE04FD0)),
            Triple("ps2", "The Sunken Archive", listOf(0xFF0F3D3A, 0xFF051514, 0xFF5FE0C2)),
            Triple("gba", "Paper Knights", listOf(0xFF5A3A12, 0xFF1C1206, 0xFFF2C230)),
            Triple("ps2", "Hollow Tide", listOf(0xFF102A4A, 0xFF060B14, 0xFF8A9BFF)),
            Triple("3ds", "Ironclad Rally", listOf(0xFF3A3A3A, 0xFF101010, 0xFFF2A030)),
            Triple("3ds", "Echo Valley", listOf(0xFF1E4A2A, 0xFF08140B, 0xFFA6D66A)),
            Triple("switch", "Skyward Tides", listOf(0xFF123C6B, 0xFF07142A, 0xFF5FB3E6)),
            Triple("switch", "Moonlit Ronin", listOf(0xFF3B1010, 0xFF120505, 0xFFFF6A3D)),
            Triple("nds", "Crystal Hollow", listOf(0xFF2A1446, 0xFF0C0618, 0xFFFFB3F0)),
            Triple("gba", "Frostbound", listOf(0xFF1D3A4A, 0xFF08121A, 0xFFE8F6FF)),
            Triple("switch", "Pixel Knight DX", listOf(0xFF2B5A2B, 0xFF0B180B, 0xFFFFE08A)),
        )
        File(app.filesDir, "roms.tsv").writeText(games.joinToString("\n") { (sys, t, _) -> "$sys\t$t (USA).bin\t$t" })
        val lib = com.nerfherder.walkthor.data.RomLibrary.get(app)
        // The library may be left over from another test (with another app's files): set its games directly.
        @Suppress("UNCHECKED_CAST")
        (lib.javaClass.getDeclaredField("_roms").apply { isAccessible = true }.get(lib)
            as kotlinx.coroutines.flow.MutableStateFlow<List<com.nerfherder.walkthor.data.Rom>>).value =
            games.map { (sys, t, _) -> com.nerfherder.walkthor.data.Rom(sys, "$t (USA).bin", t) }
        lib.javaClass.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(lib, true)
        com.nerfherder.walkthor.ui.LibrarySection.save(app, com.nerfherder.walkthor.ui.LibrarySection.ALL)
        content { Library() }
        settle()
        settle()
        shot("20-promo-library")
    }

    @Test
    fun setupGuide() {
        content { Library() }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("About").apply { runCatching { performScrollTo() } }.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("How to set up WalkThor").performClick()
        shot("09-setup-guide")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun setupGuideDense() {
        content { Library() }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("About").apply { runCatching { performScrollTo() } }.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("How to set up WalkThor").performClick()
        shot("09-setup-guide-dense")
    }

    /** A made-up top-screen frame for the fictional game: a scene with a health bar, minimap and item box. */
    private fun fakeGameFrame(): androidx.compose.ui.graphics.ImageBitmap {
        val w = 960; val h = 540
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF1B2A55.toInt(), 0xFFB0603A.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = 0xFF2A2238.toInt()
        c.drawPath(android.graphics.Path().apply { moveTo(0f, 330f); cubicTo(220f, 260f, 380f, 360f, 560f, 300f); cubicTo(740f, 240f, 860f, 340f, 960f, 290f); lineTo(960f, 540f); lineTo(0f, 540f); close() }, p)
        p.color = 0xFF1A1622.toInt()
        c.drawPath(android.graphics.Path().apply { moveTo(0f, 420f); cubicTo(300f, 380f, 600f, 450f, 960f, 400f); lineTo(960f, 540f); lineTo(0f, 540f); close() }, p)
        val rnd = java.util.Random(3)
        repeat(18) {
            val x = rnd.nextFloat() * w; val y = 60f + rnd.nextFloat() * 240f; val r = 4f + rnd.nextFloat() * 6f
            p.shader = android.graphics.RadialGradient(x, y, r * 4, 0xAAFFC56B.toInt(), 0x00FFC56B, android.graphics.Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r * 4, p); p.shader = null
            p.color = 0xFFFFE2A8.toInt(); c.drawRect(x - r * 0.5f, y - r * 0.7f, x + r * 0.5f, y + r * 0.7f, p)
        }
        // the hero, a simple cloaked figure
        p.color = 0xFF0E0C14.toInt()
        c.drawPath(android.graphics.Path().apply { moveTo(470f, 470f); lineTo(500f, 370f); lineTo(530f, 470f); close() }, p)
        c.drawCircle(500f, 362f, 14f, p)
        p.color = 0xFFFFD27A.toInt(); c.drawCircle(540f, 400f, 7f, p)
        // HUD: health and stamina, top left
        p.color = 0xAA000000.toInt(); c.drawRoundRect(20f, 20f, 300f, 92f, 12f, 12f, p)
        p.color = 0xFF3A1A1A.toInt(); c.drawRoundRect(36f, 34f, 284f, 54f, 8f, 8f, p)
        p.color = 0xFFD9443A.toInt(); c.drawRoundRect(36f, 34f, 220f, 54f, 8f, 8f, p)
        p.color = 0xFF1A2A1A.toInt(); c.drawRoundRect(36f, 64f, 284f, 78f, 6f, 6f, p)
        p.color = 0xFF6CC46A.toInt(); c.drawRoundRect(36f, 64f, 180f, 78f, 6f, 6f, p)
        // minimap, top right
        val cx = 870f; val cy = 92f; val mr = 70f
        p.color = 0xDD101418.toInt(); c.drawCircle(cx, cy, mr, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0xFFBFC4CC.toInt(); c.drawCircle(cx, cy, mr, p)
        p.strokeWidth = 6f; p.color = 0xFF5A6A7A.toInt()
        c.drawPath(android.graphics.Path().apply { moveTo(cx - 60f, cy + 20f); lineTo(cx - 10f, cy + 10f); lineTo(cx + 10f, cy - 40f); moveTo(cx - 10f, cy + 10f); lineTo(cx + 50f, cy + 35f) }, p)
        p.style = android.graphics.Paint.Style.FILL
        p.color = 0xFF3D6E9A.toInt(); c.drawCircle(cx + 30f, cy - 25f, 14f, p)
        p.color = 0xFFFFD27A.toInt(); c.drawCircle(cx + 10f, cy - 40f, 6f, p)
        p.color = 0xFFFFFFFF.toInt()
        c.drawPath(android.graphics.Path().apply { moveTo(cx - 10f, cy - 2f); lineTo(cx - 18f, cy + 18f); lineTo(cx - 10f, cy + 13f); lineTo(cx - 2f, cy + 18f); close() }, p)
        // item box, bottom right
        p.color = 0xAA000000.toInt(); c.drawRoundRect(830f, 440f, 940f, 520f, 12f, 12f, p)
        p.color = 0xFF6FB8E0.toInt(); c.drawCircle(865f, 480f, 18f, p)
        p.color = 0xFFFFFFFF.toInt(); p.textSize = 26f; p.isFakeBoldText = true; c.drawText("x3", 893f, 490f, p)
        return bmp.asImageBitmap()
    }

    @Test
    fun shotsTab() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.data.Shots.setUseArea(app, game, true)
        com.nerfherder.walkthor.data.Shots.setArea(app, game, floatArrayOf(0.55f, 0.03f, 0.98f, 0.45f))
        val frame = fakeGameFrame()
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.ShotsScreen(game, frame = frame, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.SHOTS) })
        }
        settle()
        shot("21-shots")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun shotsTabDense() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.data.Shots.setUseArea(app, game, false)
        val frame = fakeGameFrame()
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.ShotsScreen(game, frame = frame, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.SHOTS) })
        }
        settle()
        shot("check-shots-dense")
    }

    @Test
    fun shotsStart() {
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.ShotsScreen("Lanterns of Emberfall", frame = null, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.SHOTS) })
        }
        settle()
        shot("check-shots-start")
    }

    @Test
    fun clipsTab() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.ui.ShotsPrefs.setClipMode(app, true)
        // As it looks with the last seconds being kept.
        com.nerfherder.walkthor.data.Clips.buffering.value = true
        val frame = fakeGameFrame()
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.ShotsScreen(game, frame = frame, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.SHOTS) })
        }
        settle()
        shot("23-clips")
        com.nerfherder.walkthor.data.Clips.buffering.value = false
        com.nerfherder.walkthor.ui.ShotsPrefs.setClipMode(app, false)
    }

    @Test
    fun promoClips() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.ui.ShotsPrefs.setClipMode(app, true)
        val frame = fakeGameFrame()
        val now = System.currentTimeMillis()
        com.nerfherder.walkthor.data.Clips.demoReady = true
        com.nerfherder.walkthor.data.Clips.demoThumb = frame.asAndroidBitmap()
        com.nerfherder.walkthor.data.Clips.demoClips = listOf(
            Triple(1L, 4L, 30_000L), Triple(2L, 19L, 45_000L), Triple(3L, 41L, 15_000L), Triple(4L, 63L, 92_000L),
        ).map { (id, minsAgo, len) ->
            com.nerfherder.walkthor.data.Clips.Clip(android.net.Uri.parse("content://media/external/video/media/$id"), "clip $id", now - minsAgo * 60_000, len)
        }
        com.nerfherder.walkthor.data.Clips.buffering.value = true
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.ShotsScreen(game, frame = frame, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.SHOTS) })
        }
        settle()
        shot("24-promo-clips")
        com.nerfherder.walkthor.data.Clips.buffering.value = false
        com.nerfherder.walkthor.data.Clips.demoReady = false
        com.nerfherder.walkthor.data.Clips.demoThumb = null
        com.nerfherder.walkthor.data.Clips.demoClips = null
        com.nerfherder.walkthor.ui.ShotsPrefs.setClipMode(app, false)
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun clipsTabDense() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.ui.ShotsPrefs.setClipMode(app, true)
        com.nerfherder.walkthor.data.Clips.recording.value = true
        com.nerfherder.walkthor.data.Clips.recordingSince.value = android.os.SystemClock.elapsedRealtime() - 83_000
        val frame = fakeGameFrame()
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.ShotsScreen(game, frame = frame, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.SHOTS) })
        }
        settle()
        shot("check-clips-dense")
        com.nerfherder.walkthor.data.Clips.recording.value = false
        com.nerfherder.walkthor.ui.ShotsPrefs.setClipMode(app, false)
    }

    @Test
    fun levelsTab() {
        com.nerfherder.walkthor.StickLights.demo = true
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.LevelsScreen(topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.LEVELS) })
        }
        settle()
        shot("25-light-and-sound")
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun drawerHome() {
        com.nerfherder.walkthor.StickLights.demo = true
        val apps = fakeApps().take(12)
        content {
            com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = apps, previewTime = "7:42" to "Tuesday, Nov 3")
        }
        settle()
        shot("26-drawer-home")
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun drawerPinApps() {
        val apps = fakeApps()
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = apps.take(6).map { it.packageName }
        content {
            com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewPinning = apps)
        }
        settle()
        shot("check-drawer-pin-apps")
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = emptyList()
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun drawerHomeDense() {
        com.nerfherder.walkthor.StickLights.demo = true
        val apps = fakeApps().take(12)
        content {
            com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = apps, previewTime = "7:42" to "Tuesday, Nov 3")
        }
        settle()
        shot("check-drawer-home-dense")
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun drawerHomeSliders() {
        com.nerfherder.walkthor.StickLights.demo = true
        val ui = com.nerfherder.walkthor.ui.HomePrefs
        ui.save(app, ui.DEFAULT.copy(sliders = true, shown = com.nerfherder.walkthor.ui.HomeSection.entries.toSet() - com.nerfherder.walkthor.ui.HomeSection.GLANCE))
        val apps = fakeApps().take(12)
        content {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
                com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = apps, previewTime = "7:42" to "Tuesday, Nov 3")
            }
        }
        settle()
        shot("check-drawer-home-sliders")
        ui.save(app, ui.DEFAULT)
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun drawerHomeDials() {
        // Without play time and battery: the big dials.
        com.nerfherder.walkthor.StickLights.demo = true
        val ui = com.nerfherder.walkthor.ui.HomePrefs
        ui.save(app, ui.DEFAULT.copy(shown = ui.DEFAULT.shown - com.nerfherder.walkthor.ui.HomeSection.GLANCE))
        val apps = fakeApps().take(12)
        content {
            com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = apps, previewTime = "7:42" to "Tuesday, Nov 3")
        }
        settle()
        shot("check-drawer-home-dials")
        ui.save(app, ui.DEFAULT)
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun drawerHomeEditor() {
        content {
            com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = fakeApps().take(6), previewTime = "7:42" to "Tuesday, Nov 3", startEditing = true)
        }
        settle()
        shot("check-drawer-home-editor")
    }

    @Test
    fun drawerHomeFewApps() {
        com.nerfherder.walkthor.StickLights.demo = true
        val apps = fakeApps().take(5)
        content {
            com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = apps, previewTime = "7:42" to "Tuesday, Nov 3")
        }
        settle()
        shot("check-drawer-home-few")
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun captionsTab() {
        // As if the speech model were downloaded (so its card isn't shown).
        java.io.File(com.nerfherder.walkthor.data.SpeechModel.dir(app), "am").apply { mkdirs() }.resolve("final.mdl").writeText("x")
        com.nerfherder.walkthor.data.SpeechModel.refresh(app)
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.CaptionsScreen(onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.CAPTIONS) })
        }
        // As it looks mid-scene: sound arriving and a line being heard.
        com.nerfherder.walkthor.data.Captions.on.value = true
        com.nerfherder.walkthor.data.Captions.level.value = 0.62f
        com.nerfherder.walkthor.data.Captions.peak.value = 0.8f
        com.nerfherder.walkthor.data.Captions.samples.value = 16_000L * 42
        com.nerfherder.walkthor.data.Captions.recognizer.value = "hearing speech (on-device)"
        com.nerfherder.walkthor.data.Captions.lines.value = listOf("You made it past the docks.", "The lantern remembers the way.")
        com.nerfherder.walkthor.data.Captions.partial.value = "Light it again at the bridge and"
        settle()
        shot("22-captions")
        com.nerfherder.walkthor.data.Captions.on.value = false
    }

    @Test
    fun mirrorMinimap() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.Mirror.setAreas(app, game, listOf(floatArrayOf(800f / 960, 12f / 540, 950f / 960, 172f / 540)))
        com.nerfherder.walkthor.Mirror.setSelected(app, game, 0)
        val frame = fakeGameFrame()
        content(hero = fakeHero()) { com.nerfherder.walkthor.ui.MirrorScreen(game, onBack = {}, onStartCapture = {}, frame = frame, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.MIRROR) }) }
        settle()
        shot("11-mirror")
    }

    @Test
    fun mirrorPick() {
        // First time for a game: a box in the bottom screen's shape to drag over the picture.
        val frame = fakeGameFrame()
        content { com.nerfherder.walkthor.ui.MirrorScreen("Lanterns of Emberfall", onBack = {}, onStartCapture = {}, frame = frame, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.MIRROR) }) }
        settle()
        shot("11c-mirror-pick")
    }

    @Test
    fun mirrorAll() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.Mirror.setAreas(app, game, listOf(
            floatArrayOf(800f / 960, 12f / 540, 950f / 960, 172f / 540),
            floatArrayOf(14f / 960, 14f / 540, 306f / 960, 98f / 540),
            floatArrayOf(822f / 960, 432f / 540, 948f / 960, 528f / 540),
        ))
        com.nerfherder.walkthor.Mirror.setSelected(app, game, com.nerfherder.walkthor.Mirror.ALL)
        val frame = fakeGameFrame()
        content { com.nerfherder.walkthor.ui.MirrorScreen(game, onBack = {}, onStartCapture = {}, frame = frame, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.MIRROR) }) }
        settle()
        shot("11b-mirror-all")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun controlsDense() {
        com.nerfherder.walkthor.DeviceModes.demo = true
        com.nerfherder.walkthor.controls.ControlPrefs.setKeysConsent(app, true)
        content(hero = fakeHero()) {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
                com.nerfherder.walkthor.ui.ControlsScreen(
                    game = LaunchedGame("Lanterns of Emberfall", "lanterns.iso", "NetherSX2", 0L), onBack = {},
                    topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.FACE) },
                )
            }
        }
        settle()
        shot("check-controls-dense")
    }

    @Test
    fun controlsShapes() {
        com.nerfherder.walkthor.DeviceModes.demo = true
        // PlayStation-style shapes, as if the right face button (circle) is held.
        com.nerfherder.walkthor.controls.ControllerInput.pressed.value = setOf(android.view.KeyEvent.KEYCODE_BUTTON_A)
        com.nerfherder.walkthor.controls.ControllerInput.last.value = android.view.KeyEvent.KEYCODE_BUTTON_A
        com.nerfherder.walkthor.controls.ControlPrefs.setKeysConsent(app, true)
        content(hero = fakeHero()) {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
                com.nerfherder.walkthor.ui.ControlsScreen(
                    game = LaunchedGame("Lanterns of Emberfall", "lanterns.iso", "NetherSX2", 0L), onBack = {},
                    topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.FACE) },
                )
            }
        }
        settle()
        shot("12-face-buttons-shapes")
        com.nerfherder.walkthor.controls.ControllerInput.pressed.value = emptySet()
    }

    @Test
    fun autoDimSettings() {
        AutoDim.delayMs.value = 60_000L
        content { Library() }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Screen").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Auto-dim").performClick()
        shot("05-auto-dim")
        AutoDim.delayMs.value = 0L
    }

    @Test
    fun bootScreen() {
        compose.mainClock.autoAdvance = false
        content { BootScreen(BootStatus.Idle, finished = false, onSkip = {}, onGone = {}) }
        compose.mainClock.advanceTimeBy(1_300)
        shot("01a-boot")
    }

    @Test
    fun reader() {
        val sample = File(app.cacheDir, "Lanterns of Emberfall - Complete Walkthrough.txt")
        javaClass.classLoader!!.getResourceAsStream("sample-guide.txt")!!.use { input ->
            sample.outputStream().use { input.copyTo(it) }
        }
        val book = runBlocking { BookRepository.get(app).importGuide(Uri.fromFile(sample)) {} }

        content { ReaderScreen(bookId = book.id, onBack = {}, onClose = {}, onSwapScreen = {}) }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("— 1 —").fetchSemanticsNodes().isNotEmpty() }
        shot("03-reader")

        // Search, then dismiss the keyboard so the highlighted matches show on the page.
        compose.onNode(hasSetTextAction()).performTextInput("lantern")
        settle()
        shot("04a-search-results")
        // Jump to a result: the list closes and the page shows its highlighted matches.
        compose.onNodeWithText("p. 2").performClick()
        settle()
        shot("04b-search-highlights")
    }

    /** The game's tab bar, as the app shows it above a tab. */
    @Composable
    private fun tabBar(selected: com.nerfherder.walkthor.ui.GameTab?) =
        com.nerfherder.walkthor.ui.GameTabBar(selected, onSelect = {}, onBack = {}, onClose = {})

    private fun importSample(): Book {
        val sample = File(app.cacheDir, "Lanterns of Emberfall - Complete Walkthrough.txt")
        javaClass.classLoader!!.getResourceAsStream("sample-guide.txt")!!.use { input ->
            sample.outputStream().use { input.copyTo(it) }
        }
        return runBlocking { BookRepository.get(app).importGuide(Uri.fromFile(sample)) {} }
    }

    @Test
    fun readerTabs() {
        val book = importSample()
        content {
            ReaderScreen(
                bookId = book.id, onBack = {}, onClose = {}, onSwapScreen = {},
                tabs = com.nerfherder.walkthor.ui.TabsState(com.nerfherder.walkthor.ui.GameTab.GUIDE) {},
            )
        }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("— 1 —").fetchSemanticsNodes().isNotEmpty() }
        shot("03b-reader-tabs")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun readerTabsDense() {
        val book = importSample()
        content {
            ReaderScreen(
                bookId = book.id, onBack = {}, onClose = {}, onSwapScreen = {},
                tabs = com.nerfherder.walkthor.ui.TabsState(com.nerfherder.walkthor.ui.GameTab.GUIDE) {},
            )
        }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("— 1 —").fetchSemanticsNodes().isNotEmpty() }
        shot("check-reader-tabs-dense")
    }

    /** The close-all countdown's own drawing: [ring] for the bottom screen, else the top screen's warning. */
    private fun closeAll(name: String, ring: Boolean) {
        content {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    val cls = Class.forName("com.nerfherder.walkthor.CloseCountdown\$Face")
                    val c = cls.getDeclaredConstructor(android.content.Context::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
                        .apply { isAccessible = true }
                    (c.newInstance(ctx, ring, !ring) as android.view.View).also { v ->
                        v.setBackgroundColor(if (ring) 0xFF2A3440.toInt() else 0)
                        cls.getDeclaredField("fade").apply { isAccessible = true }.setFloat(v, 1f)
                        cls.getDeclaredField("progress").apply { isAccessible = true }.setFloat(v, 0.4f)
                    }
                },
                modifier = if (ring) androidx.compose.ui.Modifier.fillMaxSize()
                else androidx.compose.ui.Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
        }
        settle()
        shot(name)
    }

    @Test
    fun closeAllTop() = closeAll("check-close-all-top", ring = false)

    @Test
    fun closeAllBottom() = closeAll("check-close-all-bottom", ring = true)

    @Test
    fun guideTab() {
        content(hero = fakeHero()) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize()) {
                tabBar(com.nerfherder.walkthor.ui.GameTab.GUIDE)
                com.nerfherder.walkthor.ui.GuidePickPanel(
                    books = shelf, coverFile = { null }, onAddGuide = {}, onPick = {},
                    modifier = androidx.compose.ui.Modifier.weight(1f),
                )
            }
        }
        settle()
        shot("06c-guide-tab")
    }

    /** In a game, the drawer: the same Home as without one, under the tabs. */
    @Composable
    private fun GameHome() {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize()) {
            tabBar(com.nerfherder.walkthor.ui.GameTab.HOME)
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f).fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxHeight().aspectRatio(620f / 540f, matchHeightConstraintsFirst = true)) {
                    com.nerfherder.walkthor.ui.HomeScreen(onOpenWalkThor = {}, onOpenApp = {}, previewApps = fakeApps().take(6), previewTime = "7:42" to "Tuesday, Nov 3")
                }
            }
        }
    }

    @Test
    fun gameCards() {
        content {
            com.nerfherder.walkthor.ui.GameCardsHome(
                title = "The Legend of the Ember Hollow: Lanterns of the Deep", sub = "GameCube", emulator = "Dolphin", rom = null,
                hints = mapOf(
                    com.nerfherder.walkthor.ui.GameTab.DRAWER to "Levels, lights, fan",
                    com.nerfherder.walkthor.ui.GameTab.GUIDE to "Lanterns of Emberfall - Complete Walkthrough",
                    com.nerfherder.walkthor.ui.GameTab.MIRROR to "Part of the game, here",
                    com.nerfherder.walkthor.ui.GameTab.STATS to "59 FPS",
                    com.nerfherder.walkthor.ui.GameTab.SHOTS to "Screenshots, clips",
                    com.nerfherder.walkthor.ui.GameTab.CAPTIONS to "Ready",
                    com.nerfherder.walkthor.ui.GameTab.FACE to "This game\u2019s buttons",
                ),
                onOpen = {}, onClose = {}, previewArt = android.graphics.BitmapFactory.decodeFile(Uri.parse(fakeHero()).path),
            )
        }
        settle()
        shot("check-game-cards")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun gameCardsDense() {
        content {
            com.nerfherder.walkthor.ui.GameCardsHome(
                title = "The Legend of the Ember Hollow: Lanterns of the Deep", sub = "GameCube", emulator = "Dolphin", rom = null,
                hints = mapOf(com.nerfherder.walkthor.ui.GameTab.STATS to "59 FPS"),
                onOpen = {}, onClose = {}, previewArt = android.graphics.BitmapFactory.decodeFile(Uri.parse(fakeHero()).path),
            )
        }
        settle()
        shot("check-game-cards-dense")
    }

    @Test
    fun drawerTab() {
        com.nerfherder.walkthor.DeviceModes.demo = true
        com.nerfherder.walkthor.StickLights.demo = true
        var pulled by androidx.compose.runtime.mutableStateOf(false)
        com.nerfherder.walkthor.ui.AppCatalog.loadPins(app)
        com.nerfherder.walkthor.ui.AppCatalog.apps.value = fakeApps()
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = fakeApps().take(5).map { it.packageName }
        content(hero = fakeHero()) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().behindGlass()) {
            com.nerfherder.walkthor.ui.DrawerTab(
                gameName = "The Legend of the Ember Hollow: Lanterns of the Deep", systemColor = androidx.compose.ui.graphics.Color(0xFF8F7BE0),
                opensOn = "Guide", guide = "Lanterns of Emberfall - Complete Walkthrough",
                onOpensOn = {}, onGuide = {},
                topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.DRAWER) },
            )
            }
            if (pulled) com.nerfherder.walkthor.ui.ShelfPullUp(onOpenApp = {}, onAllApps = {}, startOpen = true, preview = fakeApps().take(5))
        } }
        settle()
        shot("check-drawer-tab")
        pulled = true
        settle()
        shot("check-drawer-tab-pulled-up")
        com.nerfherder.walkthor.StickLights.demo = false
        com.nerfherder.walkthor.ui.AppCatalog.apps.value = null
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = emptyList()
    }

    @Test
    fun gameHome() {
        com.nerfherder.walkthor.DeviceModes.demo = true
        content { GameHome() }
        settle()
        shot("06-game-home")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun gameHomeDense() {
        com.nerfherder.walkthor.DeviceModes.demo = true
        content { GameHome() }
        settle()
        shot("check-game-home-dense")
    }

    /** Dimmed during a game: the tabs stay lit, and the time. */
    @Test
    fun dimmedGameHome() {
        AutoDim.delayMs.value = 60_000L
        com.nerfherder.walkthor.ui.GameTabs.state.value = com.nerfherder.walkthor.ui.TabsState(com.nerfherder.walkthor.ui.GameTab.HOME) {}
        val holder = Any()
        AutoDim.showingGameScreens(holder, true)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                GameHome()
                com.nerfherder.walkthor.ui.AutoDimOverlay()
            }
        }
        settle()
        AutoDim.dimmed.value = true
        settle()
        shot("07b-dimmed-game-home")
        AutoDim.showingGameScreens(holder, false)
        com.nerfherder.walkthor.ui.GameTabs.state.value = null
        AutoDim.dimmed.value = false
        AutoDim.delayMs.value = 0L
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun mirrorTabsDense() {
        val game = "Lanterns of Emberfall"
        com.nerfherder.walkthor.Mirror.setAreas(app, game, listOf(floatArrayOf(800f / 960, 12f / 540, 950f / 960, 172f / 540)))
        val frame = fakeGameFrame()
        content { com.nerfherder.walkthor.ui.MirrorScreen(game, onBack = {}, onStartCapture = {}, frame = frame, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.MIRROR) }) }
        settle()
        shot("check-mirror-tabs-dense")
    }

    /** A made-up wide "fan art" scene for the fictional game. */
    private fun fakeHero(): String {
        val w = 1280; val h = 720
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF101C3A.toInt(), 0xFF7A3418.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        // distant hills
        p.shader = null
        p.color = 0xFF1A1424.toInt()
        val hills = android.graphics.Path().apply {
            moveTo(0f, 470f); cubicTo(260f, 380f, 420f, 520f, 640f, 440f); cubicTo(860f, 360f, 1040f, 500f, 1280f, 420f)
            lineTo(1280f, 720f); lineTo(0f, 720f); close()
        }
        c.drawPath(hills, p)
        // lanterns floating up
        val rnd = java.util.Random(7)
        repeat(26) {
            val x = rnd.nextFloat() * w; val y = 80f + rnd.nextFloat() * 380f; val r = 6f + rnd.nextFloat() * 10f
            p.shader = android.graphics.RadialGradient(x, y, r * 4, 0xAAFFC56B.toInt(), 0x00FFC56B, android.graphics.Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r * 4, p)
            p.shader = null; p.color = 0xFFFFE2A8.toInt()
            c.drawRect(x - r * 0.5f, y - r * 0.7f, x + r * 0.5f, y + r * 0.7f, p)
        }
        val f = File(app.cacheDir, "Lanterns of Emberfall (USA)-fanart.png")
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f).toString()
    }

    // ---- the same screens at a denser display setting, to catch anything cut off ----

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun libraryDense() {
        content { Library() }
        shot("check-library-dense")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun autoDimDense() {
        AutoDim.delayMs.value = 60_000L
        content { Library() }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Screen").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Auto-dim").performClick()
        shot("check-auto-dim-dense")
        AutoDim.delayMs.value = 0L
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun readerDense() {
        val sample = File(app.cacheDir, "Lanterns of Emberfall - Complete Walkthrough.txt")
        javaClass.classLoader!!.getResourceAsStream("sample-guide.txt")!!.use { input ->
            sample.outputStream().use { input.copyTo(it) }
        }
        val book = runBlocking { BookRepository.get(app).importGuide(Uri.fromFile(sample)) {} }
        content { ReaderScreen(bookId = book.id, onBack = {}, onClose = {}, onSwapScreen = {}) }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("— 1 —").fetchSemanticsNodes().isNotEmpty() }
        settle()
        shot("check-reader-dense")
    }

    /** Dimmed outside a game: the bright status corner. */
    @Test
    fun dimmed() {
        AutoDim.delayMs.value = 60_000L
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                Library()
                com.nerfherder.walkthor.ui.AutoDimOverlay()
            }
        }
        AutoDim.dimmed.value = true
        settle()
        shot("07-dimmed")
        AutoDim.dimmed.value = false
        AutoDim.delayMs.value = 0L
    }

    /** A made-up ROMs folder's games, as if it had been read. */
    private fun frontendRoms(): List<com.nerfherder.walkthor.data.Rom> = listOf(
        "Ember Hollow", "Neon Drift", "Skyward Keep", "Tidebound", "Iron Lantern", "Moss & Bone",
        "Starfall Rally", "Glass Orchard", "Pale Signal", "Copper Tide", "Hollow Crown", "Quiet Engine",
        "Velvet Comet", "Wild Arcana", "Arbor Line",
    ).mapIndexed { i, t -> com.nerfherder.walkthor.data.Rom(listOf("gc", "gba", "switch", "ps2")[i % 4], "$t (USA).iso", t) }

    @Test
    fun frontendBottom() {
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("40-frontend-bottom")
    }

    @Test
    fun frontendLayoutShelf() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.SHELF)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-layout-shelf")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendSizeGridSmall() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.GRID)
        com.nerfherder.walkthor.ui.GamesLayout.setGridSize(c, com.nerfherder.walkthor.ui.LayoutSize.SMALL)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-size-gridsmall")
        com.nerfherder.walkthor.ui.GamesLayout.setGridSize(c, com.nerfherder.walkthor.ui.LayoutSize.MEDIUM)
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendSizeGridLarge() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.GRID)
        com.nerfherder.walkthor.ui.GamesLayout.setGridSize(c, com.nerfherder.walkthor.ui.LayoutSize.LARGE)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-size-gridlarge")
        com.nerfherder.walkthor.ui.GamesLayout.setGridSize(c, com.nerfherder.walkthor.ui.LayoutSize.MEDIUM)
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendSizeBubblesLarge() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        com.nerfherder.walkthor.ui.GamesLayout.setBubbleSize(c, com.nerfherder.walkthor.ui.LayoutSize.LARGE)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-size-bubbleslarge")
        com.nerfherder.walkthor.ui.GamesLayout.setBubbleSize(c, com.nerfherder.walkthor.ui.LayoutSize.MEDIUM)
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendSizeBubblesSmall() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        com.nerfherder.walkthor.ui.GamesLayout.setBubbleSize(c, com.nerfherder.walkthor.ui.LayoutSize.SMALL)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-size-bubblessmall")
        com.nerfherder.walkthor.ui.GamesLayout.setBubbleSize(c, com.nerfherder.walkthor.ui.LayoutSize.MEDIUM)
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendLayoutGrid() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.GRID)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-layout-grid")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendLayoutList() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.LIST)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-layout-list")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun frontendLayoutWheel() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.WHEEL)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle()
        shot("check-layout-wheel")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun appsTop() {
        com.nerfherder.walkthor.ui.AppsTop.position.value = 7
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        content { com.nerfherder.walkthor.ui.AppsExplainer(fakeApps().first(), 24) }
        settle()
        shot("50-apps-top")
    }

    @Test
    fun searchInBubbles() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        var req by androidx.compose.runtime.mutableIntStateOf(0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {}, searchRequests = req,
                )
            }
        }
        settle()
        req = 1
        settle()
        shot("check-search-bubbles")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun searchInGrid() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.GRID)
        var req by androidx.compose.runtime.mutableIntStateOf(0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {}, searchRequests = req,
                )
            }
        }
        settle()
        req = 1
        settle()
        shot("check-search-grid")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun searchInShelf() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.SHELF)
        var req by androidx.compose.runtime.mutableIntStateOf(0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {}, searchRequests = req,
                )
            }
        }
        settle()
        req = 1
        settle()
        shot("check-search-shelf")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun searchInList() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.LIST)
        var req by androidx.compose.runtime.mutableIntStateOf(0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {}, searchRequests = req,
                )
            }
        }
        settle()
        req = 1
        settle()
        shot("check-search-list")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun searchInWheel() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.WHEEL)
        var req by androidx.compose.runtime.mutableIntStateOf(0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {}, searchRequests = req,
                )
            }
        }
        settle()
        req = 1
        settle()
        shot("check-search-wheel")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun searchKeyboard() {
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.MiniKeyboard({}, {}, {}, androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
            }
        }
        settle()
        shot("check-search-keyboard")
    }

    /** Every system's cartridge or game card, true to the real thing. */
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Test
    fun carts() {
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "genesis", "gamegear", "atari2600", "switch", "switch2", "nds", "3ds", "psvita", "pcengine")
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0C0B0E))) {
                androidx.compose.foundation.layout.FlowRow(
                    androidx.compose.ui.Modifier.padding(24.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(28.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(28.dp),
                ) {
                    systems.forEach { sys ->
                        val card = com.nerfherder.walkthor.ui.mediaFor(sys) == com.nerfherder.walkthor.ui.Media.CARD
                        com.nerfherder.walkthor.ui.GameCart(null, "Ember Hollow", if (card) 90.dp else 130.dp, card, system = sys)
                    }
                }
            }
        }
        settle()
        shot("check-carts")
    }

    @Test
    fun appChoiceGrid() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.GRID)
        // A layered icon drawn edge to edge, as Android's own apps have.
        val bmp = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            val cv = android.graphics.Canvas(b)
            cv.drawColor(0xFFE0543A.toInt())
            cv.drawCircle(96f, 96f, 44f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        }.asImageBitmap()
        content {
            com.nerfherder.walkthor.ui.ScreenChoice(
                com.nerfherder.walkthor.ui.InstalledApp("music", "Music", bmp, full = bmp),
                androidx.compose.runtime.remember { com.nerfherder.walkthor.ui.ScreenChoiceState() },
                pick = { _, _ -> }, cancel = {},
            )
        }
        settle()
        shot("check-app-choice-grid")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun appChoiceShelf() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.SHELF)
        content {
            com.nerfherder.walkthor.ui.ScreenChoice(
                "Music", com.nerfherder.walkthor.ui.SystemColors.ANDROID, androidx.compose.runtime.remember { com.nerfherder.walkthor.ui.ScreenChoiceState() },
                pick = { _, _ -> }, cancel = {},
            ) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(0.6f).background(androidx.compose.ui.graphics.Color(0xFFE0543A)))
            }
        }
        settle()
        shot("check-app-choice-shelf")
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    /** Settings' Search finds every setting: run tools/settings_index.py after adding or renaming one. */
    @Test
    fun settingsIndexIsComplete() {
        val ui = listOf("src/main/java/com/nerfherder/walkthor/ui", "app/src/main/java/com/nerfherder/walkthor/ui").map { java.io.File(it) }.first { it.isDirectory }
        val titles = listOf("LibraryScreen.kt", "ControllersPanel.kt").flatMap { f ->
            Regex("""\bSetting(?:Row|Switch)\(\s*"((?:[^"\\]|\\.)*)"""").findAll(java.io.File(ui, f).readText()).map { it.groupValues[1] }.toList()
        }.filter { it != "No controllers found" }
        val indexed = com.nerfherder.walkthor.ui.SettingsIndex.all.map { it.title }.toSet()
        val missing = titles.filter { it !in indexed }.distinct()
        org.junit.Assert.assertTrue("Not in Settings' Search (run tools/settings_index.py): $missing", missing.isEmpty())
    }

    @Test
    fun settingsSearch() {
        content {
            com.nerfherder.walkthor.ui.SettingsRail(com.nerfherder.walkthor.ui.MainTab.Settings(com.nerfherder.walkthor.ui.SettingsSection.SEARCH), {}, {}) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(com.nerfherder.walkthor.ui.BookColors.Ink).padding(20.dp)) {
                    SettingsSearchPanel()
                }
            }
        }
        settle()
        compose.onNodeWithText("Search settings").performClick()
        settle()
        listOf("r", "u", "m").forEach { k -> runCatching { compose.onAllNodesWithText(k, ignoreCase = true).onFirst().performClick() } }
        settle()
        shot("check-settings-search")
    }

    @Test
    fun folders() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val roms = frontendRoms()
        com.nerfherder.walkthor.data.GameFolders.load(c)
        val a = com.nerfherder.walkthor.data.GameFolders.create(c, "Zelda", roms.take(5).map { it.id })
        val b = com.nerfherder.walkthor.data.GameFolders.create(c, "Co-op", roms.drop(5).take(3).map { it.id })
        c.getSharedPreferences("frontend", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        com.nerfherder.walkthor.ui.Lit.clear()
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                androidx.compose.runtime.CompositionLocalProvider(com.nerfherder.walkthor.ui.LocalBackdrop provides true) {
                    com.nerfherder.walkthor.ui.FrontendScreen(
                        roms = roms, books = shelf, coverFile = { null },
                        onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                    )
                }
            }
        }
        listOf(
            com.nerfherder.walkthor.ui.GamesLayout.BUBBLES, com.nerfherder.walkthor.ui.GamesLayout.GRID,
            com.nerfherder.walkthor.ui.GamesLayout.SHELF, com.nerfherder.walkthor.ui.GamesLayout.LIST,
            com.nerfherder.walkthor.ui.GamesLayout.WHEEL,
        ).forEach { layout ->
            com.nerfherder.walkthor.ui.GamesLayout.set(c, layout)
            settle()
            shot("check-folders-" + layout.name.lowercase())
        }
        com.nerfherder.walkthor.data.GameFolders.delete(c, a.id)
        com.nerfherder.walkthor.data.GameFolders.delete(c, b.id)
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
        com.nerfherder.walkthor.ui.GamesLayout.set(c, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun gameMenu() {
        content {
            com.nerfherder.walkthor.ui.GameMenuPage(
                title = "The Legend of Ember Hollow: Echoes of the Lantern Keep", systemName = "Sony PlayStation Portable", systemColor = androidx.compose.ui.graphics.Color(0xFF8F7BE0),
                cover = null, hero = null,
                items = listOf(
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Start it in…", "RetroArch (PPSSPP core), the usual for these games") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Info, "Add a guide") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Icon", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF7A4BD0))) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Hero picture", "Your own", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFB0562A))) }, onX = {}) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Logo", "None yet") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Disc", "Made from the icon", thumb = { com.nerfherder.walkthor.ui.GameDisc(null, "Ember Hollow", androidx.compose.ui.unit.Dp(36f), 0f) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Close, "Hide this game") {},
                ),
                onClose = {},
            )
        }
        settle()
        shot("49-game-menu")
    }

    @Test
    @Config(qualifiers = "w620dp-h540dp-land-xhdpi")
    fun ribbonTight() {
        // The header at its fullest (a long arrangement name), at full width and squeezed narrower,
        // as a larger display size makes it: nothing should go off the edge.
        content {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).padding(top = 20.dp)) {
                listOf(620, 540, 460, 380).forEach { w ->
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(bottom = 30.dp).then(androidx.compose.ui.Modifier.width(w.dp))) {
                        com.nerfherder.walkthor.ui.QuietLine(
                            onApps = false, onSwitch = {}, onSettings = {}, onSearch = {},
                            arrange = "Most played", onArrange = {}, onSayIt = {},
                            modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        settle()
        shot("check-ribbon-tight")
    }

    @Test
    @Config(qualifiers = "w620dp-h540dp-land-xhdpi")
    fun avatarEditor() {
        com.nerfherder.walkthor.data.Avatars.current.value = com.nerfherder.walkthor.data.Avatar()
        content { com.nerfherder.walkthor.ui.AvatarEditor(onDone = {}) }
        settle()
        shot("check-avatar-editor")
    }

    @Test
    @Config(qualifiers = "w540dp-h470dp-land-xhdpi")
    fun avatarEditorNarrow() {
        // As a larger display size makes the bottom screen: narrower and shorter in dp.
        com.nerfherder.walkthor.data.Avatars.current.value = com.nerfherder.walkthor.data.Avatar()
        content { com.nerfherder.walkthor.ui.AvatarEditor(onDone = {}) }
        settle()
        shot("check-avatar-editor-narrow")
    }

    @Test
    @Config(qualifiers = "w600dp-h500dp-land-xhdpi", fontScale = 1.3f)
    fun avatarEditorBigText() {
        // A larger text size and a slightly smaller screen, on the busiest part (Extras: three lines).
        com.nerfherder.walkthor.data.Avatars.current.value = com.nerfherder.walkthor.data.Avatar()
        content { com.nerfherder.walkthor.ui.AvatarEditor(onDone = {}, startTab = 8) }
        settle()
        shot("check-avatar-editor-bigtext")
    }

    @Test
    @Config(qualifiers = "w480dp-h400dp-land-xhdpi", fontScale = 1.15f)
    fun avatarEditorSmall() {
        com.nerfherder.walkthor.data.Avatars.current.value = com.nerfherder.walkthor.data.Avatar()
        content { com.nerfherder.walkthor.ui.AvatarEditor(onDone = {}, startTab = 2) }
        settle()
        shot("check-avatar-editor-small")
    }

    @Test
    fun avatarFaces() {
        // A row of faces from the same parts (seeded, so the picture stays the same).
        val faces = listOf(
            com.nerfherder.walkthor.data.Avatar(),
            com.nerfherder.walkthor.data.Avatar(shape = 1, skin = 4, hair = 4, hairColor = 0, eyes = 0, eyeColor = 0, brows = 2, nose = 2, mouth = 1, extra = 0, shirt = 2),
            com.nerfherder.walkthor.data.Avatar(shape = 2, skin = 0, freckles = true, hair = 2, hairColor = 3, eyeColor = 2, brows = 0, nose = 1, mouth = 2, extra = 2, shirt = 3),
            com.nerfherder.walkthor.data.Avatar(shape = 3, skin = 6, hair = 5, hairColor = 0, eyes = 1, brows = 1, nose = 2, mouth = 3, beard = 3, extra = 0, shirt = 4),
            com.nerfherder.walkthor.data.Avatar(shape = 1, skin = 1, hair = 3, hairColor = 6, eyes = 2, brows = 2, mouth = 1, extra = 1, shirt = 5),
            com.nerfherder.walkthor.data.Avatar(shape = 0, skin = 3, hair = 6, hairColor = 2, eyes = 3, brows = 3, nose = 3, mouth = 4, beard = 4, extra = 4, extraColor = 1, shirt = 1),
            com.nerfherder.walkthor.data.Avatar(shape = 0, skin = 5, hair = 7, eyes = 0, mouth = 0, beard = 2, extra = 5, extraColor = 2, shirt = 9),
        )
        content {
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF08080A)).padding(24.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) { faces.forEach { com.nerfherder.walkthor.ui.AvatarFace(it, 64.dp, ring = true) } }
        }
        settle()
        shot("check-avatar-faces")
    }

    @Test
    fun avatarExtras() {
        // All twenty, worn, as the editor lists them (the ones to earn on the second line's end).
        content {
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF08080A)).padding(24.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.CenterVertically),
            ) {
                com.nerfherder.walkthor.data.Avatars.EXTRAS_SHOWN.drop(1).chunked(5).forEach { line ->
                    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) {
                        line.forEach { e ->
                            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                com.nerfherder.walkthor.ui.AvatarFace(com.nerfherder.walkthor.data.Avatar(extra = e, extraColor = 1 + e % 7), 84.dp, ring = true)
                                androidx.compose.material3.Text(com.nerfherder.walkthor.data.Avatars.EXTRAS[e], color = androidx.compose.ui.graphics.Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
        settle()
        shot("check-avatar-extras")
    }

    @Test
    fun avatarBattery() {
        // As the battery runs down: full, three quarters, half, a quarter, nearly empty, and charging at a quarter.
        val levels = listOf(1f to false, 0.75f to false, 0.5f to false, 0.25f to false, 0.05f to false, 0.25f to true)
        content {
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF08080A)).padding(24.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                levels.forEach { (l, charging) ->
                    androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        com.nerfherder.walkthor.ui.LiveAvatar(com.nerfherder.walkthor.data.Avatar(), 80.dp, ring = true, power = com.nerfherder.walkthor.ui.AvatarPower(l, charging))
                        androidx.compose.material3.Text("${(l * 100).toInt()}%" + if (charging) " charging" else "", color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp)
                    }
                }
            }
        }
        settle()
        shot("check-avatar-battery")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun avatarUnlock() {
        // An achievement sliding up on the top screen (an extra, worn, with its coins).
        com.nerfherder.walkthor.data.Avatars.editing.value = false
        com.nerfherder.walkthor.data.Achievements.toasts.value = listOf(
            com.nerfherder.walkthor.data.Achievements.Toast(com.nerfherder.walkthor.data.Achievements.A.CROWN, "Ember Hollow passed 50 hours", 100),
        )
        content { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF101418))) { com.nerfherder.walkthor.ui.AchievementToast() } }
        settle()
        shot("check-avatar-unlock")
        com.nerfherder.walkthor.data.Achievements.toasts.value = emptyList()
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun achievementTop() {
        // The one you're on in the builder's Achievements tab, large on the top screen.
        com.nerfherder.walkthor.data.Avatars.editing.value = true
        com.nerfherder.walkthor.data.Achievements.focus.value = com.nerfherder.walkthor.data.Achievements.A.HALO
        com.nerfherder.walkthor.data.Achievements.progress.value = mapOf("halo" to 12)
        content { com.nerfherder.walkthor.ui.AchievementTop() }
        settle()
        shot("check-achievement-top")
        com.nerfherder.walkthor.data.Achievements.focus.value = null
        com.nerfherder.walkthor.data.Avatars.editing.value = false
    }

    private fun someCoins() {
        listOf("star", "halo", "crown", "visor", "marathon", "first").mapNotNull { com.nerfherder.walkthor.data.Achievements.byKey(it) }.forEach { com.nerfherder.walkthor.data.Achievements.award(app, it, "test") }
        com.nerfherder.walkthor.data.Achievements.buy(app, "outfit", 2, 200)
        com.nerfherder.walkthor.data.Achievements.toasts.value = emptyList()
    }

    @Test
    @Config(qualifiers = "w620dp-h540dp-land-xhdpi")
    fun avatarStore() {
        // The store's Outfit tab: one bought, the rest with their prices.
        someCoins()
        com.nerfherder.walkthor.data.Avatars.current.value = com.nerfherder.walkthor.data.Avatar(outfit = 2)
        content { com.nerfherder.walkthor.ui.AvatarEditor(onDone = {}, startTab = 10) }
        settle()
        shot("check-avatar-store")
    }

    @Test
    @Config(qualifiers = "w620dp-h540dp-land-xhdpi")
    fun avatarAchievements() {
        someCoins()
        com.nerfherder.walkthor.data.Avatars.current.value = com.nerfherder.walkthor.data.Avatar()
        content { com.nerfherder.walkthor.ui.AvatarEditor(onDone = {}, startTab = 14) }
        settle()
        shot("check-avatar-achievements")
    }

    @Test
    fun avatarBodies() {
        // Head to toe, as in the builder: plain, each outfit, a backdrop, a buddy, an effect.
        val faces = listOf(
            com.nerfherder.walkthor.data.Avatar(),
            com.nerfherder.walkthor.data.Avatar(outfit = 2, hair = 2, hairColor = 3, extra = 0, shirt = 2),
            com.nerfherder.walkthor.data.Avatar(outfit = 3, extra = 4, extraColor = 1, shirt = 6),
            com.nerfherder.walkthor.data.Avatar(outfit = 4, extra = 0, hair = 4, skin = 5),
            com.nerfherder.walkthor.data.Avatar(outfit = 5, extra = 2, shirt = 9, backdrop = 2),
            com.nerfherder.walkthor.data.Avatar(outfit = 6, extra = 6, buddy = 3, backdrop = 6, effect = 1),
        )
        content {
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF08080A)).padding(16.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) { faces.forEach { com.nerfherder.walkthor.ui.AvatarBody(it, 200.dp) } }
        }
        settle()
        shot("check-avatar-bodies")
    }

    @Test
    fun avatarStoreItems() {
        // Everything in the store, worn: outfits, backdrops, buddies, effects (a line of each).
        content {
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF08080A)).padding(20.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp, androidx.compose.ui.Alignment.CenterVertically),
            ) {
                val lines = listOf<Pair<List<com.nerfherder.walkthor.data.Avatars.StoreItem>, (Int) -> com.nerfherder.walkthor.data.Avatar>>(
                    com.nerfherder.walkthor.data.Avatars.OUTFITS to { i -> com.nerfherder.walkthor.data.Avatar(outfit = i, extra = 0) },
                    com.nerfherder.walkthor.data.Avatars.BACKDROPS to { i -> com.nerfherder.walkthor.data.Avatar(backdrop = i) },
                    com.nerfherder.walkthor.data.Avatars.BUDDIES to { i -> com.nerfherder.walkthor.data.Avatar(buddy = i) },
                    com.nerfherder.walkthor.data.Avatars.EFFECTS to { i -> com.nerfherder.walkthor.data.Avatar(effect = i) },
                )
                lines.forEach { (items, face) ->
                    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        (1 until items.size).forEach { i ->
                            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                com.nerfherder.walkthor.ui.AvatarFace(face(i), 80.dp, ring = true, pose = com.nerfherder.walkthor.ui.AvatarPose(breath = 0.5f))
                                androidx.compose.material3.Text(items[i].name, color = androidx.compose.ui.graphics.Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
        settle()
        shot("check-avatar-store-items")
    }

    @Test
    fun avatarLooks() {
        // Looking up, down, left (its right) and right, and as it starts a game (smiling).
        val poses = listOf(
            com.nerfherder.walkthor.ui.AvatarPose(tilt = -0.8f), com.nerfherder.walkthor.ui.AvatarPose(tilt = 0.8f),
            com.nerfherder.walkthor.ui.AvatarPose(turn = -0.55f), com.nerfherder.walkthor.ui.AvatarPose(turn = 0.55f),
            com.nerfherder.walkthor.ui.AvatarPose(turn = 0.3f, smile = 1f),
        )
        content {
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF08080A)).padding(24.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) { poses.forEach { com.nerfherder.walkthor.ui.AvatarFace(com.nerfherder.walkthor.data.Avatar(), 104.dp, ring = true, pose = it) } }
        }
        settle()
        shot("check-avatar-looks")
    }

    @Test
    @Config(qualifiers = "w620dp-h540dp-land-xhdpi")
    fun sayIt() {
        val games = listOf(
            com.nerfherder.walkthor.data.Rom("gc", "Ember Hollow.iso", "Ember Hollow"),
            com.nerfherder.walkthor.data.Rom("ps2", "Embergate.iso", "Embergate"),
            com.nerfherder.walkthor.data.Rom("switch", "Hollow Crown.nsp", "Hollow Crown"),
            com.nerfherder.walkthor.data.Rom("gba", "Copper Tide.gba", "Copper Tide"),
        )
        com.nerfherder.walkthor.data.VoiceSearch.phase.value = com.nerfherder.walkthor.data.VoiceSearch.Phase.LISTENING
        com.nerfherder.walkthor.data.VoiceSearch.heard.value = "ember hol"
        com.nerfherder.walkthor.data.VoiceSearch.problem.value = null
        com.nerfherder.walkthor.data.VoiceSearch.level.value = 0.7f
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF101014))) {
                VoiceOverlay(
                    matches = {
                        listOf(com.nerfherder.walkthor.data.VoiceSearch.Item("Show GameCube games", "COMMAND") {}) +
                            com.nerfherder.walkthor.data.VoiceSearch.best("ember hol", games) { it.title }.map { com.nerfherder.walkthor.data.VoiceSearch.Item(it.title, "GAMECUBE") {} }
                    },
                    pick = 0, onClose = {},
                )
            }
        }
        settle()
        shot("check-say-it")
    }

    @Test
    @Config(qualifiers = "w620dp-h540dp-land-xhdpi")
    fun appMenu() {
        content {
            com.nerfherder.walkthor.ui.AppMenu(fakeApps().first(), pinned = true, onDismiss = {}, onOpenHere = {}, onOpenTop = {}, onTogglePin = {}, onInfo = {})
        }
        settle()
        shot("check-app-menu")
    }

    @Test
    fun gameMenuShelf() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.SHELF)
        content {
            com.nerfherder.walkthor.ui.GameMenuPage(
                title = "The Legend of Ember Hollow: Echoes of the Lantern Keep", systemName = "Sony PlayStation Portable", systemColor = androidx.compose.ui.graphics.Color(0xFF8F7BE0),
                cover = null, hero = null,
                items = listOf(
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Start it in…", "RetroArch (PPSSPP core), the usual for these games") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Info, "Add a guide") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Icon", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF7A4BD0))) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Hero picture", "Your own", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFB0562A))) }, onX = {}) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Logo", "None yet") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Disc", "Made from the icon", thumb = { com.nerfherder.walkthor.ui.GameDisc(null, "Ember Hollow", androidx.compose.ui.unit.Dp(36f), 0f) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Close, "Hide this game") {},
                ),
                onClose = {},
            )
        }
        settle()
        shot("check-menu-shelf")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun gameMenuGrid() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.GRID)
        content {
            com.nerfherder.walkthor.ui.GameMenuPage(
                title = "The Legend of Ember Hollow: Echoes of the Lantern Keep", systemName = "Sony PlayStation Portable", systemColor = androidx.compose.ui.graphics.Color(0xFF8F7BE0),
                cover = null, hero = null,
                items = listOf(
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Start it in…", "RetroArch (PPSSPP core), the usual for these games") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Info, "Add a guide") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Icon", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF7A4BD0))) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Hero picture", "Your own", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFB0562A))) }, onX = {}) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Logo", "None yet") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Disc", "Made from the icon", thumb = { com.nerfherder.walkthor.ui.GameDisc(null, "Ember Hollow", androidx.compose.ui.unit.Dp(36f), 0f) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Close, "Hide this game") {},
                ),
                onClose = {},
            )
        }
        settle()
        shot("check-menu-grid")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun gameMenuWheel() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.WHEEL)
        content {
            com.nerfherder.walkthor.ui.GameMenuPage(
                title = "The Legend of Ember Hollow: Echoes of the Lantern Keep", systemName = "Sony PlayStation Portable", systemColor = androidx.compose.ui.graphics.Color(0xFF8F7BE0),
                cover = null, hero = null,
                items = listOf(
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, "Start it in…", "RetroArch (PPSSPP core), the usual for these games") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Info, "Add a guide") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Icon", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF7A4BD0))) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Hero picture", "Your own", thumb = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFB0562A))) }, onX = {}) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Logo", "None yet") {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Edit, "Disc", "Made from the icon", thumb = { com.nerfherder.walkthor.ui.GameDisc(null, "Ember Hollow", androidx.compose.ui.unit.Dp(36f), 0f) }) {},
                    com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.Close, "Hide this game") {},
                ),
                onClose = {},
            )
        }
        settle()
        shot("check-menu-wheel")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun appsHome() {
        content {
            com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
        }
        settle()
        shot("48-apps-home")
    }

    @Test
    fun appsLayoutShelf() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.SHELF)
        content {
            com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
        }
        settle()
        shot("check-apps-shelf")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun appsLayoutGrid() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.GRID)
        content {
            com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
        }
        settle()
        shot("check-apps-grid")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun appsLayoutList() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.LIST)
        content {
            com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
        }
        settle()
        shot("check-apps-list")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun appsLayoutWheel() {
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.WHEEL)
        content {
            com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
        }
        settle()
        shot("check-apps-wheel")
        com.nerfherder.walkthor.ui.GamesLayout.set(androidx.test.core.app.ApplicationProvider.getApplicationContext(), com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun folderTop() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val roms = frontendRoms()
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(c, false)
        val games = roms.take(7)
        val f = com.nerfherder.walkthor.data.GameFolder("ft", "Rainy days", 0xFFE8A33AL, games.map { it.id })
        val covers = games.indices.map { i -> fakeArt("fold$i", 220, 220, turn = i * 47f).also { preload(it) } }
        val hour = 60 * 60 * 1000L
        c.getSharedPreferences("game_plays", android.content.Context.MODE_PRIVATE).edit().also { e ->
            for ((i, h) in listOf(0 to 12, 1 to 31, 3 to 19, 4 to 8, 5 to 16)) { e.putLong("time:${games[i].id}", h * hour); e.putLong("last:${games[i].id}", System.currentTimeMillis() - (i + 1) * 30 * hour) }
        }.commit()
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = com.nerfherder.walkthor.data.GameFolders.asRom(f), system = "Folder · 7 games", hero = null, cover = null,
                    description = null, lastPlayed = "yesterday", playTime = "50 h", guide = null, favorite = false,
                    folder = f, folderGames = games,
                    folderCovers = covers,
                ),
            )
        }
        settle(); settle(); settle()
        shot("check-folder-top")
    }

    /** Landing on a folder from a game: its name first, over the wall. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun folderTopComesOn() {
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, true)
        val games = frontendRoms().take(3)
        val f = com.nerfherder.walkthor.data.GameFolder("fu", "Rainy days", 0xFFE8A33AL, games.map { it.id })
        val covers = games.indices.map { i -> fakeArt("fold$i", 220, 220, turn = i * 47f).also { preload(it) } }
        val one = artSpot(); listOfNotNull(one.hero, one.cover).forEach { preload(it) }
        val folder = one.copy(rom = com.nerfherder.walkthor.data.GameFolders.asRom(f), system = "Folder · 3 games", hero = null, cover = null, description = null, folder = f, folderGames = games, folderCovers = covers)
        val now = androidx.compose.runtime.mutableStateOf(one)
        content { com.nerfherder.walkthor.ui.TopSpotlight(now.value) }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        now.value = folder
        for ((i, ms) in listOf(500, 420, 900).withIndex()) { step(ms); shot("check-enter-folder-${i + 1}") }
        compose.mainClock.autoAdvance = true
    }

    /** Ten sessions of [id] over the last three weeks, the last one yesterday (for the recent sessions). */
    private fun seedSessions(id: String) {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val day = 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        val mins = listOf(30, 62, 18, 80, 45, 96, 40, 22, 70, 48)
        val list = mins.mapIndexed { i, m -> "${now - (21 - i * 2) * day - (if (i == mins.lastIndex) 0 else 0)}:${m * 60_000L}" }
            .toMutableList().also { it[it.lastIndex] = "${now - day - 2 * 60 * 60 * 1000L}:${48 * 60_000L}" }
        c.getSharedPreferences("game_plays", android.content.Context.MODE_PRIVATE).edit().putString("sessions:$id", list.joinToString(",")).commit()
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun frontendTop() {
        val rom = frontendRoms()[0]
        seedSessions(rom.id)
        // A still screenshot: the top screen's movement would never let the test go idle.
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = rom, system = "Nintendo GameCube", hero = null, cover = null,
                    description = "A lantern-keeper wakes beneath a burning forest and has one night to find the way out.",
                    lastPlayed = "yesterday", playTime = "12 h 40 m", guide = "Lanterns of Emberfall - Complete Walkthrough", favorite = false,
                    info = com.nerfherder.walkthor.data.GameInfo.Info(null, "2003", "Lantern Works", "Adventure", "1"),
                    position = 7, total = 15,
                ),
            )
        }
        settle()
        shot("41-frontend-top")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun checkTopNoDescription() {
        val rom = frontendRoms()[0]
        seedSessions(rom.id)
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        com.nerfherder.walkthor.ui.Frontend.dropping.value = null
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = rom, system = "PlayStation 2", hero = null, cover = null,
                    description = null,
                    lastPlayed = "yesterday", playTime = "12 h 40 m", guide = null, favorite = false,
                    details = listOf("System" to "PlayStation 2", "Opens in" to "NetherSX2", "File" to "Ember Hollow.iso · 3.2 GB", "Added" to "14 October"),
                ),
            )
        }
        settle()
        shot("check-top-no-description")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun checkTopSwitchCard() {
        val rom = frontendRoms()[2]
        seedSessions(rom.id)
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        com.nerfherder.walkthor.ui.Frontend.dropping.value = null
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = rom, system = "Nintendo Switch", hero = null, cover = null,
                    description = null,
                    lastPlayed = "yesterday", playTime = "12 h 40 m", guide = null, favorite = false,
                    details = listOf("System" to "PlayStation 2", "Opens in" to "NetherSX2", "File" to "Ember Hollow.iso · 3.2 GB", "Added" to "14 October"),
                ),
            )
        }
        settle()
        shot("check-top-switch-card")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun checktop_cart() {
        val rom = frontendRoms()[1]
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        com.nerfherder.walkthor.ui.Frontend.dropping.value = null
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = rom, system = "Game Boy Advance", hero = null, cover = null,
                    description = "A lantern-keeper wakes beneath a burning forest and has one night to find the way out.",
                    lastPlayed = "yesterday", playTime = "12 h 40 m", guide = null, favorite = false,
                ),
            )
        }
        settle()
        shot("check-top-cart")
        com.nerfherder.walkthor.ui.Frontend.dropping.value = null
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun checktop_drop_slide() {
        val rom = frontendRoms()[0]
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        com.nerfherder.walkthor.ui.Frontend.dropping.value = 0.2f
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = rom, system = "Game Boy Advance", hero = null, cover = null,
                    description = "A lantern-keeper wakes beneath a burning forest and has one night to find the way out.",
                    lastPlayed = "yesterday", playTime = "12 h 40 m", guide = null, favorite = false,
                ),
            )
        }
        settle()
        shot("check-top-drop-slide")
        com.nerfherder.walkthor.ui.Frontend.dropping.value = null
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun checktop_drop_fall() {
        val rom = frontendRoms()[1]
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        com.nerfherder.walkthor.ui.Frontend.dropping.value = 0.42f
        content {
            com.nerfherder.walkthor.ui.TopSpotlight(
                com.nerfherder.walkthor.ui.Spotlight(
                    rom = rom, system = "Game Boy Advance", hero = null, cover = null,
                    description = "A lantern-keeper wakes beneath a burning forest and has one night to find the way out.",
                    lastPlayed = "yesterday", playTime = "12 h 40 m", guide = null, favorite = false,
                ),
            )
        }
        settle()
        shot("check-top-drop-fall")
        com.nerfherder.walkthor.ui.Frontend.dropping.value = null
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun settingsTopLong() {
        content {
            com.nerfherder.walkthor.ui.SettingsExplainer(
                "Sound",
                com.nerfherder.walkthor.ui.SettingInfo(
                    "Sound", "Notifications", "Notifications on the bottom screen while you play",
                    "Android’s pop-ups drop down on the bottom screen instead of over your game. Needs Force SELinux off. Switch it off before uninstalling WalkThor. " +
                        "Messages, downloads, controller batteries and reminders all come here, one at a time, and go away by themselves after a few seconds, or with a tap. " +
                        "Anything you’d rather not see can be silenced in Android’s own notification settings for that app, and the test in Diagnostics shows one straight away so you can see how it looks.",
                    "On, with notification access given, and the last one shown 3 minutes ago from Discord on the bottom screen.",
                ),
                emptyList(),
            )
        }
        settle()
        shot("check-settings-top-long")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun settingsTopOverview() {
        content {
            com.nerfherder.walkthor.ui.SettingsExplainer(
                "Sound", null,
                listOf(
                    "Boost", "Tone", "Sounds", "Background music", "Volume", "Your own music",
                    "Notifications on the bottom screen while you play", "Protect games from memory closes",
                    "Open games on", "Bottom screen during games", "Performance overlay corner", "Movement on the top screen",
                    "Art folder", "Download artwork",
                ),
            )
        }
        settle()
        shot("check-settings-top-overview")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun settingsTop() {
        content {
            com.nerfherder.walkthor.ui.SettingsExplainer(
                "Guides",
                com.nerfherder.walkthor.ui.SettingInfo(
                    "Guides", "Games screen", "Art folder",
                    "Covers and pictures you already have: Cocoon’s data folder, ES-DE’s folder, or any folder with one folder per system",
                    "2,140 pictures found. Covers for 288 of 312 games.",
                ),
                emptyList(),
            )
        }
        settle()
        shot("42-settings-top")
    }

    private fun sampleUpdates() {
        val U = com.nerfherder.walkthor.data.Updates
        val now = System.currentTimeMillis()
        U.entries.value = listOf(
            com.nerfherder.walkthor.data.Updates.Entry("app.eden", "Eden", "0.0.4", "https://github.com/eden", latest = "0.0.5", state = com.nerfherder.walkthor.data.Updates.State.UPDATE, published = now - 2 * 86_400_000L, apkSize = 48_000_000L,
                notes = "Faster shader building, fixes for flickering in several games, and better controller hot-plugging."),
            com.nerfherder.walkthor.data.Updates.Entry(U.DOLPHIN_PKG, "Dolphin", "2509", U.DOLPHIN_PAGE, latest = "2512", state = com.nerfherder.walkthor.data.Updates.State.UPDATE, published = now - 5 * 86_400_000L, apkSize = 31_000_000L,
                notes = "Improved texture loading and a new option for widescreen hacks."),
            com.nerfherder.walkthor.data.Updates.Entry("xyz.armsx2", "ARMSX2", "1.0.6", "https://github.com/armsx2", latest = "1.0.6", state = com.nerfherder.walkthor.data.Updates.State.UP_TO_DATE, published = now - 12 * 86_400_000L),
            com.nerfherder.walkthor.data.Updates.Entry("com.pokedaisy.app", "PokeDaisy", "1.6.3", U.POKEDAISY_PAGE, latest = "1.6.3", state = com.nerfherder.walkthor.data.Updates.State.UP_TO_DATE, published = now - 9 * 86_400_000L),
            com.nerfherder.walkthor.data.Updates.Entry("app.gamenative", "GameNative", "0.9.2", "https://github.com/utkarshdalal/GameNative", latest = "0.9.2", state = com.nerfherder.walkthor.data.Updates.State.UP_TO_DATE, published = now - 20 * 86_400_000L),
            com.nerfherder.walkthor.data.Updates.Entry(app.packageName, "WalkThor", "2.0.0", U.WALKTHOR_PAGE, latest = "2.0.0", state = com.nerfherder.walkthor.data.Updates.State.UP_TO_DATE, published = now - 3_600_000L),
        )
        U.checkedAt.value = now - 4 * 60_000L
        U.offline.value = false
    }

    @Test
    fun updatesTab() {
        app.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE).edit().putLong("checkedAt", System.currentTimeMillis()).apply()
        content {
            com.nerfherder.walkthor.ui.SettingsRail(com.nerfherder.walkthor.ui.MainTab.Updates, {}, {}) {
                com.nerfherder.walkthor.ui.UpdatesScreen(header = false)
            }
        }
        settle()
        Thread.sleep(600)
        sampleUpdates()
        settle()
        shot("44-updates-tab")
    }

    @Test
    fun updatesDetails() {
        app.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE).edit().putLong("checkedAt", System.currentTimeMillis()).apply()
        content {
            com.nerfherder.walkthor.ui.SettingsRail(com.nerfherder.walkthor.ui.MainTab.Updates, {}, {}) {
                com.nerfherder.walkthor.ui.UpdatesScreen(header = false)
            }
        }
        settle()
        Thread.sleep(600)
        sampleUpdates()
        settle()
        // Only installed emulators show: give one of those an update.
        com.nerfherder.walkthor.data.Updates.entries.value = com.nerfherder.walkthor.data.Updates.entries.value.map {
            if (it.name == "GameNative") it.copy(latest = "0.9.3", state = com.nerfherder.walkthor.data.Updates.State.UPDATE, notes = "Faster shader building and better controller hot-plugging.") else it
        }
        settle()
        shot("check-updates-cards")
        compose.onAllNodesWithText("GameNative", substring = true).onFirst().performClick()
        settle()
        shot("check-updates-details")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun updatesTop() {
        content { com.nerfherder.walkthor.ui.UpdatesExplainer() }
        settle()
        sampleUpdates()
        settle()
        shot("45-updates-top")
    }

    private fun settingsTab(section: com.nerfherder.walkthor.ui.SettingsSection, name: String) {
        com.nerfherder.walkthor.SwipeLauncher.prefs(app).edit().putBoolean("aynButton", true).apply()
        content {
            com.nerfherder.walkthor.ui.TrailMap(top = false)
            com.nerfherder.walkthor.ui.SettingsRail(com.nerfherder.walkthor.ui.MainTab.Settings(section), {}, {}) {
                LibraryScreen(
                    startInSettings = section, settingsOnly = true, settingsInTabs = true,
                    books = shelf, alwaysBottom = true, swipeToOpen = true, swipeNeedsPermission = false, actions = actions(),
                )
            }
        }
        settle()
        shot(name)
    }

    @Test
    fun connectivityTab() {
        com.nerfherder.walkthor.Wifi.state.value = com.nerfherder.walkthor.Wifi.State(
            true, true, com.nerfherder.walkthor.Wifi.Net("Juniper Street", 3, true, com.nerfherder.walkthor.Wifi.Lock.WPA2, true),
            listOf(
                com.nerfherder.walkthor.Wifi.Net("Juniper Street Guest", 2, true, com.nerfherder.walkthor.Wifi.Lock.WPA2, true),
                com.nerfherder.walkthor.Wifi.Net("Corner Cafe", 1, false, com.nerfherder.walkthor.Wifi.Lock.OPEN),
                com.nerfherder.walkthor.Wifi.Net("Upstairs", 0, false, com.nerfherder.walkthor.Wifi.Lock.WPA2),
            ),
        )
        settingsTab(com.nerfherder.walkthor.ui.SettingsSection.CONNECTIVITY, "46-connectivity-tab")
        com.nerfherder.walkthor.Wifi.state.value = null
    }

    @Test
    fun connectivityNoHelper() {
        com.nerfherder.walkthor.Wifi.state.value = com.nerfherder.walkthor.Wifi.State(false)
        settingsTab(com.nerfherder.walkthor.ui.SettingsSection.CONNECTIVITY, "check-connectivity-no-helper")
        com.nerfherder.walkthor.Wifi.state.value = null
    }

    /** A made-up picture for a game: hills at dusk. */
    private fun fakeArt(name: String, w: Int, h: Int, turn: Float = 0f): android.net.Uri {
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF3A1420.toInt(), 0xFF8A2C22.toInt(), 0xFFF08A4A.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = 0xFFFFD08A.toInt(); cv.drawCircle(w * 0.3f, h * 0.42f, h * 0.12f, p)
        listOf(0xFFA8452A to 0.55f, 0xFF6A2A22 to 0.68f, 0xFF2A0F1C to 0.82f).forEachIndexed { i, (c, y) ->
            p.color = c.toInt()
            val path = android.graphics.Path(); path.moveTo(0f, h.toFloat())
            for (x in 0..w step 8) path.lineTo(x.toFloat(), h * y - h * 0.06f * kotlin.math.sin(x * 6f / w + i * 2f) - (if (x % 32 == 0) h * 0.05f else 0f))
            path.lineTo(w.toFloat(), h.toFloat()); path.close(); cv.drawPath(path, p)
        }
        // ([turn]: the same picture in other colours, that far round the wheel.)
        if (turn != 0f) for (y in 0 until h) for (x in 0 until w) {
            val hsv = FloatArray(3); android.graphics.Color.colorToHSV(b.getPixel(x, y), hsv); hsv[0] = (hsv[0] + turn) % 360f
            b.setPixel(x, y, android.graphics.Color.HSVToColor(hsv))
        }
        val f = java.io.File(app.cacheDir, "$name.png")
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return android.net.Uri.fromFile(f)
    }

    /** Loads [u] ahead of time: from memory it shows at once (its fade-in never moves on in a test). */
    private fun preload(u: android.net.Uri) {
        val loader = coil.Coil.imageLoader(app)
        val d = loader.enqueue(coil.request.ImageRequest.Builder(app).data(u).size(coil.size.Size.ORIGINAL).build())
        repeat(60) { if (!d.job.isCompleted) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(30) } }
    }

    /** A made-up logo, white on nothing (or black: [dark]). */
    private fun fakeLogo(name: String, dark: Boolean = false): android.net.Uri {
        val b = android.graphics.Bitmap.createBitmap(800, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        p.textSize = 170f; p.color = if (dark) 0xFF101010.toInt() else 0xFFFFC36A.toInt()
        android.graphics.Canvas(b).apply { drawText("EMBER", 10f, 140f, p); drawText("HOLLOW", 10f, 285f, p) }
        val f = java.io.File(app.cacheDir, "$name.png")
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return android.net.Uri.fromFile(f)
    }

    private fun topShot(name: String, spot: com.nerfherder.walkthor.ui.Spotlight, launching: Float? = null, seeded: Boolean = true) {
        if (seeded) seedSessions(spot.rom.id)
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, false)
        listOfNotNull(spot.hero, spot.cover, spot.logo).forEach { preload(it) }
        com.nerfherder.walkthor.ui.Frontend.launching.value = launching
        content { com.nerfherder.walkthor.ui.TopSpotlight(spot) }
        settle(); settle()
        shot(name)
        com.nerfherder.walkthor.ui.Frontend.launching.value = null
    }

    /** Steps the clock by [ms] while something's moving, letting pictures load. */
    private fun step(ms: Int) {
        repeat(ms / 20) {
            compose.mainClock.advanceTimeBy(20)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(8)
        }
    }

    /** Your games (then your apps) in every layout, with each finish and all of them together. */
    private fun finishes(name: String, apps: Boolean = false, body: @Composable () -> Unit) {
        val f = com.nerfherder.walkthor.ui.Finish
        val ui = com.nerfherder.walkthor.ui.GamesLayout
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        f.set(app, f.light, true); f.set(app, f.polished, false); f.set(app, f.oneColor, false)
        content { body() }
        settle(); settle()
        for (l in com.nerfherder.walkthor.ui.GamesLayout.entries) {
            ui.set(app, l)
            for ((k, on) in listOf("light" to listOf(1, 0, 0), "polished" to listOf(0, 1, 0), "one" to listOf(0, 0, 1), "all" to listOf(1, 1, 1))) {
                if (apps && k != "light" && k != "all") continue
                f.set(app, f.light, on[0] == 1); f.set(app, f.polished, on[1] == 1); f.set(app, f.oneColor, on[2] == 1)
                settle()
                shot("check-finish-$name${l.name.lowercase()}-$k")
            }
        }
        ui.set(app, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        f.set(app, f.light, true); f.set(app, f.polished, false); f.set(app, f.oneColor, false)
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
    }

    @Test
    fun finishGames() {
        val art = com.nerfherder.walkthor.data.GameArt.get(app)
        val roms = frontendRoms()
        val hero = fakeArt("hero", 960, 540); preload(hero)
        roms.forEachIndexed { i, rom ->
            val u = fakeArt("cover$i", 220, 220, turn = i * 47f)
            runBlocking { art.setCustom(rom, com.nerfherder.walkthor.data.GameArt.Kind.COVER, u) }
            art.picture(rom, com.nerfherder.walkthor.data.GameArt.Kind.COVER)?.let { preload(it) }
        }
        finishes("") {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.BackdropPicture(hero); com.nerfherder.walkthor.ui.BottomTexture()
                com.nerfherder.walkthor.ui.FrontendScreen(roms = roms, books = shelf, coverFile = { null }, onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {})
            }
        }
        roms.forEach { art.clearCustom(it) }
    }

    @Test
    fun finishApps() = finishes("apps-", apps = true) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
            com.nerfherder.walkthor.ui.BottomTexture()
            com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
        }
    }

    /** The top screen with each finish: a disc, and a cartridge. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun finishTop() {
        val f = com.nerfherder.walkthor.ui.Finish
        val disc = artSpot().copy(logo = fakeLogo("logo"))
        val cart = disc.copy(rom = frontendRoms().first { it.system == "gba" }, system = "Game Boy Advance")
        listOf(disc, cart).forEach { seedSessions(it.rom.id) }
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, false)
        listOfNotNull(disc.hero, disc.cover, disc.logo).forEach { preload(it) }
        val now = androidx.compose.runtime.mutableStateOf(disc)
        com.nerfherder.walkthor.ui.Frontend.spotlight.value = disc
        content { com.nerfherder.walkthor.ui.TopSpotlight(now.value) }
        for ((n, spot) in listOf("disc" to disc, "cart" to cart)) {
            now.value = spot
            for ((k, on) in listOf("light" to listOf(1, 0, 0), "polished" to listOf(0, 1, 0), "all" to listOf(1, 1, 1))) {
                f.set(app, f.light, on[0] == 1); f.set(app, f.polished, on[1] == 1); f.set(app, f.oneColor, on[2] == 1)
                settle(); settle()
                shot("check-finish-top-$n-$k")
            }
        }
        f.set(app, f.light, true); f.set(app, f.polished, false); f.set(app, f.oneColor, false)
        com.nerfherder.walkthor.ui.Frontend.spotlight.value = null
    }

    /** A game's page in glass, over your games. */
    @Test
    fun glassGamePage() = fromGame {
        val spot = artSpot()
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        fun item(l: String, d: String? = null) = com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, l, d) {}
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().behindGlass()) { com.nerfherder.walkthor.ui.BackdropPicture(spot.hero); com.nerfherder.walkthor.ui.BottomTexture() }
                com.nerfherder.walkthor.ui.FrontendScreen(roms = frontendRoms(), books = shelf, coverFile = { null }, onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {})
                com.nerfherder.walkthor.ui.GameMenuPage(
                    title = "The Legend of Ember Hollow: Echoes of the Lantern Keep", systemName = "Nintendo GameCube", systemColor = com.nerfherder.walkthor.ui.SystemColors.color("gc"),
                    cover = spot.cover, hero = spot.hero, facts = listOf("2003", "Adventure", "1 player", "Lantern Works"),
                    items = listOf(
                        item("Play", "top screen"), item("Play on the bottom screen"), item("Guide", "Lanterns of Emberfall - Complete Walkthrough"), item("Favorite", "no"),
                        item("Folder", "Rainy days"), item("Take out of “Rainy days”"), item("Start it in", "Dolphin, the usual for these games"), item("Pictures and logo"), item("Hide this game"),
                    ),
                    onClose = {},
                )
            }
        }
        settle(); settle()
        shot("check-glass-game-page")
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
    }

    private val playingHints = mapOf(
        com.nerfherder.walkthor.ui.GameTab.DRAWER to "Levels, lights, fan",
        com.nerfherder.walkthor.ui.GameTab.GUIDE to "Lanterns of Emberfall - Complete Walkthrough",
        com.nerfherder.walkthor.ui.GameTab.MIRROR to "Part of the game",
        com.nerfherder.walkthor.ui.GameTab.STATS to "59 FPS",
        com.nerfherder.walkthor.ui.GameTab.SHOTS to "Pictures, clips",
        com.nerfherder.walkthor.ui.GameTab.CAPTIONS to "Ready",
        com.nerfherder.walkthor.ui.GameTab.FACE to "What each one is",
    )

    /** The bottom screen's Home while a game plays. */
    private fun playingHome(name: String, title: String, logo: android.net.Uri?, art: Boolean = true) {
        val hero = fakeArt("hero", 960, 540); preload(hero); logo?.let { preload(it) }
        content {
            com.nerfherder.walkthor.ui.PlayingLook(null, previewArt = hero.takeIf { art }, previewLogo = logo) {
                com.nerfherder.walkthor.ui.GameCardsHome(
                    title = title, sub = "GameCube", emulator = "Dolphin", rom = null, hints = playingHints, onOpen = {}, onClose = {},
                    startedAt = System.currentTimeMillis() - 48 * 60_000L, played = "12 h 40 m",
                )
            }
        }
        settle(); settle()
        shot(name)
    }

    @Test
    fun playingHomeLogo() = playingHome("check-playing-home", "Ember Hollow", fakeLogo("logo"))

    @Test
    fun playingHomeName() = playingHome("check-playing-home-name", "The Legend of the Ember Hollow: Lanterns of the Deep", null, art = false)

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun playingHomeDense() = playingHome("check-playing-home-dense", "The Legend of the Ember Hollow: Lanterns of the Deep", null)

    /** Going from one game to the next, and one app to the next: partway through, and landed. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun topComesOn() {
        val a = artSpot().copy(rom = frontendRoms()[1]); val b = artSpot().copy(logo = fakeLogo("logo"))
        seedSessions(b.rom.id)
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, true)
        listOfNotNull(b.hero, b.cover, b.logo).forEach { preload(it) }
        val spot = androidx.compose.runtime.mutableStateOf(a)
        content { com.nerfherder.walkthor.ui.TopSpotlight(spot.value) }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        spot.value = b
        for ((i, ms) in listOf(120, 520, 120, 60, 160, 1200).withIndex()) { step(ms); shot("check-enter-${i + 1}") }
        compose.mainClock.autoAdvance = true
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun topAppComesOn() {
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, true)
        val apps = fakeApps()
        val now = androidx.compose.runtime.mutableStateOf(apps[1])
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        content { com.nerfherder.walkthor.ui.AppsExplainer(now.value, 24) }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        now.value = apps[0]
        for ((i, ms) in listOf(120, 580, 60, 60, 60, 900).withIndex()) { step(ms); shot("check-enter-app-${i + 1}") }
        compose.mainClock.autoAdvance = true
    }

    /** An app opened: its icon falls off the top screen, and nothing of it stays behind. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun topAppFalls() {
        val one = fakeApps().first()
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        content { com.nerfherder.walkthor.ui.AppsExplainer(one, 24) }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        com.nerfherder.walkthor.ui.AppDrop.set(one.packageName, com.nerfherder.walkthor.ui.AppDrop.Stage.FALL)
        for ((i, ms) in listOf(300, 200, 500).withIndex()) { step(ms); shot("check-app-falls-${i + 1}") }
        compose.mainClock.autoAdvance = true
        com.nerfherder.walkthor.ui.AppDrop.now.value = null
    }

    /** Choosing an app's screen: your apps stay behind it, dimmed, in every layout. */
    @Test
    @Config(qualifiers = "w540dp-h470dp-land-xhdpi")
    fun appChoiceOverApps() {
        val ui = com.nerfherder.walkthor.ui.GamesLayout
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.BackdropPicture(com.nerfherder.walkthor.ui.AppWall.picture.value)
                com.nerfherder.walkthor.ui.BottomTexture()
                com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
            }
        }
        fun press(key: Int) = compose.runOnUiThread { for (act in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) com.nerfherder.walkthor.ui.Frontend.keyHandler!!(android.view.KeyEvent(act, key)) }
        for (l in com.nerfherder.walkthor.ui.GamesLayout.entries) {
            ui.set(app, l)
            settle()
            shot("check-app-backdrop-${l.name.lowercase()}")
            press(android.view.KeyEvent.KEYCODE_BUTTON_A)
            settle()
            shot("check-app-choice-over-${l.name.lowercase()}")
            press(android.view.KeyEvent.KEYCODE_BUTTON_B)
            settle()
            compose.onAllNodesWithText("B puts it back").assertCountEquals(0)
        }
        ui.set(app, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
        com.nerfherder.walkthor.ui.AppWall.release()
    }

    /** The same picture as a game's (wide) art and as the wall: just as bright all the way down. */
    @Test
    @Config(qualifiers = "w540dp-h470dp-land-xhdpi")
    fun wallAsFaintAsArt() {
        val white = android.graphics.Bitmap.createBitmap(1440, 600, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE) }
        val f = java.io.File(app.cacheDir, "white.png").also { o -> o.outputStream().use { white.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        val art = android.net.Uri.fromFile(f); preload(art)
        val shown = androidx.compose.runtime.mutableStateOf<Any?>(art)
        content { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) { com.nerfherder.walkthor.ui.BackdropPicture(shown.value) } }
        settle(); settle()
        shot("check-backdrop-game")
        shown.value = white.asImageBitmap()
        settle(); settle()
        shot("check-backdrop-apps")
    }

    // The top screen at the size it really is on the Thor (the others are roomier than that).
    @Test @Config(qualifiers = "w835dp-h470dp-land-xhdpi") fun thorTopGame() = topShot("check-thortop-game", artSpot())
    @Test @Config(qualifiers = "w835dp-h470dp-land-xhdpi") fun thorTopLogo() = topShot("check-thortop-logo", artSpot().copy(logo = fakeLogo("logo")))
    @Test @Config(qualifiers = "w835dp-h470dp-land-xhdpi") fun thorTopFacts() = topShot("check-thortop-facts", artSpot().copy(
        logo = fakeLogo("logo"), description = null, guide = "Lanterns of Emberfall",
        details = listOf("System" to "Nintendo GameCube", "Opens in" to "Dolphin", "File" to "Ember Hollow.iso · 1.4 GB", "Added" to "2 October"),
    ))
    @Test @Config(qualifiers = "w835dp-h470dp-land-xhdpi") fun thorTopLong() = topShot("check-thortop-long", artSpot().let { a -> a.copy(
        rom = a.rom.copy(title = "The Legend of Copper Tide: Echoes of the Deep"), description = null,
        details = listOf("System" to "Nintendo GameCube", "Opens in" to "Dolphin", "File" to "Copper Tide.iso · 1.4 GB", "Added" to "2 October"),
    ) })
    @Test @Config(qualifiers = "w835dp-h470dp-land-xhdpi")
    fun thorTopApps() {
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, true)
        val apps = fakeApps(); val now = androidx.compose.runtime.mutableStateOf(apps[1])
        com.nerfherder.walkthor.ui.AppWall.make(apps)
        content { com.nerfherder.walkthor.ui.AppsExplainer(now.value, 24) }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        now.value = apps[0]
        step(340); shot("check-thortop-apps-browsing")
        step(1600); shot("check-thortop-apps")
        compose.mainClock.autoAdvance = true
        com.nerfherder.walkthor.ui.AppWall.release(); com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, false)
    }
    @Test @Config(qualifiers = "w835dp-h470dp-land-xhdpi")
    fun thorTopAtRest() {
        val art = fakeArt("hero", 960, 540); preload(art)
        val time = androidx.compose.runtime.mutableStateOf("3:47 PM")
        content { com.nerfherder.walkthor.ui.AtRestClock(art, showing = time.value) }
        settle(); settle(); shot("check-thortop-rest-3")
        time.value = "10:08 PM"
        settle(); shot("check-thortop-rest-4")
    }

    /** Every part your avatar can have, in rows: hair, outfits, extras, then faces. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun avatarFigures() {
        val base = com.nerfherder.walkthor.data.Avatar(extra = 0)
        fun rows(vararg rows: List<Pair<com.nerfherder.walkthor.data.Avatar, com.nerfherder.walkthor.ui.AvatarPose>>, tall: Int): @Composable () -> Unit = {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                for (r in rows) androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.padding(top = 12.dp)) {
                    r.forEach { (a, p) -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.width((960 / r.size).dp), contentAlignment = androidx.compose.ui.Alignment.Center) { com.nerfherder.walkthor.ui.AvatarBody(a, tall.dp, pose = p, panel = false) } }
                }
            }
        }
        val P = com.nerfherder.walkthor.ui.AvatarPose(turn = -0.3f)
        val page = androidx.compose.runtime.mutableStateOf<@Composable () -> Unit>({})
        content { page.value() }
        page.value = rows(
            (0..7).map { base.copy(hair = it, hairColor = listOf(1, 2, 3, 0, 5, 1, 8, 1)[it], skin = listOf(2, 1, 0, 6, 4, 7, 2, 3)[it], eyeColor = it % 6, shape = it % 4, shirt = listOf(0, 6, 2, 5, 3, 4, 8, 7)[it], freckles = it == 1) to P },
            (0..6).map { base.copy(outfit = it, shirt = listOf(0, 6, 5, 9, 4, 6, 0)[it], hair = listOf(0, 4, 1, 5, 2, 6, 3)[it], hairColor = listOf(2, 1, 3, 0, 4, 1, 0)[it], skin = listOf(3, 5, 1, 7, 0, 2, 4)[it]) to P.copy(wave = if (it % 2 == 1) 1f else 0f, smile = if (it % 2 == 1) 1f else 0f) },
            tall = 250)
        settle(); shot("check-figure-hair-outfits")
        page.value = rows(
            (1..10).map { base.copy(extra = it, extraColor = listOf(2, 3, 0, 5, 1, 0, 1, 2, 3, 0)[it - 1], hair = listOf(1, 0, 1, 2, 4, 1, 0, 6, 2, 1)[it - 1], shirt = it % 10) to P },
            (11..20).map { base.copy(extra = it, extraColor = listOf(0, 6, 7, 1, 2, 3, 6, 0, 0, 1)[it - 11], hair = listOf(1, 2, 2, 2, 4, 3, 1, 0, 6, 1)[it - 11], hairColor = listOf(1, 3, 2, 5, 1, 7, 4, 1, 9, 2)[it - 11], shirt = (it + 3) % 10) to P },
            tall = 250)
        settle(); shot("check-figure-extras")
        page.value = rows(
            (0..6).map { base.copy(buddy = it, effect = it, shirt = it, hair = it, hairColor = it % 5, extra = if (it == 4) 3 else 0) to P },
            listOf(P, P.copy(shrug = 1f), P.copy(wave = 1f, swing = 1f, smile = 1f), P.copy(wave = 1f, swing = -1f, smile = 1f), P.copy(tilt = 1f), P.copy(sleep = 0.55f), P.copy(sleep = 1f), P.copy(energy = 0.1f)).map { base.copy(extra = 3, outfit = 2) to it },
            tall = 250)
        settle(); shot("check-figure-buddies-poses")
        page.value = {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                for (r in listOf(
                    (0..3).map { base.copy(eyes = it, eyeColor = listOf(1, 2, 0, 5)[it]) } + (0..3).map { base.copy(brows = it, nose = it, skin = it + 3) },
                    (0..4).map { base.copy(mouth = it, hair = it) } + (0..2).map { base.copy(shape = it + 1, skin = it * 2) },
                    (1..4).map { base.copy(beard = it, hairColor = listOf(1, 2, 5, 0)[it - 1], hair = it - 1) } + listOf(4, 6, 16, 8).map { base.copy(extra = it, extraColor = it % 7) },
                    (1..6).map { base.copy(backdrop = it, buddy = it, extra = 3) } + listOf(base.copy(effect = 6), base.copy(freckles = true, skin = 0, hair = 2, hairColor = 5, extra = 13, extraColor = 7)),
                )) androidx.compose.foundation.layout.Row { r.forEach { com.nerfherder.walkthor.ui.AvatarFace(it, 112.dp, androidx.compose.ui.Modifier.padding(4.dp), ring = true) } }
            }
        }
        settle(); shot("check-figure-faces")
    }

    /** Everything your avatar does standing up, side by side, in a few outfits. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun avatarActs() {
        val P = { t: Float, w: Float, sw: Float, sh: Float, sl: Float, l: Float, sm: Float, e: Float -> com.nerfherder.walkthor.ui.AvatarPose(turn = t, wave = w, swing = sw, shrug = sh, sleep = sl, tilt = l, smile = sm, energy = e) }
        val poses = listOf(P(-0.3f, 0f, 0f, 0f, 0f, 0f, 0f, 1f), P(-0.3f, 0f, 0f, 0f, 0f, 0f, 1f, 1f), P(-0.3f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), P(-0.3f, 1f, 1f, 0f, 0f, 0f, 1f, 1f),
            P(-0.3f, 1f, -1f, 0f, 0f, 0f, 1f, 1f), P(-0.3f, 0f, 0f, 0f, 0f, 1f, 0f, 1f), P(-0.3f, 0f, 0f, 0f, 0.62f, 0f, 0f, 1f), P(-0.15f, 0f, 0f, 0f, 1f, 0f, 0f, 1f))
        val A = { o: Int, h: Int, x: Int -> com.nerfherder.walkthor.data.Avatar(outfit = o, hair = h, extra = x) }
        content {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF101014))) {
                for (who in listOf(com.nerfherder.walkthor.data.Avatar(), A(3, 2, 0).copy(buddy = 3), A(6, 4, 6).copy(eyes = 2)))
                    androidx.compose.foundation.layout.Row { poses.forEach { com.nerfherder.walkthor.ui.AvatarBody(who, 176.dp, androidx.compose.ui.Modifier.padding(horizontal = 14.dp), pose = it, panel = false) } }
            }
        }
        settle()
        shot("check-avatar-acts")
    }

    /** Landing on a game you've never played: a shrug, once you've stopped. On a favorite: a smile. Left alone: asleep on its feet. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun avatarStands() {
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, true)
        val spot = artSpot(); preload(spot.hero!!); preload(spot.cover!!)
        seedSessions(spot.rom.id)
        val now = androidx.compose.runtime.mutableStateOf(spot)
        compose.mainClock.autoAdvance = false
        content { com.nerfherder.walkthor.ui.TopSpotlight(now.value) }
        step(1500); shot("check-avatar-stands-1")
        now.value = spot.copy(rom = spot.rom.copy(file = "never.iso", title = "Copper Tide"), playTime = null, lastPlayed = null)
        step(960); shot("check-avatar-stands-2")
        now.value = spot.copy(favorite = true)
        step(1060); shot("check-avatar-stands-3")
        com.nerfherder.walkthor.ui.Lights.cameBack()
        step(840); shot("check-avatar-stands-4")
        compose.mainClock.autoAdvance = true
        com.nerfherder.walkthor.ui.Lights.backAt.value = 0L
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, false)
    }

    /** The days a game was played: from the sessions kept before, then every day of the last sixty. */
    @Test
    fun playDays() {
        val g = com.nerfherder.walkthor.data.GamePlays
        val id = "days-test"
        seedSessions(id)
        val before = g.lately(app, listOf(id))
        org.junit.Assert.assertEquals(60, before.size)
        org.junit.Assert.assertEquals(10, before.count { it > 0L })
        val today = Math.floorDiv(System.currentTimeMillis() + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()), 86_400_000L)
        app.getSharedPreferences("game_plays", android.content.Context.MODE_PRIVATE).edit().putString("days:$id", "${today - 59}:60000,${today - 60}:60000,$today:7200000").commit()
        val after = g.lately(app, listOf(id, "nothing"))
        org.junit.Assert.assertEquals(2, after.count { it > 0L })
        org.junit.Assert.assertEquals(60_000L, after.first()); org.junit.Assert.assertEquals(7_200_000L, after.last())
    }

    /** Swiping an app up or down on the bottom screen: it follows, then goes, over the wall lit up. */
    @Test
    @Config(qualifiers = "w540dp-h470dp-land-xhdpi")
    fun appSwiped() {
        val one = fakeApps().first()
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        val picked = mutableListOf<Boolean>()
        val round = androidx.compose.runtime.mutableStateOf(0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.BackdropPicture(com.nerfherder.walkthor.ui.AppWall.picture.value)
                com.nerfherder.walkthor.ui.BottomTexture()
                com.nerfherder.walkthor.ui.AppsLightUp()
                com.nerfherder.walkthor.ui.AppsScreen(askWhere = true, preview = fakeApps(), onSwitch = {}, onSettings = {})
                androidx.compose.runtime.key(round.value) {
                    com.nerfherder.walkthor.ui.ScreenChoice(one, androidx.compose.runtime.remember { com.nerfherder.walkthor.ui.ScreenChoiceState() }, pick = { top, _ -> picked += top }, cancel = {}, dropIn = true)
                }
            }
        }
        for ((name, way) in listOf("up" to -1f, "down" to 1f)) {
            settle()
            compose.mainClock.autoAdvance = false
            // A little way, and let go: back to the middle.
            compose.onRoot().performTouchInput { down(center); repeat(6) { moveBy(androidx.compose.ui.geometry.Offset(0f, way * 14f), 40) }; repeat(4) { moveBy(androidx.compose.ui.geometry.Offset.Zero, 60) }; up() }
            step(900)
            org.junit.Assert.assertEquals(0, picked.size)
            compose.onRoot().performTouchInput { down(center); repeat(6) { moveBy(androidx.compose.ui.geometry.Offset(0f, way * 45f), 16) } }
            step(40)
            shot("check-app-swipe-$name-1")
            compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, way * 45f), 16); up() }
            step(120); shot("check-app-swipe-$name-2")
            step(460); shot("check-app-swipe-$name-3")
            step(1200)
            org.junit.Assert.assertEquals(listOf(way < 0), picked.toList())
            picked.clear()
            com.nerfherder.walkthor.ui.AppDrop.going.value = null
            round.value++
            compose.mainClock.autoAdvance = true
        }
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
        com.nerfherder.walkthor.ui.AppWall.release()
    }

    /** The top screen's half: the wall lit up, the icon landing in the middle, and back to normal after. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun appArrivesOnTop() {
        val one = fakeApps().first()
        val drop = com.nerfherder.walkthor.ui.AppDrop
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        content { com.nerfherder.walkthor.ui.AppsExplainer(one, 24) }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        drop.set(one.packageName, com.nerfherder.walkthor.ui.AppDrop.Stage.FALL)
        step(1000)
        drop.going.value = com.nerfherder.walkthor.ui.AppDrop.Go(one.packageName, up = true)
        for ((i, ms) in listOf(400, 600).withIndex()) { step(ms); shot("check-app-arrives-${i + 1}") }
        drop.set(one.packageName, com.nerfherder.walkthor.ui.AppDrop.Stage.BACK)
        drop.going.value = null
        step(1000); shot("check-app-arrives-3")
        compose.mainClock.autoAdvance = true
        drop.now.value = null
        com.nerfherder.walkthor.ui.AppWall.release()
    }

    /** The wall's made again when an app's added, and the new one's where you see it. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun wallTakesNewApps() {
        val wall = com.nerfherder.walkthor.ui.AppWall
        val apps = fakeApps()
        wall.make(apps)
        val before = wall.picture.value
        wall.make(apps)
        org.junit.Assert.assertSame(before, wall.picture.value)
        val bmp = android.graphics.Bitmap.createBitmap(112, 112, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFFFFE600.toInt()) }.asImageBitmap()
        wall.make(apps + com.nerfherder.walkthor.ui.InstalledApp("sample.new", "New", bmp, bmp, added = 5L, updated = 5L))
        org.junit.Assert.assertNotSame(before, wall.picture.value)
        for (n in listOf(3, 14, 60, 90)) for (icon in listOf(true, false)) {
            val order = com.nerfherder.walkthor.ui.wallOrder(n, icon)
            org.junit.Assert.assertTrue(0 in order)
            for (i in order.indices) if (i % 10 != 9) org.junit.Assert.assertNotEquals(order[i], order[i + 1])
        }
        content { com.nerfherder.walkthor.ui.AppsExplainer(apps.first(), 25) }
        settle(); settle()
        shot("check-app-wall-added")
        wall.release()
    }

    /** Every layout and size at the Thor's own bottom screen's height (a little less than the other shots'). */
    @Test
    @Config(qualifiers = "w540dp-h470dp-land-xhdpi")
    fun layoutsOnTheThor() {
        val ui = com.nerfherder.walkthor.ui.GamesLayout
        val sizes = com.nerfherder.walkthor.ui.LayoutSize.entries
        val art = com.nerfherder.walkthor.data.GameArt.get(app)
        val roms = frontendRoms()
        roms.forEachIndexed { i, rom ->
            val u = fakeArt("cover$i", 220, 220, turn = i * 47f)
            runBlocking { art.setCustom(rom, com.nerfherder.walkthor.data.GameArt.Kind.COVER, u) }
            art.picture(rom, com.nerfherder.walkthor.data.GameArt.Kind.COVER)?.let { preload(it) }
        }
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.BottomTexture()
                com.nerfherder.walkthor.ui.FrontendScreen(roms = roms, books = shelf, coverFile = { null }, onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {})
            }
        }
        settle(); settle()
        for (l in com.nerfherder.walkthor.ui.GamesLayout.entries) {
            ui.set(app, l)
            val each = if (l == com.nerfherder.walkthor.ui.GamesLayout.GRID || l == com.nerfherder.walkthor.ui.GamesLayout.BUBBLES) sizes else listOf(com.nerfherder.walkthor.ui.LayoutSize.MEDIUM)
            for (z in each) {
                ui.setGridSize(app, z); ui.setBubbleSize(app, z)
                settle(); settle()
                shot("check-thor-${l.name.lowercase()}-${z.name.lowercase()}")
                if (l == com.nerfherder.walkthor.ui.GamesLayout.GRID) org.junit.Assert.assertEquals(
                    when (z) { com.nerfherder.walkthor.ui.LayoutSize.SMALL -> 4; com.nerfherder.walkthor.ui.LayoutSize.MEDIUM -> 3; else -> 2 }, ui.gridRows(),
                )
            }
        }
        ui.set(app, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
        ui.setGridSize(app, com.nerfherder.walkthor.ui.LayoutSize.MEDIUM); ui.setBubbleSize(app, com.nerfherder.walkthor.ui.LayoutSize.MEDIUM)
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
        roms.forEach { art.clearCustom(it) }
    }

    /** The Shelf turning from one case to the next. */
    @Test
    fun shelfTurns() {
        val ui = com.nerfherder.walkthor.ui.GamesLayout
        ui.set(app, com.nerfherder.walkthor.ui.GamesLayout.SHELF)
        val on = androidx.compose.runtime.mutableStateOf(6)
        val tints = listOf(0xFFB3322F, 0xFF2F5FB3, 0xFF1F9E5A, 0xFFC98A1B, 0xFF7A3FB0)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.GameLayout(
                    layout = com.nerfherder.walkthor.ui.GamesLayout.SHELF, count = 20, selected = on.value,
                    facts = com.nerfherder.walkthor.ui.GameFacts(title = { "Game number $it" }, system = { "" }, played = { null }),
                    onSelect = {}, onActivate = {}, onLongPress = {}, ring = androidx.compose.ui.graphics.Color.White, launching = null, liftDown = false, launchPiece = null,
                ) { i -> com.nerfherder.walkthor.ui.PlainCase(androidx.compose.ui.graphics.Color(tints[i % tints.size])) }
            }
        }
        settle()
        compose.mainClock.autoAdvance = false
        on.value = 7
        for ((i, ms) in listOf(80, 80, 700).withIndex()) { step(ms); shot("check-shelf-turns-${i + 1}") }
        compose.mainClock.autoAdvance = true
        ui.set(app, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    /** A game chosen: its disc waiting for up or down, over the texture. */
    @Test
    fun gameChoice() {
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        com.nerfherder.walkthor.ui.GamesWhere.set(app, com.nerfherder.walkthor.ui.GamesWhere.ASK)
        val hero = fakeArt("hero", 960, 540); preload(hero)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.BackdropPicture(hero); com.nerfherder.walkthor.ui.BottomTexture()
                com.nerfherder.walkthor.ui.FrontendScreen(roms = frontendRoms(), books = shelf, coverFile = { null }, onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {})
            }
        }
        settle(); settle()
        compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().performTouchInput { click(center) }
        settle(); settle(); settle()
        shot("check-game-choice")
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
    }

    /** Games turning over into apps, and back. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun topTurnsOver() {
        val b = artSpot().copy(logo = fakeLogo("logo"))
        seedSessions(b.rom.id)
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, true)
        listOfNotNull(b.hero, b.cover, b.logo).forEach { preload(it) }
        val mode = androidx.compose.runtime.mutableStateOf("games")
        com.nerfherder.walkthor.ui.AppWall.make(fakeApps())
        val one = fakeApps().first()
        content {
            com.nerfherder.walkthor.ui.TopPages(mode.value) { m ->
                if (m == "apps") com.nerfherder.walkthor.ui.AppsExplainer(one, 24) else com.nerfherder.walkthor.ui.TopSpotlight(b)
            }
        }
        settle(); settle()
        compose.mainClock.autoAdvance = false
        mode.value = "apps"
        for ((i, ms) in listOf(240, 200, 160, 1000).withIndex()) { step(ms); shot("check-turn-${i + 1}") }
        mode.value = "games"
        for ((i, ms) in listOf(300, 300, 1000).withIndex()) { step(ms); shot("check-turn-back-${i + 1}") }
        compose.mainClock.autoAdvance = true
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietTopLogo() = topShot("check-quiet-logo", artSpot().copy(logo = fakeLogo("logo")))

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietTopDarkLogo() = topShot("check-quiet-logo-dark", artSpot().copy(logo = fakeLogo("logo-dark", dark = true), hero = fakeArt("wide", 1920, 620)))

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietNoDescriptionLogo() = topShot("check-quiet-details-logo", artSpot().copy(
        logo = fakeLogo("logo"), description = null, guide = "Lanterns of Emberfall",
        details = listOf("System" to "Nintendo GameCube", "Opens in" to "Dolphin", "File" to "Ember Hollow.iso · 1.4 GB", "Added" to "2 October"),
    ))

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietNoDescriptionNew() = topShot("check-quiet-details-new", artSpot().let { a -> a.copy(
        rom = a.rom.copy(file = "never.iso", title = "The Legend of Copper Tide: Echoes"), description = null, lastPlayed = null, playTime = null,
        details = listOf("System" to "Nintendo GameCube", "Opens in" to "Dolphin", "File" to "Copper Tide.iso · 1.4 GB", "Added" to "2 October"),
    ) }, seeded = false)

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun launchLightsUp() = topShot("check-lights-up", artSpot(), launching = 0.7f)

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun atRestTop() {
        val art = fakeArt("hero", 960, 540); preload(art)
        content { com.nerfherder.walkthor.ui.AtRestClock(art) }
        settle(); settle()
        shot("check-at-rest-top")
    }

    @Test
    fun quietGamePage() {
        val spot = artSpot(); preload(spot.hero!!); preload(spot.cover!!)
        fun item(l: String, d: String? = null) = com.nerfherder.walkthor.ui.GameMenuItem(androidx.compose.material.icons.Icons.Filled.PlayArrow, l, d) {}
        content {
            com.nerfherder.walkthor.ui.GameMenuPage(
                title = "Ember Hollow", systemName = "Nintendo GameCube", systemColor = com.nerfherder.walkthor.ui.SystemColors.color("gc"),
                cover = spot.cover, hero = spot.hero, facts = listOf("2003", "Adventure", "1 player", "Lantern Works"),
                items = listOf(
                    item("Play", "top screen"), item("Play on the bottom screen"), item("Guide", "Lanterns of Emberfall - Complete Walkthrough"), item("Favorite", "no"),
                    item("Folder", "none"), item("Start it in", "Dolphin, the usual for these games"), item("Pictures and logo"), item("Hide this game"),
                ),
                onClose = {},
            )
        }
        settle(); settle()
        shot("check-quiet-game-page")
    }

    private fun fromGame(block: () -> Unit) {
        val spot = artSpot(); preload(spot.hero!!); preload(spot.cover!!)
        com.nerfherder.walkthor.ui.Frontend.spotlight.value = spot
        block()
        com.nerfherder.walkthor.ui.Frontend.spotlight.value = null
    }

    @Test
    fun quietSettings() = fromGame { settingsTab(com.nerfherder.walkthor.ui.SettingsSection.GUIDES, "check-quiet-settings"); }

    private fun quietSettingTop(name: String, title: String, text: String, value: String?) = fromGame {
        content {
            com.nerfherder.walkthor.ui.SettingsExplainer("Library", com.nerfherder.walkthor.ui.SettingInfo("Library", "Games screen", title, text, value), emptyList())
        }
        settle(); settle()
        shot(name)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietSettingsClock() = quietSettingTop("check-quiet-settings-clock", "Clock when left alone", "After a minute without a press or a touch on your games or apps, the top screen shows a large clock over the game’s art and the bottom one goes almost black. Any button or a touch brings everything back", "On")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietSettingsLayout() = quietSettingTop("check-quiet-settings-layout", "Layout", "A cloud of round bubbles, the one you’re on big in the middle", "Bubbles")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietSettingsPlain() = quietSettingTop("check-quiet-settings-plain", "Download missing pictures and descriptions", "Icons, boxes, heroes and logos for games that have none: from your art site accounts first, then the free libretro collection (and Steam for PC games). With ScreenScraper, each game’s description, year, developer, genre and players too, for the top screen. Kept on this device.", null)

    @Test
    fun atRestBottomGrid() {
        com.nerfherder.walkthor.ui.GamesLayout.set(app, com.nerfherder.walkthor.ui.GamesLayout.GRID)
        val spot = artSpot(); preload(spot.cover!!)
        content { com.nerfherder.walkthor.ui.AtRestLower(spot) }
        settle(); settle()
        shot("check-at-rest-bottom-grid")
        com.nerfherder.walkthor.ui.GamesLayout.set(app, com.nerfherder.walkthor.ui.GamesLayout.BUBBLES)
    }

    @Test
    fun atRestBottom() {
        val spot = artSpot(); preload(spot.cover!!)
        content { com.nerfherder.walkthor.ui.AtRestLower(spot) }
        settle(); settle()
        shot("check-at-rest-bottom")
    }

    private fun artSpot() = com.nerfherder.walkthor.ui.Spotlight(
        rom = frontendRoms()[0], system = "Nintendo GameCube", hero = fakeArt("hero", 960, 540), cover = fakeArt("cover", 400, 400),
        description = "A lantern-keeper wakes beneath a burning forest and has one night to find the way out.",
        lastPlayed = "yesterday", playTime = "12 h 40 m", guide = null, favorite = false, position = 7, total = 15,
    )

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun quietTopWithArt() {
        seedSessions(frontendRoms()[0].id)
        com.nerfherder.walkthor.ui.Frontend.setTopMotion(app, false)
        val spot = artSpot(); preload(spot.hero!!); preload(spot.cover!!)
        content { com.nerfherder.walkthor.ui.TopSpotlight(spot) }
        settle(); settle()
        shot("check-quiet-top")
    }

    @Test
    fun quietBottomWithArt() {
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = true
        val hero = fakeArt("hero", 960, 540)
        content {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                com.nerfherder.walkthor.ui.BackdropPicture(hero); com.nerfherder.walkthor.ui.BottomTexture()
                com.nerfherder.walkthor.ui.FrontendScreen(
                    roms = frontendRoms(), books = shelf, coverFile = { null },
                    onOpenGuide = {}, onAddGuideFor = {}, onOpenLibrary = {},
                )
            }
        }
        settle(); settle()
        shot("check-quiet-bottom")
        com.nerfherder.walkthor.ui.CloudSwap.inWorld.value = false
    }

    @Test
    fun shortcutsTab() = settingsTab(com.nerfherder.walkthor.ui.SettingsSection.SHORTCUTS, "47-shortcuts-tab")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun libraryTop() {
        val rom = frontendRoms()[0]
        content {
            com.nerfherder.walkthor.ui.LibrarySpotlight(
                com.nerfherder.walkthor.ui.LibrarySpot(rom, shelf.first().copy(lastPage = 41, pageCount = 98), null),
            )
        }
        settle()
        shot("43-library-top")
    }

    private fun sampleRoms() {
        File(app.filesDir, "roms.tsv").writeText(
            listOf(
                "gc\tLanterns of Emberfall (USA).rvz\tLanterns of Emberfall",
                "gc\tStarfall Tactics (USA).iso\tStarfall Tactics",
                "gc\tEcho Valley (USA).iso\tEcho Valley",
                "wii\tMoss & Marrow (Europe).wbfs\tMoss & Marrow",
                "wii\tKingdom of Glass (USA).wbfs\tKingdom of Glass",
                "gba\tPaper Knights (USA).gba\tPaper Knights",
            ).joinToString("\n")
        )
        runBlocking { com.nerfherder.walkthor.data.RomLibrary.get(app).load() }
    }

    @Test
    fun settingsScreen() {
        // As if the AYN button's press opens the drawer, so its double press and hold can be set too.
        com.nerfherder.walkthor.SwipeLauncher.prefs(app).edit().putBoolean("aynButton", true).putBoolean("bottomOffHold", true).apply()
        content { Library() }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        shot("19a-settings-general")
        compose.onNodeWithText("Shortcuts").performClick()
        compose.waitForIdle()
        shot("19b-settings-shortcuts")
        compose.onNodeWithText("Back button: double press").performClick()
        compose.waitForIdle()
        shot("19c-settings-shortcut-pick")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Screen").performClick()
        compose.waitForIdle()
        shot("19e-settings-screen")
        compose.onAllNodesWithText("Guides").onLast().performClick()
        compose.waitForIdle()
        shot("19f-settings-guides")
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun settingsScreenDense() {
        content { Library() }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Shortcuts").performClick()
        compose.waitForIdle()
        shot("19d-settings-shortcuts-dense")
    }

    @Test
    fun emulatorSetting() {
        content {
            LibraryScreen(
                books = shelf, alwaysBottom = true, swipeToOpen = true, swipeNeedsPermission = false, actions = actions(),
            )
        }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Emulators").performClick()
        compose.waitForIdle()
        shot("16c-emulator-setting")
        compose.onNodeWithText("Open when an emulator starts").performClick()
        compose.waitForIdle()
        shot("16d-emulator-disclosure")
    }


    private fun statsPreview(): com.nerfherder.walkthor.ui.StatsPreview {
        val rnd = java.util.Random(4)
        val fps = MutableList(60) { 60 - (if (rnd.nextFloat() < 0.08f) 4 + rnd.nextInt(10) else 0) - rnd.nextInt(2) }
        listOf(47, 44, 49, 55, 58).forEachIndexed { i, v -> fps[38 + i] = v }
        return com.nerfherder.walkthor.ui.StatsPreview(
            fps = fps,
            snapshot = com.nerfherder.walkthor.ui.StatsSnapshot(
                watts = 9.8f, charging = false, minutesLeft = 160, heatWord = "Normal", heatFraction = 0.35f,
                batteryTempC = 34f, memFree = 3_100_000_000L, memTotal = 12_000_000_000L, cpuGhz = 2.84f,
                cpuTempC = 62f, gpuTempC = 58f, fanPct = 40,
            ),
            fullChargeHours = 3.1f,
        )
    }

    @Test
    fun statsTabAppsPulledUp() {
        val game = LaunchedGame("Lanterns of Emberfall", "lanterns.nsp", "Eden", System.currentTimeMillis() - 47 * 60_000L)
        content(hero = fakeHero()) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                com.nerfherder.walkthor.ui.StatsScreen(
                    game = game, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.STATS) },
                    preview = statsPreview(),
                )
                com.nerfherder.walkthor.ui.ShelfPullUp(onOpenApp = {}, onAllApps = {}, startOpen = true, preview = fakeApps().take(6))
            }
        }
        settle()
        shot("13b-stats-apps-pulled-up")
    }

    @Test
    fun statsTab() {
        // As if Mirror is this game's opening tab (the small dot).
        com.nerfherder.walkthor.ui.GameTabs.state.value = com.nerfherder.walkthor.ui.TabsState(
            selected = com.nerfherder.walkthor.ui.GameTab.STATS, pinned = com.nerfherder.walkthor.ui.GameTab.MIRROR, onPin = {}, onSelect = {},
        )
        val game = LaunchedGame("Lanterns of Emberfall", "lanterns.nsp", "Eden", System.currentTimeMillis() - 47 * 60_000L)
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.StatsScreen(
                game = game, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.STATS) },
                preview = statsPreview(),
            )
        }
        settle()
        shot("13-stats")
        com.nerfherder.walkthor.ui.GameTabs.state.value = null
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun statsTabDense() {
        val game = LaunchedGame("Lanterns of Emberfall", "lanterns.nsp", "Eden", System.currentTimeMillis() - 47 * 60_000L)
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.StatsScreen(
                game = game, onStartCapture = {}, topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.STATS) },
                preview = statsPreview(),
            )
        }
        settle()
        shot("check-stats-dense")
    }

    private fun allTab(
        name: String,
        panels: List<com.nerfherder.walkthor.ui.GameTab> = listOf(
            com.nerfherder.walkthor.ui.GameTab.MIRROR, com.nerfherder.walkthor.ui.GameTab.GUIDE,
            com.nerfherder.walkthor.ui.GameTab.FACE, com.nerfherder.walkthor.ui.GameTab.STATS,
        ),
        choosing: Boolean = false,
    ) {
        com.nerfherder.walkthor.DeviceModes.demo = true
        com.nerfherder.walkthor.ui.AllLayout.setOrder(app, panels)
        com.nerfherder.walkthor.ui.AllLayout.choosing.value = choosing
        val title = "Lanterns of Emberfall"
        com.nerfherder.walkthor.Mirror.setAreas(app, title, listOf(floatArrayOf(800f / 960, 12f / 540, 950f / 960, 172f / 540)))
        com.nerfherder.walkthor.controls.ControllerInput.pressed.value = setOf(android.view.KeyEvent.KEYCODE_BUTTON_A)
        com.nerfherder.walkthor.ui.GameTabs.state.value = com.nerfherder.walkthor.ui.TabsState(
            selected = com.nerfherder.walkthor.ui.GameTab.ALL, onSelect = {},
        )
        val text = javaClass.classLoader!!.getResourceAsStream("sample-guide.txt")!!.bufferedReader().readText()
        val frame = fakeGameFrame()
        val game = LaunchedGame(title, "lanterns.iso", "NetherSX2", System.currentTimeMillis() - 47 * 60_000L)
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.AllScreen(
                game = game, guide = null, frame = frame, onOpen = {}, onStartCapture = {},
                topBar = {
                    com.nerfherder.walkthor.ui.GameTabBar(
                        com.nerfherder.walkthor.ui.GameTab.ALL, onSelect = {}, onBack = {}, onClose = {},
                        trailing = { com.nerfherder.walkthor.ui.MultiMenu(onClose = {}) },
                    )
                },
                preview = com.nerfherder.walkthor.ui.AllPreview(
                    text.substring(text.indexOf("1. CONTROLS") - 82), statsPreview(), fakeApps().take(8),
                ),
            )
        }
        settle()
        shot(name)
        com.nerfherder.walkthor.ui.AllLayout.choosing.value = false
        com.nerfherder.walkthor.ui.GameTabs.state.value = null
        com.nerfherder.walkthor.controls.ControllerInput.pressed.value = emptySet()
    }

    @Test
    fun allTabShot() = allTab("14-all")

    @Test
    fun multiShotsCaptions() = allTab(
        "14d-multi-shots-captions",
        panels = listOf(
            com.nerfherder.walkthor.ui.GameTab.MIRROR, com.nerfherder.walkthor.ui.GameTab.SHOTS,
            com.nerfherder.walkthor.ui.GameTab.GUIDE, com.nerfherder.walkthor.ui.GameTab.CAPTIONS,
        ),
    )

    @Test
    fun multiLevels() {
        com.nerfherder.walkthor.StickLights.demo = true
        allTab(
            "check-multi-levels",
            panels = listOf(
                com.nerfherder.walkthor.ui.GameTab.MIRROR, com.nerfherder.walkthor.ui.GameTab.LEVELS,
                com.nerfherder.walkthor.ui.GameTab.GUIDE, com.nerfherder.walkthor.ui.GameTab.STATS,
            ),
        )
        com.nerfherder.walkthor.StickLights.demo = false
    }

    @Test
    fun multiThree() = allTab(
        "14b-multi-three",
        listOf(com.nerfherder.walkthor.ui.GameTab.MIRROR, com.nerfherder.walkthor.ui.GameTab.STATS, com.nerfherder.walkthor.ui.GameTab.APPS),
    )

    @Test
    fun multiChoose() = allTab("14c-multi-choose", choosing = true)

    /** Made-up apps with plain coloured icons. */
    private fun fakeApps(): List<com.nerfherder.walkthor.ui.InstalledApp> {
        val names = listOf(
            "Browser" to 0xFF2F5FB3, "Video" to 0xFFB3322F, "Chat" to 0xFF5B4FC7, "Music" to 0xFF1F9E5A,
            "Calculator" to 0xFF555555, "Camera" to 0xFF3A3A3A, "Clock" to 0xFF2B6F8F, "Files" to 0xFFC98A1B,
            "Gallery" to 0xFFA0408F, "Maps" to 0xFF2F8F5F, "Notes" to 0xFF8A5A2F, "Podcasts" to 0xFF7A3FB0,
            "Settings" to 0xFF5A5A5A, "Store" to 0xFF2F8F8F,
        )
        return names.map { (n, c) ->
            val size = 112
            val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = c.toInt() }
            canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), 30f, 30f, paint)
            paint.color = android.graphics.Color.WHITE
            canvas.drawCircle(size / 2f, size / 2f, size * 0.18f, paint)
            com.nerfherder.walkthor.ui.InstalledApp("sample.${n.lowercase()}", n, bmp.asImageBitmap())
        }
    }

    @Test
    fun appsTab() {
        val apps = fakeApps()
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = listOf("sample.browser", "sample.video", "sample.chat", "sample.music")
        com.nerfherder.walkthor.ui.GameTabs.state.value = com.nerfherder.walkthor.ui.TabsState(
            selected = com.nerfherder.walkthor.ui.GameTab.APPS, onSelect = {},
        )
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.AppsScreen(topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.APPS) }, preview = apps)
        }
        settle()
        shot("15-apps")
        com.nerfherder.walkthor.ui.GameTabs.state.value = null
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = emptyList()
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun appsTabDense() {
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = listOf("sample.browser", "sample.video")
        content(hero = fakeHero()) {
            com.nerfherder.walkthor.ui.AppsScreen(topBar = { tabBar(com.nerfherder.walkthor.ui.GameTab.APPS) }, preview = fakeApps())
        }
        settle()
        shot("check-apps-dense")
        com.nerfherder.walkthor.ui.AppCatalog.pinned.value = emptyList()
    }

    @Test
    @Config(qualifiers = "w413dp-h360dp-land-xxhdpi")
    fun allTabDense() = allTab("check-all-dense")
}
