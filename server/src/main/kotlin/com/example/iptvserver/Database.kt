package com.example.iptvserver

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import javax.sql.DataSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.json.jsonb
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.Database as ExposedDatabase

object OwnersTable : Table("owners") {
    val id = uuid("id")
    val username = text("username")
    val passwordHash = text("password_hash")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object DevicesTable : Table("devices") {
    val id = uuid("id")
    val name = text("name")
    val tokenHash = text("token_hash")
    val createdAt = long("created_at")
    val lastSeenAt = long("last_seen_at").nullable()
    val revokedAt = long("revoked_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object PairingSessionsTable : Table("pairing_sessions") {
    val id = uuid("id")
    val deviceCodeHash = text("device_code_hash")
    val userCode = text("user_code")
    val deviceName = text("device_name")
    val status = text("status")
    val createdAt = long("created_at")
    val expiresAt = long("expires_at")
    val approvedAt = long("approved_at").nullable()
    val consumedAt = long("consumed_at").nullable()
    val deviceId = uuid("device_id").nullable()
    override val primaryKey = PrimaryKey(id)
}

object SettingsTable : Table("settings") {
    val id = integer("id")
    val version = integer("version")
    val playlists = jsonb<List<PlaylistDto>>("playlists", Json, ListSerializer(PlaylistDto.serializer()))
    val updatedAt = long("updated_at")
    override val primaryKey = PrimaryKey(id)
}

class Database(private val dataSource: DataSource) : AutoCloseable {
    fun <T> query(block: () -> T): T = transaction { block() }

    override fun close() {
        (dataSource as? HikariDataSource)?.close()
    }
}

fun createDatabase(config: AppConfig): Database {
    val hikari = HikariConfig().apply {
        jdbcUrl = config.databaseUrl
        config.databaseUser?.let { username = it }
        config.databasePassword?.let { password = it }
        maximumPoolSize = 5
        minimumIdle = 1
        isAutoCommit = false
        transactionIsolation = "TRANSACTION_READ_COMMITTED"
    }
    val dataSource = HikariDataSource(hikari)
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .load()
        .migrate()
    ExposedDatabase.connect(dataSource)
    return Database(dataSource)
}
