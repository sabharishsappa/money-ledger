package com.example.web

import android.content.Context
import android.content.res.AssetManager
import com.example.data.LocalLedgerDatabase
import com.example.data.LocalRoomLedgerRepository
import com.example.domain.LedgerService
import com.example.ui.screens.LOCAL_TESTING_USER_ID
import com.sappa.lanserver.LanServer
import com.sappa.lanserver.LanServerConfig
import com.sappa.lanserver.LanServerState
import com.sappa.lanserver.WebAssets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Wi-Fi web access for MoneyLedger: one server per app process, serving the page in
 * `assets/web` and [LedgerWebApi] on top of the same Room database the app uses.
 *
 * The PIN and port are kept in shared preferences. The PIN is only ever shown on the phone.
 */
object LedgerWebAccess {
    private const val PREFS = "wifi_web_access"
    private const val KEY_PIN = "pin"
    private const val KEY_PORT = "port"
    const val APP_NAME = "MoneyLedger"

    @Volatile
    private var server: LanServer? = null

    /** Server state for the UI; Stopped until the server is first started. */
    fun state(context: Context): StateFlow<LanServerState> = server(context).state

    private fun server(context: Context): LanServer {
        server?.let { return it }
        return synchronized(this) {
            server ?: run {
                val app = context.applicationContext
                val service = LedgerService(
                    LocalRoomLedgerRepository(LocalLedgerDatabase.getInstance(app).ledgerDao()),
                    LOCAL_TESTING_USER_ID
                )
                val api = LedgerWebApi(service)
                LanServer(assets = AndroidWebAssets(app.assets, "web")) { api.install(this) }
                    .also { server = it }
            }
        }
    }

    fun pin(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PIN, null)?.takeIf { it.length == 6 } ?: LanServerConfig.randomPin().also {
            prefs.edit().putString(KEY_PIN, it).apply()
        }
    }

    fun port(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_PORT, LanServerConfig.DEFAULT_PORT)
            .takeIf { it in 1024..65535 } ?: LanServerConfig.DEFAULT_PORT

    fun setPort(context: Context, port: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_PORT, port).apply()
    }

    /** Starts (or restarts) the server with the saved PIN and port. */
    suspend fun start(context: Context) = withContext(Dispatchers.IO) {
        server(context).start(LanServerConfig(appName = APP_NAME, port = port(context), pin = pin(context)))
    }

    suspend fun stop() = withContext(Dispatchers.IO) { server?.stop() ?: Unit }

    /** Makes a new PIN. Browsers signed in with the old one are signed out. */
    suspend fun newPin(context: Context): String {
        val fresh = LanServerConfig.randomPin()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PIN, fresh).apply()
        if (server?.isRunning == true) start(context)
        return fresh
    }

    fun refreshAddresses() {
        server?.refreshAddresses()
    }

    fun activeSessionCount(): Int = server?.activeSessionCount() ?: 0

    val isRunning: Boolean get() = server?.isRunning == true
}

/** Serves files from the APK's assets folder. */
private class AndroidWebAssets(private val assets: AssetManager, private val root: String) : WebAssets {
    override fun load(path: String): ByteArray? = try {
        assets.open("$root/$path").use { it.readBytes() }
    } catch (_: IOException) {
        null
    }
}
