package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.WasteItem

@Entity(tableName = "waste_catalog")
data class WasteItemEntity(
    @PrimaryKey val id: String,
    val code: String = "",
    val name: String,
    val category: String,
    val pricePerKg: Double,
    val factoryPricePerKg: Double = 0.0,
    val unit: String,
    val currentStockKg: Double = 0.0,
    val maxCapacityKg: Double = 1000.0,
    val description: String,
    val isAccepting: Boolean
)

fun WasteItemEntity.toDomainModel() = WasteItem(
    id = id,
    code = code,
    name = name,
    category = category,
    pricePerKg = pricePerKg,
    factoryPricePerKg = factoryPricePerKg,
    unit = unit,
    currentStockKg = currentStockKg,
    maxCapacityKg = maxCapacityKg,
    description = description,
    isAccepting = isAccepting
)

fun WasteItem.toEntity() = WasteItemEntity(
    id = id,
    code = code,
    name = name,
    category = category,
    pricePerKg = pricePerKg,
    factoryPricePerKg = factoryPricePerKg,
    unit = unit,
    currentStockKg = currentStockKg,
    maxCapacityKg = maxCapacityKg,
    description = description,
    isAccepting = isAccepting
)
