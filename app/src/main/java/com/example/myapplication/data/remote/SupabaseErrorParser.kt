package com.example.myapplication.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

fun Response<Unit>.ensureSuccess() {
    if (!isSuccessful) {
        throw HttpException(this)
    }
}

object SupabaseErrorParser {

    private val mapAdapter = Moshi.Builder().build().adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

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
            val parsed = mapAdapter.fromJson(rawBody) ?: return null
            listOf("message", "error_description", "msg", "error", "hint")
                .firstNotNullOfOrNull { key ->
                    (parsed[key] as? String)?.takeIf { it.isNotBlank() }
                }
        } catch (_: Exception) {
            rawBody.takeIf { it.length <= 200 }
        }
    }
}
