package com.example.myapplication.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Query

const val SUPABASE_URL = "https://yyxiykacwuwfkehjbedu.supabase.co"
const val SUPABASE_ANON_KEY = "sb_publishable_9w6oRfR7i5W_yVJFJRTsdQ_fPRCOlg8"

// Auth DTO Models for Supabase GoTrue API (/auth/v1)
data class AuthRequestDto(
    @Json(name = "email") val email: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "password") val password: String,
    @Json(name = "data") val data: Map<String, String>? = null
)

data class UserAuthDto(
    @Json(name = "id") val id: String,
    @Json(name = "email") val email: String? = null,
    @Json(name = "phone") val phone: String? = null
)

data class AuthResponseDto(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "token_type") val tokenType: String? = null,
    @Json(name = "user") val user: UserAuthDto? = null
)

// DTO Models matching PostgreSQL DDL Schema
data class ProfileDto(
    @Json(name = "id") val id: String,
    @Json(name = "full_name") val fullName: String,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "role") val role: String = "warga",
    @Json(name = "rw_unit") val rwUnit: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "current_balance") val currentBalance: Double = 0.0
)

data class WasteCategoryDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String,
    @Json(name = "category_group") val categoryGroup: String,
    @Json(name = "price_per_kg") val pricePerKg: Double,
    @Json(name = "factory_price_per_kg") val factoryPricePerKg: Double = 0.0,
    @Json(name = "unit") val unit: String = "kg",
    @Json(name = "current_stock_kg") val currentStockKg: Double = 0.0,
    @Json(name = "max_capacity_kg") val maxCapacityKg: Double = 1000.0,
    @Json(name = "is_active") val isActive: Boolean = true
)

data class PickupRequestDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "warga_id") val wargaId: String,
    @Json(name = "petugas_id") val petugasId: String? = null,
    @Json(name = "scheduled_date") val scheduledDate: String,
    @Json(name = "scheduled_time_slot") val scheduledTimeSlot: String = "08:00 - 10:00 WIB",
    @Json(name = "pickup_address") val pickupAddress: String,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "status") val status: String = "pending",
    @Json(name = "total_estimated_weight_kg") val totalEstimatedWeightKg: Double = 0.0,
    @Json(name = "total_actual_weight_kg") val totalActualWeightKg: Double = 0.0,
    @Json(name = "total_earned_rp") val totalEarnedRp: Double = 0.0
)

data class PickupItemDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "pickup_id") val pickupId: String,
    @Json(name = "waste_category_id") val wasteCategoryId: String,
    @Json(name = "estimated_weight_kg") val estimatedWeightKg: Double = 0.0,
    @Json(name = "actual_weight_kg") val actualWeightKg: Double = 0.0,
    @Json(name = "locked_price_per_kg") val lockedPricePerKg: Double
)

data class SavingsLedgerDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "warga_id") val wargaId: String,
    @Json(name = "pickup_id") val pickupId: String? = null,
    @Json(name = "tx_type") val txType: String, // 'credit' or 'debit'
    @Json(name = "amount_rp") val amountRp: Double,
    @Json(name = "balance_before_rp") val balanceBeforeRp: Double,
    @Json(name = "balance_after_rp") val balanceAfterRp: Double,
    @Json(name = "description") val description: String,
    @Json(name = "created_at") val createdAt: String? = null
)

data class WarehouseInventoryLogDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "waste_category_id") val wasteCategoryId: String,
    @Json(name = "pickup_id") val pickupId: String? = null,
    @Json(name = "tx_type") val txType: String,
    @Json(name = "weight_change_kg") val weightChangeKg: Double,
    @Json(name = "stock_after_kg") val stockAfterKg: Double,
    @Json(name = "notes") val notes: String? = null
)

interface SupabaseApiService {
    // Supabase GoTrue Auth API
    @POST("auth/v1/token?grant_type=password")
    suspend fun loginAuth(@Body body: AuthRequestDto): AuthResponseDto

    @POST("auth/v1/signup")
    suspend fun signUpAuth(@Body body: AuthRequestDto): AuthResponseDto

    // Supabase REST Database API
    @GET("rest/v1/profiles?select=*")
    suspend fun getProfiles(): List<ProfileDto>

    @GET("rest/v1/profiles?select=*")
    suspend fun getProfileById(@Query("id") idQuery: String): List<ProfileDto>

    @GET("rest/v1/profiles?select=*")
    suspend fun queryProfiles(@Query("or") orQuery: String): List<ProfileDto>

    @POST("rest/v1/profiles")
    @Headers("Prefer: return=representation")
    suspend fun createProfile(@Body profile: ProfileDto): List<ProfileDto>

    @PATCH("rest/v1/profiles")
    @Headers("Prefer: return=representation")
    suspend fun updateProfile(
        @Query("id") idQuery: String,
        @Body profile: Map<String, Any?>
    ): List<ProfileDto>

    @GET("rest/v1/waste_categories?select=*")
    suspend fun getWasteCategories(): List<WasteCategoryDto>

    @POST("rest/v1/waste_categories")
    @Headers("Prefer: return=representation")
    suspend fun createWasteCategory(@Body category: WasteCategoryDto): List<WasteCategoryDto>

    @PATCH("rest/v1/waste_categories")
    @Headers("Prefer: return=representation")
    suspend fun updateWasteCategory(
        @Query("id") idQuery: String,
        @Body category: Map<String, Any?>
    ): List<WasteCategoryDto>

    @GET("rest/v1/pickup_requests?select=*")
    suspend fun getPickupRequests(): List<PickupRequestDto>

    @POST("rest/v1/pickup_requests")
    @Headers("Prefer: return=representation")
    suspend fun createPickupRequest(@Body request: PickupRequestDto): List<PickupRequestDto>

    @PATCH("rest/v1/pickup_requests")
    @Headers("Prefer: return=representation")
    suspend fun updatePickupRequest(
        @Query("id") idQuery: String,
        @Body request: Map<String, Any?>
    ): List<PickupRequestDto>

    @GET("rest/v1/savings_ledger?select=*")
    suspend fun getSavingsLedger(): List<SavingsLedgerDto>

    @POST("rest/v1/savings_ledger")
    @Headers("Prefer: return=representation")
    suspend fun createSavingsLedgerEntry(@Body ledger: SavingsLedgerDto): List<SavingsLedgerDto>
}

object SupabaseClient {
    @Volatile
    private var userAccessToken: String? = null

    fun setAccessToken(token: String?) {
        userAccessToken = token
    }

    fun clearAccessToken() {
        userAccessToken = null
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val original = chain.request()
            val token = userAccessToken
            val authHeaderValue = if (!token.isNullOrBlank()) {
                "Bearer $token"
            } else {
                "Bearer $SUPABASE_ANON_KEY"
            }

            val request = original.newBuilder()
                .header("apikey", SUPABASE_ANON_KEY)
                .header("Authorization", authHeaderValue)
                .header("Content-Type", "application/json")
                .method(original.method, original.body)
                .build()
            chain.proceed(request)
        }
        .addInterceptor(loggingInterceptor)
        .build()

    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    val apiService: SupabaseApiService by lazy {
        Retrofit.Builder()
            .baseUrl("$SUPABASE_URL/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(SupabaseApiService::class.java)
    }
}
