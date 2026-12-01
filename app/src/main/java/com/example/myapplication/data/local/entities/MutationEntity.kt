package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType

@Entity(tableName = "mutations")
data class MutationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val userName: String,
    val type: MutationType,
    val amount: Double,
    val timestamp: Long,
    val status: MutationStatus,
    val description: String,
    val rwUnitId: String,
    val withdrawalId: String? = null
)

fun MutationEntity.toDomainModel() = Mutation(
    id = id,
    userId = userId,
    userName = userName,
    type = type,
    amount = amount,
    timestamp = timestamp,
    status = status,
    description = description,
    rwUnitId = rwUnitId,
    withdrawalId = withdrawalId
)

fun Mutation.toEntity() = MutationEntity(
    id = id,
    userId = userId,
    userName = userName,
    type = type,
    amount = amount,
    timestamp = timestamp,
    status = status,
    description = description,
    rwUnitId = rwUnitId,
    withdrawalId = withdrawalId
)
