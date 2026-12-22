package com.example.myapplication.ui.profile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.auth.PhoneNormalizer
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val users = UserRepository(db.userDao())
    private val units = RwUnitRepository(db.rwUnitDao())
    private val session = AuthManager.getInstance(application)
    val currentUser = combine(session.currentUser, users.getAllUsers()) { current, cached ->
        cached.find { it.id == current?.id } ?: current
    }.stateIn(viewModelScope, SharingStarted.Eagerly, session.currentUser.value)
    val allUsers = users.getAllUsers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val rwUnits = units.getAllRwUnits().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun clearError() { _error.value = null }

    fun refreshUsers() {
        if (_loading.value) return
        _loading.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                users.syncProfiles().onFailure { _error.value = SupabaseErrorParser.parseErrorMessage(it) }
            } finally {
                _loading.value = false
            }
        }
    }

    /** Cermin aturan can_manage_profile di database, hanya untuk tampilan. Server tetap yang memutuskan. */
    fun canEdit(target: User): Boolean {
        val me = currentUser.value ?: return false
        return target.id == me.id || me.role == UserRole.SUPER_ADMIN ||
            (me.role == UserRole.ADMIN_GUDANG && target.role in setOf(UserRole.WARGA, UserRole.PETUGAS_LAPANGAN))
    }

    fun save(
        user: User,
        name: String,
        email: String,
        currentPassword: String,
        phone: String,
        address: String,
        unitId: String,
        onSaved: () -> Unit
    ) {
        if (_loading.value) return
        val isSelf = currentUser.value?.id == user.id
        val cleanEmail = email.trim().lowercase()
        val emailChanged = cleanEmail != user.email.lowercase()
        val normalized = PhoneNormalizer.normalize(phone)?.takeIf { it.matches(Regex("""\+628\d{7,12}""")) }
        _error.value = when {
            !canEdit(user) -> "Akses tidak tersedia."
            name.isBlank() -> "Nama wajib diisi."
            emailChanged && !cleanEmail.matches(Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""")) -> "Format email tidak valid."
            emailChanged && isSelf && currentPassword.isBlank() -> "Masukkan kata sandi saat ini untuk mengganti email."
            normalized == null -> "Masukkan nomor seluler Indonesia yang valid."
            address.isBlank() -> "Alamat wajib diisi."
            unitId.isBlank() && user.role in setOf(UserRole.WARGA, UserRole.PETUGAS_LAPANGAN) -> "Pilih unit RW."
            else -> null
        }
        if (_error.value != null || normalized == null) return
        _loading.value = true
        viewModelScope.launch {
            try {
                val saved = users.updateProfile(user, name.trim(), normalized, address.trim(), unitId)
                    .onFailure { _error.value = SupabaseErrorParser.parseErrorMessage(it, "Gagal menyimpan profil.") }
                    .getOrNull() ?: return@launch
                if (isSelf) session.onProfileSynced(saved)
                if (emailChanged) {
                    users.changeEmail(saved, cleanEmail, currentPassword.takeIf { isSelf })
                        .onFailure {
                            _error.value = "Data lain tersimpan, tetapi email belum berubah: " +
                                SupabaseErrorParser.parseErrorMessage(it, "Gagal mengubah email.")
                        }.getOrNull() ?: return@launch
                    if (isSelf) session.onOwnEmailChanged(cleanEmail)
                }
                onSaved()
            } finally {
                _loading.value = false
            }
        }
    }
}
