package com.example.iptvserver

import at.favre.lib.crypto.bcrypt.BCrypt
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Hashing {
    private val hex = "0123456789abcdef".toCharArray()

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val v = byte.toInt() and 0xFF
                append(hex[v ushr 4])
                append(hex[v and 0x0F])
            }
        }
    }

    fun bcryptHash(password: String): String =
        BCrypt.withDefaults().hashToString(12, password.toCharArray())

    fun bcryptVerify(password: String, hash: String): Boolean =
        try {
            BCrypt.verifyer().verify(password.toCharArray(), hash).verified
        } catch (e: Exception) {
            false
        }
}

class SessionManager(secret: String) {
    private val key = SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")
    private val random = SecureRandom()

    private fun hmac(value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        val bytes = mac.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun createSession(ownerId: UUID, nowMillis: Long, ttlSeconds: Long): String {
        val expires = (nowMillis / 1000) + ttlSeconds
        val payload = "$ownerId.$expires"
        return "$payload.${hmac("session:$payload")}"
    }

    fun verifySession(value: String?, nowMillis: Long): UUID? {
        if (value.isNullOrBlank()) return null
        val parts = value.split('.')
        if (parts.size != 3) return null
        val payload = "${parts[0]}.${parts[1]}"
        val expected = hmac("session:$payload")
        if (!MessageDigest.isEqual(expected.toByteArray(), parts[2].toByteArray())) return null
        val expires = parts[1].toLongOrNull() ?: return null
        if (expires <= nowMillis / 1000) return null
        return try {
            UUID.fromString(parts[0])
        } catch (e: Exception) {
            null
        }
    }

    fun csrfForSession(sessionValue: String): String = hmac("csrf:$sessionValue")

    fun verifyCsrf(sessionValue: String, token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val expected = csrfForSession(sessionValue)
        return MessageDigest.isEqual(expected.toByteArray(), token.toByteArray())
    }

    fun newCsrfCookieValue(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun constantTimeEquals(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        return MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }
}

class RateLimiter(private val limit: Int, private val windowMillis: Long) {
    private val hits = ConcurrentHashMap<String, ArrayDeque<Long>>()

    @Synchronized
    fun allow(key: String, nowMillis: Long): Boolean {
        val queue = hits.getOrPut(key) { ArrayDeque() }
        while (queue.isNotEmpty() && nowMillis - queue.first() >= windowMillis) {
            queue.removeFirst()
        }
        if (queue.size >= limit) return false
        queue.addLast(nowMillis)
        return true
    }

    fun reset() {
        hits.clear()
    }
}

class RateLimiters(limits: RateLimits) {
    val login = RateLimiter(limits.loginAttempts, limits.loginWindowSeconds * 1000)
    val pairStart = RateLimiter(limits.pairStartAttempts, limits.pairStartWindowSeconds * 1000)
    val poll = RateLimiter(limits.pollAttempts, limits.pollWindowSeconds * 1000)
    val approveCode = RateLimiter(limits.approveCodeAttempts, limits.approveCodeWindowSeconds * 1000)
}
