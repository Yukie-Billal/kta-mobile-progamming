package com.example.myapplication.data.model

data class User(
    val id: String,
    val name: String,
    val email: String,
    val phone: String,
    val role: UserRole,
    val rwUnitId: String,
    val rwUnitName: String = "",
    val address: String,
    val balance: Double = 0.0,
    val totalWasteKg: Double = 0.0,
    val avatarUrl: String? = null
)
