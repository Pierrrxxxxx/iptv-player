@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.example.iptvplayer

import android.util.Base64
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Label
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.manifest.Descriptor
import androidx.media3.exoplayer.dash.manifest.Representation
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.extractor.mp4.PsshAtomUtil
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Membuat DrmSessionManager ClearKey lokal dari pasangan KID:KEY di playlist.
 * Dipakai untuk channel ClearKey yang tidak punya license server.
 */
internal fun buildClearKeyDrmSessionManager(clearKey: String): DrmSessionManager? {
    val pairs = parseClearKeyPairs(clearKey) ?: return null
    val response = buildClearKeyLicenseResponse(pairs)
    return DefaultDrmSessionManager.Builder()
        .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
        .setMultiSession(true)
        .build(LocalMediaDrmCallback(response))
}

/**
 * Factory DASH untuk channel ClearKey lokal. Parser manifest menyuntikkan
 * Common PSSH berisi KID channel agar ExoPlayer mau membuka sesi ClearKey.
 */
internal fun buildClearKeyDashSourceFactory(
    dataSourceFactory: DataSource.Factory,
    clearKey: String,
): DashMediaSource.Factory? {
    val pairs = parseClearKeyPairs(clearKey) ?: return null
    val sessionManager = buildClearKeyDrmSessionManager(clearKey) ?: return null
    val parser = ClearKeyDashManifestParser(pairs.map { it.first })
    return DashMediaSource.Factory(dataSourceFactory)
        .setManifestParser(parser)
        .setDrmSessionManagerProvider { sessionManager }
}

private class ClearKeyDashManifestParser(
    private val keyIds: List<String>,
) : DashManifestParser() {
    override fun buildRepresentation(
        representationInfo: DashManifestParser.RepresentationInfo,
        label: String?,
        labels: List<Label>,
        extraDrmSchemeType: String?,
        extraDrmSchemeDatas: ArrayList<DrmInitData.SchemeData>,
        extraInbandEventStreams: ArrayList<Descriptor>,
    ): Representation {
        // Selalu pakai KID dari playlist: buang PSSH ClearKey/Common bawaan manifest
        // (bisa beda KID), lalu suntik Common PSSH dengan KID channel.
        representationInfo.drmSchemeDatas.removeAll { schemeData ->
            schemeData.matches(C.CLEARKEY_UUID) || schemeData.matches(C.COMMON_PSSH_UUID)
        }
        val kids = keyIds.map { UUID.fromString(formatUuid(it)) }.toTypedArray()
        val pssh = PsshAtomUtil.buildPsshAtom(C.COMMON_PSSH_UUID, kids, null)
        representationInfo.drmSchemeDatas.add(
            DrmInitData.SchemeData(C.COMMON_PSSH_UUID, null, MimeTypes.VIDEO_MP4, pssh),
        )
        return super.buildRepresentation(
            representationInfo,
            label,
            labels,
            extraDrmSchemeType,
            extraDrmSchemeDatas,
            extraInbandEventStreams,
        )
    }
}

private fun buildClearKeyLicenseResponse(pairs: List<Pair<String, String>>): ByteArray {
    val keys = JSONArray()
    for ((kidHex, keyHex) in pairs) {
        keys.put(
            JSONObject()
                .put("kty", "oct")
                .put("kid", base64Url(hexToBytes(kidHex)))
                .put("k", base64Url(hexToBytes(keyHex))),
        )
    }
    return JSONObject().put("keys", keys).toString().toByteArray(Charsets.UTF_8)
}

private fun base64Url(bytes: ByteArray): String =
    Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

private fun hexToBytes(hex: String): ByteArray {
    val out = ByteArray(hex.length / 2)
    for (index in out.indices) {
        out[index] = hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
    return out
}

private fun formatUuid(hex: String): String {
    val clean = hex.lowercase()
    return "${clean.substring(0, 8)}-${clean.substring(8, 12)}-${clean.substring(12, 16)}-" +
        "${clean.substring(16, 20)}-${clean.substring(20, 32)}"
}
