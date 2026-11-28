package com.example.myapplication.data.model

data class RwUnit(
    val id: String,
    val rwName: String,
    val kelurahan: String,
    val kecamatan: String,
    val city: String,
    val activeResidents: Int = 0,
    val assignedCourier: String = "Belum Diatur"
)
