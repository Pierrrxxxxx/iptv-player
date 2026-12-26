package com.example.iptvplayer

data class Channel(
    val id: Int,
    val name: String,
    val url: String,
    val category: String,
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

    /**
     * Parses M3U / M3U8 playlist text into channels.
     *
     * A channel is created when an `#EXTINF` line is followed by a non-comment URL line.
     * Category comes from `group-title`, falling back to `#EXTGRP`, then [DEFAULT_CATEGORY].
     */
    fun parse(content: String): Playlist {
        val channels = mutableListOf<Channel>()
        var pendingName: String? = null
        var pendingGroup: String? = null
        var pendingExtGroup: String? = null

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
                }

                line.startsWith("#EXTGRP", ignoreCase = true) -> {
                    pendingExtGroup = line.substringAfter(':', "").trim().takeIf { it.isNotEmpty() }
                }

                line.startsWith("#") -> Unit

                else -> {
                    val name = pendingName
                    if (name != null) {
                        val category = pendingGroup ?: pendingExtGroup ?: DEFAULT_CATEGORY
                        channels += Channel(
                            id = channels.size,
                            name = name,
                            url = line,
                            category = category,
                        )
                    }
                    pendingName = null
                    pendingGroup = null
                    pendingExtGroup = null
                }
            }
        }

        return Playlist(channels)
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
