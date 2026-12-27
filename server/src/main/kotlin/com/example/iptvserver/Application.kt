package com.example.iptvserver

import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.util.UUID
import kotlinx.serialization.json.Json

class AppDependencies(
    val config: AppConfig,
    val db: Database,
    val owners: OwnerService,
    val pairing: PairingService,
    val devices: DeviceService,
    val settings: SettingsService,
    val sessions: SessionManager,
    val limiters: RateLimiters,
    val clock: () -> Long = { System.currentTimeMillis() },
)

fun buildDependencies(config: AppConfig, clock: () -> Long = { System.currentTimeMillis() }): AppDependencies {
    val db = createDatabase(config)
    val owners = OwnerService(db)
    owners.seedInitialOwner(config.ownerUsername, config.ownerPasswordHash, clock())
    return AppDependencies(
        config = config,
        db = db,
        owners = owners,
        pairing = PairingService(db, config, clock),
        devices = DeviceService(db, clock),
        settings = SettingsService(db),
        sessions = SessionManager(config.sessionSecret),
        limiters = RateLimiters(config.rateLimits),
        clock = clock,
    )
}

fun main() {
    val config = loadConfigFromEnv()
    val deps = buildDependencies(config)
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        module(deps)
    }.start(wait = true)
}

private const val SESSION_COOKIE = "iptv_session"
private const val CSRF_COOKIE = "iptv_csrf"

