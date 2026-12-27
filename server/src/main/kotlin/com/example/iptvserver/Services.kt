package com.example.iptvserver

import java.net.URI
import java.util.UUID
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

class OwnerService(private val db: Database) {
    fun seedInitialOwner(username: String, passwordHash: String, now: Long = System.currentTimeMillis()) {
        db.query {
            val existing = OwnersTable.selectAll().where { OwnersTable.username eq username }.singleOrNull()
            if (existing == null) {
                OwnersTable.insert {
                    it[id] = UUID.randomUUID()
                    it[OwnersTable.username] = username
                    it[OwnersTable.passwordHash] = passwordHash
                    it[createdAt] = now
                }
            }
        }
    }

    fun authenticate(username: String, password: String): OwnerRow? {
        val row = db.query {
            OwnersTable.selectAll()
                .where { OwnersTable.username eq username }
                .singleOrNull()
                ?.let {
                    OwnerRow(
                        id = it[OwnersTable.id],
                        username = it[OwnersTable.username],
                        passwordHash = it[OwnersTable.passwordHash],
                    )
                }
        } ?: return null
        if (!Hashing.bcryptVerify(password, row.passwordHash)) return null
        return row
    }
}

sealed interface PollResult {
    data class Pending(val intervalSeconds: Int) : PollResult
    data class Approved(val token: String, val deviceId: String, val settingsVersion: Int) : PollResult
    data class Denied(val reason: String) : PollResult
    data class Expired(val reason: String) : PollResult
}

sealed interface ApproveResult {
    data class Approved(val userCode: String, val deviceName: String) : ApproveResult
    data object NotFound : ApproveResult
    data object Expired : ApproveResult
    data class WrongState(val status: String) : ApproveResult
}

