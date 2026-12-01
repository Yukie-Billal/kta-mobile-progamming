package com.example.myapplication.auth

import android.content.Context
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.AuthRequestDto
import com.example.myapplication.data.remote.RefreshTokenRequestDto
import com.example.myapplication.data.remote.RemoteMappers.toDomain
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

class AuthManager private constructor(
    context: Context,
    private val tokenStore: TokenStore = EncryptedSessionStorage(context.applicationContext),
    private val api: SupabaseApiService = SupabaseClient.apiService
) {

    private val db = AppDatabase.getInstance(context.applicationContext)
    private val userRepository = UserRepository(db.userDao(), api)
    private val rwUnitRepository = RwUnitRepository(db.rwUnitDao(), api)
    private val passwordRecoveryManager = PasswordRecoveryManager(api)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val rwUnits: Flow<List<RwUnit>> = rwUnitRepository.getAllRwUnits()

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _activeRole = MutableStateFlow(UserRole.WARGA)
    val activeRole: StateFlow<UserRole> = _activeRole.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _isRestoringSession = MutableStateFlow(true)
    val isRestoringSession: StateFlow<Boolean> = _isRestoringSession.asStateFlow()

    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    // Client-side UX lockout counter (only counts actual credential failures, never network errors)
    private var failedLoginAttempts = 0
    private var lockoutEndTime = 0L
    private var lockoutTimerJob: Job? = null

    private val _failedAttempts = MutableStateFlow(0)
    val failedAttempts: StateFlow<Int> = _failedAttempts.asStateFlow()

    private val _lockoutRemainingSeconds = MutableStateFlow(0L)
    val lockoutRemainingSeconds: StateFlow<Long> = _lockoutRemainingSeconds.asStateFlow()

    init {
        SupabaseClient.setTokenRefreshCallback { refreshAccessTokenSync() }
        restoreSession()
    }

    fun toggleTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    fun refreshRwUnits() {
        scope.launch {
            rwUnitRepository.syncWithSupabase()
        }
    }

    private fun restoreSession() {
        scope.launch {
            _isRestoringSession.value = true
            try {
                val savedRefresh = tokenStore.getRefreshToken()
                val savedAccess = tokenStore.getAccessToken()
                val savedUserId = tokenStore.getUserId()
                val savedEmail = tokenStore.getUserEmail().orEmpty()

                if (savedRefresh.isNullOrBlank() || savedUserId.isNullOrBlank()) {
                    clearSessionTokensOnly()
                    return@launch
                }

                try {
                    val refreshed = api.refreshTokenAuth(RefreshTokenRequestDto(savedRefresh))
                    val newAccess = refreshed.accessToken
                    val uid = refreshed.user?.id ?: savedUserId
                    val email = refreshed.user?.email ?: savedEmail

                    if (newAccess.isNullOrBlank()) {
                        clearSessionTokensOnly()
                        return@launch
                    }

                    tokenStore.saveSession(
                        accessToken = newAccess,
                        refreshToken = refreshed.refreshToken ?: savedRefresh,
                        userId = uid,
                        email = email
                    )
                    SupabaseClient.setAccessToken(newAccess)

                    val user = userRepository.syncCurrentUserProfile(uid, email).getOrNull()
                        ?: userRepository.getUserByIdSync(uid)
                        ?: User(
                            id = uid,
                            name = email.substringBefore("@").ifBlank { "Nasabah" },
                            email = email,
                            phone = "",
                            role = UserRole.WARGA,
                            rwUnitId = "",
                            address = "Bandung Raya"
                        )

                    _currentUser.value = user
                    _activeRole.value = user.role
                    _isLoggedIn.value = true
                } catch (_: IOException) {
                    // Offline restore from encrypted token + Room cache
                    val cachedUser = userRepository.getUserByIdSync(savedUserId)
                    if (!savedAccess.isNullOrBlank() && cachedUser != null) {
                        SupabaseClient.setAccessToken(savedAccess)
                        _currentUser.value = cachedUser
                        _activeRole.value = cachedUser.role
                        _isLoggedIn.value = true
                    }
                } catch (e: HttpException) {
                    if (e.code() in listOf(400, 401, 403)) {
                        clearSessionTokensOnly()
                    }
                }
            } finally {
                _isRestoringSession.value = false
            }
        }
    }

    private fun refreshAccessTokenSync(): String? {
        val refreshToken = tokenStore.getRefreshToken() ?: return null
        val savedUserId = tokenStore.getUserId().orEmpty()
        val savedEmail = tokenStore.getUserEmail().orEmpty()

        return try {
            val refreshed = runBlocking {
                api.refreshTokenAuth(RefreshTokenRequestDto(refreshToken))
            }
            val newAccess = refreshed.accessToken
            if (newAccess.isNullOrBlank()) {
                null
            } else {
                tokenStore.saveSession(
                    accessToken = newAccess,
                    refreshToken = refreshed.refreshToken ?: refreshToken,
                    userId = refreshed.user?.id ?: savedUserId,
                    email = refreshed.user?.email ?: savedEmail
                )
                SupabaseClient.setAccessToken(newAccess)
                newAccess
            }
        } catch (e: HttpException) {
            if (e.code() in listOf(400, 401, 403)) {
                clearSessionTokensOnly()
                _currentUser.value = null
                _activeRole.value = UserRole.WARGA
                _isLoggedIn.value = false
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun clearSessionTokensOnly() {
        tokenStore.clear()
        SupabaseClient.clearAccessToken()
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

    fun loginWithEmail(
        emailInput: String,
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

            val trimmedEmail = emailInput.trim().lowercase()
            if (trimmedEmail.isBlank()) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Alamat email tidak boleh kosong!")
                }
                return@launch
            }
            if (!trimmedEmail.contains("@") || !trimmedEmail.contains(".")) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Gunakan alamat email terdaftar (login nomor HP belum didukung).")
                }
                return@launch
            }
            if (passwordInput.isBlank()) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Kata sandi tidak boleh kosong!")
                }
                return@launch
            }
            if (passwordInput.length < 6) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Kata sandi minimal 6 karakter!")
                }
                return@launch
            }

            _isAuthLoading.value = true
            try {
                val authRes = try {
                    api.loginAuth(AuthRequestDto(email = trimmedEmail, password = passwordInput))
                } catch (e: IOException) {
                    // Network error: never count toward credential lockout
                    withContext(Dispatchers.Main) {
                        onResult(false, "Gagal terhubung ke server. Periksa koneksi internet Anda.")
                    }
                    return@launch
                } catch (e: HttpException) {
                    val rawErr = try {
                        e.response()?.errorBody()?.string().orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    val message = when {
                        e.code() == 429 ->
                            "Terlalu banyak permintaan ke server. Silakan tunggu beberapa saat."
                        e.code() >= 500 ->
                            "Server autentikasi sedang gangguan (HTTP ${e.code()}). Coba lagi nanti."
                        rawErr.contains("email not confirmed", ignoreCase = true) ->
                            "Email belum diverifikasi. Periksa kotak masuk email Anda terlebih dahulu."
                        else -> {
                            failedLoginAttempts++
                            _failedAttempts.value = failedLoginAttempts
                            if (failedLoginAttempts >= MAX_LOGIN_ATTEMPTS) {
                                lockoutEndTime = System.currentTimeMillis() + LOCKOUT_DURATION_MS
                                _lockoutRemainingSeconds.value = LOCKOUT_DURATION_MS / 1000L
                                startLockoutCountdown()
                                "Terlalu banyak percobaan gagal ($failedLoginAttempts/$MAX_LOGIN_ATTEMPTS). Percobaan login diblokir sementara selama 30 detik."
                            } else {
                                val remainingAttempts = MAX_LOGIN_ATTEMPTS - failedLoginAttempts
                                "Email atau Kata Sandi salah! (Percobaan gagal: $failedLoginAttempts/$MAX_LOGIN_ATTEMPTS, sisa $remainingAttempts kali)"
                            }
                        }
                    }
                    withContext(Dispatchers.Main) {
                        onResult(false, message)
                    }
                    return@launch
                }

                val authUserId = authRes.user?.id
                val accessToken = authRes.accessToken
                if (authUserId.isNullOrBlank() || accessToken.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Respons autentikasi dari server tidak lengkap.")
                    }
                    return@launch
                }

                // Login succeeded: reset brute-force tracking & persist encrypted tokens
                lockoutTimerJob?.cancel()
                failedLoginAttempts = 0
                lockoutEndTime = 0L
                _failedAttempts.value = 0
                _lockoutRemainingSeconds.value = 0L

                val userEmail = authRes.user.email ?: trimmedEmail
                tokenStore.saveSession(
                    accessToken = accessToken,
                    refreshToken = authRes.refreshToken,
                    userId = authUserId,
                    email = userEmail
                )
                SupabaseClient.setAccessToken(accessToken)

                val remoteMatch = try {
                    api.queryProfiles("eq.$authUserId").firstOrNull()
                } catch (_: Exception) {
                    null
                }

                val matchedUser = if (remoteMatch != null) {
                    remoteMatch.toDomain(userEmail).also {
                        userRepository.saveLocalUser(it)
                    }
                } else {
                    User(
                        id = authUserId,
                        name = userEmail.substringBefore("@").ifBlank { "Nasabah Baru" },
                        email = userEmail,
                        phone = authRes.user.phone.orEmpty(),
                        role = UserRole.WARGA,
                        rwUnitId = "",
                        address = "Bandung Raya"
                    ).also {
                        userRepository.saveLocalUser(it)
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

            if (password.length < 8) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Kata sandi minimal 8 karakter!")
                }
                return@launch
            }

            _isAuthLoading.value = true
            try {
                val signUpRes = api.signUpAuth(
                    AuthRequestDto(
                        email = cleanEmail,
                        password = password,
                        data = mapOf(
                            "full_name" to cleanName,
                            "phone_number" to cleanPhone,
                            "rw_unit_id" to rwUnitId,
                            "address" to cleanAddress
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

                val accessToken = signUpRes.accessToken
                if (!accessToken.isNullOrBlank()) {
                    tokenStore.saveSession(
                        accessToken = accessToken,
                        refreshToken = signUpRes.refreshToken,
                        userId = registeredId,
                        email = cleanEmail
                    )
                    SupabaseClient.setAccessToken(accessToken)
                    val syncedProfile = userRepository.syncCurrentUserProfile(registeredId, cleanEmail).getOrNull()
                    val newUser = syncedProfile ?: User(
                        id = registeredId,
                        name = cleanName,
                        email = cleanEmail,
                        phone = cleanPhone,
                        role = UserRole.WARGA,
                        rwUnitId = rwUnitId,
                        address = cleanAddress,
                        balance = 0.0,
                        totalWasteKg = 0.0
                    ).also { userRepository.saveLocalUser(it) }
                    _currentUser.value = newUser
                    _activeRole.value = newUser.role
                    _isLoggedIn.value = true
                    withContext(Dispatchers.Main) {
                        onComplete(true, null)
                    }
                } else {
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
                        "Kata sandi minimal 8 karakter dan tidak terlalu lemah."
                    else -> "Registrasi gagal (HTTP ${e.code()}). Periksa kembali data Anda."
                }
                withContext(Dispatchers.Main) {
                    onComplete(false, message)
                }
            } catch (_: IOException) {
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

    fun sendPasswordResetOtp(
        email: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        scope.launch {
            _isAuthLoading.value = true
            try {
                val result = passwordRecoveryManager.requestOtp(email)
                withContext(Dispatchers.Main) {
                    result.onSuccess { msg -> onResult(true, msg) }
                        .onFailure { err -> onResult(false, err.localizedMessage) }
                }
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    fun resetPasswordWithOtp(
        email: String,
        otpToken: String,
        newPassword: String,
        confirmPassword: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        scope.launch {
            _isAuthLoading.value = true
            try {
                val result = passwordRecoveryManager.verifyOtpAndResetPassword(
                    email = email,
                    otpToken = otpToken,
                    newPassword = newPassword,
                    confirmPassword = confirmPassword,
                    onClearSession = {
                        clearSessionTokensOnly()
                        _currentUser.value = null
                        _activeRole.value = UserRole.WARGA
                        _isLoggedIn.value = false
                    }
                )
                withContext(Dispatchers.Main) {
                    result.onSuccess {
                        onResult(true, "Kata sandi berhasil diperbarui! Silakan masuk dengan kata sandi baru Anda.")
                    }.onFailure { err ->
                        onResult(false, err.localizedMessage)
                    }
                }
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    fun logout() {
        clearSessionTokensOnly()
        _currentUser.value = null
        _activeRole.value = UserRole.WARGA
        _isLoggedIn.value = false
        scope.launch {
            db.clearUserCache()
        }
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
