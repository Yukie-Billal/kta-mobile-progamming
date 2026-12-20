package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.RemoteMappers
import com.example.myapplication.data.remote.ProfileUpdateDto
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.SetMyRwUnitRpcRequest
import com.example.myapplication.data.remote.SetUserRoleRpcRequest
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.ensureSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class UserRepository(
    private val userDao: UserDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {
    suspend fun updateProfile(userId: String, changes: ProfileUpdateDto, unitName: String): Result<Unit> = runCatching {
        require(userId.isNotBlank()) { "ID pengguna tidak tersedia." }
        val updated = api.updateProfile("eq.$userId", changes).firstOrNull()
            ?: error("Profil tidak diperbarui oleh server.")
        userDao.updateProfileFields(userId, updated.fullName, updated.phoneNumber.orEmpty(),
            updated.address.orEmpty(), updated.rwUnitId.orEmpty(), unitName)
    }

    @Volatile
    var lastSyncStale: Boolean = false
        private set

    fun getAllUsers(): Flow<List<User>> =
        userDao.getAllUsers().map { entities -> entities.map { it.toDomainModel() } }

    fun getUserById(userId: String): Flow<User?> =
        userDao.getUserById(userId).map { it?.toDomainModel() }

    suspend fun getUserByIdSync(userId: String): User? =
        userDao.getUserByIdSync(userId)?.toDomainModel()

    fun getUsersByRole(role: UserRole): Flow<List<User>> =
        userDao.getUsersByRole(role.name).map { entities -> entities.map { it.toDomainModel() } }

    suspend fun syncCurrentUserProfile(userId: String, emailFallback: String = ""): Result<User> =
        runCatching {
            val remote = api.queryProfiles("eq.$userId").firstOrNull()
                ?: error("Profil pengguna tidak ditemukan di server.")
            val existingEmail = userDao.getUserByIdSync(userId)?.email.orEmpty()
            val resolvedEmail = emailFallback.ifBlank { existingEmail }
            val domain = remote.toDomain(resolvedEmail)
            userDao.insertUser(domain.toEntity())
            domain
        }

    suspend fun syncProfiles(): Result<List<User>> = runCatching {
        val remoteProfiles = api.getProfiles()
        val existingById = userDao.getAllUsersSync().associateBy { it.id }
        val domainUsers = remoteProfiles.map { dto ->
            dto.toDomain(existingById[dto.id]?.email.orEmpty())
        }
        userDao.replaceAll(domainUsers.map { it.toEntity() })
        lastSyncStale = false
        domainUsers
    }

    suspend fun syncCouriers(): Result<List<User>> = runCatching {
        val remoteCouriers = api.getCouriers()
        val existingById = userDao.getAllUsersSync().associateBy { it.id }
        val domainCouriers = remoteCouriers.map { dto ->
            dto.toDomain(existingById[dto.id]?.email.orEmpty())
        }
        userDao.insertUsers(domainCouriers.map { it.toEntity() })
        domainCouriers
    }

    suspend fun saveLocalUser(user: User) {
        userDao.insertUser(user.toEntity())
    }

    suspend fun setUserRole(userId: String, newRole: UserRole): Result<Unit> = runCatching {
        val dbRole = RemoteMappers.roleToDbValue(newRole)
        api.setUserRoleRpc(SetUserRoleRpcRequest(userId = userId, role = dbRole)).ensureSuccess()
        runCatching { syncProfiles().getOrThrow() }
            .onFailure { lastSyncStale = true }
    }

    suspend fun setMyRwUnit(userId: String, email: String, rwUnitId: String): Result<User> = runCatching {
        api.setMyRwUnitRpc(SetMyRwUnitRpcRequest(rwUnitId = rwUnitId)).ensureSuccess()
        syncCurrentUserProfile(userId, email).getOrThrow()
    }
}
