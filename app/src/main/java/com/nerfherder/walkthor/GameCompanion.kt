package com.nerfherder.walkthor

import kotlinx.coroutines.flow.MutableStateFlow
import java.net.InetAddress
import java.net.ServerSocket

/**
 * Game companions: small mods running inside a game (in Eden) that connect to WalkThor on the
 * same device and tell it what's going on (see companion/ in the repo). WalkThor listens on
 * 127.0.0.1 only (nothing off the device can reach it), port [PORT].
 *
 * Step 1 (hello): the Breath of the Wild companion says hello and sends a heartbeat a second;
 * WalkThor shows that it's connected.
 */
object GameCompanion {
    const val PORT = 47290

    data class Status(
        val listening: Boolean = false,
        val connected: Boolean = false,
        /** What the companion said it is, e.g. "botw 1.6.0 walkthor-companion 1". */
        val hello: String? = null,
        val beats: Long = 0,
        val problem: String? = null,
    )

    val status = MutableStateFlow(Status())

    @Volatile private var started = false

    /** Starts listening (once; safe to call again). */
    fun start() {
        if (started) return
        started = true
        Thread({ listen() }, "WalkThor companion").apply { isDaemon = true; start() }
    }

    private fun listen() {
        while (true) {
            val server = runCatching { ServerSocket(PORT, 2, InetAddress.getByName("127.0.0.1")) }.getOrElse {
                status.value = status.value.copy(listening = false, problem = "Couldn't listen for companions (${it.javaClass.simpleName})")
                Thread.sleep(10_000)
                null
            } ?: continue
            status.value = status.value.copy(listening = true, problem = null)
            server.use { s ->
                while (true) {
                    val client = runCatching { s.accept() }.getOrNull() ?: break
                    runCatching {
                        client.use { c ->
                            c.soTimeout = 6_000
                            val reader = c.getInputStream().bufferedReader()
                            status.value = status.value.copy(connected = true, beats = 0)
                            while (true) {
                                val line = reader.readLine() ?: break
                                when {
                                    line.startsWith("HELLO ") -> {
                                        val hello = line.removePrefix("HELLO ").trim()
                                        status.value = status.value.copy(connected = true, hello = hello)
                                        AynButton.note("companion said hello: $hello")
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            runCatching { ScreenMessage.show("Game companion connected") }
                                        }
                                    }
                                    line.startsWith("PING") -> status.value = status.value.copy(connected = true, beats = status.value.beats + 1)
                                }
                            }
                        }
                    }
                    status.value = status.value.copy(connected = false)
                }
            }
            status.value = status.value.copy(listening = false)
            Thread.sleep(2_000)
        }
    }
}
