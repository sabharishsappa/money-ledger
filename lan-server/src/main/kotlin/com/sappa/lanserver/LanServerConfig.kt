package com.sappa.lanserver

import java.security.SecureRandom

/**
 * Settings for one [LanServer].
 *
 * @param appName shown by `GET /api/session` so the web page can title itself.
 * @param port TCP port to listen on. 8080 is easy to type; any free port above 1024 works.
 * @param pin the access code a browser must enter before any `/api` route other than the
 *   session routes answers. Show it on the phone screen only.
 * @param sessionIdleMinutes a signed-in browser is signed out after this long without a request.
 * @param maxFailedAttemptsPerClient wrong PINs a single address may try before it must wait.
 * @param maxFailedAttemptsTotal after this many wrong PINs from anywhere, sign-in is refused until
 *   the PIN is changed or the server restarts. Stops slow guessing from many addresses.
 */
data class LanServerConfig(
    val appName: String,
    val port: Int = DEFAULT_PORT,
    val pin: String,
    val sessionIdleMinutes: Long = 12 * 60,
    val maxFailedAttemptsPerClient: Int = 5,
    val maxFailedAttemptsTotal: Int = 50
) {
    init {
        require(port in 1024..65535) { "Port must be between 1024 and 65535" }
        require(pin.length in 4..12 && pin.all { it.isDigit() }) { "PIN must be 4 to 12 digits" }
    }

    companion object {
        const val DEFAULT_PORT = 8080

        private val random = SecureRandom()

        /** A random numeric PIN; 6 digits by default. */
        fun randomPin(digits: Int = 6): String =
            buildString { repeat(digits) { append(random.nextInt(10)) } }
    }
}

/** What the server is doing right now; collect [LanServer.state] to show it in a UI. */
sealed interface LanServerState {
    data object Stopped : LanServerState
    data object Starting : LanServerState

    /** @param urls one `http://address:port` per Wi-Fi / hotspot address of this device. */
    data class Running(val port: Int, val urls: List<String>) : LanServerState

    data class Failed(val message: String) : LanServerState
}
