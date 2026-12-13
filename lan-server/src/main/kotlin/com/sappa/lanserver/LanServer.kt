package com.sappa.lanserver

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.defaultForFilePath
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.http.Cookie
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.BindException

/** Where the server reads its web page files (index.html, css, js) from. */
fun interface WebAssets {
    /** Bytes of the file at [path] (no leading slash, e.g. "app.js"), or null if there is none. */
    fun load(path: String): ByteArray?
}

/** Loads web files from the classpath under [root], e.g. `src/main/resources/web`. */
class ClasspathWebAssets(
    private val root: String,
    private val loader: ClassLoader = ClasspathWebAssets::class.java.classLoader!!
) : WebAssets {
    override fun load(path: String): ByteArray? =
        loader.getResourceAsStream("${root.trimEnd('/')}/$path")?.use { it.readBytes() }
}

/**
 * An HTTP server that lets a browser on the same Wi-Fi open an app's data.
 *
 * The app supplies its web page through [assets] and its JSON routes through [api]; routes added
 * there live under `/api` and only answer browsers that signed in with the PIN. Everything else
 * (sign-in, sessions, security headers, serving the page) is handled here.
 *
 * [start] binds a socket, so call it off the main thread.
 */
class LanServer(
    private val assets: WebAssets,
    private val addressProvider: (port: Int) -> List<String> = LanAddresses::urls,
    private val api: Route.() -> Unit
) {
    private val _state = MutableStateFlow<LanServerState>(LanServerState.Stopped)
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    private var engine: EmbeddedServer<*, *>? = null
    private var sessions: PinSessions? = null
    private var config: LanServerConfig? = null

    @Synchronized
    fun start(config: LanServerConfig) {
        stopEngine()
        _state.value = LanServerState.Starting
        val newSessions = PinSessions(config)
        try {
            val server = embeddedServer(CIO, port = config.port, host = "0.0.0.0") {
                lanServerModule(config, newSessions, assets, api)
            }
            server.start(wait = false)
            engine = server
            sessions = newSessions
            this.config = config
            _state.value = LanServerState.Running(config.port, addressProvider(config.port))
        } catch (e: Exception) {
            stopEngine()
            val bindFailure = generateSequence<Throwable>(e) { it.cause }.any { it is BindException }
            _state.value = LanServerState.Failed(
                if (bindFailure) {
                    "Port ${config.port} is already in use. Pick another port and try again."
                } else {
                    e.message ?: "The server could not start"
                }
            )
        }
    }

    @Synchronized
    fun stop() {
        stopEngine()
        _state.value = LanServerState.Stopped
    }

    /** Looks the Wi-Fi addresses up again, e.g. after the phone joined another network. */
    @Synchronized
    fun refreshAddresses() {
        val current = _state.value
        if (current is LanServerState.Running) {
            _state.value = current.copy(urls = addressProvider(current.port))
        }
    }

    /** Browsers signed in right now. */
    fun activeSessionCount(): Int = sessions?.activeSessionCount() ?: 0

    val isRunning: Boolean get() = _state.value is LanServerState.Running

    private fun stopEngine() {
        val running = engine
        engine = null
        sessions = null
        config = null
        if (running != null) {
            runCatching { running.stop(gracePeriodMillis = 300, timeoutMillis = 1500) }
        }
    }
}

internal const val SESSION_COOKIE = "lan_session"

/** Header the web page sends on every write, so another site can't post to the API. */
const val LAN_REQUEST_HEADER = "X-Lan-Request"

private val PUBLIC_API_PATHS = setOf("/api/session", "/api/login", "/api/logout")

private const val CONTENT_SECURITY_POLICY =
    "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; " +
        "connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"

/**
 * The whole server as a Ktor module. [LanServer] runs it on CIO; tests can run it with
 * `testApplication { application { lanServerModule(...) } }`.
 */
