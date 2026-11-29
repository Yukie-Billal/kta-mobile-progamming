package com.example.myapplication.data.repository

import com.example.myapplication.data.local.DatabaseInitializer
import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.remote.PickupRequestDto
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PickupRepository(private val pickupDao: PickupDao) {

    fun getAllPickupRequests(): Flow<List<PickupRequest>> =
        pickupDao.getAllPickupRequests().map { entities -> entities.map { it.toDomainModel() } }

    fun getPickupsByResident(residentId: String): Flow<List<PickupRequest>> =
        pickupDao.getPickupsByResident(residentId).map { entities -> entities.map { it.toDomainModel() } }

    fun getPickupsByCourier(courierId: String): Flow<List<PickupRequest>> =
        pickupDao.getPickupsByCourier(courierId).map { entities -> entities.map { it.toDomainModel() } }

    suspend fun getPickupById(id: String): PickupRequest? =
        pickupDao.getPickupById(id)?.toDomainModel()

    suspend fun syncWithSupabase() {
        try {
            val remotePickups = SupabaseClient.apiService.getPickupRequests()
            if (remotePickups.isNotEmpty()) {
                val domainPickups = remotePickups.map { dto ->
                    val domainStatus = when (dto.status.lowercase()) {
                        "scheduled", "assigned" -> PickupStatus.ASSIGNED
                        "in_progress", "picked_up" -> PickupStatus.IN_PROGRESS
                        "completed" -> PickupStatus.COMPLETED
                        "cancelled" -> PickupStatus.CANCELLED
                        else -> PickupStatus.PENDING
                    }
                    PickupRequest(
                        id = dto.id ?: "PR-${System.currentTimeMillis()}",
                        residentId = dto.wargaId,
                        residentName = "Warga (Nasabah RW)",
                        residentPhone = "0812-3456-7890",
                        address = dto.pickupAddress,
                        rwUnitId = "rw_05_sukajadi",
                        wasteTypeSummary = dto.notes ?: "Sampah Terpilah",
                        estimatedWeightKg = dto.totalEstimatedWeightKg,
                        actualWeightKg = if (dto.totalActualWeightKg > 0) dto.totalActualWeightKg else null,
                        totalEarnings = if (dto.totalEarnedRp > 0) dto.totalEarnedRp else null,
                        scheduledDate = dto.scheduledDate,
                        status = domainStatus,
                        assignedCourierId = dto.petugasId,
                        assignedCourierName = if (dto.petugasId != null) "Kang Dedi Supriadi" else null,
                        notes = dto.notes
                    )
                }
                pickupDao.insertPickupRequests(domainPickups.map { it.toEntity() })
            } else {
                pickupDao.insertPickupRequests(DatabaseInitializer.seedPickupRequests)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            pickupDao.insertPickupRequests(DatabaseInitializer.seedPickupRequests)
        }
    }

    private fun isValidUuid(value: String): Boolean {
        return try {
            java.util.UUID.fromString(value)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun insertPickupRequest(request: PickupRequest) {
        pickupDao.insertPickupRequest(request.toEntity())
        try {
            SupabaseClient.apiService.createPickupRequest(
                PickupRequestDto(
                    id = if (isValidUuid(request.id)) request.id else null,
                    wargaId = request.residentId,
                    petugasId = request.assignedCourierId,
                    scheduledDate = request.scheduledDate,
                    pickupAddress = request.address,
                    notes = request.wasteTypeSummary,
                    status = request.status.name.lowercase(),
                    totalEstimatedWeightKg = request.estimatedWeightKg,
                    totalActualWeightKg = request.actualWeightKg ?: 0.0,
                    totalEarnedRp = request.totalEarnings ?: 0.0
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun updatePickupRequest(request: PickupRequest) {
        pickupDao.updatePickupRequest(request.toEntity())
        try {
            SupabaseClient.apiService.updatePickupRequest(
                idQuery = "eq.${request.id}",
                request = mapOf(
                    "status" to request.status.name.lowercase(),
                    "petugas_id" to request.assignedCourierId,
                    "total_actual_weight_kg" to (request.actualWeightKg ?: 0.0),
                    "total_earned_rp" to (request.totalEarnings ?: 0.0)
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun assignCourier(id: String, courierId: String, courierName: String) {
        pickupDao.assignCourier(id, courierId, courierName, PickupStatus.ASSIGNED)
        try {
            SupabaseClient.apiService.updatePickupRequest(
                idQuery = "eq.$id",
                request = mapOf(
                    "status" to "assigned",
                    "petugas_id" to courierId
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun completePickup(id: String, weightKg: Double, earnings: Double) {
        pickupDao.completePickup(id, weightKg, earnings, PickupStatus.COMPLETED)
        try {
            SupabaseClient.apiService.updatePickupRequest(
                idQuery = "eq.$id",
                request = mapOf(
                    "status" to "completed",
                    "total_actual_weight_kg" to weightKg,
                    "total_earned_rp" to earnings
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
