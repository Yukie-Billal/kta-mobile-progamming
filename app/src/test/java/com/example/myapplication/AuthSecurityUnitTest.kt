package com.example.myapplication

import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.remote.AuthRequestDto
import com.example.myapplication.data.remote.RefreshTokenRequestDto
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.SupabaseErrorParser
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class AuthSecurityUnitTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    @Test
    fun supabaseClient_tokenLifecycle_setsAndClearsAccessToken() {
        SupabaseClient.clearAccessToken()
        assertNull(SupabaseClient.getAccessToken())

        SupabaseClient.setAccessToken("jwt-user-token-abc")
        assertEquals("jwt-user-token-abc", SupabaseClient.getAccessToken())

        SupabaseClient.clearAccessToken()
        assertNull(SupabaseClient.getAccessToken())
    }

    @Test
    fun authRequestDto_usesProvidedPasswordAndEmail() {
        val req = AuthRequestDto(
            email = "warga@bsb.id",
            password = "MyCustomPassword123",
            data = mapOf("full_name" to "Ahmad Fauzi")
        )
        assertEquals("warga@bsb.id", req.email)
        assertEquals("MyCustomPassword123", req.password)
        assertNull(req.phone)
    }

    @Test
    fun loginAndRefreshToken_sendExpectedHeadersAndParseTokens() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"acc-1","refresh_token":"ref-1","token_type":"bearer","user":{"id":"u-1","email":"warga@bsb.id"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"acc-2","refresh_token":"ref-2","token_type":"bearer","user":{"id":"u-1","email":"warga@bsb.id"}}""")
        )

        val api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "test-anon-key",
            enableAuthenticator = false
        )

        val loginRes = api.loginAuth(AuthRequestDto(email = "warga@bsb.id", password = "Password123"))
        assertEquals("acc-1", loginRes.accessToken)
        assertEquals("ref-1", loginRes.refreshToken)

        val loginReq = server.takeRequest()
        assertEquals("/auth/v1/token?grant_type=password", loginReq.path)
        assertEquals("test-anon-key", loginReq.getHeader("apikey"))
        assertEquals("Bearer test-anon-key", loginReq.getHeader("Authorization"))

        val refreshRes = api.refreshTokenAuth(RefreshTokenRequestDto("ref-1"))
        assertEquals("acc-2", refreshRes.accessToken)
        assertEquals("ref-2", refreshRes.refreshToken)

        val refreshReq = server.takeRequest()
        assertEquals("/auth/v1/token?grant_type=refresh_token", refreshReq.path)
        assertTrue(refreshReq.body.readUtf8().contains("\"refresh_token\":\"ref-1\""))
    }

    @Test
    fun errorParser_distinguishesNetworkErrorsFromServerMessages() {
        assertTrue(SupabaseErrorParser.isNetworkError(IOException("timeout")))
        val offlineMsg = SupabaseErrorParser.parseErrorMessage(IOException("timeout"))
        assertTrue(offlineMsg.contains("koneksi", ignoreCase = true))
    }

    @Test
    fun mutationEnums_haveExpectedIndonesianLabels() {
        assertEquals("Setor Sampah", MutationType.SETOR_SAMPAH.label)
        assertEquals("Penarikan Saldo", MutationType.TARIK_SALDO.label)
        assertEquals("Menunggu Persetujuan", MutationStatus.PENDING.label)
        assertEquals("Disetujui", MutationStatus.APPROVED.label)
        assertEquals("Ditolak", MutationStatus.REJECTED.label)
        assertEquals("Selesai", MutationStatus.COMPLETED.label)
    }
}
