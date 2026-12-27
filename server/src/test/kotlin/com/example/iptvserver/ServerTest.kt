package com.example.iptvserver

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assumptions.assumeTrue

class ServerTest {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var httpClient: HttpClient

    private val testDatabaseUrl: String? = System.getenv("TEST_DATABASE_URL")

    private fun dbConfig(
        clock: () -> Long = { System.currentTimeMillis() },
        limits: RateLimits = RateLimits(),
        ttlSeconds: Long = 300,
    ): AppConfig {
        val raw = testDatabaseUrl
        assumeTrue(!raw.isNullOrBlank(), "TEST_DATABASE_URL is not set; skipping Postgres integration tests")
        val parsed = parseDatabaseUrl(raw!!)
        return AppConfig(
            port = 0,
            databaseUrl = parsed.jdbcUrl,
            databaseUser = parsed.username,
            databasePassword = parsed.password,
            ownerUsername = "owner",
            ownerPasswordHash = Hashing.bcryptHash("s3cret-pass"),
            sessionSecret = "test-session-secret-that-is-long-enough-123456",
            pairingTtlSeconds = ttlSeconds,
            pollIntervalSeconds = 1,
            rateLimits = limits,
        )
    }

    private fun resetDatabase(config: AppConfig) {
        DriverManager.getConnection(config.databaseUrl, config.databaseUser, config.databasePassword).use { conn ->
            conn.createStatement().use { st ->
                st.execute("TRUNCATE TABLE pairing_sessions, devices, owners RESTART IDENTITY CASCADE")
                st.execute("UPDATE settings SET version = 1, playlists = '[]'::jsonb WHERE id = 1")
            }
        }
    }

    private fun withServer(
        config: AppConfig,
        clock: () -> Long = { System.currentTimeMillis() },
        block: suspend ApplicationTestBuilder.(AppDependencies) -> Unit,
    ) {
        // Run Flyway migrations once before the first truncate.
        createDatabase(config).close()
        resetDatabase(config)
        val deps = buildDependencies(config, clock)
        try {
            testApplication {
                application { module(deps) }
                httpClient = createClient { followRedirects = false }
                block(deps)
            }
        } finally {
            deps.db.close()
        }
    }

