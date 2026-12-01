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
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.AuditRepository
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    fun refreshData() {
        authManager.currentUser.value ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val results = listOf(
                userRepository.syncProfiles(),
                rwUnitRepository.syncWithSupabase(),
                auditRepository.syncWithSupabase()
            )
            val firstFailure = results.firstNotNullOfOrNull { it.exceptionOrNull() }
            if (firstFailure != null) {
                _isOffline.value = SupabaseErrorParser.isNetworkError(firstFailure)
                _syncError.value = SupabaseErrorParser.parseErrorMessage(firstFailure)
            } else {
                _isOffline.value = false
                _syncError.value = null
            }
            _isRefreshing.value = false
        }
    }

    fun updateUserRole(
        userId: String,
        newRole: UserRole,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            userRepository.setUserRole(userId, newRole)
                .onSuccess {
                    auditRepository.syncWithSupabase()
                    _isOffline.value = false
                    onSuccess()
                }
                .onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal memperbarui role pengguna."))
                }
        }
    }

    fun addRwUnit(
        code: String,
        rwName: String,
        kelurahan: String,
        kecamatan: String,
        city: String,
        assignedCourier: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            rwUnitRepository.addRwUnit(
                code = code,
                rwName = rwName,
                kelurahan = kelurahan,
                kecamatan = kecamatan,
                city = city,
                assignedCourierName = assignedCourier
            ).onSuccess {
                auditRepository.syncWithSupabase()
                _isOffline.value = false
                onSuccess()
            }.onFailure { err ->
                _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menambahkan unit RW."))
            }
        }
    }
}
