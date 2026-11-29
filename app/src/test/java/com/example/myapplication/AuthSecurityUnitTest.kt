package com.example.myapplication

import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.remote.AuthRequestDto
import com.example.myapplication.data.remote.SUPABASE_ANON_KEY
import com.example.myapplication.data.remote.SupabaseClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthSecurityUnitTest {

    @After
    fun tearDown() {
        SupabaseClient.clearAccessToken()
    }

    @Test
    fun supabaseClient_tokenLifecycle_setsAndClearsAccessToken() {
        val field = SupabaseClient::class.java.getDeclaredField("userAccessToken").apply {
            isAccessible = true
        }

        SupabaseClient.clearAccessToken()
        assertNull(field.get(SupabaseClient))

        SupabaseClient.setAccessToken("jwt-user-token-abc")
        assertEquals("jwt-user-token-abc", field.get(SupabaseClient))

        SupabaseClient.clearAccessToken()
        assertNull(field.get(SupabaseClient))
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
    fun mutationEnums_haveExpectedIndonesianLabels() {
        assertEquals("Setor Sampah", MutationType.SETOR_SAMPAH.label)
        assertEquals("Penarikan Saldo", MutationType.TARIK_SALDO.label)
        assertEquals("Menunggu Persetujuan", MutationStatus.PENDING.label)
        assertEquals("Disetujui", MutationStatus.APPROVED.label)
        assertEquals("Ditolak", MutationStatus.REJECTED.label)
        assertEquals("Selesai", MutationStatus.COMPLETED.label)
        assertEquals("sb_publishable_9w6oRfR7i5W_yVJFJRTsdQ_fPRCOlg8", SUPABASE_ANON_KEY)
    }
}
