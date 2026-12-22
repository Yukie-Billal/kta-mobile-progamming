package com.example.myapplication

import com.example.myapplication.auth.PasswordRecoveryManager
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PasswordRecoveryUnitTest {

    private lateinit var server: MockWebServer
    private lateinit var manager: PasswordRecoveryManager

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "test-anon-key",
            enableAuthenticator = false
        )
        manager = PasswordRecoveryManager(api)
    }

    @After
    fun tearDown() {
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    @Test
    fun requestOtp_postsToRecoverEndpoint_andReturnsGenericMessage() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val result = manager.requestOtp("Warga@BSB.id")

        assertTrue(result.isSuccess)
        assertEquals(PasswordRecoveryManager.GENERIC_OTP_SENT_MESSAGE, result.getOrNull())

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/auth/v1/recover", req.path)
        assertTrue(req.body.readUtf8().contains("\"email\":\"warga@bsb.id\""))
    }

    @Test
    fun requestOtp_on404UnknownEmail_stillReturnsGenericMessage() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("{\"msg\":\"User not found\"}"))

        val result = manager.requestOtp("tidakada@bsb.id")

        assertTrue(result.isSuccess)
        assertEquals(PasswordRecoveryManager.GENERIC_OTP_SENT_MESSAGE, result.getOrNull())
    }

    @Test
    fun verifyOtpAndResetPassword_verifiesOtp_updatesUserWithRecoveryBearer_andClearsSession() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"recovery-jwt-123","token_type":"bearer","user":{"id":"u-1","email":"warga@bsb.id"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"id":"u-1","email":"warga@bsb.id"}""")
        )

        var sessionCleared = false
        val result = manager.verifyOtpAndResetPassword(
            email = "warga@bsb.id",
            otpToken = "123456",
            newPassword = "NewPassword123",
            confirmPassword = "NewPassword123",
            onClearSession = { sessionCleared = true }
        )

        assertTrue(result.isSuccess)
        assertTrue(sessionCleared)

        val verifyReq = server.takeRequest()
        assertEquals("POST", verifyReq.method)
        assertEquals("/auth/v1/verify", verifyReq.path)
        val verifyBody = verifyReq.body.readUtf8()
        assertTrue(verifyBody.contains("\"type\":\"recovery\""))
        assertTrue(verifyBody.contains("\"email\":\"warga@bsb.id\""))
        assertTrue(verifyBody.contains("\"token\":\"123456\""))

        val updateReq = server.takeRequest()
        assertEquals("PUT", updateReq.method)
        assertEquals("/auth/v1/user", updateReq.path)
        assertEquals("Bearer recovery-jwt-123", updateReq.getHeader("Authorization"))
        assertTrue(updateReq.body.readUtf8().contains("\"password\":\"NewPassword123\""))
    }

    @Test
    fun verifyOtpAndResetPassword_invalidOrExpiredOtp_returnsErrorAndDoesNotUpdatePassword() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("""{"error":"otp_expired","message":"Token has expired or is invalid"}""")
        )

        var sessionCleared = false
        val result = manager.verifyOtpAndResetPassword(
            email = "warga@bsb.id",
            otpToken = "000000",
            newPassword = "NewPassword123",
            confirmPassword = "NewPassword123",
            onClearSession = { sessionCleared = true }
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("kedaluwarsa", ignoreCase = true) == true)
        assertEquals(1, server.requestCount)
        assertTrue(!sessionCleared)
    }

    @Test
    fun weakPasswordAfterValidOtp_canRetryWithoutRequestingNewCode() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"recovery-jwt"}"""))
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"msg":"Password is too weak"}"""))
        server.enqueue(MockResponse().setBody("""{"id":"u-1"}"""))

        assertTrue(manager.verifyOtpAndResetPassword("a@b.com", "123456", "password", "password").isFailure)
        assertTrue(manager.verifyOtpAndResetPassword("a@b.com", "123456", "Kuat#12345", "Kuat#12345").isSuccess)

        assertEquals("/auth/v1/verify", server.takeRequest().path)
        assertEquals("/auth/v1/user", server.takeRequest().path)
        assertEquals("/auth/v1/user", server.takeRequest().path)
    }

    @Test
    fun verifyOtpAndResetPassword_validatesMin8CharAndConfirmationLocally() = runTest {
        val shortPass = manager.verifyOtpAndResetPassword("a@b.com", "123456", "short", "short")
        assertTrue(shortPass.isFailure)
        assertEquals(0, server.requestCount)

        val mismatch = manager.verifyOtpAndResetPassword("a@b.com", "123456", "Password123", "Password456")
        assertTrue(mismatch.isFailure)
        assertEquals(0, server.requestCount)
    }
}
