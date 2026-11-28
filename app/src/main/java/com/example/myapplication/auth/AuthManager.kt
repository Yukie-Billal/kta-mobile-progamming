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

    // Brute-force protection counter and lockout timestamp
    private var failedLoginAttempts = 0
    private var lockoutEndTime = 0L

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
            val currentTime = System.currentTimeMillis()
            if (failedLoginAttempts >= 5) {
                val remainingMillis = lockoutEndTime - currentTime
                if (remainingMillis > 0) {
                    val remainingSec = (remainingMillis + 999) / 1000
                    _isLoggedIn.value = false
                    onResult(false, "Terlalu banyak percobaan gagal. Percobaan login diblokir selama $remainingSec detik.")
                    return@launch
                } else {
                    // Lockout expired, reset brute-force counter
                    failedLoginAttempts = 0
                    lockoutEndTime = 0L
                }
            }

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

            if (passwordInput.length < 6) {
                _isLoggedIn.value = false
                onResult(false, "Kata sandi minimal 6 karakter!")
                return@launch
            }

            // 1. Authenticate strictly with Supabase GoTrue Auth API (/auth/v1/token)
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
            val accessToken = authRes?.accessToken

            // STRICT CHECK: Fail immediately if authentication credentials fail or tokens are missing. NO FALLBACK to getProfiles() or local Room DB.
            if (authUserId.isNullOrBlank() || accessToken.isNullOrBlank()) {
                failedLoginAttempts++
                if (failedLoginAttempts >= 5) {
                    lockoutEndTime = System.currentTimeMillis() + 30000L
                    _isLoggedIn.value = false
                    onResult(false, "Terlalu banyak percobaan gagal. Percobaan login diblokir selama 30 detik.")
                } else {
                    _isLoggedIn.value = false
                    onResult(false, "Email/No. HP atau Kata Sandi salah!")
                }
                return@launch
            }

            // Login Succeeded: Reset brute-force tracking & inject user access_token into network layer
            failedLoginAttempts = 0
            lockoutEndTime = 0L
            SupabaseClient.setAccessToken(accessToken)

            // 2. Query ONLY the authenticated user's specific profile
            val remoteProfiles = try {
                SupabaseClient.apiService.getProfileById("eq.$authUserId")
            } catch (e: Exception) {
                emptyList()
            }

            val remoteMatch = remoteProfiles.firstOrNull()
            val userEmail = if (isEmail) input.trim() else "${(remoteMatch?.fullName ?: input).lowercase().replace(" ", "")}@bsb.id"

            val matchedUser = if (remoteMatch != null) {
                val domainRole = when (remoteMatch.role.lowercase()) {
                    "petugas" -> UserRole.PETUGAS_LAPANGAN
                    "admin" -> UserRole.ADMIN_GUDANG
                    "super_admin" -> UserRole.SUPER_ADMIN
                    else -> UserRole.WARGA
                }

                User(
                    id = remoteMatch.id,
                    name = remoteMatch.fullName,
                    email = userEmail,
                    phone = remoteMatch.phoneNumber ?: input,
                    role = domainRole,
                    rwUnitId = remoteMatch.rwUnit ?: "rw_05_sukajadi",
                    balance = remoteMatch.currentBalance,
                    totalWasteKg = 42.5,
                    address = remoteMatch.address ?: "Bandung Raya"
                )
            } else {
                User(
                    id = authUserId,
                    name = input,
                    email = userEmail,
                    phone = if (!isEmail) input else "",
                    role = UserRole.WARGA,
                    rwUnitId = "rw_05_sukajadi",
                    balance = 0.0,
                    totalWasteKg = 0.0,
                    address = "Bandung Raya"
                )
            }

            userRepository.saveUser(matchedUser)
            _currentUser.value = matchedUser
            _activeRole.value = matchedUser.role
            _isLoggedIn.value = true
            onResult(true, null)
        }
    }

    fun registerWarga(
        name: String,
        email: String,
        phone: String,
        password: String,
        rwUnitId: String,
        address: String,
        onComplete: () -> Unit = {}
    ) {
        scope.launch {
            var newUserId = UUID.randomUUID().toString()

            try {
                val signUpRes = SupabaseClient.apiService.signUpAuth(
                    AuthRequestDto(
                        email = email,
                        password = password,
                        data = mapOf("full_name" to name, "rw_unit" to rwUnitId)
                    )
                )
                if (signUpRes.user?.id != null) {
                    newUserId = signUpRes.user.id
                }
                if (!signUpRes.accessToken.isNullOrBlank()) {
                    SupabaseClient.setAccessToken(signUpRes.accessToken)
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
        SupabaseClient.clearAccessToken()
        _currentUser.value = null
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
