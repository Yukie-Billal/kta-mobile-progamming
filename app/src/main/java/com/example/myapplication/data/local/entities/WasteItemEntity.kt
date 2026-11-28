package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.WasteItem

@Entity(tableName = "waste_catalog")
data class WasteItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val pricePerKg: Double,
    val unit: String,
    val description: String,
    val isAccepting: Boolean
)

fun WasteItemEntity.toDomainModel() = WasteItem(
    id = id,
    name = name,
    category = category,
    pricePerKg = pricePerKg,
    unit = unit,
    description = description,
    isAccepting = isAccepting
)

fun WasteItem.toEntity() = WasteItemEntity(
    id = id,
    name = name,
    category = category,
    pricePerKg = pricePerKg,
    unit = unit,
    description = description,
    isAccepting = isAccepting
)
