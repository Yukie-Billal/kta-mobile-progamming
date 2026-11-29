package com.example.myapplication.auth

import android.content.Context
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.AuthRequestDto
import com.example.myapplication.data.remote.ProfileDto
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

class AuthManager private constructor(context: Context) {

    private val db = AppDatabase.getInstance(context.applicationContext)
    private val userRepository = UserRepository(db.userDao())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _activeRole = MutableStateFlow(UserRole.WARGA)
    val activeRole: StateFlow<UserRole> = _activeRole.asStateFlow()

    // Default logged-out initial state
    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    // Default Light Theme mode (isDarkTheme = false)
    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    // Brute-force protection counter and lockout state
    private var failedLoginAttempts = 0
    private var lockoutEndTime = 0L
    private var lockoutTimerJob: Job? = null

    private val _failedAttempts = MutableStateFlow(0)
    val failedAttempts: StateFlow<Int> = _failedAttempts.asStateFlow()

    private val _lockoutRemainingSeconds = MutableStateFlow(0L)
    val lockoutRemainingSeconds: StateFlow<Long> = _lockoutRemainingSeconds.asStateFlow()

    fun toggleTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    private fun startLockoutCountdown() {
        lockoutTimerJob?.cancel()
        lockoutTimerJob = scope.launch {
            while (true) {
                val remainingMillis = lockoutEndTime - System.currentTimeMillis()
                if (remainingMillis <= 0L) {
                    failedLoginAttempts = 0
                    lockoutEndTime = 0L
                    _failedAttempts.value = 0
                    _lockoutRemainingSeconds.value = 0L
                    break
                }
                _lockoutRemainingSeconds.value = (remainingMillis + 999L) / 1000L
                delay(500L)
            }
        }
    }

