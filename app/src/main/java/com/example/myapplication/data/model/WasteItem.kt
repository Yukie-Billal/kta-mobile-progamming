package com.example.myapplication.data.model

data class WasteItem(
    val id: String,
    val name: String,
    val category: String, // e.g., "Plastik", "Kertas", "Logam", "Kaca", "Minyak"
    val pricePerKg: Double,
    val unit: String = "kg",
    val description: String,
    val isAccepting: Boolean = true
)
