package com.example.myapplication.data.remote

import com.squareup.moshi.Json

data class ProfileUpdateDto(
    @Json(name = "phone_number") val phoneNumber: String,
    @Json(name = "address") val address: String,
    @Json(name = "rw_unit_id") val rwUnitId: String,
    @Json(name = "full_name") val fullName: String? = null
)
