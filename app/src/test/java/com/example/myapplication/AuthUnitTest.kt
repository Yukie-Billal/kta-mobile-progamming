package com.example.myapplication

import com.example.myapplication.data.remote.TokenManager
import com.example.myapplication.data.remote.AuthRequestDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthUnitTest {

    @Test
    fun testTokenManagerInMemorySaveAndClear() {
        assertNull(TokenManager.getToken())
        TokenManager.saveToken("sample_jwt_token_123")
        assertEquals("sample_jwt_token_123", TokenManager.getToken())
        TokenManager.clearToken()
        assertNull(TokenManager.getToken())
    }

    @Test
    fun testAuthRequestDtoCreation() {
        val emailReq = AuthRequestDto(email = "user@example.com", password = "SecretPassword123")
        assertEquals("user@example.com", emailReq.email)
        assertEquals("SecretPassword123", emailReq.password)
        assertNull(emailReq.phone)

        val phoneReq = AuthRequestDto(phone = "08123456789", password = "SecretPassword123")
        assertEquals("08123456789", phoneReq.phone)
        assertEquals("SecretPassword123", phoneReq.password)
        assertNull(phoneReq.email)
    }
}
