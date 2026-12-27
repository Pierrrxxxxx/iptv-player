package com.example.iptvserver

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

data class RateLimits(
    val loginAttempts: Int = 10,
    val loginWindowSeconds: Long = 900,
    val pairStartAttempts: Int = 10,
    val pairStartWindowSeconds: Long = 60,
    val pollAttempts: Int = 120,
    val pollWindowSeconds: Long = 60,
    val approveCodeAttempts: Int = 10,
    val approveCodeWindowSeconds: Long = 300,
)

data class AppConfig(
    val port: Int,
    val databaseUrl: String,
    val databaseUser: String?,
    val databasePassword: String?,
    val ownerUsername: String,
    val ownerPasswordHash: String,
    val sessionSecret: String,
    val pairingTtlSeconds: Long = 300,
    val pollIntervalSeconds: Int = 5,
    val rateLimits: RateLimits = RateLimits(),
)

data class ParsedDatabaseUrl(
    val jdbcUrl: String,
    val username: String?,
    val password: String?,
)

fun parseDatabaseUrl(raw: String): ParsedDatabaseUrl {
    val trimmed = raw.trim()
    if (trimmed.startsWith("jdbc:postgresql://")) {
        return ParsedDatabaseUrl(trimmed, null, null)
    }
    require(trimmed.startsWith("postgres://") || trimmed.startsWith("postgresql://")) {
        "DATABASE_URL must start with postgres:// or postgresql:// (or be a jdbc:postgresql:// URL)."
    }
    val normalized = if (trimmed.startsWith("postgres://")) {
        "postgresql://" + trimmed.removePrefix("postgres://")
    } else {
        trimmed
    }
    val uri = URI(normalized)
    val host = uri.host ?: error("DATABASE_URL has no host")
    val port = if (uri.port > 0) uri.port else 5432
    val database = uri.path?.removePrefix("/")?.takeIf { it.isNotEmpty() }
        ?: error("DATABASE_URL has no database name")

    var username: String? = null
    var password: String? = null
    val userInfo = uri.rawUserInfo
    if (!userInfo.isNullOrEmpty()) {
        val separator = userInfo.indexOf(':')
        if (separator >= 0) {
            username = decodeUrl(userInfo.substring(0, separator))
            password = decodeUrl(userInfo.substring(separator + 1))
        } else {
            username = decodeUrl(userInfo)
        }
    }

    val query = buildList {
        uri.rawQuery?.split('&')?.filter { it.isNotEmpty() }?.forEach { pair ->
            val key = pair.substringBefore('=')
            val value = decodeUrl(pair.substringAfter('=', ""))
            // Keep sslmode and other libpq params, drop credentials from query.
            if (key != "user" && key != "password") {
                add("$key=${encodeUrl(value)}")
            }
        }
    }.joinToString("&")

    val jdbc = buildString {
        append("jdbc:postgresql://")
        append(host)
        append(':')
        append(port)
        append('/')
        append(database)
        if (query.isNotEmpty()) {
            append('?')
            append(query)
        }
    }
    return ParsedDatabaseUrl(jdbc, username, password)
}

private fun decodeUrl(value: String): String = URLDecoder.decode(value, Charsets.UTF_8)
private fun encodeUrl(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

fun loadConfigFromEnv(env: Map<String, String> = System.getenv()): AppConfig {
    val missing = mutableListOf<String>()
    fun required(name: String): String {
        val value = env[name]?.trim()
        if (value.isNullOrEmpty()) {
            missing += name
            return ""
        }
        return value
    }

    val portRaw = env["PORT"]?.trim()?.takeIf { it.isNotEmpty() } ?: "8080"
    val port = portRaw.toIntOrNull() ?: error("PORT must be an integer, got '$portRaw'")

    // Altare Postgres connection: DATABASE_URL (preferred) or PGHOST/PGPORT/PGUSER/PGPASSWORD/PGDATABASE/PGSSLMODE.
    val databaseRaw = env["DATABASE_URL"]?.trim()?.takeIf { it.isNotEmpty() }
        ?: run {
            val pgHost = env["PGHOST"]?.trim().orEmpty()
            val pgUser = env["PGUSER"]?.trim().orEmpty()
            val pgPassword = env["PGPASSWORD"]?.trim().orEmpty()
            val pgDatabase = env["PGDATABASE"]?.trim().orEmpty()
            val pgPort = env["PGPORT"]?.trim()?.takeIf { it.isNotEmpty() } ?: "5432"
            val sslMode = env["PGSSLMODE"]?.trim()?.takeIf { it.isNotEmpty() } ?: "require"
            if (pgHost.isNotEmpty() && pgUser.isNotEmpty() && pgDatabase.isNotEmpty()) {
                "postgresql://${encodeUrl(pgUser)}:${encodeUrl(pgPassword)}@$pgHost:$pgPort/$pgDatabase?sslmode=$sslMode"
            } else {
                missing += "DATABASE_URL (or PGHOST/PGPORT/PGUSER/PGPASSWORD/PGDATABASE/PGSSLMODE)"
                null
            }
        }

    val ownerUsername = required("OWNER_USERNAME")
    val ownerPasswordHash = required("OWNER_PASSWORD_HASH")
    val sessionSecret = required("SESSION_SECRET")

    if (missing.isNotEmpty()) {
        error("Missing required environment variables: ${missing.joinToString(", ")}")
    }
    require(ownerPasswordHash.startsWith("\$2")) {
        "OWNER_PASSWORD_HASH must be a bcrypt hash (starting with \$2a\$, \$2b\$ or \$2y\$)."
    }
    require(sessionSecret.length >= 32) {
        "SESSION_SECRET must be at least 32 characters."
    }

    val parsed = parseDatabaseUrl(databaseRaw!!)
    val ttl = env["PAIRING_TTL_SECONDS"]?.trim()?.takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 300L
    require(ttl in 30..3600) { "PAIRING_TTL_SECONDS must be between 30 and 3600." }

    return AppConfig(
        port = port,
        databaseUrl = parsed.jdbcUrl,
        databaseUser = parsed.username,
        databasePassword = parsed.password,
        ownerUsername = ownerUsername,
        ownerPasswordHash = ownerPasswordHash,
        sessionSecret = sessionSecret,
        pairingTtlSeconds = ttl,
    )
}

fun randomToken(bytes: Int = 32): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also { java.security.SecureRandom().nextBytes(it) })

fun generateUserCode(random: java.security.SecureRandom = java.security.SecureRandom()): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    return buildString(8) {
        repeat(8) { append(alphabet[random.nextInt(alphabet.length)]) }
    }
}

fun formatUserCode(code: String): String = "${code.take(4)}-${code.drop(4)}"

fun normalizeUserCode(input: String): String =
    input.uppercase().filter { it.isLetterOrDigit() }
