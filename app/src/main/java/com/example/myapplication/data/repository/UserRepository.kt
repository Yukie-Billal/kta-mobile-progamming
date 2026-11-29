package com.example.myapplication.data.repository

import com.example.myapplication.data.local.DatabaseInitializer
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.ProfileDto
import com.example.myapplication.data.remote.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class UserRepository(private val userDao: UserDao) {

    fun getAllUsers(): Flow<List<User>> =
        userDao.getAllUsers().map { entities -> entities.map { it.toDomainModel() } }

    fun getUserById(userId: String): Flow<User?> =
        userDao.getUserById(userId).map { it?.toDomainModel() }

    suspend fun getUserByIdSync(userId: String): User? =
        userDao.getUserByIdSync(userId)?.toDomainModel()

    fun getUsersByRole(role: UserRole): Flow<List<User>> =
        userDao.getUsersByRole(role.name).map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncWithSupabase() {
        try {
            val remoteProfiles = SupabaseClient.apiService.getProfiles()
            if (remoteProfiles.isNotEmpty()) {
                val domainUsers = remoteProfiles.map { dto ->
                    val domainRole = when (dto.role.lowercase()) {
                        "petugas" -> UserRole.PETUGAS_LAPANGAN
                        "admin" -> UserRole.ADMIN_GUDANG
                        "super_admin" -> UserRole.SUPER_ADMIN
                        else -> UserRole.WARGA
                    }
                    User(
                        id = dto.id,
                        name = dto.fullName,
                        email = "${dto.fullName.lowercase().replace(" ", "")}@bsb.id",
                        phone = dto.phoneNumber ?: "0812-0000-0000",
                        role = domainRole,
                        rwUnitId = dto.rwUnit ?: "rw_05_sukajadi",
                        balance = dto.currentBalance,
                        totalWasteKg = 0.0,
                        address = dto.address ?: "Bandung Raya"
                    )
                }
                userDao.insertUsers(domainUsers.map { it.toEntity() })
            } else {
                userDao.insertUsers(DatabaseInitializer.seedUsers)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            userDao.insertUsers(DatabaseInitializer.seedUsers)
        }
    }

    suspend fun saveLocalUser(user: User) {
        userDao.insertUser(user.toEntity())
    }

    suspend fun saveUser(user: User) {
        userDao.insertUser(user.toEntity())
        try {
            val dtoRole = when (user.role) {
                UserRole.PETUGAS_LAPANGAN -> "petugas"
                UserRole.ADMIN_GUDANG -> "admin"
                UserRole.SUPER_ADMIN -> "super_admin"
                else -> "warga"
            }
            SupabaseClient.apiService.createProfile(
                ProfileDto(
                    id = user.id,
                    fullName = user.name,
                    phoneNumber = user.phone,
                    role = dtoRole,
                    rwUnit = user.rwUnitId,
                    address = user.address,
                    currentBalance = user.balance
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun updateUser(user: User) {
        userDao.updateUser(user.toEntity())
        try {
            SupabaseClient.apiService.updateProfile(
                idQuery = "eq.${user.id}",
                profile = mapOf(
                    "full_name" to user.name,
                    "phone_number" to user.phone,
                    "rw_unit" to user.rwUnitId,
                    "address" to user.address,
                    "current_balance" to user.balance
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun addBalanceAndWaste(userId: String, amount: Double, wasteKg: Double) {
        userDao.updateBalanceAndWaste(userId, amount, wasteKg)
    }

    suspend fun deductBalance(userId: String, amount: Double) {
        userDao.deductBalance(userId, amount)
    }

    suspend fun deleteUser(userId: String) {
        userDao.deleteUser(userId)
    }
}
