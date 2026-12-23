package com.nerfherder.walkthor.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nerfherder.walkthor.Wifi
import com.nerfherder.walkthor.controls.PadBluetooth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The Connectivity tab: Wi-Fi, Bluetooth, then your controllers. */
@Composable
fun ColumnScope.ConnectivityPanel() {
    WifiGroup()
    BluetoothGroup()
    ControllersPanel()
}

/** What's on the right of a row that isn't a button ("Connected"). */
@Composable
private fun Stands(text: String, on: Boolean = false) =
    Text(text, color = if (on) frontAccent() else Color.White.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1, softWrap = false)

/** A network's signal: a dot and three arcs, as many lit as it's strong. */
@Composable
private fun Signal(level: Int) = Canvas(Modifier.padding(end = 4.dp).size(19.dp, 15.dp)) {
    val at = Offset(size.width / 2, size.height - 1.8.dp.toPx())
    drawCircle(Color.White, 1.5.dp.toPx(), at)
    for (i in 1..3) {
        val r = 4.1.dp.toPx() * i
        drawArc(
            Color.White.copy(alpha = if (i <= level) 0.95f else 0.2f), 225f, 90f, false,
            Offset(at.x - r, at.y - r), Size(r * 2, r * 2), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun WifiGroup() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Wifi.state.collectAsState()
    val note by Wifi.note.collectAsState()
    var joining by remember { mutableStateOf<Wifi.Net?>(null) }
    // Only looked at while this is open.
    LaunchedEffect(Unit) { Wifi.note.value = null; Wifi.refresh(); delay(3500); while (true) { Wifi.refresh(); delay(8000) } }
    fun androids() { runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) } }
    val s = state
    SettingsGroup("Wi-Fi") {
        if (s?.reachable == false) {
            SettingLink("Wi-Fi", "Opens Android’s Wi-Fi screen: WalkThor couldn’t reach the Thor’s system helper", divider = false) { androids() }
            return@SettingsGroup
        }
        SettingSwitch("Wi-Fi", null, checked = s?.on == true, divider = false) { on -> if (s != null) scope.launch { Wifi.setOn(on) } }
        if (s?.on != true) return@SettingsGroup
        s.current?.let { n ->
            SettingRow(n.name, (if (n.fast) "5 GHz, " else "2.4 GHz, ") + listOf("weak", "fair", "good", "strong")[n.level] + " signal", trailing = { Signal(n.level); Stands("Connected", on = true) })
        }
        s.nearby.forEach { n -> androidx.compose.runtime.key(n.name) {
            SettingRow(
                n.name,
                onClick = {
                    when {
                        // One Android already knows, or a work or school login: its own screen does those.
                        n.saved || n.lock == Wifi.Lock.OTHER -> androids()
                        n.lock == Wifi.Lock.OPEN || n.lock == Wifi.Lock.OWE -> scope.launch { Wifi.join(context.applicationContext, n, null) }
                        else -> joining = n
                    }
                },
                trailing = {
                    Signal(n.level)
                    Stands(when { n.saved -> "Saved"; n.lock == Wifi.Lock.OPEN || n.lock == Wifi.Lock.OWE -> "Open"; else -> "Password" })
                },
            )
        } }
        if (s.current == null && s.nearby.isEmpty()) SettingsNote("Looking for networks…")
        SettingLink("Android’s Wi-Fi settings", "Saved networks, hidden ones and the rest") { androids() }
    }
    note?.let { SettingsNote(it) }
    joining?.let { n ->
        var password by remember(n) { mutableStateOf("") }
        val ready = password.length >= 8
        fun go() { if (!ready) return; joining = null; val p = password; scope.launch { Wifi.join(context.applicationContext, n, p) } }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { joining = null },
            confirmButton = { FocusTextButton(onClick = { go() }) { Text("Join", color = if (ready) Color.White else Color.White.copy(alpha = 0.35f)) } },
            dismissButton = { FocusTextButton(onClick = { joining = null }) { Text("Cancel") } },
            title = { Text("Join ${n.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        password, { password = it }, label = { Text("Password") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Go,
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { go() }),
                    )
                    Text("At least 8 characters. It goes straight to Android; WalkThor doesn’t keep it.", fontSize = 12.sp, color = BookColors.TextMuted)
                }
            },
        )
    }
}

@Composable
private fun BluetoothGroup() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val searching by PadBluetooth.searching.collectAsState()
    val found by PadBluetooth.found.collectAsState()
    val paired by PadBluetooth.paired.collectAsState()
    val on by PadBluetooth.on.collectAsState()
    val status by PadBluetooth.status.collectAsState()
    var allowed by remember { mutableStateOf(PadBluetooth.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        allowed = result.values.all { it }
        if (allowed) { PadBluetooth.refresh(context); PadBluetooth.search(context) }
    }
    LaunchedEffect(allowed) { while (true) { PadBluetooth.refresh(context); delay(3000) } }
    DisposableEffect(Unit) { onDispose { PadBluetooth.close(context) } }
    fun androids() { runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) } }
    SettingsGroup("Bluetooth") {
        SettingSwitch("Bluetooth", null, checked = on, divider = false) { want ->
            scope.launch { if (!PadBluetooth.setOn(context, want)) androids() }
        }
        if (!on) return@SettingsGroup
        paired.forEach { d -> androidx.compose.runtime.key(d.address) {
            // (Connecting and disconnecting are Android's to do; most connect by themselves when switched on.)
            SettingRow(d.name, d.battery?.let { "Battery $it%" }, onClick = { androids() }, trailing = { Stands(if (d.connected) "Connected" else "Not connected", on = d.connected) })
        } }
        SettingRow(
            "Find devices",
            if (!searching) "Headphones, speakers and controllers. Put it in pairing mode first (on a Joy-Con, hold the small sync button on its rail until its lights run)"
            else "Looking… hold a Joy-Con’s small sync button (on its rail) until its lights run",
            buttons = {
                if (searching) PillButton("Stop", quiet = true) { PadBluetooth.stop(context) }
                else PillButton("Look") { if (allowed) PadBluetooth.search(context) else ask.launch(PadBluetooth.permissions) }
            },
        )
        found.filter { f -> !f.bonded }.forEach { f ->
            SettingRow(f.name, "Ready to pair", buttons = { PillButton("Pair") { PadBluetooth.pair(context, f) } })
        }
    }
    status?.let { SettingsNote(it) }
}
