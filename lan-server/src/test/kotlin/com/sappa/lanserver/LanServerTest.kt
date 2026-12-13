package com.sappa.lanserver

import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class LanServerTest {

    private val config = LanServerConfig(appName = "Test App", pin = "246810")

    private val assets = WebAssets { path ->
        when (path) {
            "index.html" -> "<html>home</html>".toByteArray()
            "app.js" -> "console.log(1)".toByteArray()
            else -> null
        }
    }

    private fun withServer(
        sessions: PinSessions = PinSessions(config),
        block: suspend ApplicationTestBuilder.(HttpClient) -> Unit
    ) = testApplication {
        application {
            lanServerModule(config, sessions, assets) {
                get("/hello") { call.respondJson(buildJsonObject { put("hello", "world") }) }
                post("/echo") {
                    val body = call.receiveJsonObject()
                    call.respondText(body.requireString("text"))
                }
            }
        }
        val client = createClient { install(HttpCookies) }
        block(client)
    }

    private suspend fun HttpClient.login(pin: String) = post("/api/login") {
        header(LAN_REQUEST_HEADER, "1")
        contentType(ContentType.Application.Json)
        setBody("""{"pin":"$pin"}""")
    }

    @Test
    fun apiNeedsPinFirst() = withServer { client ->
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/hello").status)
        assertTrue(client.get("/api/session").bodyAsText().contains("\"authenticated\":false"))
    }

    @Test
    fun correctPinOpensTheApi() = withServer { client ->
        assertEquals(HttpStatusCode.OK, client.login("246810").status)
        val res = client.get("/api/hello")
        assertEquals(HttpStatusCode.OK, res.status)
        assertEquals("""{"hello":"world"}""", res.bodyAsText())
        assertTrue(client.get("/api/session").bodyAsText().contains("\"authenticated\":true"))
    }

    @Test
    fun wrongPinIsRefused() = withServer { client ->
        assertEquals(HttpStatusCode.Unauthorized, client.login("000000").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/hello").status)
    }

    @Test
    fun writesWithoutTheAppHeaderAreRefused() = withServer { client ->
        client.login("246810")
        val res = client.post("/api/echo") {
            contentType(ContentType.Application.Json)
            setBody("""{"text":"hi"}""")
        }
        assertEquals(HttpStatusCode.Forbidden, res.status)
        val ok = client.post("/api/echo") {
            header(LAN_REQUEST_HEADER, "1")
            contentType(ContentType.Application.Json)
            setBody("""{"text":"hi"}""")
        }
        assertEquals("hi", ok.bodyAsText())
    }

    @Test
    fun badJsonGivesA400WithAMessage() = withServer { client ->
        client.login("246810")
        val res = client.post("/api/echo") {
            header(LAN_REQUEST_HEADER, "1")
            setBody("not json")
        }
        assertEquals(HttpStatusCode.BadRequest, res.status)
        assertTrue(res.bodyAsText().contains("error"))
    }

    @Test
    fun logoutEndsTheSession() = withServer { client ->
        client.login("246810")
        client.post("/api/logout") { header(LAN_REQUEST_HEADER, "1") }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/hello").status)
    }

    @Test
    fun servesThePageAndFallsBackForAppRoutes() = withServer { client ->
        assertEquals("<html>home</html>", client.get("/").bodyAsText())
        assertEquals("<html>home</html>", client.get("/transactions").bodyAsText())
        val js = client.get("/app.js")
        assertEquals("console.log(1)", js.bodyAsText())
        assertTrue(js.headers["Content-Type"].orEmpty().contains("javascript"))
        assertEquals(HttpStatusCode.NotFound, client.get("/missing.css").status)
        // Signed out, unknown API paths are refused before routing; signed in, they are a 404.
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/nope").status)
        client.login("246810")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/nope").status)
        assertTrue(client.get("/").headers["Content-Security-Policy"].orEmpty().contains("default-src 'self'"))
    }

    @Test
    fun repeatedWrongPinsLockTheClientOut() {
        var now = 1_000_000L
        val sessions = PinSessions(config) { now }
        repeat(4) { assertEquals(PinSessions.LoginResult.WrongPin, sessions.login("1", "10.0.0.5")) }
        val locked = sessions.login("1", "10.0.0.5")
        assertTrue(locked is PinSessions.LoginResult.TooManyAttempts)
        // Even the right PIN waits until the lockout ends.
        assertTrue(sessions.login("246810", "10.0.0.5") is PinSessions.LoginResult.TooManyAttempts)
        // Another device is not affected.
        assertTrue(sessions.login("246810", "10.0.0.6") is PinSessions.LoginResult.Success)
        now += 31_000L
        assertTrue(sessions.login("246810", "10.0.0.5") is PinSessions.LoginResult.Success)
    }

    @Test
    fun idleSessionsExpire() {
        var now = 0L
        val sessions = PinSessions(config.copy(sessionIdleMinutes = 1)) { now }
        val token = (sessions.login("246810", "a") as PinSessions.LoginResult.Success).token
        assertTrue(sessions.touch(token))
        now += 61_000L
        assertTrue(!sessions.touch(token))
    }

    @Test
    fun startAndStopOnARealPort() {
        val port = ServerSocket(0).use { it.localPort }
        val server = LanServer(assets, addressProvider = { listOf("http://192.168.1.2:$it") }) {}
        server.start(config.copy(port = port.coerceAtLeast(1024)))
        val state = server.state.value
        assertTrue("state was $state", state is LanServerState.Running)
        assertEquals(listOf("http://192.168.1.2:$port"), (state as LanServerState.Running).urls)
        val body = java.net.URL("http://127.0.0.1:$port/").readText()
        assertEquals("<html>home</html>", body)

        // A second server on the same port reports a readable error instead of crashing.
        val clash = LanServer(assets) {}
        clash.start(config.copy(port = port))
        val failed = clash.state.value
        assertTrue("state was $failed", failed is LanServerState.Failed)
        assertTrue((failed as LanServerState.Failed).message.contains("already in use"))

        server.stop()
        assertEquals(LanServerState.Stopped, server.state.value)
    }
}
