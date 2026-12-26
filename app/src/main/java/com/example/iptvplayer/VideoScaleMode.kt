package com.example.iptvplayer

import androidx.media3.ui.AspectRatioFrameLayout

enum class VideoScaleMode(
    val label: String,
    val resizeMode: Int,
) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ;

    fun next(): VideoScaleMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): VideoScaleMode =
            entries.firstOrNull { it.name == name } ?: FIT
    }
}
