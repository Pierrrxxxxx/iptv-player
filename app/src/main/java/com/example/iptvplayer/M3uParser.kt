package com.example.iptvplayer

import java.util.Locale

data class Channel(
    val id: Int,
    val name: String,
    val url: String,
    val category: String,
    val userAgent: String? = null,
    val referer: String? = null,
    val logoUrl: String? = null,
    val drm: ChannelDrm? = null,
    /** Header tambahan ternormalisasi dari playlist (User-Agent, Referer, Origin, token, dll). */
    val headers: Map<String, String> = emptyMap(),
)

data class ChannelGroup(
    val name: String,
    val channels: List<Channel>,
)

data class Playlist(val channels: List<Channel>) {
    val groups: List<ChannelGroup> = channels
        .groupBy { it.category }
        .map { (category, groupedChannels) -> ChannelGroup(category, groupedChannels) }

    val orderedChannels: List<Channel> = groups.flatMap { it.channels }

    val channelCount: Int
        get() = channels.size
}

object M3uParser {
    const val DEFAULT_CATEGORY = "Tanpa Kategori"

    private val groupTitleRegex = Regex(
        """(?:^|\s)group-title\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val tvgNameRegex = Regex(
        """(?:^|\s)tvg-name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val tvgLogoRegex = Regex(
        """(?:^|\s)tvg-logo\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val userAgentAttrRegex = Regex(
        """(?:^|\s)(?:http-)?user-agent\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val refererAttrRegex = Regex(
        """(?:^|\s)(?:http-)?refer(?:er|rer)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""",
        RegexOption.IGNORE_CASE,
    )

    private val pipeUserAgentKeys = setOf("user-agent", "http-user-agent")
    private val pipeRefererKeys = setOf("referer", "referrer", "http-referer", "http-referrer")
    private val pipeParamRegex = Regex(
        """(?:^|&)\s*((?:http-)?(?:user-agent|refer(?:er|rer))|license_type|license_key)\s*=""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Parses M3U / M3U8 playlist text into channels.
     *
     * A channel is created when an `#EXTINF` line is followed by a non-comment URL line.
     * Header options are read from `#EXTVLCOPT` lines, `#EXTINF` attributes, and optional
     * `|User-Agent=...|Referer=...` URL suffixes.
     */
    fun parse(content: String): Playlist {
        val channels = mutableListOf<Channel>()
        var pendingName: String? = null
        var pendingGroup: String? = null
        var pendingExtGroup: String? = null
        var pendingLogoUrl: String? = null
        var pendingDrmLicenseType: String? = null
        var pendingDrmLicenseKey: String? = null
        var pendingExtInfHeaders = linkedMapOf<String, String>()
        var pendingVlcHeaders = linkedMapOf<String, String>()
        var pendingExthttpHeaders = linkedMapOf<String, String>()
        var pendingStreamHeaders = linkedMapOf<String, String>()

        for (rawLine in content.removePrefix("\uFEFF").lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val extInf = line.substringAfter('#')
                    val (attributes, displayName) = splitExtInf(extInf)
                    val tvgName = extractAttribute(tvgNameRegex, attributes)
                    pendingName = displayName
                        .ifBlank { tvgName.orEmpty() }
                        .ifBlank { "Channel ${channels.size + 1}" }
                    pendingGroup = extractAttribute(groupTitleRegex, attributes)
                    pendingLogoUrl = extractAttribute(tvgLogoRegex, attributes)
                    pendingExtInfHeaders = linkedMapOf()
                    extractAttribute(userAgentAttrRegex, attributes)?.let {
                        putDrmHeader(pendingExtInfHeaders, "User-Agent", it)
                    }
                    extractAttribute(refererAttrRegex, attributes)?.let {
                        putDrmHeader(pendingExtInfHeaders, "Referer", it)
                    }
                }

                line.startsWith("#EXTVLCOPT", ignoreCase = true) -> {
                    if (pendingName != null) {
                        val option = line.substringAfter(':', "").trim()
                        val separator = option.indexOf('=')
                        if (separator > 0) {
                            val key = option.substring(0, separator).trim().lowercase(Locale.ROOT)
                            val value = option.substring(separator + 1).trim().takeIf { it.isNotEmpty() }
                            if (value != null) {
                                when (key) {
                                    "http-user-agent", "user-agent" ->
                                        putDrmHeader(pendingVlcHeaders, "User-Agent", value)

                                    "http-referrer", "http-referer", "referrer", "referer" ->
                                        putDrmHeader(pendingVlcHeaders, "Referer", value)
                                }
                            }
                        }
                    }
                }

                line.startsWith("#EXTGRP", ignoreCase = true) -> {
                    pendingExtGroup = line.substringAfter(':', "").trim().takeIf { it.isNotEmpty() }
                }

                line.startsWith("#EXTHTTP", ignoreCase = true) -> {
                    val rawHeaders = line.substringAfter(':', "").trim()
                    copyDrmHeaders(pendingExthttpHeaders, parseExthttpHeaders(rawHeaders))
                }

                line.startsWith("#KODIPROP", ignoreCase = true) -> {
                    val option = line.substringAfter(':', "").trim()
                    val separator = option.indexOf('=')
                    if (separator > 0) {
                        val key = option.substring(0, separator).trim().lowercase(Locale.ROOT)
                        val value = option.substring(separator + 1).trim().takeIf { it.isNotEmpty() }
                        if (value != null) {
                            when (key) {
                                "inputstream.adaptive.license_type" -> pendingDrmLicenseType = value
                                "inputstream.adaptive.license_key" -> pendingDrmLicenseKey = value
                                "inputstream.adaptive.stream_headers" ->
                                    copyDrmHeaders(pendingStreamHeaders, parseStreamHeaders(value))
                            }
                        }
                    }
                }

                line.startsWith("#") -> Unit

                else -> {
                    val name = pendingName
                    if (name != null) {
                        val parsedUrl = splitPipeHeaders(line)
                        if (parsedUrl.url.isNotEmpty()) {
                            val category = pendingGroup ?: pendingExtGroup ?: DEFAULT_CATEGORY
                            val drm = buildChannelDrm(
                                licenseType = parsedUrl.drmLicenseType ?: pendingDrmLicenseType,
                                licenseKey = parsedUrl.drmLicenseKey ?: pendingDrmLicenseKey,
                            )
                            val headers = linkedMapOf<String, String>()
                            copyDrmHeaders(headers, pendingExtInfHeaders)
                            copyDrmHeaders(headers, pendingVlcHeaders)
                            copyDrmHeaders(headers, pendingExthttpHeaders)
                            copyDrmHeaders(headers, pendingStreamHeaders)
                            if (drm?.isClearKey == true) {
                                // Format `KID:KEY&User-Agent=...`: tidak ada license server,
                                // jadi header itu dipakai untuk request stream juga.
                                copyDrmHeaders(headers, drm.headers)
                            }
                            parsedUrl.userAgent?.let { putDrmHeader(headers, "User-Agent", it) }
                            parsedUrl.referer?.let { putDrmHeader(headers, "Referer", it) }
                            channels += Channel(
                                id = channels.size,
                                name = name,
                                url = parsedUrl.url,
                                category = category,
                                userAgent = headerValue(headers, "User-Agent"),
                                referer = headerValue(headers, "Referer"),
                                logoUrl = pendingLogoUrl,
                                drm = drm,
                                headers = headers.toMap(),
                            )
                        }
                    }
                    pendingName = null
                    pendingGroup = null
                    pendingExtGroup = null
                    pendingLogoUrl = null
                    pendingDrmLicenseType = null
                    pendingDrmLicenseKey = null
                    pendingExtInfHeaders = linkedMapOf()
                    pendingVlcHeaders = linkedMapOf()
                    pendingExthttpHeaders = linkedMapOf()
                    pendingStreamHeaders = linkedMapOf()
                }
            }
        }

        return Playlist(channels)
    }

    private fun headerValue(headers: Map<String, String>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    private fun buildChannelDrm(licenseType: String?, licenseKey: String?): ChannelDrm? {
        val key = unquotePropertyValue(licenseKey ?: return null)
        val parsed = parseKodiLicenseKey(key) ?: return null
        val cleanType = licenseType
            ?.let { unquotePropertyValue(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: if (parsed.clearKey != null) CLEARKEY_LICENSE_TYPE else null
        return ChannelDrm(
            licenseUrl = parsed.licenseUrl,
            headers = parsed.headers,
            licenseType = cleanType,
            clearKey = parsed.clearKey,
        )
    }

    private fun unquotePropertyValue(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length >= 2 &&
            ((trimmed.first() == '"' && trimmed.last() == '"') ||
                (trimmed.first() == '\'' && trimmed.last() == '\''))
        ) {
            return trimmed.substring(1, trimmed.length - 1).trim()
        }
        return trimmed
    }

    private data class ParsedStreamUrl(
        val url: String,
        val userAgent: String?,
        val referer: String?,
        val drmLicenseType: String? = null,
        val drmLicenseKey: String? = null,
    )

    private fun splitPipeHeaders(line: String): ParsedStreamUrl {
        val pipeIndex = line.indexOf('|')
        if (pipeIndex == -1) return ParsedStreamUrl(line.trim(), null, null)

        val url = line.substring(0, pipeIndex).trim()
        var userAgent: String? = null
        var referer: String? = null
        var drmLicenseType: String? = null
        var drmLicenseKey: String? = null

        for (segment in line.substring(pipeIndex + 1).split('|')) {
            val trimmedSegment = segment.trim()
            if (trimmedSegment.isEmpty()) continue

            val matches = pipeParamRegex.findAll(trimmedSegment).toList()
            for ((index, match) in matches.withIndex()) {
                val key = match.groupValues[1].trim().lowercase(Locale.ROOT)
                val valueStart = match.range.last + 1
                val valueEnd = matches.getOrNull(index + 1)?.range?.first ?: trimmedSegment.length
                val value = trimmedSegment
                    .substring(valueStart, valueEnd)
                    .trim()
                    .trimEnd('&')
                    .trim()
                if (value.isEmpty()) continue

                when {
                    key in pipeUserAgentKeys -> {
                        // Sebagian playlist menulis referer di dalam parameter User-Agent:
                        // |User-Agent=referrer=https://...
                        val embeddedReferer = when {
                            value.startsWith("referrer=", ignoreCase = true) -> value.substringAfter('=')
                            value.startsWith("referer=", ignoreCase = true) -> value.substringAfter('=')
                            else -> null
                        }
                        if (embeddedReferer != null) {
                            referer = embeddedReferer.trim().takeIf { it.isNotEmpty() }
                        } else {
                            userAgent = value
                        }
                    }

                    key in pipeRefererKeys -> referer = value
                    key == "license_type" -> drmLicenseType = value
                    key == "license_key" -> drmLicenseKey = value
                }
            }
        }

        return ParsedStreamUrl(
            url = url,
            userAgent = userAgent,
            referer = referer,
            drmLicenseType = drmLicenseType,
            drmLicenseKey = drmLicenseKey,
        )
    }

    private fun splitExtInf(extInf: String): Pair<String, String> {
        var inDoubleQuotes = false
        var inSingleQuotes = false
        var commaIndex = -1

        for (index in extInf.indices) {
            val character = extInf[index]
            when {
                character == '"' && !inSingleQuotes -> inDoubleQuotes = !inDoubleQuotes
                character == '\'' && !inDoubleQuotes -> inSingleQuotes = !inSingleQuotes
                character == ',' && !inDoubleQuotes && !inSingleQuotes -> {
                    commaIndex = index
                    break
                }
            }
        }

        if (commaIndex == -1) return extInf to ""
        return extInf.substring(0, commaIndex) to extInf.substring(commaIndex + 1).trim()
    }

    private fun extractAttribute(regex: Regex, attributes: String): String? {
        val match = regex.find(attributes) ?: return null
        return match.groupValues
            .drop(1)
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
}