fun Application.lanServerModule(
    config: LanServerConfig,
    sessions: PinSessions,
    assets: WebAssets,
    api: Route.() -> Unit
) {
    install(StatusPages) {
        exception<ApiException> { call, cause -> call.respondError(cause.status, cause.message) }
        exception<Throwable> { call, cause ->
            call.respondError(
                HttpStatusCode.InternalServerError,
                "Something went wrong on the phone: ${cause.message ?: cause::class.java.simpleName}"
            )
        }
    }

    intercept(ApplicationCallPipeline.Plugins) {
        val call = context
        val headers = call.response.headers
        headers.append("X-Content-Type-Options", "nosniff")
        headers.append("X-Frame-Options", "DENY")
        headers.append("Referrer-Policy", "no-referrer")
        headers.append("Content-Security-Policy", CONTENT_SECURITY_POLICY)

        val path = call.request.path()
        if (!path.startsWith("/api/")) return@intercept
        headers.append(HttpHeaders.CacheControl, "no-store")

        val method = call.request.httpMethod
        if (method != HttpMethod.Get && method != HttpMethod.Head && call.request.headers[LAN_REQUEST_HEADER] != "1") {
            call.respondError(HttpStatusCode.Forbidden, "Requests must come from the ${config.appName} web page")
            finish()
            return@intercept
        }
        if (path !in PUBLIC_API_PATHS && !sessions.touch(call.request.cookies[SESSION_COOKIE])) {
            call.respondError(HttpStatusCode.Unauthorized, "Enter the PIN shown on your phone to continue")
            finish()
        }
    }

    routing {
        route("/api") {
            get("/session") {
                call.respondJson(buildJsonObject {
                    put("appName", config.appName)
                    put("authenticated", sessions.touch(call.request.cookies[SESSION_COOKIE]))
                })
            }
            post("/login") {
                val body = call.receiveJsonObject()
                val pin = body.string("pin").orEmpty()
                when (val result = sessions.login(pin, call.request.origin.remoteAddress)) {
                    is PinSessions.LoginResult.Success -> {
                        call.response.cookies.append(
                            Cookie(
                                name = SESSION_COOKIE,
                                value = result.token,
                                path = "/",
                                httpOnly = true,
                                extensions = mapOf("SameSite" to "Strict")
                            )
                        )
                        call.respondJson(buildJsonObject {
                            put("appName", config.appName)
                            put("authenticated", true)
                        })
                    }
                    PinSessions.LoginResult.WrongPin ->
                        call.respondError(HttpStatusCode.Unauthorized, "That PIN is not right. Check the phone screen.")
                    is PinSessions.LoginResult.TooManyAttempts ->
                        call.respondError(
                            HttpStatusCode.TooManyRequests,
                            "Too many wrong PINs. Try again in ${result.retryAfterSeconds} seconds."
                        )
                    PinSessions.LoginResult.Disabled ->
                        call.respondError(
                            HttpStatusCode.TooManyRequests,
                            "Sign-in is paused after many wrong PINs. Make a new PIN on the phone."
                        )
                }
            }
            post("/logout") {
                sessions.logout(call.request.cookies[SESSION_COOKIE])
                call.response.cookies.append(Cookie(name = SESSION_COOKIE, value = "", path = "/", maxAge = 0))
                call.respondJson(buildJsonObject { put("authenticated", false) })
            }
            api()
        }

        get("/{path...}") {
            val segments = call.parameters.getAll("path").orEmpty().filter { it.isNotEmpty() }
            if (segments.firstOrNull() == "api") throw ApiException.notFound("No such API route")
            if (segments.any { it == ".." || it == "." || it.contains('\\') }) {
                throw ApiException.notFound("Not found")
            }
            val requested = segments.joinToString("/").ifEmpty { "index.html" }
            val bytes = assets.load(requested)
            val (servedPath, body) = when {
                bytes != null -> requested to bytes
                // Single-page app: unknown routes without a file extension get the page itself.
                !requested.substringAfterLast('/').contains('.') ->
                    "index.html" to (assets.load("index.html") ?: throw ApiException.notFound("Not found"))
                else -> throw ApiException.notFound("Not found")
            }
            call.response.headers.append(HttpHeaders.CacheControl, "no-cache")
            call.respondBytes(body, contentTypeFor(servedPath))
        }
    }
}

private fun contentTypeFor(path: String): ContentType {
    val type = ContentType.defaultForFilePath(path)
    return if (type.contentType == "text" || type == ContentType.Application.JavaScript || type == ContentType.Application.Json) {
        type.withParameter("charset", "utf-8")
    } else {
        type
    }
}
