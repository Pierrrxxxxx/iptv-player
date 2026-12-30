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
    val licenseUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    /** Pasangan `kid:key` ClearKey statis; kosong berarti override Widevine license URL. */
    val clearKey: String? = null,
) {
    val isClearKey: Boolean
        get() = clearKey?.let { parseClearKeyPairs(it)?.isNotEmpty() == true } == true

    fun toChannelDrm(): ChannelDrm = if (isClearKey) {
        ChannelDrm(
            licenseUrl = licenseUrl,
            headers = headers,
            licenseType = CLEARKEY_LICENSE_TYPE,
            clearKey = clearKey,
        )
    } else {
        ChannelDrm(
            licenseUrl = licenseUrl,
            headers = headers,
            licenseType = WIDEVINE_LICENSE_TYPE,
        )
    }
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
 * - `KID:KEY` (atau `kid1:key1,kid2:key2`) untuk ClearKey lokal tanpa license server;
 *   header setelah `&` ikut dibaca (misalnya `KID:KEY&User-Agent=...`).
 * Segmen yang bukan header (misalnya request data) diabaikan.
 */
internal fun parseKodiLicenseKey(raw: String): ParsedDrmLicense? {
    val parts = raw.trim().split('|')
    val head = unquote(parts.firstOrNull().orEmpty())
    val pipeHeaders = parseLicenseKeyHeaders(parts.drop(1))
    if (isSupportedLicenseUrl(head)) {
        return ParsedDrmLicense(head, pipeHeaders)
    }
    val ampParts = head.split('&')
    val keyPart = unquote(ampParts.firstOrNull().orEmpty())
    val inlineHeaders = parseLicenseKeyHeaders(ampParts.drop(1))
    val clearKey = normalizeClearKey(keyPart) ?: return null
    val headers = linkedMapOf<String, String>()
    headers.putAll(inlineHeaders)
    headers.putAll(pipeHeaders)
    return ParsedDrmLicense("", headers, clearKey)
}

private fun parseLicenseKeyHeaders(parts: List<String>): Map<String, String> {
    val headers = linkedMapOf<String, String>()
    for (part in parts) {
        val segment = part.trim()
        if (segment.isEmpty()) continue
        for (item in segment.split('&')) {
            val header = parseDrmHeader(item.trim()) ?: continue
            putDrmHeader(headers, header.first, header.second)
        }
    }
    return headers
}

/**
 * Parses `#KODIPROP:inputstream.adaptive.stream_headers=...`.
 * Pemisah antar header bisa `|` (umum di playlist dens.tv) atau `&`.
 */
internal fun parseStreamHeaders(raw: String): Map<String, String> {
    val headers = linkedMapOf<String, String>()
    val trimmed = unquote(raw.trim())
    if (trimmed.isEmpty()) return headers
    // Kalau ada `|`, hanya `|` yang jadi pemisah supaya query string di value tidak terpotong.
    val segments = if (trimmed.contains('|')) trimmed.split('|') else trimmed.split('&')
    for (segment in segments) {
        val header = parseDrmHeader(segment.trim()) ?: continue
        putDrmHeader(headers, header.first, header.second)
    }
    return headers
}

/** Parses `#EXTHTTP:{"Referer":"...","User-Agent":"..."}`; JSON rusak diabaikan. */
internal fun parseExthttpHeaders(raw: String): Map<String, String> {
    val headers = linkedMapOf<String, String>()
    return try {
        val root = JSONObject(raw.trim())
        val keys = root.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val value = when (val rawValue = root.opt(name)) {
                is String -> rawValue
                is Number, is Boolean -> rawValue.toString()
                else -> null
            } ?: continue
            putDrmHeader(headers, name, value)
        }
        headers
    } catch (_: Exception) {
        emptyMap()
    }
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
            putDrmHeader(headers, header.first, header.second)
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

/** Menyamakan nama header yang umum dipakai di playlist (case-insensitive, referrer/referer). */
internal fun canonicalHeaderName(name: String): String {
    val clean = name.trim()
    return when (clean.lowercase(Locale.ROOT)) {
        "user-agent", "http-user-agent" -> "User-Agent"
        "referer", "referrer", "http-referer", "http-referrer" -> "Referer"
        "origin" -> "Origin"
        else -> clean
    }
}

/** Menambah/menimpa header dengan nama kanonik dan membuang duplikat beda kapitalisasi. */
internal fun putDrmHeader(headers: MutableMap<String, String>, name: String, value: String): Boolean {
    val cleanName = name.trim()
    if (!headerNameRegex.matches(cleanName)) return false
    val cleanValue = value.replace("\r", "").replace("\n", "").trim()
    if (cleanValue.isEmpty()) return false
    val canonical = canonicalHeaderName(cleanName)
    val iterator = headers.entries.iterator()
    while (iterator.hasNext()) {
        val existing = iterator.next().key
        if (existing.equals(canonical, ignoreCase = true) || existing.equals(cleanName, ignoreCase = true)) {
            iterator.remove()
        }
    }
    headers[canonical] = cleanValue
    return true
}

internal fun copyDrmHeaders(target: MutableMap<String, String>, source: Map<String, String>) {
    for ((name, value) in source) {
        putDrmHeader(target, name, value)
    }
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
            val rawLicenseUrl = item.optString("license_url").trim()
            val licenseUrl = rawLicenseUrl.takeIf { isSupportedLicenseUrl(it) }.orEmpty()
            val clearKey = normalizeClearKey(item.optString("clear_key"))
            if (licenseUrl.isEmpty() && clearKey == null) continue
            val headers = linkedMapOf<String, String>()
            item.optJSONObject("headers")?.let { headerObject ->
                val headerKeys = headerObject.keys()
                while (headerKeys.hasNext()) {
                    val name = headerKeys.next()
                    val value = headerObject.optString(name).trim()
                    if (name.isNotBlank() && value.isNotEmpty()) {
                        putDrmHeader(headers, name, value)
                    }
                }
            }
            result[channelKey] = ChannelDrmOverride(licenseUrl, headers, clearKey)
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
        val encoded = JSONObject()
            .put("license_url", override.licenseUrl)
            .put("headers", headers)
        if (!override.clearKey.isNullOrBlank()) {
            encoded.put("clear_key", override.clearKey)
        }
        root.put(channelKey, encoded)
    }
    return root.toString()
}
