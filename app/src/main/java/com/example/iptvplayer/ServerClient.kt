package com.example.iptvplayer

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

internal class ServerException(message: String) : Exception(message)
internal class ServerUnauthorizedException : Exception("Token device tidak valid atau sudah dicabut.")

internal data class PairStartInfo(
    val deviceCode: String,
    val userCode: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Int,
)

internal sealed interface PairPollOutcome {
    data object Pending : PairPollOutcome
    data class Approved(val token: String, val deviceId: String) : PairPollOutcome
    data class Denied(val reason: String) : PairPollOutcome
    data class Expired(val reason: String) : PairPollOutcome
}

internal sealed interface SettingsFetchResult {
    data object NotModified : SettingsFetchResult
    data class Updated(val settings: ServerSettings, val rawJson: String) : SettingsFetchResult
}

internal class ServerClient {
    fun startPair(serverUrl: String, deviceName: String): PairStartInfo {
        val base = requireHttpsBase(serverUrl)
        val body = JSONObject().put("deviceName", deviceName).toString()
        val response = request(
            method = "POST",
            url = "$base/api/device/pair/start",
            body = body,
            token = null,
        )
        if (response.status != 200) {
            throw ServerException(errorMessage(response, "Gagal memulai pairing (HTTP ${response.status})."))
        }
        val json = try {
            JSONObject(response.body)
        } catch (e: Exception) {
            throw ServerException("Balasan server tidak valid.")
        }
        val deviceCode = json.optString("deviceCode")
        val userCode = json.optString("userCode")
        if (deviceCode.isBlank() || userCode.isBlank()) {
            throw ServerException("Balasan pairing dari server tidak lengkap.")
        }
        return PairStartInfo(
            deviceCode = deviceCode,
            userCode = userCode,
            expiresInSeconds = json.optLong("expiresInSeconds", 300L),
            intervalSeconds = json.optInt("intervalSeconds", 5).coerceAtLeast(1),
        )
    }

    fun pollPair(serverUrl: String, deviceCode: String): PairPollOutcome {
        val base = requireHttpsBase(serverUrl)
        val body = JSONObject().put("deviceCode", deviceCode).toString()
        val response = request(
            method = "POST",
            url = "$base/api/device/pair/poll",
            body = body,
            token = null,
        )
        val json = try {
            JSONObject(response.body)
        } catch (e: Exception) {
            throw ServerException("Balasan server tidak valid.")
        }
        if (response.status == 200) {
            return when (json.optString("status")) {
                "pending" -> PairPollOutcome.Pending
                "approved" -> {
                    val token = json.optString("deviceToken")
                    val deviceId = json.optString("deviceId")
                    if (token.isBlank() || deviceId.isBlank()) {
                        throw ServerException("Token device tidak ada di balasan server.")
                    }
                    PairPollOutcome.Approved(token, deviceId)
                }
                else -> PairPollOutcome.Denied("invalid_response")
            }
        }
        val error = json.optString("error")
        return when (error) {
            "expired_token", "already_used" -> PairPollOutcome.Expired(error)
            "access_denied" -> PairPollOutcome.Denied(error)
            "invalid_device_code" -> PairPollOutcome.Denied(error)
            else -> throw ServerException(errorMessage(response, "Polling pairing gagal (HTTP ${response.status})."))
        }
    }

    fun fetchSettings(serverUrl: String, token: String, knownVersion: Int): SettingsFetchResult {
        val base = requireHttpsBase(serverUrl)
        val url = if (knownVersion > 0) {
            "$base/api/device/settings?version=$knownVersion"
        } else {
            "$base/api/device/settings"
        }
        val response = request(method = "GET", url = url, body = null, token = token)
        return when (response.status) {
            304 -> SettingsFetchResult.NotModified
            401 -> throw ServerUnauthorizedException()
            200 -> {
                val parsed = parseServerSettings(response.body)
                    ?: throw ServerException("Format setting dari server tidak valid.")
                SettingsFetchResult.Updated(parsed, response.body)
            }
            else -> throw ServerException(errorMessage(response, "Gagal mengambil setting (HTTP ${response.status})."))
        }
    }

    private fun requireHttpsBase(serverUrl: String): String {
        validateServerUrl(serverUrl)?.let { throw ServerException(it) }
        return normalizeServerUrl(serverUrl)
    }

    private fun errorMessage(response: HttpResponse, fallback: String): String {
        return try {
            val error = JSONObject(response.body).optString("error")
            if (error.isBlank()) fallback else "$fallback ($error)"
        } catch (e: Exception) {
            fallback
        }
    }

    private data class HttpResponse(val status: Int, val body: String)

    private fun request(method: String, url: String, body: String?, token: String?): HttpResponse {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw ServerException("URL server tidak valid.")
        }
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "IptvPlayer/2.0")
        if (token != null) {
            connection.setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val builder = StringBuilder()
                val buffer = CharArray(4096)
                var total = 0
                while (true) {
                    val read = reader.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_RESPONSE_CHARS) throw ServerException("Balasan server terlalu besar.")
                    builder.append(buffer, 0, read)
                }
                builder.toString()
            }.orEmpty()
            return HttpResponse(status, text)
        } catch (e: ServerException) {
            throw e
        } catch (e: IOException) {
            throw ServerException("Tidak dapat terhubung ke server. Periksa URL dan koneksi.")
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_RESPONSE_CHARS = 512 * 1024
    }
}
