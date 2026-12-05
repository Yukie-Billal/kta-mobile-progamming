package com.example.myapplication.data.remote

import com.example.myapplication.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Authenticator
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

// ==================== Auth DTOs (Supabase GoTrue /auth/v1) ====================

data class AuthRequestDto(
    @Json(name = "email") val email: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "password") val password: String,
    @Json(name = "data") val data: Map<String, String>? = null
)

data class RefreshTokenRequestDto(
    @Json(name = "refresh_token") val refreshToken: String
)

data class RecoverRequestDto(
    @Json(name = "email") val email: String
)

data class VerifyOtpRequestDto(
    @Json(name = "type") val type: String = "recovery",
    @Json(name = "email") val email: String,
    @Json(name = "token") val token: String
)

data class UpdatePasswordRequestDto(
    @Json(name = "password") val password: String
)

data class UserAuthDto(
    @Json(name = "id") val id: String,
    @Json(name = "email") val email: String? = null,
    @Json(name = "phone") val phone: String? = null
)

data class AuthResponseDto(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    @Json(name = "expires_in") val expiresIn: Long? = null,
    @Json(name = "token_type") val tokenType: String? = null,
    @Json(name = "user") val user: UserAuthDto? = null
)

// ==================== PostgREST DTOs ====================

data class RwUnitDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String,
    @Json(name = "kelurahan") val kelurahan: String,
    @Json(name = "kecamatan") val kecamatan: String,
    @Json(name = "city") val city: String = "Kota Bandung",
    @Json(name = "assigned_courier_id") val assignedCourierId: String? = null,
    @Json(name = "assigned_courier_name") val assignedCourierName: String? = null,
    @Json(name = "is_active") val isActive: Boolean = true
)

data class ProfileRwEmbedDto(
    @Json(name = "code") val code: String? = null,
    @Json(name = "name") val name: String? = null
)

data class ProfileEmbedDto(
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "rw_unit_id") val rwUnitId: String? = null,
    @Json(name = "rw_units") val rwUnits: ProfileRwEmbedDto? = null
)

data class ProfileDto(
    @Json(name = "id") val id: String,
    @Json(name = "full_name") val fullName: String,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "role") val role: String = "warga",
    @Json(name = "rw_unit_id") val rwUnitId: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "current_balance") val currentBalance: Double = 0.0,
    @Json(name = "total_waste_kg") val totalWasteKg: Double = 0.0,
    @Json(name = "rw_units") val rwUnits: ProfileRwEmbedDto? = null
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
    @Json(name = "is_active") val isActive: Boolean = true,
    @Json(name = "updated_by") val updatedBy: String? = null
)

data class PickupRequestDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "warga_id") val wargaId: String,
    @Json(name = "petugas_id") val petugasId: String? = null,
    @Json(name = "scheduled_at") val scheduledAt: String? = null,
    @Json(name = "time_slot") val timeSlot: String = "08:00 - 10:00 WIB",
    @Json(name = "pickup_address") val pickupAddress: String,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "status") val status: String = "pending",
    @Json(name = "total_estimated_weight_kg") val totalEstimatedWeightKg: Double = 0.0,
    @Json(name = "total_actual_weight_kg") val totalActualWeightKg: Double = 0.0,
    @Json(name = "total_earned_rp") val totalEarnedRp: Double = 0.0,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "warga") val warga: ProfileEmbedDto? = null,
    @Json(name = "petugas") val petugas: ProfileEmbedDto? = null
)

data class PickupItemDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "pickup_id") val pickupId: String,
    @Json(name = "waste_category_id") val wasteCategoryId: String,
    @Json(name = "estimated_weight_kg") val estimatedWeightKg: Double = 0.0,
    @Json(name = "actual_weight_kg") val actualWeightKg: Double = 0.0,
    @Json(name = "locked_price_per_kg") val lockedPricePerKg: Double,
    @Json(name = "subtotal_rp") val subtotalRp: Double? = null
)

data class SavingsLedgerDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "warga_id") val wargaId: String,
    @Json(name = "pickup_id") val pickupId: String? = null,
    @Json(name = "tx_type") val txType: String,
    @Json(name = "amount_rp") val amountRp: Double,
    @Json(name = "balance_before_rp") val balanceBeforeRp: Double,
    @Json(name = "balance_after_rp") val balanceAfterRp: Double,
    @Json(name = "description") val description: String,
    @Json(name = "created_by") val createdBy: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "warga") val warga: ProfileEmbedDto? = null
)

