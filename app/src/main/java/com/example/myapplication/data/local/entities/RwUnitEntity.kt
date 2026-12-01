package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.RwUnit

@Entity(tableName = "rw_units")
data class RwUnitEntity(
    @PrimaryKey val id: String,
    val code: String = "",
    val rwName: String,
    val kelurahan: String,
    val kecamatan: String,
    val city: String,
    val assignedCourierId: String? = null,
    val assignedCourier: String = "Belum Diatur",
    val isActive: Boolean = true
)

fun RwUnitEntity.toDomainModel() = RwUnit(
    id = id,
    code = code,
    rwName = rwName,
    kelurahan = kelurahan,
    kecamatan = kecamatan,
    city = city,
    assignedCourierId = assignedCourierId,
    assignedCourier = assignedCourier,
    isActive = isActive
)

fun RwUnit.toEntity() = RwUnitEntity(
    id = id,
    code = code,
    rwName = rwName,
    kelurahan = kelurahan,
    kecamatan = kecamatan,
    city = city,
    assignedCourierId = assignedCourierId,
    assignedCourier = assignedCourier,
    isActive = isActive
)
