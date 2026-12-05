package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.AuditLogDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AuditRepository(
    private val auditLogDao: AuditLogDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {

    fun getAllAuditLogs(): Flow<List<AuditLog>> =
        auditLogDao.getAllAuditLogs().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase(
        limit: Int = 50,
        offset: Int = 0,
        append: Boolean = false
    ): Result<List<AuditLog>> = runCatching {
        val remoteLogs = api.getAuditLogs(limit = limit, offset = offset)
        val domainLogs = remoteLogs.map { it.toDomain() }
        val entities = domainLogs.map { it.toEntity() }
        if (append) {
            auditLogDao.insertAuditLogs(entities)
        } else {
            auditLogDao.replaceAll(entities)
        }
        domainLogs
    }
}