data class WithdrawalRequestDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "warga_id") val wargaId: String,
    @Json(name = "amount_rp") val amountRp: Double,
    @Json(name = "destination") val destination: String,
    @Json(name = "status") val status: String = "pending",
    @Json(name = "ledger_id") val ledgerId: String? = null,
    @Json(name = "decided_by") val decidedBy: String? = null,
    @Json(name = "decided_at") val decidedAt: String? = null,
    @Json(name = "rejection_reason") val rejectionReason: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "warga") val warga: ProfileEmbedDto? = null
)

data class FactoryShipmentDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "waste_category_id") val wasteCategoryId: String,
    @Json(name = "weight_kg") val weightKg: Double,
    @Json(name = "unit_price_rp") val unitPriceRp: Double,
    @Json(name = "total_revenue_rp") val totalRevenueRp: Double? = null,
    @Json(name = "destination") val destination: String,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "shipped_by") val shippedBy: String,
    @Json(name = "shipped_at") val shippedAt: String? = null
)

data class AuditLogDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "actor_id") val actorId: String? = null,
    @Json(name = "actor_name") val actorName: String,
    @Json(name = "actor_role") val actorRole: String,
    @Json(name = "action") val action: String,
    @Json(name = "entity_type") val entityType: String? = null,
    @Json(name = "entity_id") val entityId: String? = null,
    @Json(name = "details") val details: String,
    @Json(name = "status") val status: String = "SUCCESS",
    @Json(name = "created_at") val createdAt: String? = null
)

// ==================== RPC Request & Response DTOs ====================

data class CompletePickupItemParam(
    @Json(name = "waste_category_id") val wasteCategoryId: String,
    @Json(name = "actual_weight_kg") val actualWeightKg: Double,
    @Json(name = "estimated_weight_kg") val estimatedWeightKg: Double = 0.0
)

data class CompletePickupRpcRequest(
    @Json(name = "p_pickup_id") val pickupId: String,
    @Json(name = "p_items") val items: List<CompletePickupItemParam>
)

data class CompletePickupRpcResponse(
    @Json(name = "pickup_id") val pickupId: String,
    @Json(name = "status") val status: String,
    @Json(name = "total_actual_weight_kg") val totalActualWeightKg: Double,
    @Json(name = "total_earned_rp") val totalEarnedRp: Double
)

data class RequestWithdrawalRpcRequest(
    @Json(name = "p_amount") val amount: Double,
    @Json(name = "p_destination") val destination: String
)

data class DecideWithdrawalRpcRequest(
    @Json(name = "p_withdrawal_id") val withdrawalId: String,
    @Json(name = "p_approve") val approve: Boolean,
    @Json(name = "p_reason") val reason: String? = null
)

data class ShipToFactoryRpcRequest(
    @Json(name = "p_category_id") val categoryId: String,
    @Json(name = "p_weight_kg") val weightKg: Double,
    @Json(name = "p_destination") val destination: String,
    @Json(name = "p_notes") val notes: String? = null
)

data class AssignCourierRpcRequest(
    @Json(name = "p_pickup_id") val pickupId: String,
    @Json(name = "p_courier_id") val courierId: String
)

data class SetUserRoleRpcRequest(
    @Json(name = "p_user_id") val userId: String,
    @Json(name = "p_role") val role: String
)

data class UpdateWastePriceRpcRequest(
    @Json(name = "p_category_id") val categoryId: String,
    @Json(name = "p_price") val price: Double,
    @Json(name = "p_factory_price") val factoryPrice: Double
)

data class AdjustWasteStockRpcRequest(
    @Json(name = "p_category_id") val categoryId: String,
    @Json(name = "p_new_stock_kg") val newStockKg: Double,
    @Json(name = "p_max_capacity_kg") val maxCapacityKg: Double,
    @Json(name = "p_notes") val notes: String? = null
)

data class CancelPickupRpcRequest(
    @Json(name = "p_pickup_id") val pickupId: String
)

data class SetMyRwUnitRpcRequest(
    @Json(name = "p_rw_unit_id") val rwUnitId: String
)

// ==================== Retrofit API Service ====================

interface SupabaseApiService {
    // GoTrue Auth API
    @POST("auth/v1/token?grant_type=password")
    suspend fun loginAuth(@Body body: AuthRequestDto): AuthResponseDto

    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refreshTokenAuth(@Body body: RefreshTokenRequestDto): AuthResponseDto

    @POST("auth/v1/signup")
    suspend fun signUpAuth(@Body body: AuthRequestDto): AuthResponseDto

    @POST("auth/v1/logout")
    suspend fun logoutAuth(@Header("Authorization") bearerAuthorization: String): retrofit2.Response<Unit>

    @POST("auth/v1/recover")
    suspend fun recoverPassword(@Body body: RecoverRequestDto): retrofit2.Response<Unit>

    @POST("auth/v1/verify")
    suspend fun verifyOtp(@Body body: VerifyOtpRequestDto): AuthResponseDto

