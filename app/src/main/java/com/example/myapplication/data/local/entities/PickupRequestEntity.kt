package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus

@Entity(tableName = "pickup_requests")
data class PickupRequestEntity(
    @PrimaryKey val id: String,
    val residentId: String,
    val residentName: String,
    val residentPhone: String,
    val address: String,
    val rwUnitId: String,
    val rwUnitName: String = "",
    val wasteTypeSummary: String,
    val estimatedWeightKg: Double,
    val actualWeightKg: Double? = null,
    val totalEarnings: Double? = null,
    val status: PickupStatus,
    val assignedCourierId: String? = null,
    val assignedCourierName: String? = null,
    val scheduledAt: String = "",
    val timeSlot: String = "08:00 - 10:00 WIB",
    val createdAt: Long,
    val completedAt: Long? = null,
    val notes: String? = null
)

fun PickupRequestEntity.toDomainModel() = PickupRequest(
    id = id,
    residentId = residentId,
    residentName = residentName,
    residentPhone = residentPhone,
    address = address,
    rwUnitId = rwUnitId,
    rwUnitName = rwUnitName,
    wasteTypeSummary = wasteTypeSummary,
    estimatedWeightKg = estimatedWeightKg,
    actualWeightKg = actualWeightKg,
    totalEarnings = totalEarnings,
    status = status,
    assignedCourierId = assignedCourierId,
    assignedCourierName = assignedCourierName,
    scheduledAt = scheduledAt,
    timeSlot = timeSlot,
    createdAt = createdAt,
    completedAt = completedAt,
    notes = notes
)

fun PickupRequest.toEntity() = PickupRequestEntity(
    id = id,
    residentId = residentId,
    residentName = residentName,
    residentPhone = residentPhone,
    address = address,
    rwUnitId = rwUnitId,
    rwUnitName = rwUnitName,
    wasteTypeSummary = wasteTypeSummary,
    estimatedWeightKg = estimatedWeightKg,
    actualWeightKg = actualWeightKg,
    totalEarnings = totalEarnings,
    status = status,
    assignedCourierId = assignedCourierId,
    assignedCourierName = assignedCourierName,
    scheduledAt = scheduledAt,
    timeSlot = timeSlot,
    createdAt = createdAt,
    completedAt = completedAt,
    notes = notes
)
