package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.RwUnit

@Entity(tableName = "rw_units")
data class RwUnitEntity(
    @PrimaryKey val id: String,
    val rwName: String,
    val kelurahan: String,
    val kecamatan: String,
    val city: String,
    val activeResidents: Int,
    val assignedCourier: String
)

fun RwUnitEntity.toDomainModel() = RwUnit(
    id = id,
    rwName = rwName,
    kelurahan = kelurahan,
    kecamatan = kecamatan,
    city = city,
    activeResidents = activeResidents,
    assignedCourier = assignedCourier
)

fun RwUnit.toEntity() = RwUnitEntity(
    id = id,
    rwName = rwName,
    kelurahan = kelurahan,
    kecamatan = kecamatan,
    city = city,
    activeResidents = activeResidents,
    assignedCourier = assignedCourier
)
