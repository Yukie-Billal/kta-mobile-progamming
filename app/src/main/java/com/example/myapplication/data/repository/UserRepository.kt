package com.example.myapplication.data.repository

import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.local.entities.toEntity
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.RemoteMappers
import com.example.myapplication.data.remote.ManageAccountRequest
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.SetMyRwUnitRpcRequest
import com.example.myapplication.data.remote.SetUserRoleRpcRequest
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.UpdateProfileRpcRequest
import com.example.myapplication.data.remote.ensureSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class UserRepository(
    private val userDao: UserDao,
    private val api: SupabaseApiService = SupabaseClient.apiService
) {
    /** Server (RPC update_profile) yang menentukan apakah pemanggil boleh mengubah profil ini. */
    suspend fun updateProfile(
        user: User,
        name: String,
        phone: String,
        address: String,
        rwUnitId: String
    ): Result<User> = runCatching {
        api.updateProfileRpc(
            UpdateProfileRpcRequest(user.id, name, phone, address, rwUnitId.ifBlank { null })
        ).ensureSuccess()
        syncCurrentUserProfile(user.id, user.email).getOrThrow()
    }

    suspend fun changeEmail(user: User, newEmail: String, currentPassword: String?): Result<User> = runCatching {
        api.manageAccount(
            ManageAccountRequest(
                action = "change_email",
                userId = user.id,
                email = newEmail,
                currentPassword = currentPassword
            )
        )
        user.copy(email = newEmail).also { userDao.insertUser(it.toEntity()) }
    }

    suspend fun createAccount(
        name: String,
        email: String,
        phone: String,
        password: String,
        role: UserRole,
        rwUnitId: String,
        address: String
    ): Result<Unit> = runCatching {
        api.manageAccount(
            ManageAccountRequest(
                action = "create",
                email = email,
                password = password,
                fullName = name,
                phoneNumber = phone,
                address = address,
                role = RemoteMappers.roleToDbValue(role),
                rwUnitId = rwUnitId.ifBlank { null }
            )
        )
        runCatching { syncProfiles().getOrThrow() }
            .onFailure { lastSyncStale = true }
    }

    suspend fun resetPassword(userId: String, newPassword: String): Result<Unit> = runCatching {
        api.manageAccount(
            ManageAccountRequest(action = "reset_password", userId = userId, password = newPassword)
        )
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
        // Hanya admin & super_admin yang menerima email akun lain dari server
        val emails = runCatching { api.listAccountEmails().associate { it.id to it.email.orEmpty() } }
            .getOrDefault(emptyMap())
        val existingById = userDao.getAllUsersSync().associateBy { it.id }
        val domainUsers = remoteProfiles.map { dto ->
            dto.toDomain(emails[dto.id] ?: existingById[dto.id]?.email.orEmpty())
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
