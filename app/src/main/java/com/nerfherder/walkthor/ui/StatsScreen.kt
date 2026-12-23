package com.nerfherder.walkthor.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.Mirror
import com.nerfherder.walkthor.data.LaunchedGame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

/** Frames counted from the top screen's capture, one number per second (the last minute of them). */
object FpsMeter {
    val counter = AtomicInteger(0)
    val history = MutableStateFlow<List<Int>>(emptyList())
    @Volatile private var lastPush = 0L
    fun push(n: Int) {
        lastPush = android.os.SystemClock.elapsedRealtime()
        history.value = (history.value + n).takeLast(60)
    }
    fun reset() { counter.set(0); history.value = emptyList() }
    /** Starts a fresh graph unless counting just paused for a moment (switching between All and Stats). */
    fun resetIfStale() {
        counter.set(0)
        if (android.os.SystemClock.elapsedRealtime() - lastPush > 5_000L) history.value = emptyList()
    }
}

/** One reading of the Thor's battery, heat, memory and CPU. Any value can be missing. */
data class StatsSnapshot(
    val watts: Float?,
    val charging: Boolean,
    val minutesLeft: Int?,
    val heatWord: String,
    /** 0 = cool, 1 = about to slow down from heat. */
    val heatFraction: Float?,
    val batteryTempC: Float?,
    val memFree: Long,
    val memTotal: Long,
    val cpuGhz: Float?,
    /** The CPU underclock's highest limit now (GHz) and its level, when it's on. */
    val cpuLimitGhz: Float? = null,
    val cpuLimitLevel: String? = null,
    /** The hottest CPU and GPU sensors, °C, and how hard the fan is running, 0–100 %. */
    val cpuTempC: Float? = null,
    val gpuTempC: Float? = null,
    val fanPct: Int? = null,
)

/** Reads the stats from Android. Nothing here needs special access. */
object StatsReader {
    // The chip's temperature sensors, by name: the CPU clusters ("cpuss-…", else the per-core
    // "cpu-…" ones) and the GPU ("gpuss-…"). Found once; each reads in thousandths of a °C.
    private val cpuZones by lazy { zonesNamed("cpuss-").ifEmpty { zonesNamed("cpu-") } }
    private val gpuZones by lazy { zonesNamed("gpuss-") }

    private fun zonesNamed(prefix: String): List<File> =
        (File("/sys/class/thermal").listFiles() ?: emptyArray())
            .filter { z -> z.name.startsWith("thermal_zone") && runCatching { File(z, "type").readText().trim().startsWith(prefix) }.getOrDefault(false) }

    private fun hottest(zones: List<File>): Float? = zones.mapNotNull { z ->
        runCatching { File(z, "temp").readText().trim().toLong() }.getOrNull()
            ?.let { if (it > 1000) it / 1000f else it.toFloat() }?.takeIf { it in 1f..150f }
    }.maxOrNull()

    /** The Thor's fan: its drive now, from the PWM's duty over its period (both readable by any app). */
    private const val FAN = "/sys/class/gpio5_pwm2"
    /** The CPU and GPU temperatures (°C) and the fan (%), each null where it can't be read. */
    fun heat(): Triple<Float?, Float?, Int?> = Triple(hottest(cpuZones), hottest(gpuZones), fanPercent())

    private fun fanPercent(): Int? {
        val duty = runCatching { File("$FAN/duty").readText().trim().toLong() }.getOrNull() ?: return null
        val period = runCatching { File("$FAN/period").readText().trim().toLong() }.getOrNull()?.takeIf { it > 0 } ?: 50_000L
        return (duty * 100 / period).takeIf { it in 0..100 }?.toInt()
    }

