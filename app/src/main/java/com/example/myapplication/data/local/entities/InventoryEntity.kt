package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.InventoryItem

@Entity(tableName = "inventory")
data class InventoryEntity(
    @PrimaryKey val id: String,
    val categoryName: String,
    val currentStockKg: Double,
    val maxCapacityKg: Double,
    val unit: String,
    val lastUpdated: Long
)

fun InventoryEntity.toDomainModel() = InventoryItem(
    id = id,
    categoryName = categoryName,
    currentStockKg = currentStockKg,
    maxCapacityKg = maxCapacityKg,
    unit = unit,
    lastUpdated = lastUpdated
)

fun InventoryItem.toEntity() = InventoryEntity(
    id = id,
    categoryName = categoryName,
    currentStockKg = currentStockKg,
    maxCapacityKg = maxCapacityKg,
    unit = unit,
    lastUpdated = lastUpdated
)
