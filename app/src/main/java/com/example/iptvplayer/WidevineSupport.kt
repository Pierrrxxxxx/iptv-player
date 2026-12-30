package com.example.iptvplayer

import android.media.MediaDrm
import android.os.Build
import androidx.media3.common.C
import java.util.Locale

internal fun formatWidevineSupport(supported: Boolean, securityLevel: String?): String {
    if (!supported) return "Tidak didukung"
    val level = securityLevel?.trim()?.uppercase(Locale.ROOT).orEmpty()
    return when {
        level.isEmpty() -> "Didukung (level tidak diketahui)"
        level == "L1" || level == "L3" -> "$level (didukung)"
        else -> "Didukung ($level)"
    }
}

/** Mendeteksi dukungan ClearKey (MediaDrm skema ClearKey) di perangkat. */
internal fun detectClearKeyCapability(): String =
    if (MediaDrm.isCryptoSchemeSupported(C.CLEARKEY_UUID)) "Didukung" else "Tidak didukung"

/** Mendeteksi dukungan Widevine dan level keamanan perangkat (L1/L3). */
internal fun detectWidevineCapability(): String {
    if (!MediaDrm.isCryptoSchemeSupported(C.WIDEVINE_UUID)) {
        return formatWidevineSupport(supported = false, securityLevel = null)
    }
    var mediaDrm: MediaDrm? = null
    return try {
        mediaDrm = MediaDrm(C.WIDEVINE_UUID)
        val level = try {
            mediaDrm.getPropertyString("securityLevel")
        } catch (_: Exception) {
            null
        }
        formatWidevineSupport(supported = true, securityLevel = level)
    } catch (_: Exception) {
        formatWidevineSupport(supported = false, securityLevel = null)
    } finally {
        mediaDrm?.let { closeMediaDrm(it) }
    }
}

private fun closeMediaDrm(mediaDrm: MediaDrm) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            mediaDrm.close()
        } else {
            @Suppress("DEPRECATION")
            mediaDrm.release()
        }
    } catch (_: Exception) {
    }
}
