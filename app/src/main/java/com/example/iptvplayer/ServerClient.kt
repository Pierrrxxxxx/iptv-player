package com.example.iptvplayer

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal open class ServerException(
    message: String,
    val httpStatus: Int? = null,
    val exceptionClass: String = "ServerException",
    cause: Throwable? = null,
) : Exception(message, cause)

internal class ServerUnauthorizedException : ServerException(
    message = "Token device tidak valid atau sudah dicabut.",
    httpStatus = 401,
    exceptionClass = "ServerUnauthorizedException",
)

internal data class ServerFailureInfo(
    val exceptionClass: String,
    val httpStatus: Int?,
    val message: String,
)

private val bearerTokenPattern = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")

internal fun sanitizeServerErrorText(text: String): String =
    bearerTokenPattern.replace(text, "Bearer <redacted>")

internal fun Throwable.errorClassName(): String =
    javaClass.simpleName.ifBlank { javaClass.name }

internal fun Throwable.toServerFailureInfo(): ServerFailureInfo {
    var current: Throwable? = this
    var server: ServerException? = null
    while (current != null) {
        if (current is ServerException) {
            server = current
            break
        }
        current = current.cause
    }
    val className = server?.exceptionClass?.takeIf { it.isNotBlank() } ?: errorClassName()
    val text = sanitizeServerErrorText(message.orEmpty().trim())
        .ifBlank { "kesalahan tidak dikenal" }
    return ServerFailureInfo(
        exceptionClass = className,
        httpStatus = server?.httpStatus,
        message = text,
    )
}

internal fun formatServerFailure(prefix: String, error: Throwable): String {
    val info = error.toServerFailureInfo()
    val http = info.httpStatus?.let { "HTTP $it" } ?: "HTTP -"
    return "$prefix: ${info.exceptionClass} ($http) - ${info.message}"
}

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

internal class ServerClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun startPair(serverUrl: String, deviceName: String): PairStartInfo = withContext(ioDispatcher) {
        val base = requireHttpsBase(serverUrl)
        val body = JSONObject().put("deviceName", deviceName).toString()
        val response = request(
            method = "POST",
            url = "$base/api/device/pair/start",
            body = body,
            token = null,
        )
        if (response.status != 200) {
            throw ServerException(
                errorMessage(response, "Gagal memulai pairing."),
                httpStatus = response.status,
            )
        }
        val json = parseResponseJson(response)
        val deviceCode = json.optString("deviceCode")
        val userCode = json.optString("userCode")
        if (deviceCode.isBlank() || userCode.isBlank()) {
            throw ServerException(
                "Balasan pairing dari server tidak lengkap.",
                httpStatus = response.status,
            )
        }
        PairStartInfo(
            deviceCode = deviceCode,
            userCode = userCode,
            expiresInSeconds = json.optLong("expiresInSeconds", 300L),
            intervalSeconds = json.optInt("intervalSeconds", 5).coerceAtLeast(1),
        )
    }

    suspend fun pollPair(serverUrl: String, deviceCode: String): PairPollOutcome = withContext(ioDispatcher) {
        val base = requireHttpsBase(serverUrl)
        val body = JSONObject().put("deviceCode", deviceCode).toString()
        val response = request(
            method = "POST",
            url = "$base/api/device/pair/poll",
            body = body,
            token = null,
        )
        val json = parseResponseJson(response)
        if (response.status == 200) {
            when (json.optString("status")) {
                "pending" -> PairPollOutcome.Pending
                "approved" -> {
                    val token = json.optString("deviceToken")
                    val deviceId = json.optString("deviceId")
                    if (token.isBlank() || deviceId.isBlank()) {
                        throw ServerException(
                            "Token device tidak ada di balasan server.",
                            httpStatus = response.status,
                        )
                    }
                    PairPollOutcome.Approved(token, deviceId)
                }
                else -> PairPollOutcome.Denied("invalid_response")
            }
        } else {
            val error = json.optString("error")
            when (error) {
                "expired_token", "already_used" -> PairPollOutcome.Expired(error)
                "access_denied" -> PairPollOutcome.Denied(error)
                "invalid_device_code" -> PairPollOutcome.Denied(error)
                else -> throw ServerException(
                    errorMessage(response, "Polling pairing gagal."),
                    httpStatus = response.status,
                )
            }
        }
    }

    suspend fun fetchSettings(serverUrl: String, token: String, knownVersion: Int): SettingsFetchResult =
        withContext(ioDispatcher) {
            val base = requireHttpsBase(serverUrl)
            val url = if (knownVersion > 0) {
                "$base/api/device/settings?version=$knownVersion"
            } else {
                "$base/api/device/settings"
            }
            val response = request(method = "GET", url = url, body = null, token = token)
            when (response.status) {
                304 -> SettingsFetchResult.NotModified
                401 -> throw ServerUnauthorizedException()
                200 -> {
                    val parsed = parseServerSettings(response.body)
                        ?: throw ServerException(
                            "Format setting dari server tidak valid.",
                            httpStatus = response.status,
                        )
                    SettingsFetchResult.Updated(parsed, response.body)
                }
                else -> throw ServerException(
                    errorMessage(response, "Gagal mengambil setting."),
                    httpStatus = response.status,
                )
            }
        }

    private fun parseResponseJson(response: HttpResponse): JSONObject = try {
        JSONObject(response.body)
    } catch (e: Exception) {
        throw ServerException(
            "Balasan server tidak valid.",
            httpStatus = response.status,
            cause = e,
        )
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
            throw ServerException(
                "URL server tidak valid.",
                exceptionClass = e.errorClassName(),
                cause = e,
            )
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
            throw ServerException(
                "Tidak dapat terhubung ke server. Periksa URL dan koneksi.",
                exceptionClass = e.errorClassName(),
                cause = e,
            )
        } catch (e: RuntimeException) {
            throw ServerException(
                "Permintaan ke server gagal.",
                exceptionClass = e.errorClassName(),
                cause = e,
            )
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
