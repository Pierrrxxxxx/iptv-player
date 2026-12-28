package com.example.iptvplayer

import kotlin.math.roundToInt

/**
 * Skala volume halus pemutar (0..1). Gain dipakai untuk memperkecil volume di bawah
 * langkah minimum volume media sistem, sehingga volume terendah tetap bisa lebih pelan.
 * Setiap langkah turun sekitar 3 dB agar perubahan terdengar halus.
 */
internal object PlayerVolumeGain {
    const val MAX_GAIN = 1f
    const val MIN_GAIN = 0.018f

    val LEVELS: FloatArray = floatArrayOf(
        1.00f, 0.72f, 0.52f, 0.37f, 0.27f, 0.19f, 0.14f,
        0.10f, 0.07f, 0.05f, 0.035f, 0.025f, 0.018f,
    )

    fun sanitize(gain: Float): Float {
        if (gain.isNaN()) return MAX_GAIN
        return gain.coerceIn(MIN_GAIN, MAX_GAIN)
    }

    fun nextLower(current: Float): Float {
        val gain = sanitize(current)
        for (level in LEVELS) {
            if (level < gain - EPSILON) return level
        }
        return MIN_GAIN
    }

    fun nextHigher(current: Float): Float {
        val gain = sanitize(current)
        for (level in LEVELS.reversed()) {
            if (level > gain + EPSILON) return level
        }
        return MAX_GAIN
    }

    fun percent(gain: Float): Int = (sanitize(gain) * 100f).roundToInt()

    fun isReduced(gain: Float): Boolean = sanitize(gain) < MAX_GAIN - EPSILON

    private const val EPSILON = 0.0001f
}

internal enum class VolumeSystemAction { NONE, RAISE, LOWER }

internal data class PlaybackVolumeStep(
    val gain: Float,
    val systemAction: VolumeSystemAction,
)

/**
 * Menentukan hasil satu tekanan volume.
 *
 * Volume sistem tetap dipakai untuk langkah normal. Saat volume sistem sudah di langkah
 * terendah yang terdengar, volume turun berikutnya memperkecil gain ExoPlayer sampai
 * [PlayerVolumeGain.MIN_GAIN]; setelah itu baru sistem dibisukan.
 */
internal fun computePlaybackVolumeStep(
    raise: Boolean,
    systemVolume: Int,
    minAudibleVolume: Int,
    maxVolume: Int,
    gain: Float,
): PlaybackVolumeStep {
    val safeGain = PlayerVolumeGain.sanitize(gain)
    val minAudible = minAudibleVolume.coerceAtLeast(1)
    val max = maxVolume.coerceAtLeast(minAudible)

    if (raise) {
        return when {
            systemVolume < minAudible ->
                PlaybackVolumeStep(safeGain, VolumeSystemAction.RAISE)

            safeGain < PlayerVolumeGain.MAX_GAIN - EPSILON ->
                PlaybackVolumeStep(PlayerVolumeGain.nextHigher(safeGain), VolumeSystemAction.NONE)

            systemVolume < max ->
                PlaybackVolumeStep(safeGain, VolumeSystemAction.RAISE)

            else -> PlaybackVolumeStep(safeGain, VolumeSystemAction.NONE)
        }
    }

    return when {
        systemVolume > minAudible ->
            PlaybackVolumeStep(safeGain, VolumeSystemAction.LOWER)

        systemVolume < minAudible ->
            PlaybackVolumeStep(safeGain, VolumeSystemAction.NONE)

        safeGain > PlayerVolumeGain.MIN_GAIN + EPSILON ->
            PlaybackVolumeStep(PlayerVolumeGain.nextLower(safeGain), VolumeSystemAction.NONE)

        else ->
            PlaybackVolumeStep(safeGain, VolumeSystemAction.LOWER)
    }
}

internal fun lowestAudibleSystemVolume(streamMinVolume: Int): Int =
    maxOf(streamMinVolume, 1)

private const val EPSILON = 0.0001f
