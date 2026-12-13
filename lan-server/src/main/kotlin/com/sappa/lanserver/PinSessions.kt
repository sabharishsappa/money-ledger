package com.sappa.lanserver

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * PIN sign-in and the browser sessions it creates. Thread safe; one instance per running server.
 *
 * Wrong PINs are slowed down per client address (the wait doubles after every
 * [LanServerConfig.maxFailedAttemptsPerClient] misses) and capped overall, so a 6-digit PIN can't
 * be guessed in any useful time.
 */
class PinSessions(
    private val config: LanServerConfig,
    private val clock: () -> Long = System::currentTimeMillis
) {
    sealed interface LoginResult {
        data class Success(val token: String) : LoginResult
        data object WrongPin : LoginResult
        data class TooManyAttempts(val retryAfterSeconds: Long) : LoginResult
        data object Disabled : LoginResult
    }

    private class Attempts(var failures: Int = 0, var lockedUntil: Long = 0L, var lockouts: Int = 0)

    private val random = SecureRandom()
    private val sessions = ConcurrentHashMap<String, Long>() // token -> last seen millis
    private val attempts = ConcurrentHashMap<String, Attempts>()
    private val lock = Any()
    private var totalFailures = 0

    private val idleMillis = config.sessionIdleMinutes * 60_000L

    fun login(pin: String, clientAddress: String): LoginResult = synchronized(lock) {
        val now = clock()
        if (totalFailures >= config.maxFailedAttemptsTotal) return LoginResult.Disabled
        val entry = attempts.getOrPut(clientAddress) { Attempts() }
        if (entry.lockedUntil > now) {
            return LoginResult.TooManyAttempts(((entry.lockedUntil - now) + 999) / 1000)
        }
        if (!constantTimeEquals(pin.trim(), config.pin)) {
            entry.failures += 1
            totalFailures += 1
            if (entry.failures >= config.maxFailedAttemptsPerClient) {
                entry.failures = 0
                entry.lockouts += 1
                val waitSeconds = (30L shl (entry.lockouts - 1).coerceAtMost(6)) // 30s, 60s ... 32 min
                entry.lockedUntil = now + waitSeconds * 1000L
                return LoginResult.TooManyAttempts(waitSeconds)
            }
            return LoginResult.WrongPin
        }
        attempts.remove(clientAddress)
        val token = newToken()
        sessions[token] = now
        LoginResult.Success(token)
    }

    /** True when [token] is a live session; also refreshes its idle timer. */
    fun touch(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val now = clock()
        val lastSeen = sessions[token] ?: return false
        if (now - lastSeen > idleMillis) {
            sessions.remove(token)
            return false
        }
        sessions[token] = now
        return true
    }

    fun logout(token: String?) {
        if (token != null) sessions.remove(token)
    }

    fun activeSessionCount(): Int {
        val now = clock()
        sessions.entries.removeIf { now - it.value > idleMillis }
        return sessions.size
    }

    private fun newToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}
