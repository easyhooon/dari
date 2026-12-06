package com.easyhooon.dari.masking

import com.easyhooon.dari.MessageEntry
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Opt-in masking for the in-app screens and exports (`Dari.setMaskingEnabled`) and, separately,
 * for each desktop connection. Fails closed: a payload that can't be processed is replaced, not shown raw.
 */
internal object PayloadMasker {
    const val MASK = "***"
    const val REDACTION_FAILED = "[dari: payload hidden, masking failed]"

    // Matched against keys lowercased with separators removed, e.g. "Access-Token" -> "accesstoken".
    private val SENSITIVE_KEY_PARTS = listOf(
        "token", "password", "passwd", "secret", "authorization", "cookie", "apikey", "sessionid", "cardnumber",
        "credential", "privatekey", "signature",
    )
    private val SENSITIVE_KEYS = setOf("cvv", "cvc", "ssn", "otp", "pin", "auth")
    private val PAIR_NAME_FIELDS = setOf("name", "key")
    private const val PAIR_VALUE_FIELD = "value"

    // `key: value` / `key=value` in decoded protobuf text, query strings and other non-JSON text.
    private val KEY_VALUE = Regex(
        """(?i)\b([\w.\-]*(?:token|password|passwd|secret|authorization|cookie|api[_\-]?key|session[_\-]?id|card[_\-]?number|credential|private[_\-]?key|signature)[\w.\-]*)(["']?\s*[:=]\s*)("(?:[^"\\]|\\.)*"|'[^']*'|[^\s,;&}\]]+)""",
    )
    private val AUTH_SCHEME = Regex("""(?i)\b(Bearer|Basic)\s+[A-Za-z0-9._~+/\-]+=*""")

    private val json = Json { isLenient = false }

    /** Raw previews are dropped: they carry undecoded bytes that key-based masking can't inspect. */
    fun mask(entry: MessageEntry): MessageEntry = entry.copy(
        requestData = maskText(entry.requestData),
        responseData = maskText(entry.responseData),
        requestPayloadMetadata = entry.requestPayloadMetadata?.copy(rawPreview = null),
        responsePayloadMetadata = entry.responsePayloadMetadata?.copy(rawPreview = null),
    )

    @Suppress("TooGenericExceptionCaught") // Any failure must hide the payload rather than leak it.
    fun maskText(text: String?): String? {
        if (text == null) return null
        return try {
            val masked = maskJsonOrNull(text) ?: maskKeyValues(text)
            AUTH_SCHEME.replace(masked) { "${it.groupValues[1]} $MASK" }
        } catch (_: Exception) {
            REDACTION_FAILED
        } catch (_: StackOverflowError) {
            REDACTION_FAILED
        }
    }

    fun isSensitiveKey(key: String): Boolean {
        val normalized = key.lowercase().filter { it.isLetterOrDigit() }
        return normalized in SENSITIVE_KEYS || SENSITIVE_KEY_PARTS.any { it in normalized }
    }

    private fun maskJsonOrNull(text: String): String? {
        val trimmed = text.trimStart()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
        val element = try {
            json.parseToJsonElement(text)
        } catch (_: SerializationException) {
            return null
        }
        return maskElement(element).toString()
    }

    private fun maskElement(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> {
            val sensitivePair = isSensitivePair(element)
            JsonObject(
                element.mapValues { (key, value) ->
                    val masked = isSensitiveKey(key) || (sensitivePair && key.lowercase() == PAIR_VALUE_FIELD)
                    if (masked) JsonPrimitive(MASK) else maskElement(value)
                },
            )
        }
        is JsonArray -> JsonArray(element.map(::maskElement))
        // Bridges often nest stringified JSON; mask inside it too.
        is JsonPrimitive -> if (element.isString) JsonPrimitive(maskText(element.content)) else element
    }

    // Header lists such as [{"name":"Authorization","value":"..."}] carry the key as data.
    private fun isSensitivePair(obj: JsonObject): Boolean = obj.any { (key, value) ->
        key.lowercase() in PAIR_NAME_FIELDS && value is JsonPrimitive && value.isString && isSensitiveKey(value.content)
    }

    private fun maskKeyValues(text: String): String = KEY_VALUE.replace(text) { match ->
        val value = match.groupValues[3]
        val maskedValue = when {
            value.startsWith("\"") -> "\"$MASK\""
            value.startsWith("'") -> "'$MASK'"
            else -> MASK
        }
        match.groupValues[1] + match.groupValues[2] + maskedValue
    }
}

internal fun MessageEntry.maskedIf(enabled: Boolean): MessageEntry = if (enabled) PayloadMasker.mask(this) else this

internal fun List<MessageEntry>.maskedIf(enabled: Boolean): List<MessageEntry> =
    if (enabled) map(PayloadMasker::mask) else this