    fun read(context: Context): StatsSnapshot {
        val bm = context.getSystemService(BatteryManager::class.java)
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val volts = (sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.div(10f)

        // Current: most devices report microamps; some report milliamps.
        val raw = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0L
        val amps = when {
            raw == 0L || raw == Long.MIN_VALUE -> null
            abs(raw) > 20_000 -> abs(raw) / 1_000_000f
            else -> abs(raw) / 1_000f
        }
        val watts = if (amps != null && volts > 0f) amps * volts else null
        val counter = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it > 0 && it != Long.MIN_VALUE }
        val remainingWh = if (counter != null && volts > 0f) counter / 1_000_000f * volts else null
        val minutesLeft = if (!charging && remainingWh != null && watts != null && watts > 0.3f) (remainingWh / watts * 60).roundToInt() else null

        val pm = context.getSystemService(PowerManager::class.java)
        val heatStatus = if (Build.VERSION.SDK_INT >= 29) pm?.currentThermalStatus ?: 0 else 0
        val heatWord = when (heatStatus) {
            0 -> "Normal"
            1 -> "Warm"
            2 -> "Hot"
            3 -> "Very hot"
            else -> "Critical"
        }
        val headroom = if (Build.VERSION.SDK_INT >= 30) runCatching { pm?.getThermalHeadroom(0) }.getOrNull() else null
        val heatFraction = headroom?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
            ?: tempC?.let { ((it - 20f) / 30f).coerceIn(0f, 1f) }

        val mem = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }

        val khz = (0 until 16).mapNotNull { i ->
            runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq").readText().trim().toLong() }.getOrNull()
        }.maxOrNull()

        return StatsSnapshot(
            cpuTempC = hottest(cpuZones),
            gpuTempC = hottest(gpuZones),
            fanPct = fanPercent(),
            watts = watts,
            charging = charging,
            minutesLeft = minutesLeft,
            heatWord = heatWord,
            heatFraction = heatFraction,
            batteryTempC = tempC,
            memFree = mem.availMem,
            memTotal = mem.totalMem,
            cpuGhz = khz?.let { it / 1_000_000f },
            cpuLimitGhz = runCatching { com.nerfherder.walkthor.Underclock.limitNow(context) }.getOrNull()?.let { it / 1_000_000f },
            cpuLimitLevel = com.nerfherder.walkthor.Underclock.level(context).takeIf { it != com.nerfherder.walkthor.Underclock.Level.OFF }?.label,
        )
    }

    /** How many hours a full charge lasts at [watts], if the battery reports enough to tell. */
    fun fullChargeHours(context: Context, watts: Float): Float? {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return null
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val volts = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f
        val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val counter = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 && it != Long.MIN_VALUE }
        if (counter == null || volts <= 0f || level <= 0 || watts <= 0.3f) return null
        val fullWh = counter / 1_000_000f * volts / (level.toFloat() / scale)
        return fullWh / watts
    }
}

/**
 * Learns how much power each game uses, from a reading every half minute while it's played with
 * WalkThor open, so the Stats tab can say how long that game usually lasts on a charge.
 */
object PlayStats {
    private fun prefs(context: Context) = context.getSharedPreferences("stats", Context.MODE_PRIVATE)
    private fun key(title: String) = title.trim().lowercase()

    fun record(context: Context, title: String) {
        val s = StatsReader.read(context)
        val w = s.watts ?: return
        if (s.charging || w < 0.5f || w > 60f) return
        val p = prefs(context)
        val n = p.getInt("n/" + key(title), 0)
        val old = p.getFloat("w/" + key(title), w)
        val avg = if (n == 0) w else old * 0.9f + w * 0.1f
        p.edit().putFloat("w/" + key(title), avg).putInt("n/" + key(title), n + 1).apply()
    }

    /** The game's usual power draw, once there are a few minutes of readings. */
    fun usualWatts(context: Context, title: String): Float? {
        val p = prefs(context)
        return if (p.getInt("n/" + key(title), 0) >= 6) p.getFloat("w/" + key(title), 0f).takeIf { it > 0f } else null
    }
}

/** Fixed numbers for store screenshots. */
data class StatsPreview(val fps: List<Int>, val snapshot: StatsSnapshot, val fullChargeHours: Float?)

/**
 * The Stats tab: the top screen's frame rate (counted from the screen capture Mirror uses) with a
 * graph of the last minute, and the Thor's battery draw, heat, memory and CPU speed.
 */
