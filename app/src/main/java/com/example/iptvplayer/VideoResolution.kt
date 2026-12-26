package com.example.iptvplayer

internal fun formatVideoResolution(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val shortSide = minOf(width, height)
    val quality = when {
        shortSide >= 2160 -> "4K"
        shortSide >= 1440 -> "QHD"
        shortSide >= 1080 -> "FHD"
        shortSide >= 720 -> "HD"
        else -> "SD"
    }
    return "${width}x${height} · $quality"
}
