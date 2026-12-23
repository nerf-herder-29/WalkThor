package com.nerfherder.walkthor.controls

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Pairing controllers from WalkThor (no trip to Android's Bluetooth settings): looks for
 * controllers in pairing mode (Joy-Cons, Pro Controllers and other gamepads) and pairs the one
 * you pick. A paired Joy-Con connects again by itself when you press one of its buttons.
 */
@SuppressLint("MissingPermission")
object PadBluetooth {
    /** A device paired already: [battery] when it says. */
    data class Paired(val address: String, val name: String, val connected: Boolean, val battery: Int?)
    data class Found(val address: String, val name: String, val bonded: Boolean)

    val searching = MutableStateFlow(false)
    val on = MutableStateFlow(false)
    val paired = MutableStateFlow<List<Paired>>(emptyList())
    val found = MutableStateFlow<List<Found>>(emptyList())
    /** What's happening ("Pairing Joy-Con (L)…", "Joy-Con (L) paired"), or null. */
    val status = MutableStateFlow<String?>(null)

    /** The permissions Android asks for before WalkThor may look for and pair Bluetooth devices. */
    val permissions: Array<String> = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
    // Before Android 12 none are asked for (WalkThor never asks for your location).
    else emptyArray()

    fun allowed(c: Context) = permissions.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(c: Context): BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter

    fun bluetoothOn(c: Context) = runCatching { adapter(c)?.isEnabled == true }.getOrDefault(false)

    /** Whether Bluetooth's on, and what's paired (the connected ones first). */
    fun refresh(c: Context) {
        val a = adapter(c) ?: return
        on.value = bluetoothOn(c)
        if (!on.value || !allowed(c)) { paired.value = emptyList(); return }
        paired.value = runCatching {
            a.bondedDevices.map { d ->
                // (Not in Android's public list of what an app can ask, so it may not answer.)
                val connected = runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)
                val battery = runCatching { BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(d) as Int }.getOrNull()
                Paired(d.address, d.name ?: d.address, connected, battery?.takeIf { connected && it in 0..100 })
            }.sortedWith(compareByDescending<Paired> { it.connected }.thenBy { it.name.lowercase() })
        }.getOrDefault(emptyList())
    }

    /** Switches Bluetooth on or off (through AYN's system helper). False if it couldn't be. */
    suspend fun setOn(c: Context, want: Boolean): Boolean {
        val did = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.nerfherder.walkthor.AynSystem.available() && com.nerfherder.walkthor.AynSystem.shell("svc bluetooth " + if (want) "enable" else "disable") != null
        }
        if (!did) return false
        if (!want) stop(c)
        repeat(12) { if (bluetoothOn(c) == want) return@repeat; kotlinx.coroutines.delay(400) }
        refresh(c)
        return on.value == want
    }

    private var receiver: BroadcastReceiver? = null

    /** Starts looking (about 12 seconds). Hold a Joy-Con's sync button until its lights run first. */
    fun search(c: Context) {
        val app = c.applicationContext
        val a = adapter(app) ?: run { status.value = "This device has no Bluetooth"; return }
        if (!a.isEnabled) { status.value = "Bluetooth is off: switch it on above"; return }
        stop(app)
        found.value = emptyList()
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = device(i) ?: return
                        // (Ones with no name are neighbours' gadgets that aren't offering to pair.)
                        val name = d.name?.takeIf { it.isNotBlank() } ?: return
                        val f = Found(d.address, name, d.bondState == BluetoothDevice.BOND_BONDED)
                        found.value = found.value.filter { it.address != f.address } + f
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> searching.value = false
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        val d = device(i) ?: return
                        val name = d.name ?: d.address
                        when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                            BluetoothDevice.BOND_BONDING -> status.value = "Pairing $name…"
                            BluetoothDevice.BOND_BONDED -> {
                                status.value = "$name paired"
                                refresh(ctx)
                                found.value = found.value.map { if (it.address == d.address) it.copy(bonded = true) else it }
                            }
                            BluetoothDevice.BOND_NONE -> if (status.value?.startsWith("Pairing") == true) status.value = "$name didn’t pair. Put it back in pairing mode and try again"
                        }
                    }
                }
            }
        }
        receiver = r
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        androidx.core.content.ContextCompat.registerReceiver(app, r, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        searching.value = runCatching { a.startDiscovery() }.getOrDefault(false)
        status.value = if (searching.value) null else "Couldn’t start looking"
    }

    fun stop(c: Context) {
        runCatching { adapter(c)?.cancelDiscovery() }
        searching.value = false
    }

    /** Stops listening (leaving the Connectivity tab). */
    fun close(c: Context) {
        stop(c)
        receiver?.let { r -> runCatching { c.applicationContext.unregisterReceiver(r) } }
        receiver = null
    }

    /** Pairs [f]; it connects once paired. */
    fun pair(c: Context, f: Found) {
        val a = adapter(c) ?: return
        runCatching { a.cancelDiscovery() }
        val d = runCatching { a.getRemoteDevice(f.address) }.getOrNull() ?: return
        status.value = "Pairing ${f.name}…"
        if (runCatching { d.createBond() }.getOrDefault(false) != true) status.value = "Couldn’t pair ${f.name}"
    }

    private fun device(i: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
}
