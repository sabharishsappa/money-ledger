package com.sappa.lanserver

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Throw from an API route to answer with [status] and `{"error": message}`. The message is shown
 * to the person in the browser, so write it for them.
 */
class ApiException(val status: HttpStatusCode, override val message: String) : RuntimeException(message) {
    companion object {
        fun badRequest(message: String) = ApiException(HttpStatusCode.BadRequest, message)
        fun notFound(message: String) = ApiException(HttpStatusCode.NotFound, message)
        fun conflict(message: String) = ApiException(HttpStatusCode.Conflict, message)
    }
}

/** Lenient JSON shared by the server and the routes apps add. */
val LanJson: Json = Json { ignoreUnknownKeys = true; isLenient = false; encodeDefaults = true }

suspend fun ApplicationCall.respondJson(body: JsonElement, status: HttpStatusCode = HttpStatusCode.OK) {
    respondText(body.toString(), ContentType.Application.Json, status)
}

suspend fun ApplicationCall.respondError(status: HttpStatusCode, message: String) {
    respondJson(buildJsonObject { put("error", message) }, status)
}

/** Reads the request body as a JSON object, or answers 400 if it isn't one. */
suspend fun ApplicationCall.receiveJsonObject(): JsonObject {
    val text = receiveText()
    val element = try {
        LanJson.parseToJsonElement(text)
    } catch (_: Exception) {
        throw ApiException.badRequest("The request body is not valid JSON")
    }
    return element as? JsonObject ?: throw ApiException.badRequest("Expected a JSON object")
}

// Small readers for hand-written JSON, so apps don't need the serialization compiler plugin.

fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

fun JsonObject.double(key: String): Double? {
    val p = this[key] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.doubleOrNull ?: p.contentOrNull?.replace(",", "")?.trim()?.toDoubleOrNull()
}

fun JsonObject.long(key: String): Long? {
    val p = this[key] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.longOrNull ?: p.contentOrNull?.trim()?.toLongOrNull()
}

fun JsonObject.bool(key: String): Boolean? {
    val p = this[key] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.booleanOrNull
}

fun JsonObject.requireString(key: String): String =
    string(key)?.takeIf { it.isNotBlank() } ?: throw ApiException.badRequest("Missing \"$key\"")
