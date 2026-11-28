package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.model.UserRole

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val timestamp: Long,
    val actorName: String,
    val actorRole: UserRole,
    val action: String,
    val details: String,
    val status: String
)

fun AuditLogEntity.toDomainModel() = AuditLog(
    id = id,
    timestamp = timestamp,
    actorName = actorName,
    actorRole = actorRole,
    action = action,
    details = details,
    status = status
)

fun AuditLog.toEntity() = AuditLogEntity(
    id = id,
    timestamp = timestamp,
    actorName = actorName,
    actorRole = actorRole,
    action = action,
    details = details,
    status = status
)
