package com.example.iptvplayer

import javax.net.ssl.SSLHandshakeException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ServerClientTest {
    @Test
    fun formatsHttpFailureWithExceptionClassAndStatusCode() {
        val error = ServerException("Gagal memulai pairing.", httpStatus = 502)
        assertEquals(
            "Pairing gagal: ServerException (HTTP 502) - Gagal memulai pairing.",
            formatServerFailure("Pairing gagal", error),
        )
    }

    @Test
    fun formatsNetworkFailureWithUnderlyingExceptionClassAndNoHttpStatus() {
        val cause = SSLHandshakeException("Trust anchor for certification path not found.")
        val error = ServerException(
            message = "Tidak dapat terhubung ke server. Periksa URL dan koneksi.",
            exceptionClass = cause.errorClassName(),
            cause = cause,
        )
        val formatted = formatServerFailure("Pairing gagal", error)
        assertTrue(formatted.contains("SSLHandshakeException"))
        assertTrue(formatted.contains("(HTTP -)"))
    }

    @Test
    fun formatsUnknownExceptionWithoutEmptyMessage() {
        val formatted = formatServerFailure("Pairing gagal", IllegalStateException())
        assertEquals("Pairing gagal: IllegalStateException (HTTP -) - kesalahan tidak dikenal", formatted)
    }

    @Test
    fun neverIncludesBearerTokenInFormattedError() {
        val secret = "device-token-yang-tidak-boleh-dicetak"
        val error = ServerException("Header Authorization Bearer $secret ditolak.")
        val formatted = formatServerFailure("Sinkron gagal", error)
        assertFalse(formatted.contains(secret))
        assertTrue(formatted.contains("Bearer <redacted>"))
    }

    @Test
    fun pairingRequestsSwitchToInjectedIoDispatcher() = runBlocking {
        val dispatcher = RecordingDispatcher()
        val client = ServerClient(dispatcher)
        try {
            client.startPair("http://insecure.example", "TV")
            fail("HTTP URL should be rejected")
        } catch (e: ServerException) {
            assertTrue(e.message.orEmpty().contains("https"))
        }
        assertTrue("Pairing call must run on the provided IO dispatcher", dispatcher.dispatched)
    }

    private class RecordingDispatcher : CoroutineDispatcher() {
        var dispatched: Boolean = false
            private set

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatched = true
            block.run()
        }
    }
}
