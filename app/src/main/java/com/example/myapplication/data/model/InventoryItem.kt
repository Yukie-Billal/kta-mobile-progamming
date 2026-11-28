package com.example.myapplication.data.model

data class InventoryItem(
    val id: String,
    val categoryName: String, // e.g. "PET", "HDPE", "Kardus", "Aluminium", "Kaca"
    val currentStockKg: Double,
    val maxCapacityKg: Double,
    val unit: String = "kg",
    val lastUpdated: Long = System.currentTimeMillis()
)