    fun loginWithEmailOrPhone(
        input: String,
        passwordInput: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        scope.launch {
            val currentTime = System.currentTimeMillis()
            if (failedLoginAttempts >= MAX_LOGIN_ATTEMPTS) {
                val remainingMillis = lockoutEndTime - currentTime
                if (remainingMillis > 0L) {
                    val remainingSec = (remainingMillis + 999L) / 1000L
                    _lockoutRemainingSeconds.value = remainingSec
                    _isLoggedIn.value = false
                    withContext(Dispatchers.Main) {
                        onResult(
                            false,
                            "Terlalu banyak percobaan gagal ($failedLoginAttempts/$MAX_LOGIN_ATTEMPTS). Percobaan login diblokir selama $remainingSec detik."
                        )
                    }
                    return@launch
                } else {
                    failedLoginAttempts = 0
                    lockoutEndTime = 0L
                    _failedAttempts.value = 0
                    _lockoutRemainingSeconds.value = 0L
                }
            }

            val trimmedInput = input.trim()
            if (trimmedInput.isBlank()) {
                _isLoggedIn.value = false
                withContext(Dispatchers.Main) {
                    onResult(false, "Nomor WhatsApp / Email tidak boleh kosong!")
                }
                return@launch
            }

            if (passwordInput.isBlank()) {
                _isLoggedIn.value = false
                withContext(Dispatchers.Main) {
                    onResult(false, "Kata sandi tidak boleh kosong!")
                }
                return@launch
            }

            if (passwordInput.length < 6) {
                _isLoggedIn.value = false
                withContext(Dispatchers.Main) {
                    onResult(false, "Kata sandi minimal 6 karakter!")
                }
                return@launch
            }

            _isAuthLoading.value = true
            try {
                // 1. Authenticate strictly via Supabase GoTrue Auth API (/auth/v1/token)
                val isEmail = trimmedInput.contains("@")
                val cleanPhone = trimmedInput.replace("-", "").replace(" ", "")
                val authReq = if (isEmail) {
                    AuthRequestDto(email = trimmedInput.lowercase(), password = passwordInput)
                } else {
                    AuthRequestDto(phone = cleanPhone, password = passwordInput)
                }

                val authRes = try {
                    SupabaseClient.apiService.loginAuth(authReq)
                } catch (e: Exception) {
                    null
                }

                val authUserId = authRes?.user?.id
                val accessToken = authRes?.accessToken

                // STRICT CHECK: Never fall back to getProfiles() or local Room DB when loginAuth fails.
                if (authUserId.isNullOrBlank() || accessToken.isNullOrBlank()) {
                    failedLoginAttempts++
                    _failedAttempts.value = failedLoginAttempts
                    _isLoggedIn.value = false

                    val errorMsg = if (failedLoginAttempts >= MAX_LOGIN_ATTEMPTS) {
                        lockoutEndTime = System.currentTimeMillis() + LOCKOUT_DURATION_MS
                        _lockoutRemainingSeconds.value = LOCKOUT_DURATION_MS / 1000L
                        startLockoutCountdown()
                        "Terlalu banyak percobaan gagal ($failedLoginAttempts/$MAX_LOGIN_ATTEMPTS). Percobaan login diblokir sementara selama 30 detik."
                    } else {
                        val remainingAttempts = MAX_LOGIN_ATTEMPTS - failedLoginAttempts
                        "Email/No. HP atau Kata Sandi salah! (Percobaan gagal: $failedLoginAttempts/$MAX_LOGIN_ATTEMPTS, sisa $remainingAttempts kali)"
                    }

                    withContext(Dispatchers.Main) {
                        onResult(false, errorMsg)
                    }
                    return@launch
                }

                // Login succeeded: reset brute-force tracking & inject JWT access_token into OkHttp layer
                lockoutTimerJob?.cancel()
                failedLoginAttempts = 0
                lockoutEndTime = 0L
                _failedAttempts.value = 0
                _lockoutRemainingSeconds.value = 0L
                SupabaseClient.setAccessToken(accessToken)

                // 2. Query ONLY the authenticated user's profile using JWT & RLS
                val remoteProfiles = try {
                    SupabaseClient.apiService.queryProfiles("eq.$authUserId")
                } catch (e: Exception) {
                    emptyList()
                }

                val remoteMatch = remoteProfiles.firstOrNull()
                val userEmail = authRes.user.email
                    ?: if (isEmail) trimmedInput.lowercase() else "${(remoteMatch?.fullName ?: cleanPhone).lowercase().replace(" ", "")}@bsb.id"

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
                        phone = remoteMatch.phoneNumber ?: if (!isEmail) cleanPhone else "",
                        role = domainRole,
                        rwUnitId = remoteMatch.rwUnit ?: "rw_05_sukajadi",
                        balance = remoteMatch.currentBalance,
                        totalWasteKg = 0.0,
                        address = remoteMatch.address ?: "Bandung Raya"
                    ).also {
                        userRepository.saveLocalUser(it)
                    }
                } else {
                    User(
                        id = authUserId,
                        name = trimmedInput.substringBefore("@").ifBlank { "Nasabah Baru" },
                        email = userEmail,
                        phone = authRes.user.phone ?: if (!isEmail) cleanPhone else "",
                        role = UserRole.WARGA,
                        rwUnitId = "rw_05_sukajadi",
                        balance = 0.0,
                        totalWasteKg = 0.0,
                        address = "Bandung Raya"
                    ).also {
                        userRepository.saveUser(it)
                    }
                }

                _currentUser.value = matchedUser
                _activeRole.value = matchedUser.role
                _isLoggedIn.value = true

                withContext(Dispatchers.Main) {
                    onResult(true, null)
                }
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    fun registerWarga(
        name: String,
        email: String,
        phone: String,
        password: String,
        rwUnitId: String,
        address: String,
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        scope.launch {
            val cleanName = name.trim()
            val cleanEmail = email.trim().lowercase()
            val cleanPhone = phone.trim()
            val cleanAddress = address.trim()

            if (cleanName.isBlank() || cleanEmail.isBlank() || cleanPhone.isBlank() || rwUnitId.isBlank() || cleanAddress.isBlank()) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Semua data pendaftaran wajib diisi!")
                }
                return@launch
            }

            if (password.length < 6) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Kata sandi minimal 6 karakter!")
                }
                return@launch
            }

            _isAuthLoading.value = true
            try {
                val signUpRes = SupabaseClient.apiService.signUpAuth(
                    AuthRequestDto(
                        email = cleanEmail,
                        password = password,
                        data = mapOf(
                            "full_name" to cleanName,
                            "phone_number" to cleanPhone,
                            "rw_unit" to rwUnitId
                        )
                    )
                )

                val registeredId = signUpRes.user?.id
                if (registeredId.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "Pendaftaran gagal diproses oleh server.")
                    }
                    return@launch
                }

                val newUser = User(
                    id = registeredId,
                    name = cleanName,
                    email = cleanEmail,
                    phone = cleanPhone,
                    role = UserRole.WARGA,
                    rwUnitId = rwUnitId,
                    address = cleanAddress,
                    balance = 0.0,
                    totalWasteKg = 0.0
                )

                val accessToken = signUpRes.accessToken
                if (!accessToken.isNullOrBlank()) {
                    SupabaseClient.setAccessToken(accessToken)
                    try {
                        SupabaseClient.apiService.createProfile(
                            ProfileDto(
                                id = registeredId,
                                fullName = cleanName,
                                phoneNumber = cleanPhone,
                                role = "warga",
                                rwUnit = rwUnitId,
                                address = cleanAddress,
                                currentBalance = 0.0
                            )
                        )
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    userRepository.saveLocalUser(newUser)
                    _currentUser.value = newUser
                    _activeRole.value = UserRole.WARGA
                    _isLoggedIn.value = true
                    withContext(Dispatchers.Main) {
                        onComplete(true, null)
                    }
                } else {
                    // Email confirmation required by Supabase Auth settings: do not bypass login
                    withContext(Dispatchers.Main) {
                        onComplete(true, "Pendaftaran berhasil! Silakan verifikasi email Anda terlebih dahulu lalu masuk.")
                    }
                }
            } catch (e: HttpException) {
                val rawErr = try {
                    e.response()?.errorBody()?.string().orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val message = when {
                    rawErr.contains("already registered", ignoreCase = true) ||
                        rawErr.contains("User already exists", ignoreCase = true) ->
                        "Email sudah terdaftar! Silakan masuk menggunakan akun Anda."
                    rawErr.contains("invalid", ignoreCase = true) && rawErr.contains("email", ignoreCase = true) ->
                        "Format email tidak valid!"
                    rawErr.contains("password", ignoreCase = true) ->
                        "Kata sandi minimal 6 karakter dan tidak terlalu lemah."
                    else -> "Registrasi gagal (HTTP ${e.code()}). Periksa kembali data Anda."
                }
                withContext(Dispatchers.Main) {
                    onComplete(false, message)
                }
            } catch (e: IOException) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Gagal terhubung ke server. Periksa koneksi internet Anda.")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Terjadi kesalahan saat registrasi: ${e.localizedMessage ?: "Coba lagi"}")
                }
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    fun logout() {
        SupabaseClient.clearAccessToken()
        _currentUser.value = null
        _activeRole.value = UserRole.WARGA
        _isLoggedIn.value = false
    }

    companion object {
        private const val MAX_LOGIN_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L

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
