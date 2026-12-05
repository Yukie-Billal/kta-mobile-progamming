package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.RwUnitDto
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RwUnitRepository(
    private val rwUnitDao: RwUnitDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {
    @Volatile
    var lastSyncStale: Boolean = false
        private set

    fun getAllRwUnits(): Flow<List<RwUnit>> =
        rwUnitDao.getAllRwUnits().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase(): Result<List<RwUnit>> = runCatching {
        val remoteUnits = api.getRwUnits()
        val domainUnits = remoteUnits.map { it.toDomain() }
        rwUnitDao.replaceAll(domainUnits.map { it.toEntity() })
        lastSyncStale = false
        domainUnits
    }

    suspend fun addRwUnit(
        code: String,
        rwName: String,
        kelurahan: String,
        kecamatan: String,
        city: String,
        assignedCourierName: String,
        assignedCourierId: String? = null
    ): Result<RwUnit> = runCatching {
        val created = api.createRwUnit(
            RwUnitDto(
                code = code,
                name = rwName,
                kelurahan = kelurahan,
                kecamatan = kecamatan,
                city = city,
                assignedCourierId = assignedCourierId?.ifBlank { null },
                assignedCourierName = assignedCourierName.ifBlank { null }
            )
        ).firstOrNull()?.toDomain() ?: error("Gagal menyimpan unit RW ke server.")
        runCatching { syncWithSupabase().getOrThrow() }
            .onFailure {
                lastSyncStale = true
                rwUnitDao.insertRwUnits(listOf(created.toEntity()))
            }
        created
    }
}
