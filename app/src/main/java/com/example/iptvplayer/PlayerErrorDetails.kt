package com.example.iptvplayer

import androidx.media3.datasource.HttpDataSource
import java.net.URI

internal data class PlayerErrorDetails(
    val errorCodeName: String,
    val cause: String,
    val httpStatus: Int?,
    val host: String,
    val widevineSupport: String? = null,
    val drmSupportLabel: String = "Widevine",
)

private val urlPattern = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

/**
 * Ringkasan error pemutar yang aman ditampilkan di layar: URL lengkap (termasuk query/token)
 * tidak pernah ikut ditampilkan, hanya host-nya.
 */
internal fun buildPlayerErrorDetails(
    errorCodeName: String,
    causes: List<Throwable>,
    url: String,
): PlayerErrorDetails {
    val flattenedCauses = mutableListOf<Throwable>()
    for (throwable in causes) {
        var current: Throwable? = throwable
        while (current != null && flattenedCauses.none { it === current }) {
            flattenedCauses += current
            current = current.cause
        }
    }

    val invalidResponse = flattenedCauses.firstNotNullOfOrNull {
        it as? HttpDataSource.InvalidResponseCodeException
    }
    val httpStatus = invalidResponse?.responseCode

    val causeSummary = if (invalidResponse != null) {
        buildString {
            append("HTTP ")
            append(invalidResponse.responseCode)
            val responseMessage = sanitizeErrorText(invalidResponse.responseMessage.orEmpty())
            if (responseMessage.isNotEmpty()) {
                append(' ')
                append(responseMessage)
            }
        }
    } else {
        val rootCause = flattenedCauses.lastOrNull()
        if (rootCause == null) {
            "Tidak diketahui"
        } else {
            val type = rootCause.javaClass.simpleName.ifBlank { "Error" }
            val message = sanitizeErrorText(rootCause.localizedMessage.orEmpty())
            if (message.isEmpty()) type else "$type: $message"
        }
    }

    return PlayerErrorDetails(
        errorCodeName = errorCodeName.ifBlank { "ERROR_CODE_UNSPECIFIED" },
        cause = causeSummary,
        httpStatus = httpStatus,
        host = extractHost(url),
    )
}

internal fun sanitizeErrorText(text: String): String = urlPattern.replace(text) { match ->
    extractHost(match.value).takeIf { it != "-" } ?: "<URL>"
}.trim()

internal fun extractHost(url: String): String = try {
    URI(url).host?.takeIf { it.isNotBlank() } ?: "-"
} catch (_: Exception) {
    "-"
}
