package com.example.myapplication.data.model

data class WasteItem(
    val id: String,
    val code: String = "",
    val name: String,
    val category: String,
    val pricePerKg: Double,
    val factoryPricePerKg: Double = 0.0,
    val unit: String = "kg",
    val currentStockKg: Double = 0.0,
    val maxCapacityKg: Double = 1000.0,
    val description: String,
    val isAccepting: Boolean = true
)