@Composable
fun StatsScreen(
    game: LaunchedGame,
    onStartCapture: () -> Unit,
    topBar: (@Composable () -> Unit)? = null,
    preview: StatsPreview? = null,
) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.screenHeightDp < 480
    val projection by Mirror.projection.collectAsState()
    val error by Mirror.error.collectAsState()
    val liveFps by FpsMeter.history.collectAsState()
    val fps = preview?.fps ?: liveFps
    // Read from the display driver where the device allows it (no screen capture needed).
    val driver = rememberDriverFps(enabled = preview == null)
    val capturing = preview != null || projection != null || driver == true
    val onMainDisplay = remember {
        preview == null &&
            (com.nerfherder.walkthor.AppState.activityDisplayId ?: Display.DEFAULT_DISPLAY) == Display.DEFAULT_DISPLAY &&
            com.nerfherder.walkthor.DisplayHelper.bottomDisplay(context)?.displayId != Display.DEFAULT_DISPLAY &&
            com.nerfherder.walkthor.AppState.activityDisplayId != null
    }

    // Counting needs the screen capture; ask for it as the tab opens (once per game's screens).
    LaunchedEffect(driver) { if (preview == null && driver == false && Mirror.projection.value == null && !onMainDisplay) onStartCapture() }
    // Stays bright while you watch it.
    DisposableEffect(Unit) {
        val holder = Any()
        AutoDim.wake()
        AutoDim.holdBright(holder, true)
        onDispose { AutoDim.holdBright(holder, false) }
    }

    var snap by remember { mutableStateOf(preview?.snapshot) }
    var recentWatts by remember { mutableStateOf(listOf<Float>()) }
    LaunchedEffect(preview) {
        if (preview != null) return@LaunchedEffect
        while (true) {
            val s = StatsReader.read(context)
            s.watts?.let { recentWatts = (recentWatts + it).takeLast(5) }
            snap = s
            delay(2_000)
        }
    }
    val s = snap
    // Power and time left, smoothed over the last ten seconds (the instant reading jumps around).
    val watts = preview?.snapshot?.watts ?: recentWatts.takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val minutesLeft = when {
        preview != null -> preview.snapshot.minutesLeft
        s?.minutesLeft != null && s.watts != null && watts != null -> (s.minutesLeft * s.watts / watts).roundToInt()
        else -> null
    }
    val usualHours = preview?.fullChargeHours
        ?: PlayStats.usualWatts(context, game.title)?.let { StatsReader.fullChargeHours(context, it) }

    Column(Modifier.fillMaxSize().background(backdropOr(Color.Black))) {
        topBar?.invoke()
        Row(
            Modifier.weight(1f).fillMaxWidth()
                .padding(start = 30.dp, end = 30.dp, top = if (compact) 8.dp else 18.dp),
        ) {
            FpsPanel(
                fps = fps,
                capturing = capturing,
                onMainDisplay = onMainDisplay,
                error = error,
                onStart = onStartCapture,
                compact = compact,
                modifier = Modifier.weight(0.53f).fillMaxHeight(),
            )
            Box(Modifier.padding(horizontal = if (compact) 16.dp else 24.dp).width(1.dp).fillMaxHeight().background(StatRule))
            // The rest as a list: a label, its number, a line under it, and a thin bar only where
            // "how full" means something (heat and memory).
            Column(Modifier.weight(0.47f).fillMaxHeight()) {
                StatRow(
                    "Battery",
                    when {
                        s?.charging == true -> "Charging"
                        watts != null -> "%.1f".format(watts)
                        else -> "\u2014"
                    },
                    if (s?.charging != true && watts != null) "W" else "",
                    when {
                        s?.charging == true -> "plugged in"
                        minutesLeft != null -> "${hoursMinutes(minutesLeft)} left"
                        else -> "power use"
                    },
                    meter = null, compact = compact,
                )
                // The CPU's temperature, with the GPU's and the fan under it, where the device
                // shows them; otherwise Android's heat level and the battery's temperature.
                val cpuT = s?.cpuTempC
                StatRow(
                    "Heat",
                    cpuT?.let { "%.0f".format(it) } ?: s?.heatWord ?: "\u2014",
                    if (cpuT != null) "\u00B0C" else "",
                    if (cpuT != null) listOfNotNull(
                        s.gpuTempC?.let { "GPU %.0f\u00B0C".format(it) },
                        s.fanPct?.let { if (it == 0) "fan off" else "fan $it%" },
                    ).joinToString(" \u00B7 ").ifEmpty { s.batteryTempC?.let { "battery %.0f\u00B0C".format(it) } ?: "" }
                    else s?.batteryTempC?.let { "battery %.0f\u00B0C".format(it) } ?: "",
                    meter = s?.heatFraction, meterColor = frontAccent(), compact = compact,
                )
                StatRow(
                    "Memory",
                    s?.let { "%.1f".format(it.memFree / 1e9) } ?: "\u2014",
                    if (s != null) "GB free" else "",
                    s?.let { "of %.0f GB".format(it.memTotal / 1e9) } ?: "",
                    meter = s?.takeIf { it.memTotal > 0 }?.let { 1f - it.memFree.toFloat() / it.memTotal }, compact = compact,
                )
                StatRow(
                    "CPU",
                    s?.cpuGhz?.let { "%.2f".format(it) } ?: "\u2014",
                    if (s?.cpuGhz != null) "GHz" else "",
                    when {
                        s != null && s.cpuGhz == null -> "not shown on this device"
                        // The underclock's on: its limit too, to see it's holding.
                        s?.cpuLimitGhz != null -> "fastest core \u00B7 limit %.2f (%s)".format(s.cpuLimitGhz, s.cpuLimitLevel)
                        else -> "fastest core"
                    },
                    meter = null, compact = compact, last = true,
                )
            }
        }
        // How long this game usually lasts on a charge.
        val lasts = usualHours?.let {
            if (compact) "Lasts ~${hoursMinutes((it * 60).roundToInt())} on a charge"
            else "${displayTitle(game.title)} usually lasts about ${hoursMinutes((it * 60).roundToInt())} on a full charge"
        } ?: if (compact) "Learning battery life" else "Learning how long ${displayTitle(game.title)} lasts on a charge"
        Text(
            lasts,
            color = StatMuted,
            fontSize = if (compact) 11.sp else 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 30.dp, end = 30.dp, top = 8.dp, bottom = if (compact) 10.dp else 22.dp),
        )
    }
}