class PairingService(
    private val db: Database,
    private val config: AppConfig,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun start(deviceNameRaw: String): PairStartResponse {
        val now = clock()
        val deviceName = deviceNameRaw.trim().take(64).ifEmpty { "Android TV" }
        val deviceCode = randomToken(32)
        val deviceCodeHash = Hashing.sha256Hex(deviceCode)
        var userCode = generateUserCode()
        var attempts = 0
        while (attempts < 8) {
            val exists = db.query {
                PairingSessionsTable.selectAll()
                    .where { PairingSessionsTable.userCode eq userCode }
                    .any()
            }
            if (!exists) break
            userCode = generateUserCode()
            attempts++
        }
        db.query {
            PairingSessionsTable.insert {
                it[id] = UUID.randomUUID()
                it[PairingSessionsTable.deviceCodeHash] = deviceCodeHash
                it[PairingSessionsTable.userCode] = userCode
                it[PairingSessionsTable.deviceName] = deviceName
                it[status] = "pending"
                it[createdAt] = now
                it[expiresAt] = now + config.pairingTtlSeconds * 1000
            }
        }
        return PairStartResponse(
            deviceCode = deviceCode,
            userCode = formatUserCode(userCode),
            expiresInSeconds = config.pairingTtlSeconds,
            intervalSeconds = config.pollIntervalSeconds,
        )
    }

    fun poll(deviceCode: String): PollResult {
        val code = deviceCode.trim()
        if (code.isEmpty()) return PollResult.Denied("invalid_device_code")
        val hash = Hashing.sha256Hex(code)
        val now = clock()
        return db.query {
            val row = PairingSessionsTable.selectAll()
                .where { PairingSessionsTable.deviceCodeHash eq hash }
                .singleOrNull()
                ?: return@query PollResult.Denied("invalid_device_code")

            val id = row[PairingSessionsTable.id]
            val status = row[PairingSessionsTable.status]
            val expiresAt = row[PairingSessionsTable.expiresAt]

            when (status) {
                "pending" -> {
                    if (now >= expiresAt) {
                        PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                            it[PairingSessionsTable.status] = "expired"
                        }
                        PollResult.Expired("expired_token")
                    } else {
                        PollResult.Pending(config.pollIntervalSeconds)
                    }
                }
                "denied" -> PollResult.Denied("access_denied")
                "expired" -> PollResult.Expired("expired_token")
                "consumed" -> PollResult.Expired("already_used")
                "approved" -> {
                    if (now >= expiresAt) {
                        PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                            it[PairingSessionsTable.status] = "expired"
                        }
                        PollResult.Expired("expired_token")
                    } else {
                        val token = randomToken(32)
                        val deviceId = UUID.randomUUID()
                        DevicesTable.insert {
                            it[DevicesTable.id] = deviceId
                            it[name] = row[PairingSessionsTable.deviceName]
                            it[tokenHash] = Hashing.sha256Hex(token)
                            it[createdAt] = now
                        }
                        PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                            it[PairingSessionsTable.status] = "consumed"
                            it[PairingSessionsTable.consumedAt] = now
                            it[PairingSessionsTable.deviceId] = deviceId
                        }
                        val settingsVersion = SettingsTable.selectAll()
                            .where { SettingsTable.id eq 1 }
                            .single()[SettingsTable.version]
                        PollResult.Approved(token, deviceId.toString(), settingsVersion)
                    }
                }
                else -> PollResult.Expired("expired_token")
            }
        }
    }

    fun approve(userCodeRaw: String): ApproveResult {
        val code = normalizeUserCode(userCodeRaw)
        if (code.length != 8) return ApproveResult.NotFound
        val now = clock()
        return db.query {
            val row = PairingSessionsTable.selectAll()
                .where { PairingSessionsTable.userCode eq code }
                .singleOrNull()
                ?: return@query ApproveResult.NotFound
            val id = row[PairingSessionsTable.id]
            val status = row[PairingSessionsTable.status]
            val expiresAt = row[PairingSessionsTable.expiresAt]
            if (status == "pending" && now >= expiresAt) {
                PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                    it[PairingSessionsTable.status] = "expired"
                }
                return@query ApproveResult.Expired
            }
            if (status != "pending") return@query ApproveResult.WrongState(status)
            PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                it[PairingSessionsTable.status] = "approved"
                it[approvedAt] = now
            }
            ApproveResult.Approved(
                userCode = formatUserCode(code),
                deviceName = row[PairingSessionsTable.deviceName],
            )
        }
    }

    fun deny(userCodeRaw: String): ApproveResult {
        val code = normalizeUserCode(userCodeRaw)
        if (code.length != 8) return ApproveResult.NotFound
        val now = clock()
        return db.query {
            val row = PairingSessionsTable.selectAll()
                .where { PairingSessionsTable.userCode eq code }
                .singleOrNull()
                ?: return@query ApproveResult.NotFound
            val id = row[PairingSessionsTable.id]
            val status = row[PairingSessionsTable.status]
            if (status == "pending" && now >= row[PairingSessionsTable.expiresAt]) {
                PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                    it[PairingSessionsTable.status] = "expired"
                }
                return@query ApproveResult.Expired
            }
            if (status != "pending") return@query ApproveResult.WrongState(status)
            PairingSessionsTable.update({ PairingSessionsTable.id eq id }) {
                it[PairingSessionsTable.status] = "denied"
            }
            ApproveResult.Approved(formatUserCode(code), row[PairingSessionsTable.deviceName])
        }
    }

    fun listRecent(limit: Int = 20): List<PairingSessionRow> = db.query {
        PairingSessionsTable.selectAll()
            .orderBy(PairingSessionsTable.createdAt, org.jetbrains.exposed.sql.SortOrder.DESC)
            .limit(limit)
            .map {
                PairingSessionRow(
                    id = it[PairingSessionsTable.id],
                    userCode = formatUserCode(it[PairingSessionsTable.userCode]),
                    deviceName = it[PairingSessionsTable.deviceName],
                    status = it[PairingSessionsTable.status],
                    createdAt = it[PairingSessionsTable.createdAt],
                    expiresAt = it[PairingSessionsTable.expiresAt],
                    approvedAt = it[PairingSessionsTable.approvedAt],
                    consumedAt = it[PairingSessionsTable.consumedAt],
                )
            }
    }
}

