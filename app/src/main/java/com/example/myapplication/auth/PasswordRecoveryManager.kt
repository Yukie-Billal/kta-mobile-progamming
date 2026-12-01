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

        if (cleanOtp.length != 6 || !cleanOtp.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Kode OTP harus terdiri dari 6 digit angka."))
        }
        if (newPassword.length < MIN_PASSWORD_LENGTH) {
            return Result.failure(IllegalArgumentException("Kata sandi baru minimal $MIN_PASSWORD_LENGTH karakter."))
        }
        if (newPassword != confirmPassword) {
            return Result.failure(IllegalArgumentException("Konfirmasi kata sandi tidak cocok."))
        }

        return try {
            val verifyRes = api.verifyOtp(
                VerifyOtpRequestDto(
                    type = "recovery",
                    email = cleanEmail,
                    token = cleanOtp
                )
            )
            val recoveryToken = verifyRes.accessToken
            if (recoveryToken.isNullOrBlank()) {
                return Result.failure(IllegalStateException("Token pemulihan tidak diterima dari server."))
            }

            api.updateAuthUser(
                bearerAuthorization = "Bearer $recoveryToken",
                body = UpdatePasswordRequestDto(password = newPassword)
            )

            // Clear any active session/recovery state so user logs in cleanly with new password
            onClearSession()
            Result.success(Unit)
        } catch (e: HttpException) {
            val rawErr = try {
                e.response()?.errorBody()?.string().orEmpty()
            } catch (_: Exception) {
                ""
            }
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
        const val RESEND_COOLDOWN_SECONDS = 60
        const val GENERIC_OTP_SENT_MESSAGE =
            "Jika email terdaftar, kode OTP 6 digit telah dikirim ke kotak masuk Anda."
    }
}
