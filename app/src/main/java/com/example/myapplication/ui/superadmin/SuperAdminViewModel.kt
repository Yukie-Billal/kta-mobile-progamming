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

    val couriers: StateFlow<List<User>> = userRepository.getUsersByRole(UserRole.PETUGAS_LAPANGAN)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rwUnits: StateFlow<List<RwUnit>> = rwUnitRepository.getAllRwUnits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = auditRepository.getAllAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _isLoadingMoreLogs = MutableStateFlow(false)
    val isLoadingMoreLogs: StateFlow<Boolean> = _isLoadingMoreLogs.asStateFlow()

    private val _hasMoreAuditLogs = MutableStateFlow(true)
    val hasMoreAuditLogs: StateFlow<Boolean> = _hasMoreAuditLogs.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private var lastObservedUserId: String? = authManager.currentUser.value?.id

    init {
        viewModelScope.launch {
            authManager.currentUser.collect { user ->
                val newId = user?.id
                if (newId != lastObservedUserId) {
                    lastObservedUserId = newId
                    _isOffline.value = false
                    _syncError.value = null
                    _isSubmitting.value = false
                    _hasMoreAuditLogs.value = true
                }
            }
        }
    }

    fun refreshData() {
        val admin = authManager.currentUser.value ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val profileResult = userRepository.syncCurrentUserProfile(admin.id, admin.email)
            profileResult.onSuccess { syncedAdmin ->
                authManager.onProfileSynced(syncedAdmin)
            }
            val auditResult = auditRepository.syncWithSupabase(limit = AUDIT_PAGE_SIZE, offset = 0, append = false)
            auditResult.onSuccess { logs ->
                _hasMoreAuditLogs.value = logs.size >= AUDIT_PAGE_SIZE
            }
            val results = listOf(
                profileResult,
                userRepository.syncProfiles(),
                userRepository.syncCouriers(),
                rwUnitRepository.syncWithSupabase(),
                auditResult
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

    fun loadMoreAuditLogs() {
        if (_isLoadingMoreLogs.value || !_hasMoreAuditLogs.value) return
        _isLoadingMoreLogs.value = true
        viewModelScope.launch {
            try {
                val offset = auditLogs.value.size
                auditRepository.syncWithSupabase(limit = AUDIT_PAGE_SIZE, offset = offset, append = true)
                    .onSuccess { nextPage ->
                        _hasMoreAuditLogs.value = nextPage.size >= AUDIT_PAGE_SIZE
                        _isOffline.value = false
                        _syncError.value = null
                    }
                    .onFailure { err ->
                        _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                        _syncError.value = SupabaseErrorParser.parseErrorMessage(err)
                    }
            } finally {
                _isLoadingMoreLogs.value = false
            }
        }
    }

    fun updateUserRole(
        userId: String,
        newRole: UserRole,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        viewModelScope.launch {
            try {
                userRepository.setUserRole(userId, newRole)
                    .onSuccess {
                        val auditSyncOk = auditRepository.syncWithSupabase(limit = AUDIT_PAGE_SIZE, offset = 0, append = false).isSuccess
                        if (userRepository.lastSyncStale || !auditSyncOk) {
                            _isOffline.value = true
                            _syncError.value = "Role diperbarui, namun sinkronisasi tampilan tertunda."
                        } else {
                            _isOffline.value = false
                            _syncError.value = null
                        }
                        onSuccess()
                    }
                    .onFailure { err ->
                        _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                        onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal memperbarui role pengguna."))
                    }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun createAccount(
        name: String,
        email: String,
        phone: String,
        password: String,
        role: UserRole,
        rwUnitId: String,
        address: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = submitAccountChange("Gagal menambah akun.", onSuccess, onError) {
        userRepository.createAccount(name, email, phone, password, role, rwUnitId, address)
    }

    fun resetPassword(userId: String, newPassword: String, onSuccess: () -> Unit, onError: (String) -> Unit) =
        submitAccountChange("Gagal mereset kata sandi.", onSuccess, onError) {
            userRepository.resetPassword(userId, newPassword)
        }

    private fun submitAccountChange(
        fallback: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        action: suspend () -> Result<Unit>
    ) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        viewModelScope.launch {
            try {
                action().onSuccess {
                    auditRepository.syncWithSupabase(limit = AUDIT_PAGE_SIZE, offset = 0, append = false)
                    onSuccess()
                }.onFailure { onError(SupabaseErrorParser.parseErrorMessage(it, fallback)) }
            } finally {
                _isSubmitting.value = false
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
        assignedCourierId: String? = null,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        viewModelScope.launch {
            try {
                rwUnitRepository.addRwUnit(
                    code = code,
                    rwName = rwName,
                    kelurahan = kelurahan,
                    kecamatan = kecamatan,
                    city = city,
                    assignedCourierName = assignedCourier,
                    assignedCourierId = assignedCourierId
                ).onSuccess {
                    val auditSyncOk = auditRepository.syncWithSupabase(limit = AUDIT_PAGE_SIZE, offset = 0, append = false).isSuccess
                    if (rwUnitRepository.lastSyncStale || !auditSyncOk) {
                        _isOffline.value = true
                        _syncError.value = "Unit RW ditambahkan, namun sinkronisasi tampilan tertunda."
                    } else {
                        _isOffline.value = false
                        _syncError.value = null
                    }
                    onSuccess()
                }.onFailure { err ->
                    _isOffline.value = SupabaseErrorParser.isNetworkError(err)
                    onError(SupabaseErrorParser.parseErrorMessage(err, "Gagal menambahkan unit RW."))
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    companion object {
        const val AUDIT_PAGE_SIZE = 50
    }
}