fun Application.module(deps: AppDependencies) {
    install(DefaultHeaders)
    install(CallLogging)
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
    }
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            if (call.request.local.uri.startsWith("/api/")) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse(cause.message ?: "invalid_request"))
            } else {
                call.respondText(cause.message ?: "Bad request", status = HttpStatusCode.BadRequest)
            }
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error", cause)
            if (call.request.local.uri.startsWith("/api/")) {
                call.respond(HttpStatusCode.InternalServerError, ErrorResponse("server_error"))
            } else {
                call.respondText("Terjadi kesalahan server.", status = HttpStatusCode.InternalServerError)
            }
        }
    }

    fun clientIp(call: ApplicationCall): String =
        call.request.headers["X-Forwarded-For"]?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: call.request.local.remoteAddress

    fun isHttps(call: ApplicationCall): Boolean =
        call.request.headers["X-Forwarded-Proto"]?.equals("https", ignoreCase = true) == true ||
            call.request.local.scheme == "https"

    fun appendCookie(call: ApplicationCall, name: String, value: String, maxAgeSeconds: Int?, httpOnly: Boolean, callSecure: Boolean) {
        call.response.cookies.append(
            Cookie(
                name = name,
                value = value,
                maxAge = maxAgeSeconds,
                path = "/",
                secure = callSecure,
                httpOnly = httpOnly,
                extensions = mapOf("SameSite" to "Lax"),
            ),
        )
    }

    suspend fun redirect(call: ApplicationCall, location: String) {
        call.response.headers.append(HttpHeaders.Location, location)
        call.respond(HttpStatusCode.SeeOther)
    }

    fun sessionValue(call: ApplicationCall): String? = call.request.cookies[SESSION_COOKIE]

    fun currentOwnerId(call: ApplicationCall): UUID? =
        deps.sessions.verifySession(sessionValue(call), deps.clock())

    suspend fun requireOwnerOrRedirect(call: ApplicationCall): UUID? {
        val ownerId = currentOwnerId(call)
        if (ownerId == null) {
            redirect(call, "/login")
        }
        return ownerId
    }

    routing {

        get("/healthz") {
            call.respondText("ok")
        }

        route("/api/device") {
            post("/pair/start") {
                val ip = clientIp(call)
                if (!deps.limiters.pairStart.allow(ip, deps.clock())) {
                    call.response.headers.append(HttpHeaders.RetryAfter, "60")
                    call.respond(HttpStatusCode.TooManyRequests, ErrorResponse("rate_limited"))
                    return@post
                }
                val request = try {
                    call.receive<PairStartRequest>()
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse("invalid_request"))
                    return@post
                }
                call.respond(HttpStatusCode.OK, deps.pairing.start(request.deviceName))
            }

            post("/pair/poll") {
                val ip = clientIp(call)
                if (!deps.limiters.poll.allow(ip, deps.clock())) {
                    call.response.headers.append(HttpHeaders.RetryAfter, "60")
                    call.respond(HttpStatusCode.TooManyRequests, ErrorResponse("rate_limited"))
                    return@post
                }
                val request = try {
                    call.receive<PairPollRequest>()
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse("invalid_request"))
                    return@post
                }
                when (val result = deps.pairing.poll(request.deviceCode)) {
                    is PollResult.Pending -> call.respond(HttpStatusCode.OK, PairPollResponse(status = "pending"))
                    is PollResult.Approved -> call.respond(
                        HttpStatusCode.OK,
                        PairPollResponse(
                            status = "approved",
                            deviceToken = result.token,
                            deviceId = result.deviceId,
                            settingsVersion = result.settingsVersion,
                        ),
                    )
                    is PollResult.Denied -> call.respond(HttpStatusCode.BadRequest, ErrorResponse(result.reason))
                    is PollResult.Expired -> call.respond(HttpStatusCode.BadRequest, ErrorResponse(result.reason))
                }
            }

            get("/settings") {
                val header = call.request.headers[HttpHeaders.Authorization].orEmpty()
                val token = if (header.startsWith("Bearer ", ignoreCase = true)) header.substring(7).trim() else null
                val device = deps.devices.authenticate(token)
                if (device == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorResponse("invalid_token"))
                    return@get
                }
                deps.devices.touch(device.id)
                val current = deps.settings.get()
                val knownFromQuery = call.request.queryParameters["version"]?.toIntOrNull()
                val knownFromEtag = call.request.headers[HttpHeaders.IfNoneMatch]
                    ?.trim()
                    ?.removePrefix("W/")
                    ?.trim('"')
                    ?.removePrefix("v")
                    ?.toIntOrNull()
                val known = knownFromQuery ?: knownFromEtag
                if (known != null && known == current.version) {
                    call.respond(HttpStatusCode.NotModified)
                    return@get
                }
                call.response.headers.append(HttpHeaders.ETag, "\"v${current.version}\"")
                call.respond(
                    HttpStatusCode.OK,
                    SettingsResponse(
                        version = current.version,
                        playlists = current.playlists,
                        updatedAt = current.updatedAt,
                    ),
                )
            }
        }

        get("/login") {
            if (currentOwnerId(call) != null) {
                redirect(call, "/")
                return@get
            }
            var csrf = call.request.cookies[CSRF_COOKIE]
            if (csrf.isNullOrBlank()) {
                csrf = deps.sessions.newCsrfCookieValue()
                appendCookie(call, CSRF_COOKIE, csrf, null, httpOnly = true, callSecure = isHttps(call))
            }
            call.respondText(renderLogin(null, csrf), io.ktor.http.ContentType.Text.Html)
        }

        post("/login") {
            val params = call.receiveParameters()
            val cookieCsrf = call.request.cookies[CSRF_COOKIE]
            val formCsrf = params["csrf"]
            var csrf = cookieCsrf
            if (csrf.isNullOrBlank()) {
                csrf = deps.sessions.newCsrfCookieValue()
                appendCookie(call, CSRF_COOKIE, csrf, null, httpOnly = true, callSecure = isHttps(call))
            }
            if (!deps.sessions.constantTimeEquals(csrf, formCsrf)) {
                call.respondText(renderLogin("Sesi form kedaluwarsa. Coba lagi.", csrf), io.ktor.http.ContentType.Text.Html, HttpStatusCode.BadRequest)
                return@post
            }
            val ip = clientIp(call)
            val limiterKey = "login:$ip"
            if (!deps.limiters.login.allow(limiterKey, deps.clock())) {
                call.response.headers.append(HttpHeaders.RetryAfter, "900")
                call.respondText(renderLogin("Terlalu banyak percobaan login. Coba lagi nanti.", csrf), io.ktor.http.ContentType.Text.Html, HttpStatusCode.TooManyRequests)
                return@post
            }
            val username = params["username"]?.trim().orEmpty()
            val password = params["password"].orEmpty()
            val owner = deps.owners.authenticate(username, password)
            if (owner == null) {
                call.respondText(renderLogin("Username atau password salah.", csrf), io.ktor.http.ContentType.Text.Html, HttpStatusCode.Unauthorized)
                return@post
            }
            val session = deps.sessions.createSession(owner.id, deps.clock(), 7 * 24 * 3600L)
            appendCookie(call, SESSION_COOKIE, session, 7 * 24 * 3600, httpOnly = true, callSecure = isHttps(call))
            redirect(call, "/")
        }

        post("/logout") {
            val session = sessionValue(call)
            val params = call.receiveParameters()
            if (session != null && deps.sessions.verifyCsrf(session, params["csrf"])) {
                appendCookie(call, SESSION_COOKIE, "", 0, httpOnly = true, callSecure = isHttps(call))
            }
            redirect(call, "/login")
        }

        get("/") {
            val ownerId = requireOwnerOrRedirect(call) ?: return@get
            val session = sessionValue(call)!!
            val csrf = deps.sessions.csrfForSession(session)
            val msg = call.request.queryParameters["msg"]
            val (text, isError) = dashboardMessage(msg)
            call.respondText(
                renderDashboard(
                    csrfToken = csrf,
                    devices = deps.devices.list(),
                    sessions = deps.pairing.listRecent(),
                    message = text,
                    messageIsError = isError,
                ),
                io.ktor.http.ContentType.Text.Html,
            )
        }

        post("/pair/approve") {
            requireOwnerOrRedirect(call) ?: return@post
            val session = sessionValue(call)!!
            val params = call.receiveParameters()
            if (!deps.sessions.verifyCsrf(session, params["csrf"])) {
                redirect(call, "/?msg=csrf")
                return@post
            }
            val ip = clientIp(call)
            if (!deps.limiters.approveCode.allow("approve:$ip", deps.clock())) {
                call.response.headers.append(HttpHeaders.RetryAfter, "300")
                call.respondText("Terlalu banyak percobaan kode. Coba lagi nanti.", status = HttpStatusCode.TooManyRequests)
                return@post
            }
            val userCode = params["userCode"].orEmpty()
            val action = params["action"] ?: "approve"
            val result = if (action == "deny") deps.pairing.deny(userCode) else deps.pairing.approve(userCode)
            val msg = when (result) {
                is ApproveResult.Approved -> if (action == "deny") "denied" else "approved"
                is ApproveResult.NotFound -> "notfound"
                is ApproveResult.Expired -> "expired"
                is ApproveResult.WrongState -> "state"
            }
            redirect(call, "/?msg=$msg")
        }

        post("/devices/revoke") {
            requireOwnerOrRedirect(call) ?: return@post
            val session = sessionValue(call)!!
            val params = call.receiveParameters()
            if (!deps.sessions.verifyCsrf(session, params["csrf"])) {
                redirect(call, "/?msg=csrf")
                return@post
            }
            val ok = deps.devices.revoke(params["id"].orEmpty())
            redirect(call, if (ok) "/?msg=revoked" else "/?msg=notfound")
        }

        get("/playlists") {
            requireOwnerOrRedirect(call) ?: return@get
            val session = sessionValue(call)!!
            val csrf = deps.sessions.csrfForSession(session)
            val current = deps.settings.get()
            val msg = call.request.queryParameters["msg"]
            val message = if (msg == "saved") "Playlist tersimpan. Versi setting naik ke v${current.version}." else null
            call.respondText(
                renderPlaylists(csrf, current.playlists, current.version, message, false),
                io.ktor.http.ContentType.Text.Html,
            )
        }

        post("/playlists") {
            requireOwnerOrRedirect(call) ?: return@post
            val session = sessionValue(call)!!
            val params = call.receiveParameters()
            if (!deps.sessions.verifyCsrf(session, params["csrf"])) {
                redirect(call, "/playlists?msg=csrf")
                return@post
            }
            val ids = params.getAll("playlistId").orEmpty()
            val names = params.getAll("playlistName").orEmpty()
            val urls = params.getAll("playlistUrl").orEmpty()
            val deleted = params.getAll("delete").orEmpty().toSet()
            val count = maxOf(ids.size, names.size, urls.size)
            val submitted = mutableListOf<PlaylistDto>()
            var error: String? = null
            for (i in 0 until count) {
                if (i.toString() in deleted) continue
                val id = ids.getOrNull(i)?.trim().orEmpty()
                val name = names.getOrNull(i)?.trim().orEmpty()
                val url = urls.getOrNull(i)?.trim().orEmpty()
                if (id.isEmpty() && name.isEmpty() && url.isEmpty()) continue
                // Existing row with cleared URL is a validation error, not a silent delete.
                if (id.isNotEmpty() && url.isEmpty() && name.isEmpty()) {
                    error = "Nama dan URL playlist tidak boleh kosong. Centang 'Hapus playlist ini' untuk menghapus."
                }
                submitted += PlaylistDto(id = id, name = name, url = url)
            }
            val current = deps.settings.get()
            val csrf = deps.sessions.csrfForSession(session)
            if (error != null) {
                call.respondText(
                    renderPlaylists(csrf, submitted, current.version, error, true),
                    io.ktor.http.ContentType.Text.Html,
                    HttpStatusCode.BadRequest,
                )
                return@post
            }
            try {
                deps.settings.updatePlaylists(submitted)
            } catch (e: IllegalArgumentException) {
                call.respondText(
                    renderPlaylists(csrf, submitted, current.version, e.message ?: "Data playlist tidak valid.", true),
                    io.ktor.http.ContentType.Text.Html,
                    HttpStatusCode.BadRequest,
                )
                return@post
            }
            redirect(call, "/playlists?msg=saved")
        }
    }
}

private fun dashboardMessage(code: String?): Pair<String?, Boolean> = when (code) {
    null -> null to false
    "approved" -> "Kode disetujui. TV akan mengambil token saat polling berikutnya." to false
    "denied" -> "Kode ditolak." to false
    "revoked" -> "Token device dicabut." to false
    "notfound" -> "Kode tidak ditemukan." to true
    "expired" -> "Kode sudah kedaluwarsa." to true
    "state" -> "Kode sudah dipakai atau tidak lagi pending." to true
    "csrf" -> "Sesi form tidak valid. Coba lagi." to true
    else -> null to false
}
