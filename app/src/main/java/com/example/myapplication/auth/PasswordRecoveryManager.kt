package com.example.myapplication.auth

import com.example.myapplication.data.remote.RecoverRequestDto
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.UpdatePasswordRequestDto
import com.example.myapplication.data.remote.VerifyOtpRequestDto
import retrofit2.HttpException
import java.io.IOException

class PasswordRecoveryManager(
    private val api: SupabaseApiService = SupabaseClient.apiService
) {

    // OTP hanya bisa diverifikasi sekali. Bila kata sandi baru ditolak setelah OTP benar,
    // token pemulihan dipakai lagi supaya pengguna tidak perlu meminta kode baru.
    private data class VerifiedOtp(val email: String, val otp: String, val token: String)
    @Volatile
    private var verified: VerifiedOtp? = null

    suspend fun requestOtp(email: String): Result<String> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Result.failure(IllegalArgumentException("Masukkan alamat email yang valid."))
        }
        return try {
            val response = api.recoverPassword(RecoverRequestDto(email = cleanEmail))
            if (response.code() == 429) {
                Result.failure(IllegalStateException("Terlalu banyak permintaan. Tunggu sebelum mengirim ulang kode."))
            } else if (response.code() >= 500) {
                Result.failure(IllegalStateException("Server sedang gangguan (HTTP ${response.code()}). Coba lagi nanti."))
            } else {
                // Always return generic message for 2xx and 4xx (prevent account enumeration)
                Result.success(GENERIC_OTP_SENT_MESSAGE)
            }
        } catch (_: IOException) {
            Result.failure(IOException("Gagal terhubung ke server. Periksa koneksi internet Anda."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Gagal mengirim kode OTP."))
        }
    }

    suspend fun verifyOtpAndResetPassword(
        email: String,
        otpToken: String,
        newPassword: String,
        confirmPassword: String,
        onClearSession: () -> Unit = {}
    ): Result<Unit> {
        val cleanEmail = email.trim().lowercase()
        val cleanOtp = otpToken.trim()

        if (cleanOtp.length !in OTP_LENGTHS || !cleanOtp.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Masukkan seluruh angka kode OTP dari email."))
        }
        if (newPassword.length < MIN_PASSWORD_LENGTH) {
            return Result.failure(IllegalArgumentException("Kata sandi baru minimal $MIN_PASSWORD_LENGTH karakter."))
        }
        if (newPassword != confirmPassword) {
            return Result.failure(IllegalArgumentException("Konfirmasi kata sandi tidak cocok."))
        }

        return try {
            val recoveryToken = verified?.takeIf { it.email == cleanEmail && it.otp == cleanOtp }?.token
                ?: api.verifyOtp(
                    VerifyOtpRequestDto(
                        type = "recovery",
                        email = cleanEmail,
                        token = cleanOtp
                    )
                ).accessToken
            if (recoveryToken.isNullOrBlank()) {
                return Result.failure(IllegalStateException("Token pemulihan tidak diterima dari server."))
            }
            verified = VerifiedOtp(cleanEmail, cleanOtp, recoveryToken)

            api.updateAuthUser(
                bearerAuthorization = "Bearer $recoveryToken",
                body = UpdatePasswordRequestDto(password = newPassword)
            )

            verified = null
            // Clear any active session/recovery state so user logs in cleanly with new password
            onClearSession()
            Result.success(Unit)
        } catch (e: HttpException) {
            val rawErr = try {
                e.response()?.errorBody()?.string().orEmpty()
            } catch (_: Exception) {
                ""
            }
            if (e.code() in listOf(401, 403)) verified = null
            val msg = when {
                e.code() in listOf(400, 401, 403) &&
                    (rawErr.contains("expired", ignoreCase = true) ||
                        rawErr.contains("invalid", ignoreCase = true) ||
                        rawErr.contains("token", ignoreCase = true) ||
                        rawErr.contains("otp", ignoreCase = true) ||
                        rawErr.isBlank()) ->
                    "Kode OTP salah atau sudah kedaluwarsa. Periksa kode atau kirim ulang."
                e.code() == 422 && rawErr.contains("password", ignoreCase = true) ->
                    "Kata sandi baru terlalu lemah atau sama dengan sandi lama."
                e.code() == 429 ->
                    "Terlalu banyak percobaan. Tunggu beberapa saat."
                else ->
                    "Gagal memperbarui kata sandi (HTTP ${e.code()})."
            }
            Result.failure(IllegalStateException(msg))
        } catch (_: IOException) {
            Result.failure(IOException("Gagal terhubung ke server. Periksa koneksi internet Anda."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Gagal memperbarui kata sandi."))
        }
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        /** Bawaan Supabase 6 digit; proyek dapat mengaturnya lebih panjang. */
        val OTP_LENGTHS = 6..8
        const val RESEND_COOLDOWN_SECONDS = 60
        const val GENERIC_OTP_SENT_MESSAGE =
            "Jika email terdaftar, kode OTP telah dikirim ke kotak masuk Anda."
    }
}
