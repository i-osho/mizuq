package com.mizuq.addon.gmail

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/** Typed HTTP/API errors surfaced without leaking response bodies or email contents. */
sealed class GmailApiError(
    message: String,
) : Exception(message) {
    data object Unauthorized : GmailApiError("Authorization expired or revoked (401).")

    data object Forbidden : GmailApiError("Gmail read-only access denied (403).")

    data object RateLimited : GmailApiError("Gmail API rate limit reached (429).")

    data class ServerError(
        val code: Int,
    ) : GmailApiError("Gmail API server error ($code).")

    data object NetworkUnavailable : GmailApiError("Network unavailable.")

    data object DisallowedHost : GmailApiError("Blocked request to non-allowlisted host.")
}

/** Injectable transport so tests run against a fake Gmail API server with zero live traffic. */
interface GmailHttpTransport {
    fun get(
        url: String,
        bearerToken: String,
    ): Pair<Int, String>
}

/** HTTPS-only transport enforcing exact host allowlist (`gmail.googleapis.com`) and zero redirects. */
class HttpsGmailTransport : GmailHttpTransport {
    override fun get(
        url: String,
        bearerToken: String,
    ): Pair<Int, String> {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true) ||
            !parsed.host.equals(GmailConstants.ALLOWED_HOST, ignoreCase = true)
        ) {
            throw GmailApiError.DisallowedHost
        }
        val conn =
            (parsed.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Authorization", "Bearer $bearerToken")
                setRequestProperty("Accept", "application/json")
            }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to body
        } catch (_: IOException) {
            throw GmailApiError.NetworkUnavailable
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
    }
}

/** Minimal parsed Gmail message representation held strictly in memory during sync. */
data class GmailMessageData(
    val id: String,
    val fromHeader: String,
    val authResultsHeaders: List<String>,
    val labelIds: Set<String>,
    val internalDateMillis: Long,
    val plainTextBody: String,
)

/** Minimal read-only Gmail REST v1 client (GET endpoints only — zero send/modify/delete calls). */
class GmailApiClient(
    private val transport: GmailHttpTransport = HttpsGmailTransport(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun listMessageIds(
        accessToken: String,
        query: String,
        maxResults: Int = 50,
    ): List<String> {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url =
            "https://${GmailConstants.ALLOWED_HOST}/gmail/v1/users/me/messages" +
                "?q=$encoded&maxResults=$maxResults"
        val body = executeGet(url, accessToken)
        val root = json.parseToJsonElement(body).jsonObject
        val messages = root["messages"] as? JsonArray ?: return emptyList()
        return messages.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
    }

    fun getMessage(
        accessToken: String,
        messageId: String,
    ): GmailMessageData {
        val safeId = URLEncoder.encode(messageId, StandardCharsets.UTF_8.name())
        val url = "https://${GmailConstants.ALLOWED_HOST}/gmail/v1/users/me/messages/$safeId?format=full"
        val root = json.parseToJsonElement(executeGet(url, accessToken)).jsonObject
        val labels =
            (root["labelIds"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?.toSet()
                .orEmpty()
        val internalDate = root["internalDate"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val payload = root["payload"]?.jsonObject ?: JsonObject(emptyMap())
        val headers = (payload["headers"] as? JsonArray).orEmpty().map { it.jsonObject }
        val fromHeader =
            headers
                .firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull.equals("From", ignoreCase = true) }
                ?.get("value")
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty()
        val authHeaders =
            headers
                .filter {
                    it["name"]?.jsonPrimitive?.contentOrNull.equals("Authentication-Results", ignoreCase = true)
                }.mapNotNull { it["value"]?.jsonPrimitive?.contentOrNull }
        val plain = extractPlainText(payload)
        return GmailMessageData(
            id = messageId,
            fromHeader = fromHeader,
            authResultsHeaders = authHeaders,
            labelIds = labels,
            internalDateMillis = internalDate,
            plainTextBody = plain,
        )
    }

    private fun executeGet(
        url: String,
        accessToken: String,
    ): String {
        val (code, body) = transport.get(url, accessToken)
        if (code in 200..299) return body
        throw httpErrorForCode(code)
    }

    private fun httpErrorForCode(code: Int): GmailApiError =
        when (code) {
            401 -> GmailApiError.Unauthorized
            403 -> GmailApiError.Forbidden
            429 -> GmailApiError.RateLimited
            else -> GmailApiError.ServerError(code)
        }

    private fun extractPlainText(payload: JsonObject): String {
        val mime = payload["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val data =
            payload["body"]
                ?.jsonObject
                ?.get("data")
                ?.jsonPrimitive
                ?.contentOrNull
        if (!data.isNullOrBlank()) {
            val decoded = decodeBase64Url(data)
            if (mime.equals("text/plain", ignoreCase = true)) return decoded
            if (mime.equals("text/html", ignoreCase = true)) return EmailHtmlToText.convert(decoded)
        }
        val parts = (payload["parts"] as? JsonArray).orEmpty()
        val plainPart =
            parts
                .map { it.jsonObject }
                .firstOrNull { it["mimeType"]?.jsonPrimitive?.contentOrNull.equals("text/plain", ignoreCase = true) }
        if (plainPart != null) return extractPlainText(plainPart)
        for (part in parts) {
            val extracted = extractPlainText(part.jsonObject)
            if (extracted.isNotBlank()) return extracted
        }
        return ""
    }

    private fun decodeBase64Url(raw: String): String {
        val padded = raw.replace('-', '+').replace('_', '/')
        val bytes = Base64.getMimeDecoder().decode(padded)
        return String(bytes, StandardCharsets.UTF_8)
    }
}