class DeviceService(
    private val db: Database,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun authenticate(token: String?): DeviceRow? {
        if (token.isNullOrBlank()) return null
        val hash = Hashing.sha256Hex(token.trim())
        return db.query {
            DevicesTable.selectAll()
                .where { DevicesTable.tokenHash eq hash }
                .singleOrNull()
                ?.takeIf { it[DevicesTable.revokedAt] == null }
                ?.let {
                    DeviceRow(
                        id = it[DevicesTable.id],
                        name = it[DevicesTable.name],
                        createdAt = it[DevicesTable.createdAt],
                        lastSeenAt = it[DevicesTable.lastSeenAt],
                        revokedAt = it[DevicesTable.revokedAt],
                    )
                }
        }
    }

    fun touch(deviceId: UUID) {
        val now = clock()
        db.query {
            DevicesTable.update({ DevicesTable.id eq deviceId }) {
                it[lastSeenAt] = now
            }
        }
    }

    fun list(): List<DeviceRow> = db.query {
        DevicesTable.selectAll()
            .orderBy(DevicesTable.createdAt, org.jetbrains.exposed.sql.SortOrder.DESC)
            .map {
                DeviceRow(
                    id = it[DevicesTable.id],
                    name = it[DevicesTable.name],
                    createdAt = it[DevicesTable.createdAt],
                    lastSeenAt = it[DevicesTable.lastSeenAt],
                    revokedAt = it[DevicesTable.revokedAt],
                )
            }
    }

    fun revoke(deviceIdRaw: String): Boolean {
        val deviceId = try {
            UUID.fromString(deviceIdRaw)
        } catch (e: Exception) {
            return false
        }
        val now = clock()
        return db.query {
            val exists = DevicesTable.selectAll()
                .where { DevicesTable.id eq deviceId }
                .any()
            if (!exists) return@query false
            DevicesTable.update({ DevicesTable.id eq deviceId and DevicesTable.revokedAt.isNull() }) {
                it[revokedAt] = now
            }
            true
        }
    }
}

class SettingsService(private val db: Database) {
    fun get(): SettingsPayload = db.query {
        val row = SettingsTable.selectAll().where { SettingsTable.id eq 1 }.single()
        SettingsPayload(
            version = row[SettingsTable.version],
            playlists = row[SettingsTable.playlists],
            updatedAt = row[SettingsTable.updatedAt],
        )
    }

    fun updatePlaylists(rawPlaylists: List<PlaylistDto>): SettingsPayload {
        val cleaned = validatePlaylists(rawPlaylists)
        val now = System.currentTimeMillis()
        return db.query {
            val row = SettingsTable.selectAll()
                .where { SettingsTable.id eq 1 }
                .forUpdate()
                .single()
            val newVersion = row[SettingsTable.version] + 1
            SettingsTable.update({ SettingsTable.id eq 1 }) {
                it[version] = newVersion
                it[playlists] = cleaned
                it[updatedAt] = now
            }
            SettingsPayload(newVersion, cleaned, now)
        }
    }

    companion object {
        fun validatePlaylists(input: List<PlaylistDto>): List<PlaylistDto> {
            require(input.size <= 100) { "Terlalu banyak playlist (maksimal 100)." }
            val seenIds = mutableSetOf<String>()
            return input.mapIndexed { index, item ->
                val id = item.id.trim().ifEmpty { UUID.randomUUID().toString() }
                require(id.length <= 100) { "ID playlist terlalu panjang." }
                require(seenIds.add(id)) { "ID playlist duplikat." }
                val name = item.name.trim().ifEmpty { "Playlist ${index + 1}" }
                require(name.length <= 100) { "Nama playlist terlalu panjang (maksimal 100 karakter)." }
                val url = item.url.trim()
                require(url.length <= 2048) { "URL playlist terlalu panjang." }
                validatePlaylistUrl(url)?.let { throw IllegalArgumentException("Playlist '${name}': $it") }
                PlaylistDto(id = id, name = name, url = url)
            }
        }

        fun validatePlaylistUrl(raw: String): String? {
            if (raw.isBlank()) return "URL tidak boleh kosong."
            val uri = try {
                URI(raw)
            } catch (e: Exception) {
                return "Format URL tidak valid."
            }
            val scheme = uri.scheme?.lowercase()
            if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) {
                return "URL harus diawali http:// atau https://."
            }
            return null
        }
    }
}