    @PUT("auth/v1/user")
    suspend fun updateAuthUser(
        @Header("Authorization") bearerAuthorization: String,
        @Body body: UpdatePasswordRequestDto
    ): UserAuthDto

    // Master Data: RW Units
    @GET("rest/v1/rw_units?select=*&order=name.asc")
    suspend fun getRwUnits(): List<RwUnitDto>

    @POST("rest/v1/rw_units")
    @Headers("Prefer: return=representation")
    suspend fun createRwUnit(@Body unit: RwUnitDto): List<RwUnitDto>

    // Profiles
    @GET("rest/v1/profiles?select=*,rw_units(code,name)&order=full_name.asc")
    suspend fun getProfiles(): List<ProfileDto>

    @GET("rest/v1/profiles?select=*,rw_units(code,name)")
    suspend fun queryProfiles(@Query("id") idQuery: String): List<ProfileDto>

    @GET("rest/v1/profiles?select=*,rw_units(code,name)&role=eq.petugas&order=full_name.asc")
    suspend fun getCouriers(): List<ProfileDto>

    @PATCH("rest/v1/profiles")
    @Headers("Prefer: return=representation")
    suspend fun updateProfile(
        @Query("id") idQuery: String,
        @Body profile: Map<String, @JvmSuppressWildcards Any?>
    ): List<ProfileDto>

    // Waste Categories
    @GET("rest/v1/waste_categories?select=*&order=name.asc")
    suspend fun getWasteCategories(): List<WasteCategoryDto>

    // Pickup Requests (with PostgREST embeds to avoid hardcoded resident/courier names)
    @GET("rest/v1/pickup_requests?select=*,warga:profiles!pickup_requests_warga_id_fkey(full_name,phone_number,rw_unit_id,rw_units(code,name)),petugas:profiles!pickup_requests_petugas_id_fkey(full_name,phone_number)&order=created_at.desc")
    suspend fun getPickupRequests(): List<PickupRequestDto>

    @GET("rest/v1/pickup_requests?select=*,warga:profiles!pickup_requests_warga_id_fkey(full_name,phone_number,rw_unit_id,rw_units(code,name)),petugas:profiles!pickup_requests_petugas_id_fkey(full_name,phone_number)&order=created_at.desc")
    suspend fun getPickupRequestsByWarga(@Query("warga_id") wargaIdQuery: String): List<PickupRequestDto>

    @POST("rest/v1/pickup_requests")
    @Headers("Prefer: return=representation")
    suspend fun createPickupRequest(@Body request: Map<String, @JvmSuppressWildcards Any?>): List<PickupRequestDto>

    // Pickup Items
    @GET("rest/v1/pickup_items?select=*")
    suspend fun getPickupItems(@Query("pickup_id") pickupIdQuery: String): List<PickupItemDto>

    // Savings Ledger (read-only from client; writes happen via trigger & RPC)
    @GET("rest/v1/savings_ledger?select=*,warga:profiles!savings_ledger_warga_id_fkey(full_name,phone_number,rw_unit_id,rw_units(code,name))&order=created_at.desc")
    suspend fun getSavingsLedger(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): List<SavingsLedgerDto>

    @GET("rest/v1/savings_ledger?select=*,warga:profiles!savings_ledger_warga_id_fkey(full_name,phone_number,rw_unit_id,rw_units(code,name))&order=created_at.desc")
    suspend fun getSavingsLedgerByWarga(
        @Query("warga_id") wargaIdQuery: String,
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): List<SavingsLedgerDto>

    // Withdrawal Requests (read-only from client; writes happen via RPC)
    @GET("rest/v1/withdrawal_requests?select=*,warga:profiles!withdrawal_requests_warga_id_fkey(full_name,phone_number,rw_unit_id,rw_units(code,name))&order=created_at.desc")
    suspend fun getWithdrawalRequests(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): List<WithdrawalRequestDto>

    @GET("rest/v1/withdrawal_requests?select=*,warga:profiles!withdrawal_requests_warga_id_fkey(full_name,phone_number,rw_unit_id,rw_units(code,name))&order=created_at.desc")
    suspend fun getWithdrawalRequestsByWarga(
        @Query("warga_id") wargaIdQuery: String,
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): List<WithdrawalRequestDto>

    // Factory Shipments
    @GET("rest/v1/factory_shipments?select=*&order=shipped_at.desc")
    suspend fun getFactoryShipments(): List<FactoryShipmentDto>

    // Audit Logs (super_admin read-only)
    @GET("rest/v1/audit_logs?select=*&order=created_at.desc")
    suspend fun getAuditLogs(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): List<AuditLogDto>

    // RPC Endpoints
    @POST("rest/v1/rpc/complete_pickup")
    suspend fun completePickupRpc(@Body body: CompletePickupRpcRequest): CompletePickupRpcResponse

