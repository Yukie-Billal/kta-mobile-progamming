package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.remote.AssignCourierRpcRequest
import com.example.myapplication.data.remote.CancelPickupRpcRequest
import com.example.myapplication.data.remote.CompletePickupItemParam
import com.example.myapplication.data.remote.CompletePickupRpcRequest
import com.example.myapplication.data.remote.CompletePickupRpcResponse
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.ensureSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PickupRepository(
    private val pickupDao: PickupDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {
    @Volatile
    var lastSyncStale: Boolean = false
        private set

    fun getAllPickupRequests(): Flow<List<PickupRequest>> =
        pickupDao.getAllPickupRequests().map { entities -> entities.map { it.toDomainModel() } }

    fun getPickupsByResident(residentId: String): Flow<List<PickupRequest>> =
        pickupDao.getPickupsByResident(residentId).map { entities -> entities.map { it.toDomainModel() } }

    fun getPickupsByCourier(courierId: String): Flow<List<PickupRequest>> =
        pickupDao.getPickupsByCourier(courierId).map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase(wargaIdFilter: String? = null): Result<List<PickupRequest>> = runCatching {
        val remotePickups = if (!wargaIdFilter.isNullOrBlank()) {
            api.getPickupRequestsByWarga("eq.$wargaIdFilter")
        } else {
            api.getPickupRequests()
        }
        val domainPickups = remotePickups.map { it.toDomain() }
        pickupDao.replaceAll(domainPickups.map { it.toEntity() })
        lastSyncStale = false
        domainPickups
    }

    suspend fun createPickupRequest(
        wargaId: String,
        pickupAddress: String,
        wasteSummary: String,
        estimatedWeightKg: Double,
        scheduledAtIso: String,
        timeSlot: String,
        notes: String?
    ): Result<PickupRequest> = runCatching {
        val combinedNotes = buildString {
            append(wasteSummary.trim())
            if (!notes.isNullOrBlank()) {
                append(" | Catatan: ")
                append(notes.trim())
            }
        }
        val payload = mapOf(
            "warga_id" to wargaId,
            "scheduled_at" to scheduledAtIso,
            "time_slot" to timeSlot,
            "pickup_address" to pickupAddress,
            "notes" to combinedNotes,
            "total_estimated_weight_kg" to estimatedWeightKg
        )
        val created = api.createPickupRequest(payload).firstOrNull()?.toDomain()
            ?: error("Server tidak mengembalikan data penjemputan.")
        runCatching { syncWithSupabase(wargaIdFilter = wargaId).getOrThrow() }
            .onFailure {
                lastSyncStale = true
                pickupDao.insertPickupRequest(created.toEntity())
            }
        created
    }

    suspend fun assignCourier(pickupId: String, courierId: String): Result<Unit> = runCatching {
        api.assignCourierRpc(
            AssignCourierRpcRequest(
                pickupId = pickupId,
                courierId = courierId
            )
        ).ensureSuccess()
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure { lastSyncStale = true }
    }

    suspend fun completePickup(
        pickupId: String,
        items: List<CompletePickupItemParam>
    ): Result<CompletePickupRpcResponse> = runCatching {
        val response = api.completePickupRpc(
            CompletePickupRpcRequest(
                pickupId = pickupId,
                items = items
            )
        )
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure { lastSyncStale = true }
        response
    }

    suspend fun cancelPickup(pickupId: String, wargaId: String? = null): Result<Unit> = runCatching {
        api.cancelPickupRpc(CancelPickupRpcRequest(pickupId = pickupId)).ensureSuccess()
        runCatching { syncWithSupabase(wargaIdFilter = wargaId).getOrThrow() }
            .onFailure { lastSyncStale = true }
    }
}
