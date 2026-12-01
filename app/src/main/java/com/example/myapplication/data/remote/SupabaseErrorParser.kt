package com.example.myapplication.data.remote

import org.json.JSONObject
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

fun Response<Unit>.ensureSuccess() {
    if (!isSuccessful) {
        throw HttpException(this)
    }
}

object SupabaseErrorParser {

    fun isNetworkError(throwable: Throwable): Boolean = throwable is IOException

    fun parseErrorMessage(throwable: Throwable, fallback: String = "Terjadi kesalahan pada server."): String {
        return when (throwable) {
            is IOException -> "Tidak ada koneksi internet. Menampilkan data cache terakhir."
            is HttpException -> {
                val rawBody = try {
                    throwable.response()?.errorBody()?.string().orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val extracted = extractMessageFromJson(rawBody)
                when {
                    !extracted.isNullOrBlank() -> extracted
                    throwable.code() == 401 -> "Sesi berakhir atau tidak terautentikasi. Silakan masuk kembali."
                    throwable.code() == 403 -> "Anda tidak memiliki izin untuk aksi ini."
                    else -> "$fallback (HTTP ${throwable.code()})"
                }
            }
            else -> throwable.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    private fun extractMessageFromJson(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return try {
            val json = JSONObject(rawBody)
            listOf("message", "error_description", "msg", "error", "hint")
                .firstNotNullOfOrNull { key ->
                    json.optString(key).takeIf { it.isNotBlank() }
                }
        } catch (_: Exception) {
            rawBody.takeIf { it.length <= 200 }
        }
    }
}