    private suspend fun ApplicationTestBuilder.login(): Pair<String, String> {
        val loginPage = httpClient.get("/login")
        assertEquals(HttpStatusCode.OK, loginPage.status)
        val csrf = Regex("""name="csrf" value="([^"]+)"""").find(loginPage.bodyAsText())!!.groupValues[1]
        val csrfCookie = loginPage.setCookie("iptv_csrf")
        val response = httpClient.post("/login") {
            contentType(ContentType.Application.FormUrlEncoded)
            header(HttpHeaders.Cookie, "iptv_csrf=$csrfCookie")
            setBody("csrf=$csrf&username=owner&password=s3cret-pass")
        }
        assertEquals(HttpStatusCode.SeeOther, response.status)
        val session = assertNotNull(response.setCookie("iptv_session"))
        return session to csrf
    }

    private suspend fun ApplicationTestBuilder.dashboardCsrf(session: String): String {
        val page = httpClient.get("/") { header(HttpHeaders.Cookie, "iptv_session=$session") }
        assertEquals(HttpStatusCode.OK, page.status)
        return Regex("""name="csrf" value="([^"]+)"""").find(page.bodyAsText())!!.groupValues[1]
    }

    private suspend fun ApplicationTestBuilder.startPair(): Pair<PairStartResponse, String> {
        val response = httpClient.post("/api/device/pair/start") {
            contentType(ContentType.Application.Json)
            setBody("""{"deviceName":"TV Kamar"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        return json.decodeFromString<PairStartResponse>(response.bodyAsText()) to response.headers["X-Test-IP"].orEmpty()
    }

    private suspend fun ApplicationTestBuilder.poll(deviceCode: String): HttpResponse =
        httpClient.post("/api/device/pair/poll") {
            contentType(ContentType.Application.Json)
            setBody("""{"deviceCode":"$deviceCode"}""")
        }

    private suspend fun ApplicationTestBuilder.approve(session: String, userCode: String, action: String = "approve"): HttpResponse {
        val csrf = dashboardCsrf(session)
        return httpClient.post("/pair/approve") {
            contentType(ContentType.Application.FormUrlEncoded)
            header(HttpHeaders.Cookie, "iptv_session=$session")
            setBody("csrf=$csrf&userCode=$userCode&action=$action")
        }
    }

    private suspend fun ApplicationTestBuilder.pairDevice(): Triple<String, String, String> {
        val (start, _) = startPair()
        val session = login().first
        assertEquals(HttpStatusCode.SeeOther, approve(session, start.userCode).status)
        val poll = poll(start.deviceCode)
        assertEquals(HttpStatusCode.OK, poll.status)
        val payload = json.decodeFromString<PairPollResponse>(poll.bodyAsText())
        assertEquals("approved", payload.status)
        return Triple(assertNotNull(payload.deviceToken), assertNotNull(payload.deviceId), session)
    }

    @Test
    fun loginRequiresCorrectPasswordAndSession() = withServer(dbConfig()) {
        val anon = httpClient.get("/")
        assertEquals(HttpStatusCode.SeeOther, anon.status)
        assertEquals("/login", anon.headers[HttpHeaders.Location])

        val loginPage = httpClient.get("/login")
        val csrf = Regex("""name="csrf" value="([^"]+)"""").find(loginPage.bodyAsText())!!.groupValues[1]
        val csrfCookie = loginPage.setCookie("iptv_csrf")
        val bad = httpClient.post("/login") {
            contentType(ContentType.Application.FormUrlEncoded)
            header(HttpHeaders.Cookie, "iptv_csrf=$csrfCookie")
            setBody("csrf=$csrf&username=owner&password=wrong")
        }
        assertEquals(HttpStatusCode.Unauthorized, bad.status)

        val session = login().first
        val panel = httpClient.get("/") { header(HttpHeaders.Cookie, "iptv_session=$session") }
        assertEquals(HttpStatusCode.OK, panel.status)
        assertTrue(panel.bodyAsText().contains("Panel Owner"))
    }

    @Test
    fun pairingRequiresSecretDeviceCodeAndUserCodeIsSingleUse() = withServer(dbConfig()) {
        val (start, _) = startPair()
        assertTrue(start.userCode.length == 9)
        assertTrue(start.deviceCode.length >= 40)

        val pending = poll(start.deviceCode)
        assertEquals(HttpStatusCode.OK, pending.status)
        assertEquals("pending", json.decodeFromString<PairPollResponse>(pending.bodyAsText()).status)

        // Guessing a wrong device code never yields a token.
        val wrong = poll("not-the-device-code")
        assertEquals(HttpStatusCode.BadRequest, wrong.status)

        val session = login().first
        val approveResponse = approve(session, start.userCode)
        assertEquals(HttpStatusCode.SeeOther, approveResponse.status)
        assertEquals("/?msg=approved", approveResponse.headers[HttpHeaders.Location])

        // Owner dashboard lists device name, but never exposes the user code or a token.
        val dashboard = httpClient.get("/") { header(HttpHeaders.Cookie, "iptv_session=$session") }.bodyAsText()
        assertTrue(!dashboard.contains(start.userCode))
        assertTrue(!dashboard.contains("deviceToken"))

        val approved = poll(start.deviceCode)
        assertEquals(HttpStatusCode.OK, approved.status)
        val token = assertNotNull(json.decodeFromString<PairPollResponse>(approved.bodyAsText()).deviceToken)

        // A second poll with the same device_code must not issue another token.
        val reused = poll(start.deviceCode)
        assertEquals(HttpStatusCode.BadRequest, reused.status)

        // The token can fetch settings; another token cannot.
        val settings = httpClient.get("/api/device/settings") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, settings.status)
        val fake = httpClient.get("/api/device/settings") {
            header(HttpHeaders.Authorization, "Bearer ${token.dropLast(4)}xxxx")
        }
        assertEquals(HttpStatusCode.Unauthorized, fake.status)
    }

    @Test
    fun expiredPairingCodeCannotBeApprovedOrPolled() {
        var now = 1_700_000_000_000L
        val config = dbConfig(clock = { now }, ttlSeconds = 60)
        withServer(config, { now }) {
            val (start, _) = startPair()
            now += 61_000L
            val session = login().first
            val response = approve(session, start.userCode)
            assertEquals("/?msg=expired", response.headers[HttpHeaders.Location])
            val polled = poll(start.deviceCode)
            assertEquals(HttpStatusCode.BadRequest, polled.status)
            assertTrue(polled.bodyAsText().contains("expired_token"))
        }
    }

    @Test
    fun revokedTokenIsRejected() = withServer(dbConfig()) {
        val (token, deviceId, session) = pairDevice()
        val before = httpClient.get("/api/device/settings") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, before.status)

        val csrf = dashboardCsrf(session)
        val revoke = httpClient.post("/devices/revoke") {
            contentType(ContentType.Application.FormUrlEncoded)
            header(HttpHeaders.Cookie, "iptv_session=$session")
            setBody("csrf=$csrf&id=$deviceId")
        }
        assertEquals(HttpStatusCode.SeeOther, revoke.status)
        assertEquals("/?msg=revoked", revoke.headers[HttpHeaders.Location])

        val after = httpClient.get("/api/device/settings") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.Unauthorized, after.status)
    }

    @Test
    fun playlistFormBumpsVersionAndReturnsNotModifiedForCurrentVersion() = withServer(dbConfig()) {
        val (token, _, session) = pairDevice()
        val csrf = dashboardCsrf(session)
        val save = httpClient.post("/playlists") {
            contentType(ContentType.Application.FormUrlEncoded)
            header(HttpHeaders.Cookie, "iptv_session=$session")
            setBody("csrf=$csrf&playlistId=&playlistName=Utama&playlistUrl=https%3A%2F%2Fexample.com%2Ftv.m3u")
        }
        assertEquals(HttpStatusCode.SeeOther, save.status)
        assertEquals("/playlists?msg=saved", save.headers[HttpHeaders.Location])

        val changed = httpClient.get("/api/device/settings?version=1") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, changed.status)
        val payload = json.decodeFromString<SettingsResponse>(changed.bodyAsText())
        assertEquals(2, payload.version)
        assertEquals(1, payload.playlists.size)
        assertEquals("Utama", payload.playlists.first().name)
        assertEquals("https://example.com/tv.m3u", payload.playlists.first().url)

        val same = httpClient.get("/api/device/settings?version=2") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.NotModified, same.status)

        val invalid = httpClient.post("/playlists") {
            contentType(ContentType.Application.FormUrlEncoded)
            header(HttpHeaders.Cookie, "iptv_session=$session")
            setBody("csrf=$csrf&playlistId=&playlistName=Bad&playlistUrl=ftp%3A%2F%2Fexample.com%2Fa.m3u")
        }
        assertEquals(HttpStatusCode.BadRequest, invalid.status)
    }

    @Test
    fun rateLimitsPairStartAndLogin() {
        val config = dbConfig(
            limits = RateLimits(loginAttempts = 2, pairStartAttempts = 2, approveCodeAttempts = 2),
        )
        withServer(config) {
            repeat(2) {
                val res = httpClient.post("/api/device/pair/start") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"deviceName":"TV"}""")
                }
                assertEquals(HttpStatusCode.OK, res.status)
            }
            val limited = httpClient.post("/api/device/pair/start") {
                contentType(ContentType.Application.Json)
                setBody("""{"deviceName":"TV"}""")
            }
            assertEquals(HttpStatusCode.TooManyRequests, limited.status)

            val loginPage = httpClient.get("/login")
            val csrf = Regex("""name="csrf" value="([^"]+)"""").find(loginPage.bodyAsText())!!.groupValues[1]
            val csrfCookie = loginPage.setCookie("iptv_csrf")
            repeat(2) {
                val bad = httpClient.post("/login") {
                    contentType(ContentType.Application.FormUrlEncoded)
                    header(HttpHeaders.Cookie, "iptv_csrf=$csrfCookie")
                    setBody("csrf=$csrf&username=owner&password=wrong")
                }
                assertEquals(HttpStatusCode.Unauthorized, bad.status)
            }
            val tooMany = httpClient.post("/login") {
                contentType(ContentType.Application.FormUrlEncoded)
                header(HttpHeaders.Cookie, "iptv_csrf=$csrfCookie")
                setBody("csrf=$csrf&username=owner&password=wrong")
            }
            assertEquals(HttpStatusCode.TooManyRequests, tooMany.status)
        }
    }
}

private fun HttpResponse.setCookie(name: String): String? {
    val raw = headers.getAll("Set-Cookie").orEmpty().firstOrNull { it.startsWith("$name=") } ?: return null
    return raw.substringAfter("$name=").substringBefore(';')
}
