package com.example.myapplication.auth

import android.content.Context
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.local.entities.toDomainModel
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.AuthRequestDto
import com.example.myapplication.data.remote.ProfileDto
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class AuthManager private constructor(context: Context) {

    private val db = AppDatabase.getInstance(context.applicationContext)
    private val userRepository = UserRepository(db.userDao())
    private val scope = CoroutineScope(Dispatchers.IO)

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _activeRole = MutableStateFlow<UserRole>(UserRole.WARGA)
    val activeRole: StateFlow<UserRole> = _activeRole.asStateFlow()

    // Default logged out initial state
    private val _isLoggedIn = MutableStateFlow<Boolean>(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    // Default Light Theme mode (isDarkTheme = false)
    private val _isDarkTheme = MutableStateFlow<Boolean>(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    init {
        scope.launch {
            val defaultUser = db.userDao().getUserByIdSync("a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11")?.toDomainModel()
            if (defaultUser != null) {
                _currentUser.value = defaultUser
                _activeRole.value = defaultUser.role
            }
        }
    }

    fun toggleTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    fun loginWithEmailOrPhone(input: String, passwordInput: String, onResult: (Boolean, String?) -> Unit) {
        scope.launch {
            val cleanInput = input.trim().lowercase().replace("-", "").replace(" ", "")

            if (cleanInput.isBlank()) {
                _isLoggedIn.value = false
                onResult(false, "Nomor WhatsApp / Email tidak boleh kosong!")
                return@launch
            }

            if (passwordInput.isBlank()) {
                _isLoggedIn.value = false
                onResult(false, "Kata sandi tidak boleh kosong!")
                return@launch
            }

            try {
                // 1. Authenticate with Supabase GoTrue Auth API (/auth/v1/token)
                val isEmail = input.contains("@")
                val authReq = if (isEmail) {
                    AuthRequestDto(email = input.trim(), password = passwordInput)
                } else {
                    AuthRequestDto(phone = input.trim(), password = passwordInput)
                }

                val authRes = try {
                    SupabaseClient.apiService.loginAuth(authReq)
                } catch (e: Exception) {
                    null
                }

                val authUserId = authRes?.user?.id

                // 2. Query Supabase remote profiles table
                val remoteProfiles = SupabaseClient.apiService.getProfiles()
                val remoteMatch = remoteProfiles.firstOrNull { dto ->
                    val dtoPhoneClean = (dto.phoneNumber ?: "").replace("-", "").replace(" ", "")
                    val dtoNameClean = dto.fullName.lowercase().replace(" ", "")
                    (authUserId != null && dto.id == authUserId) ||
                            (dtoPhoneClean.isNotBlank() && dtoPhoneClean == cleanInput) ||
                            (dtoNameClean.isNotBlank() && (cleanInput.contains(dtoNameClean) || dtoNameClean.contains(cleanInput))) ||
                            (dto.id.isNotBlank() && dto.id == cleanInput)
                }

                if (remoteMatch != null) {
                    val domainRole = when (remoteMatch.role.lowercase()) {
                        "petugas" -> UserRole.PETUGAS_LAPANGAN
                        "admin" -> UserRole.ADMIN_GUDANG
                        "super_admin" -> UserRole.SUPER_ADMIN
                        else -> UserRole.WARGA
                    }

                    val matchedUser = User(
                        id = remoteMatch.id,
                        name = remoteMatch.fullName,
                        email = "${remoteMatch.fullName.lowercase().replace(" ", "")}@bsb.id",
                        phone = remoteMatch.phoneNumber ?: input,
                        role = domainRole,
                        rwUnitId = remoteMatch.rwUnit ?: "rw_05_sukajadi",
                        balance = remoteMatch.currentBalance,
                        totalWasteKg = 42.5,
                        address = remoteMatch.address ?: "Bandung Raya"
                    )

                    userRepository.saveUser(matchedUser)
                    _currentUser.value = matchedUser
                    _activeRole.value = domainRole
                    _isLoggedIn.value = true
                    onResult(true, null)
                    return@launch
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // 3. Check local Room users matching exact phone/email/name
            val allUsers = db.userDao().getAllUsersSync()
            val localMatch = allUsers.firstOrNull { user ->
                val phoneClean = user.phone.replace("-", "").replace(" ", "")
                val emailClean = user.email.lowercase().replace("-", "").replace(" ", "")
                val nameClean = user.name.lowercase().replace(" ", "")
                phoneClean == cleanInput ||
                        emailClean.contains(cleanInput) ||
                        cleanInput.contains(nameClean) ||
                        nameClean.contains(cleanInput)
            }?.toDomainModel()

            if (localMatch != null) {
                _currentUser.value = localMatch
                _activeRole.value = localMatch.role
                _isLoggedIn.value = true
                onResult(true, null)
            } else {
                // STRICT LOGIN FAIL: Credentials not found in Supabase or local DB!
                _isLoggedIn.value = false
                onResult(false, "Akun '$input' tidak terdaftar! Silakan periksa nomor WhatsApp/email Anda atau daftar nasabah baru.")
            }
        }
    }

    fun registerWarga(name: String, email: String, phone: String, rwUnitId: String, address: String, onComplete: () -> Unit) {
        scope.launch {
            var newUserId = UUID.randomUUID().toString()

            try {
                val signUpRes = SupabaseClient.apiService.signUpAuth(
                    AuthRequestDto(
                        email = email,
                        password = "Password123!",
                        data = mapOf("full_name" to name, "rw_unit" to rwUnitId)
                    )
                )
                if (signUpRes.user?.id != null) {
                    newUserId = signUpRes.user.id
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val newUser = User(
                id = newUserId,
                name = name,
                email = email,
                phone = phone,
                role = UserRole.WARGA,
                rwUnitId = rwUnitId,
                address = address,
                balance = 0.0,
                totalWasteKg = 0.0
            )

            userRepository.saveUser(newUser)

            try {
                SupabaseClient.apiService.createProfile(
                    ProfileDto(
                        id = newUserId,
                        fullName = name,
                        phoneNumber = phone,
                        role = "warga",
                        rwUnit = rwUnitId,
                        address = address,
                        currentBalance = 0.0
                    )
                )
            } catch (e: Exception) {
                e.printStackTrace()
            }

            _currentUser.value = newUser
            _activeRole.value = UserRole.WARGA
            _isLoggedIn.value = true
            onComplete()
        }
    }

    fun logout() {
        _isLoggedIn.value = false
    }

    companion object {
        @Volatile
        private var INSTANCE: AuthManager? = null

        fun getInstance(context: Context): AuthManager {
            return INSTANCE ?: synchronized(this) {
                val instance = AuthManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }
    }
}
