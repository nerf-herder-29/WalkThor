package com.nerfherder.walkthor.controls

import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Run as `app_process` by the Thor's system helper (as root), for 15 minutes: a test of whether a
 * Back + Start shortcut could wake the Thor from sleep.
 *
 * It reads the Thor's own controller (without holding it) and writes down every press: when it
 * happened, by the controller's own clock, and when this program saw it. While the Thor sleeps,
 * a press that's seen straight away means the controller can wake it; a press only seen once the
 * Thor was woken some other way means it can't. It also writes a line every 10 seconds, so gaps
 * show when the Thor was fully asleep. When it sees Back + Start together it asks Android to wake
 * up, so if waking works, the screen comes on.
 */
object WakeTestTool {
    private const val EV_KEY = 1
    private const val KEY_BACK = 158
    private const val BTN_START = 0x13b
    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private fun at(ms: Long) = clock.format(Date(ms))
    private fun say(s: String) { println(s); System.out.flush() }

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val node = File("/proc/bus/input/devices").readText().split("\n\n")
                .firstOrNull { "Name=\"Odin Controller\"" in it }
                ?.let { Regex("Handlers=[^\\n]*?(event\\d+)").find(it)?.groupValues?.get(1) }
                ?: run { say("ERR the Thor's controller wasn't found"); return }
            say("OK listening to /dev/input/$node from ${at(System.currentTimeMillis())} for 15 minutes")
            val end = System.currentTimeMillis() + 15 * 60_000L
            Thread {
                while (true) {
                    Thread.sleep(10_000)
                    say("awake ${at(System.currentTimeMillis())}")
                    if (System.currentTimeMillis() > end) { say("done"); System.exit(0) }
                }
            }.apply { isDaemon = true; start() }
            val input = FileInputStream("/dev/input/$node")
            val buf = ByteArray(24 * 64)
            val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
            var back = false; var start = false
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                val seen = System.currentTimeMillis()
                var i = 0
                while (i + 24 <= n) {
                    val sec = bb.getLong(i); val usec = bb.getLong(i + 8)
                    val type = bb.getShort(i + 16).toInt() and 0xFFFF
                    val code = bb.getShort(i + 18).toInt() and 0xFFFF
                    val value = bb.getInt(i + 20)
                    i += 24
                    if (type != EV_KEY || value == 2) continue
                    val pressed = sec * 1000 + usec / 1000
                    val late = seen - pressed
                    say("key $code ${if (value == 1) "down" else "up"}: pressed ${at(pressed)}, seen ${at(seen)}" + if (late > 1000) " (${late / 1000} s late)" else "")
                    if (code == KEY_BACK) back = value == 1
                    if (code == BTN_START) start = value == 1
                    if (back && start) {
                        say("Back + Start: waking")
                        runCatching { ProcessBuilder("input", "keyevent", "224").start().waitFor() }
                        back = false; start = false
                    }
                }
            }
        } catch (t: Throwable) {
            say("ERR ${t.javaClass.simpleName} ${t.message}")
        } finally {
            System.out.flush()
            System.exit(0)
        }
    }
}
