package com.example.iptvplayer

import java.util.Locale
import org.json.JSONObject

internal const val WIDEVINE_LICENSE_TYPE = "com.widevine.alpha"
internal const val CLEARKEY_LICENSE_TYPE = "clearkey"

/** Konfigurasi DRM yang dibaca dari playlist atau diisi manual per channel. */
data class ChannelDrm(
    val licenseUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val licenseType: String? = null,
    /** Daftar pasangan `kid:key` ClearKey, dipisah koma. Kosong untuk license URL biasa. */
    val clearKey: String? = null,
) {
    val isWidevine: Boolean
        get() = isWidevineLicenseType(licenseType) && isSupportedLicenseUrl(licenseUrl)

    val isClearKey: Boolean
        get() = isClearKeyLicenseType(licenseType) &&
            (!clearKey.isNullOrBlank() || isSupportedLicenseUrl(licenseUrl))
}

/** Override manual DRM per channel yang disimpan lokal di perangkat. */
data class ChannelDrmOverride(
    val licenseUrl: String,
    val headers: Map<String, String> = emptyMap(),
) {
    fun toChannelDrm(): ChannelDrm = ChannelDrm(
        licenseUrl = licenseUrl,
        headers = headers,
        licenseType = WIDEVINE_LICENSE_TYPE,
    )
}

internal data class ParsedDrmLicense(
    val licenseUrl: String,
    val headers: Map<String, String>,
    val clearKey: String? = null,
)

internal fun isWidevineLicenseType(licenseType: String?): Boolean =
    licenseType.isNullOrBlank() ||
        licenseType.lowercase(Locale.ROOT).contains("widevine")

internal fun isClearKeyLicenseType(licenseType: String?): Boolean =
    licenseType?.lowercase(Locale.ROOT)?.contains("clearkey") == true

internal fun isSupportedLicenseUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)

private val clearKeyPairRegex = Regex("""^([0-9a-fA-F]{32}):([0-9a-fA-F]{32})$""")

/** Parses satu atau beberapa pasangan `kid:key` ClearKey (dipisah koma/titik koma). */
internal fun parseClearKeyPairs(raw: String): List<Pair<String, String>>? {
    val tokens = raw.split(',', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    val pairs = ArrayList<Pair<String, String>>(tokens.size)
    for (token in tokens) {
        val match = clearKeyPairRegex.matchEntire(token) ?: return null
        pairs += match.groupValues[1].lowercase(Locale.ROOT) to
            match.groupValues[2].lowercase(Locale.ROOT)
    }
    return pairs
}

internal fun normalizeClearKey(raw: String): String? =
    parseClearKeyPairs(raw)?.joinToString(",") { "${it.first}:${it.second}" }

/**
 * Parses `#KODIPROP:inputstream.adaptive.license_key=...` atau suffix URL `license_key=...`.
 *
 * Format yang didukung:
 * - `URL|Header=Nilai|Header2=Nilai2`; header juga boleh dipisah `&` seperti format Kodi.
 * - `KID:KEY` (atau `kid1:key1,kid2:key2`) untuk ClearKey lokal tanpa license server.
 * Segmen yang bukan header (misalnya request data) diabaikan.
 */
internal fun parseKodiLicenseKey(raw: String): ParsedDrmLicense? {
    val parts = raw.trim().split('|')
    val head = unquote(parts.firstOrNull().orEmpty())
    val headers = parseLicenseKeyHeaders(parts.drop(1))
    if (isSupportedLicenseUrl(head)) {
        return ParsedDrmLicense(head, headers)
    }
    val clearKey = normalizeClearKey(head) ?: return null
    return ParsedDrmLicense("", headers, clearKey)
}

private fun parseLicenseKeyHeaders(parts: List<String>): Map<String, String> {
    val headers = linkedMapOf<String, String>()
    for (part in parts) {
        val segment = part.trim()
        if (segment.isEmpty()) continue
        for (item in segment.split('&')) {
            val header = parseDrmHeader(item.trim()) ?: continue
            headers[header.first] = header.second
        }
    }
    return headers
}

/** Parses header input manual dari Pengaturan. Mengembalikan null jika ada format salah. */
internal fun parseDrmHeadersText(raw: String): Map<String, String>? {
    if (raw.isBlank()) return emptyMap()
    val headers = linkedMapOf<String, String>()
    for (part in raw.split('|', '\n', '\r', ';')) {
        val segment = part.trim()
        if (segment.isEmpty()) continue
        for (item in segment.split('&')) {
            val trimmed = item.trim()
            if (trimmed.isEmpty()) continue
            val header = parseDrmHeader(trimmed) ?: return null
            headers[header.first] = header.second
        }
    }
    return headers
}

internal fun formatDrmHeaders(headers: Map<String, String>): String =
    headers.entries.joinToString(" | ") { (name, value) -> "$name: $value" }

private val headerNameRegex = Regex("""^[A-Za-z0-9._-]+$""")

private fun parseDrmHeader(raw: String): Pair<String, String>? {
    val separator = raw.indexOfFirst { it == '=' || it == ':' }
    if (separator <= 0) return null
    val name = raw.substring(0, separator).trim()
    if (!headerNameRegex.matches(name)) return null
    val value = raw.substring(separator + 1)
        .replace("\r", "")
        .replace("\n", "")
        .trim()
    if (value.isEmpty()) return null
    return name to value
}

private fun unquote(value: String): String {
    val trimmed = value.trim()
    if (trimmed.length >= 2 &&
        ((trimmed.first() == '"' && trimmed.last() == '"') ||
            (trimmed.first() == '\'' && trimmed.last() == '\''))
    ) {
        return trimmed.substring(1, trimmed.length - 1).trim()
    }
    return trimmed
}

internal fun parseDrmOverridesJson(raw: String): Map<String, ChannelDrmOverride> {
    return try {
        val root = JSONObject(raw)
        val result = linkedMapOf<String, ChannelDrmOverride>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val channelKey = keys.next()
            val item = root.optJSONObject(channelKey) ?: continue
            val licenseUrl = item.optString("license_url").trim()
            if (!isSupportedLicenseUrl(licenseUrl)) continue
            val headers = linkedMapOf<String, String>()
            item.optJSONObject("headers")?.let { headerObject ->
                val headerKeys = headerObject.keys()
                while (headerKeys.hasNext()) {
                    val name = headerKeys.next()
                    val value = headerObject.optString(name).trim()
                    if (name.isNotBlank() && value.isNotEmpty()) {
                        headers[name] = value
                    }
                }
            }
            result[channelKey] = ChannelDrmOverride(licenseUrl, headers)
        }
        result
    } catch (_: Exception) {
        emptyMap()
    }
}

internal fun encodeDrmOverridesJson(overrides: Map<String, ChannelDrmOverride>): String {
    val root = JSONObject()
    for ((channelKey, override) in overrides) {
        val headers = JSONObject()
        for ((name, value) in override.headers) {
            headers.put(name, value)
        }
        root.put(
            channelKey,
            JSONObject()
                .put("license_url", override.licenseUrl)
                .put("headers", headers),
        )
    }
    return root.toString()
}
