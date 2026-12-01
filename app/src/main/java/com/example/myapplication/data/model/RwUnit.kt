package com.example.myapplication.data.model

data class RwUnit(
    val id: String,
    val code: String = "",
    val rwName: String,
    val kelurahan: String,
    val kecamatan: String,
    val city: String,
    val assignedCourierId: String? = null,
    val assignedCourier: String = "Belum Diatur",
    val isActive: Boolean = true
)
