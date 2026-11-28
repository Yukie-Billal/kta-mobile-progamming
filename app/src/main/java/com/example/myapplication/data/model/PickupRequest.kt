package com.example.myapplication.data.model

enum class PickupStatus(val label: String) {
    PENDING("Menunggu Kurir"),
    ASSIGNED("Terjadwal"),
    IN_PROGRESS("Sedang Dijemput"),
    COMPLETED("Selesai & Ditimbang"),
    CANCELLED("Dibatalkan")
}

data class PickupRequest(
    val id: String,
    val residentId: String,
    val residentName: String,
    val residentPhone: String,
    val address: String,
    val rwUnitId: String,
    val wasteTypeSummary: String, // e.g., "PET (3kg), Kardus (5kg)"
    val estimatedWeightKg: Double,
    val actualWeightKg: Double? = null,
    val totalEarnings: Double? = null,
    val status: PickupStatus = PickupStatus.PENDING,
    val assignedCourierId: String? = null,
    val assignedCourierName: String? = null,
    val scheduledDate: String, // e.g. "2025-05-20" or "Hari ini, 14:00"
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val notes: String? = null
)
