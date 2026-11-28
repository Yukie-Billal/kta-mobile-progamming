package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.AuditLogDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.AuditLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AuditRepository(private val auditLogDao: AuditLogDao) {

    fun getAllAuditLogs(): Flow<List<AuditLog>> =
        auditLogDao.getAllAuditLogs().map { entities -> entities.map { it.toDomainModel() } }

    suspend fun insertAuditLog(log: AuditLog) {
        auditLogDao.insertAuditLog(log.toEntity())
    }

    suspend fun clearAuditLogs() {
        auditLogDao.clearAuditLogs()
    }
}
