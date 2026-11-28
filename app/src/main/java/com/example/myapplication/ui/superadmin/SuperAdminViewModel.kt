package com.example.myapplication.ui.superadmin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.repository.AuditRepository
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SuperAdminViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val userRepository = UserRepository(db.userDao())
    private val rwUnitRepository = RwUnitRepository(db.rwUnitDao())
    private val auditRepository = AuditRepository(db.auditLogDao())
    private val authManager = AuthManager.getInstance(application)

    val currentSuperAdmin: StateFlow<User?> = authManager.currentUser

    val allUsers: StateFlow<List<User>> = userRepository.getAllUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rwUnits: StateFlow<List<RwUnit>> = rwUnitRepository.getAllRwUnits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = auditRepository.getAllAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateUserRole(userId: String, userName: String, newRole: UserRole, onSuccess: () -> Unit) {
        val admin = currentSuperAdmin.value ?: return
        viewModelScope.launch {
            val user = userRepository.getUserByIdSync(userId)
            if (user != null) {
                val updatedUser = user.copy(role = newRole)
                userRepository.updateUser(updatedUser)
                auditRepository.insertAuditLog(
                    AuditLog(
                        id = "log_${System.currentTimeMillis()}",
                        actorName = admin.name,
                        actorRole = UserRole.SUPER_ADMIN,
                        action = "UPDATE_ROLE",
                        details = "Mengubah role $userName menjadi ${newRole.displayName}",
                        status = "SUCCESS"
                    )
                )
                onSuccess()
            }
        }
    }

    fun addRwUnit(
        rwName: String,
        kelurahan: String,
        kecamatan: String,
        city: String,
        assignedCourier: String,
        onSuccess: () -> Unit
    ) {
        val admin = currentSuperAdmin.value ?: return
        viewModelScope.launch {
            val unit = RwUnit(
                id = "rw_${System.currentTimeMillis()}",
                rwName = rwName,
                kelurahan = kelurahan,
                kecamatan = kecamatan,
                city = city,
                activeResidents = 0,
                assignedCourier = assignedCourier
            )
            rwUnitRepository.insertRwUnit(unit)
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = admin.name,
                    actorRole = UserRole.SUPER_ADMIN,
                    action = "ADD_RW_UNIT",
                    details = "Menambahkan unit RW master data: $rwName ($kelurahan, $city)",
                    status = "SUCCESS"
                )
            )
            onSuccess()
        }
    }

    fun clearAuditLogs(onSuccess: () -> Unit) {
        val admin = currentSuperAdmin.value ?: return
        viewModelScope.launch {
            auditRepository.clearAuditLogs()
            auditRepository.insertAuditLog(
                AuditLog(
                    id = "log_${System.currentTimeMillis()}",
                    actorName = admin.name,
                    actorRole = UserRole.SUPER_ADMIN,
                    action = "CLEAR_LOGS",
                    details = "Membersihkan riwayat log audit sistem",
                    status = "INFO"
                )
            )
            onSuccess()
        }
    }
}