private val StatMuted = Color(0xFF8A847A)
private val StatRule = Color(0xFF1E1C21)
private val NumberStyle = androidx.compose.ui.text.TextStyle(fontFamily = AppFont.family, fontFeatureSettings = "tnum")

@Composable
private fun FpsPanel(
    fps: List<Int>,
    capturing: Boolean,
    onMainDisplay: Boolean,
    error: String?,
    onStart: () -> Unit,
    compact: Boolean,
    modifier: Modifier,
) {
    Column(modifier) {
        DrawerHeading(if (compact) "Last minute" else "Top screen \u00B7 last minute")
        when {
            onMainDisplay -> PanelNote("WalkThor is on the main screen, so there\u2019s no other screen to measure.")
            !capturing -> {
                PanelNote(
                    error ?: "The FPS meter counts how often the top screen changes, using Android\u2019s screen capture " +
                        "(the same as Mirror). Nothing is recorded or saved."
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onStart,
                    colors = ButtonDefaults.buttonColors(containerColor = BookColors.ButtonFill, contentColor = BookColors.Text),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BookColors.ButtonEdge),
                ) { Text("Start FPS meter", fontWeight = FontWeight.SemiBold) }
            }
            else -> {
                val now = fps.lastOrNull()
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = if (compact) 2.dp else 6.dp)) {
                    Text(
                        rollingNumber(now)?.toString() ?: "\u2014",
                        color = BookColors.Text,
                        fontWeight = FontWeight.SemiBold,
                        style = NumberStyle,
                        fontSize = if (compact) 56.sp else 96.sp,
                        lineHeight = if (compact) 58.sp else 98.sp,
                        maxLines = 1, softWrap = false,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "FPS",
                        color = StatMuted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (compact) 14.sp else 17.sp,
                        modifier = Modifier.padding(bottom = if (compact) 8.dp else 16.dp),
                    )
                }
                Spacer(Modifier.height(if (compact) 8.dp else 22.dp))
                FpsGraph(fps, Modifier.weight(1f).fillMaxWidth())
                Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(bottom = if (compact) 4.dp else 8.dp)) {
                    if (fps.isEmpty()) DrawerHeading("Measuring\u2026")
                    else {
                        DrawerHeading("avg ${fps.average().roundToInt()}", color = BookColors.Text)
                        DrawerHeading("low ${fps.min()}")
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelNote(text: String) {
    Text(text, color = BookColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
}

/** The last minute of frame rates: a thin line, with the average as a dashed line behind it. */
@Composable
internal fun FpsGraph(fps: List<Int>, modifier: Modifier) {
    Canvas(modifier) {
        if (fps.size < 2) return@Canvas
        // From a little under the lowest to just over the highest, so the dips read clearly.
        val hi = maxOf(60, fps.max()).toFloat() + 2f
        val lo = (minOf(fps.min(), 40) - 4).coerceAtLeast(0).toFloat()
        fun y(v: Float) = size.height * (1f - ((v - lo) / (hi - lo)).coerceIn(0f, 1f))
        val ay = y(fps.average().toFloat())
        drawLine(
            StatMuted, Offset(0f, ay), Offset(size.width, ay), 1.dp.toPx(),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())),
        )
        val step = size.width / 59f
        val x0 = size.width - step * (fps.size - 1)
        val line = Path().apply {
            moveTo(x0, y(fps[0].toFloat()))
            for (i in 1 until fps.size) lineTo(x0 + step * i, y(fps[i].toFloat()))
        }
        drawPath(line, BookColors.Text, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

/** One line of the list: label left, number right, what it means under the number, then a rule. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.StatRow(
    title: String,
    value: String,
    unit: String,
    sub: String,
    meter: Float?,
    compact: Boolean,
    meterColor: Color = BookColors.Text,
    last: Boolean = false,
) {
    Column(
        Modifier.weight(1f).fillMaxWidth().then(
            if (last) Modifier else Modifier.drawBehind {
                drawLine(StatRule, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
            },
        ),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DrawerHeading(title)
            Spacer(Modifier.weight(1f))
            Text(
                value, color = BookColors.Text, fontWeight = FontWeight.SemiBold, style = NumberStyle,
                fontSize = if (compact) 18.sp else 26.sp, maxLines = 1, softWrap = false,
            )
            if (unit.isNotEmpty()) Text(
                " $unit", color = StatMuted, fontWeight = FontWeight.SemiBold, fontSize = if (compact) 10.sp else 12.sp,
                maxLines = 1, softWrap = false, modifier = Modifier.padding(top = if (compact) 4.dp else 8.dp),
            )
        }
        if (sub.isNotEmpty()) Text(
            sub, color = StatMuted, fontSize = if (compact) 10.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
        if (meter != null) Box(
            Modifier.padding(top = if (compact) 6.dp else 10.dp).fillMaxWidth().height(2.dp)
                .clip(RoundedCornerShape(1.dp)).background(Color(0xFF26242A)),
        ) {
            Box(Modifier.fillMaxWidth(meter.coerceIn(0.02f, 1f)).fillMaxHeight().background(meterColor))
        }
    }
}

internal fun hoursMinutes(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"

/** [value], counting smoothly to each new reading instead of jumping (null stays null). */
@Composable
internal fun rollingNumber(value: Int?): Int? {
    if (value == null) return null
    val shown by androidx.compose.animation.core.animateIntAsState(
        value, androidx.compose.animation.core.tween(450, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "fps",
    )
    return shown
}
