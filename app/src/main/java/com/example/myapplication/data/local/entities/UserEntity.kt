package com.example.myapplication.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String,
    val phone: String,
    val role: UserRole,
    val rwUnitId: String,
    val rwUnitName: String = "",
    val address: String,
    val balance: Double,
    val totalWasteKg: Double,
    val avatarUrl: String? = null
)

fun UserEntity.toDomainModel() = User(
    id = id,
    name = name,
    email = email,
    phone = phone,
    role = role,
    rwUnitId = rwUnitId,
    rwUnitName = rwUnitName,
    address = address,
    balance = balance,
    totalWasteKg = totalWasteKg,
    avatarUrl = avatarUrl
)

fun User.toEntity() = UserEntity(
    id = id,
    name = name,
    email = email,
    phone = phone,
    role = role,
    rwUnitId = rwUnitId,
    rwUnitName = rwUnitName,
    address = address,
    balance = balance,
    totalWasteKg = totalWasteKg,
    avatarUrl = avatarUrl
)
