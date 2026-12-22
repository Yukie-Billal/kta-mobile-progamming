package com.example.myapplication.data.remote

import com.squareup.moshi.Json

data class UpdateProfileRpcRequest(
    @Json(name = "p_user_id") val userId: String,
    @Json(name = "p_full_name") val fullName: String,
    @Json(name = "p_phone_number") val phoneNumber: String,
    @Json(name = "p_address") val address: String,
    @Json(name = "p_rw_unit_id") val rwUnitId: String?
)

data class AccountEmailDto(
    @Json(name = "id") val id: String,
    @Json(name = "email") val email: String? = null
)

/** Body Edge Function `manage-accounts`. Field null tidak ikut dikirim. */
data class ManageAccountRequest(
    @Json(name = "action") val action: String,
    @Json(name = "user_id") val userId: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "password") val password: String? = null,
    @Json(name = "current_password") val currentPassword: String? = null,
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "role") val role: String? = null,
    @Json(name = "rw_unit_id") val rwUnitId: String? = null
)

data class ManageAccountResponse(
    @Json(name = "user_id") val userId: String
)
