package com.example.iptvserver

import kotlinx.serialization.Serializable

@Serializable
data class PlaylistDto(
    val id: String,
    val name: String,
    val url: String,
)

@Serializable
data class SettingsPayload(
    val version: Int,
    val playlists: List<PlaylistDto>,
    val updatedAt: Long,
)

@Serializable
data class PairStartRequest(val deviceName: String = "Android TV")

@Serializable
data class PairStartResponse(
    val deviceCode: String,
    val userCode: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Int,
)

@Serializable
data class PairPollRequest(val deviceCode: String)

@Serializable
data class PairPollResponse(
    val status: String,
    val deviceToken: String? = null,
    val deviceId: String? = null,
    val settingsVersion: Int? = null,
)

@Serializable
data class SettingsResponse(
    val version: Int,
    val playlists: List<PlaylistDto>,
    val updatedAt: Long,
)

@Serializable
data class ErrorResponse(val error: String)

data class OwnerRow(val id: java.util.UUID, val username: String, val passwordHash: String)

data class DeviceRow(
    val id: java.util.UUID,
    val name: String,
    val createdAt: Long,
    val lastSeenAt: Long?,
    val revokedAt: Long?,
)

data class PairingSessionRow(
    val id: java.util.UUID,
    val userCode: String,
    val deviceName: String,
    val status: String,
    val createdAt: Long,
    val expiresAt: Long,
    val approvedAt: Long?,
    val consumedAt: Long?,
)
