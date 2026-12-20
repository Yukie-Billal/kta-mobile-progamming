package com.example.myapplication.ui.profile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.auth.PhoneNormalizer
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.User
import com.example.myapplication.data.remote.ProfileUpdateDto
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

    fun save(user: User, name: String, phone: String, address: String, unitId: String, editOther: Boolean, onSaved: () -> Unit) {
        if (_loading.value) return
        val normalized = PhoneNormalizer.normalize(phone)?.takeIf { it.matches(Regex("""\+628\d{7,12}""")) }
        val unit = rwUnits.value.find { it.id == unitId }
        _error.value = when {
            editOther && currentUser.value?.role !in setOf(
                com.example.myapplication.data.model.UserRole.ADMIN_GUDANG,
                com.example.myapplication.data.model.UserRole.SUPER_ADMIN
            ) -> "Akses tidak tersedia."
            !editOther && currentUser.value?.id != user.id -> "Profil tidak tersedia."
            editOther && name.isBlank() -> "Nama wajib diisi."
            normalized == null -> "Masukkan nomor seluler Indonesia yang valid."
            address.isBlank() -> "Alamat wajib diisi."
            unit == null -> "Pilih unit RW."
            else -> null
        }
        if (_error.value != null || normalized == null || unit == null) return
        _loading.value = true
        viewModelScope.launch {
            try {
                users.updateProfile(user.id, ProfileUpdateDto(normalized, address.trim(), unitId, if (editOther) name.trim() else null), unit.rwName)
                    .onSuccess {
                        onSaved()
                    }.onFailure { _error.value = SupabaseErrorParser.parseErrorMessage(it, "Gagal menyimpan profil.") }
            } finally {
                _loading.value = false
            }
        }
    }
}
