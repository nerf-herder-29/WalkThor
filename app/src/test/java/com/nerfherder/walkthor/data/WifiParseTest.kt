package com.nerfherder.walkthor.data

import com.nerfherder.walkthor.Wifi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading what Android's `wifi` command says. */
class WifiParseTest {
    @Test
    fun status() {
        val s = Wifi.parseStatus(listOf(
            "Wifi is enabled", "Wifi scanning is always available", "==== Primary ClientModeManager instance ====",
            "Wifi is connected to \"Juniper Street\"",
            "WifiInfo: SSID: \"Juniper Street\", BSSID: aa:bb:cc:dd:ee:ff, Supplicant state: COMPLETED, RSSI: -52, Link speed: 866Mbps, Frequency: 5180MHz, Net ID: 0",
        ))!!
        assertTrue(s.on); assertEquals("Juniper Street", s.name); assertEquals(-52, s.rssi); assertEquals(5180, s.mhz)
        val off = Wifi.parseStatus(listOf("Wifi is disabled"))!!
        assertTrue(!off.on); assertNull(off.name)
        assertNull(Wifi.parseStatus(listOf("cmd: Can't find service: wifi")))
        assertNull(Wifi.parseStatus(emptyList()))
    }

    @Test
    fun scan() {
        val nets = Wifi.parseScan(listOf(
            "    BSSID              Frequency      RSSI           Age(sec)     SSID                                 Flags",
            "  aa:bb:cc:dd:ee:01       2437    -71(0:-72/1:-75)    3.120    Juniper Street                    [WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]",
            "  aa:bb:cc:dd:ee:02       5180    -50(0:-52/1:-53)    3.120    Juniper Street                    [WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]",
            "  aa:bb:cc:dd:ee:03       2412    -80    >1000.0    Corner Cafe                       [ESS]",
            "  aa:bb:cc:dd:ee:04       2412    -60    3.1                                      [WPA2-PSK-CCMP][ESS]",
            "  aa:bb:cc:dd:ee:05       5200    -66    3.1    Attic                             [RSN-SAE-CCMP][ESS]",
            "  aa:bb:cc:dd:ee:06       5200    -67    3.1    Office                            [WPA2-EAP/SHA1-CCMP][ESS]",
        ))
        assertEquals(listOf("Juniper Street", "Attic", "Office", "Corner Cafe"), nets.map { it.name })
        assertEquals(listOf(Wifi.Lock.WPA2, Wifi.Lock.WPA3, Wifi.Lock.OTHER, Wifi.Lock.OPEN), nets.map { it.lock })
        assertTrue(nets[0].fast); assertEquals(3, nets[0].level); assertEquals(0, nets[3].level)
    }

    @Test
    fun saved() {
        assertEquals(
            mapOf("Juniper Street" to 0, "Attic" to 3),
            Wifi.parseSaved(listOf("Network Id      SSID                         Security type", "0            Juniper Street                   wpa2-psk", "3            Attic                            wpa3-sae^")),
        )
        assertTrue(Wifi.parseSaved(listOf("No networks")).isEmpty())
    }

    @Test
    fun joining() {
        val net = Wifi.Net("Dan's place", 2, false, Wifi.Lock.WPA2)
        assertEquals("cmd wifi connect-network 'Dan'\\''s place' wpa2 'it'\\''s \$(me)'", Wifi.joinCommand(net, "it's \$(me)"))
        assertEquals("cmd wifi connect-network 'Cafe' open", Wifi.joinCommand(Wifi.Net("Cafe", 1, false, Wifi.Lock.OPEN), null))
    }
}