    @POST("rest/v1/rpc/request_withdrawal")
    suspend fun requestWithdrawalRpc(@Body body: RequestWithdrawalRpcRequest): String

    @POST("rest/v1/rpc/decide_withdrawal")
    suspend fun decideWithdrawalRpc(@Body body: DecideWithdrawalRpcRequest): Map<String, Any?>

    @POST("rest/v1/rpc/ship_to_factory")
    suspend fun shipToFactoryRpc(@Body body: ShipToFactoryRpcRequest): String

    @POST("rest/v1/rpc/assign_courier")
    suspend fun assignCourierRpc(@Body body: AssignCourierRpcRequest): retrofit2.Response<Unit>

    @POST("rest/v1/rpc/cancel_pickup")
    suspend fun cancelPickupRpc(@Body body: CancelPickupRpcRequest): retrofit2.Response<Unit>

    @POST("rest/v1/rpc/set_my_rw_unit")
    suspend fun setMyRwUnitRpc(@Body body: SetMyRwUnitRpcRequest): retrofit2.Response<Unit>

    @POST("rest/v1/rpc/set_user_role")
    suspend fun setUserRoleRpc(@Body body: SetUserRoleRpcRequest): retrofit2.Response<Unit>

    @POST("rest/v1/rpc/update_waste_price")
    suspend fun updateWastePriceRpc(@Body body: UpdateWastePriceRpcRequest): retrofit2.Response<Unit>

    @POST("rest/v1/rpc/adjust_waste_stock")
    suspend fun adjustWasteStockRpc(@Body body: AdjustWasteStockRpcRequest): retrofit2.Response<Unit>
}

// ==================== Client Singleton & Factory ====================

object SupabaseClient {
    @Volatile
    private var userAccessToken: String? = null

    @Volatile
    private var tokenRefreshCallback: (() -> String?)? = null

    fun setAccessToken(token: String?) {
        userAccessToken = token
    }

    fun getAccessToken(): String? = userAccessToken

    fun clearAccessToken() {
        userAccessToken = null
    }

    fun setTokenRefreshCallback(callback: (() -> String?)?) {
        tokenRefreshCallback = callback
    }

    fun isConfigured(): Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        // Avoid logging headers/bodies to prevent leaking credentials or JWT tokens in Logcat
        level = HttpLoggingInterceptor.Level.BASIC
    }

    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val tokenAuthenticator = object : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            val path = response.request.url.encodedPath
            // Never trigger token refresh on GoTrue auth endpoints or repeated retries
            if (path.contains("/auth/v1/") || responseCount(response) >= 2) {
                return null
            }
            val refreshedToken = synchronized(this) {
                val current = userAccessToken
                val requestAuth = response.request.header("Authorization")
                if (!current.isNullOrBlank() && requestAuth != "Bearer $current") {
                    current
                } else {
                    tokenRefreshCallback?.invoke()
                }
            } ?: return null

            return response.request.newBuilder()
                .header("Authorization", "Bearer $refreshedToken")
                .build()
        }

        private fun responseCount(response: Response): Int {
            var res: Response? = response
            var count = 1
            while (res?.priorResponse != null) {
                count++
                res = res.priorResponse
            }
            return count
        }
    }

    fun buildOkHttpClient(
        anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
        enableAuthenticator: Boolean = true
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                val original = chain.request()
                val explicitAuth = original.header("Authorization")
                val token = userAccessToken
                val authHeaderValue = when {
                    !explicitAuth.isNullOrBlank() -> explicitAuth
                    !token.isNullOrBlank() -> "Bearer $token"
                    else -> "Bearer $anonKey"
                }

                val request = original.newBuilder()
                    .header("apikey", anonKey)
                    .header("Authorization", authHeaderValue)
                    .header("Content-Type", "application/json")
                    .method(original.method, original.body)
                    .build()
                chain.proceed(request)
            }
            .apply {
                if (enableAuthenticator) {
                    authenticator(tokenAuthenticator)
                }
            }
            .addInterceptor(loggingInterceptor)
            .build()
    }

    fun createApiService(
        baseUrl: String,
        anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
        enableAuthenticator: Boolean = false
    ): SupabaseApiService {
        val normalizedBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit.Builder()
            .baseUrl(normalizedBase)
            .client(buildOkHttpClient(anonKey = anonKey, enableAuthenticator = enableAuthenticator))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(SupabaseApiService::class.java)
    }

    val apiService: SupabaseApiService by lazy {
        val configuredUrl = BuildConfig.SUPABASE_URL.ifBlank { "http://localhost" }
        createApiService(
            baseUrl = configuredUrl,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            enableAuthenticator = true
        )
    }
}
