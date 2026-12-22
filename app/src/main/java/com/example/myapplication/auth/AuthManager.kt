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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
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
import java.util.logging.Logger

class AuthManager internal constructor(
    private val tokenStore: TokenStore,
    private val api: SupabaseApiService,
    private val userRepository: UserRepository,
    private val rwUnitRepository: RwUnitRepository,
    private val clearUserCacheAction: suspend () -> Unit,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    autoRestore: Boolean = true
) {

    private val logger = Logger.getLogger("AuthManager")
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        logger.warning("AuthManager coroutine error: ${throwable.javaClass.simpleName}")
        _isAuthLoading.value = false
        _isRestoringSession.value = false
    }
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher + exceptionHandler)

    val rwUnits: Flow<List<RwUnit>> = rwUnitRepository.getAllRwUnits()

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _activeRole = MutableStateFlow(UserRole.WARGA)
    val activeRole: StateFlow<UserRole> = _activeRole.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _isRestoringSession = MutableStateFlow(autoRestore)
    val isRestoringSession: StateFlow<Boolean> = _isRestoringSession.asStateFlow()

    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    private val _roleChangeNotice = MutableStateFlow<String?>(null)
    val roleChangeNotice: StateFlow<String?> = _roleChangeNotice.asStateFlow()

    // Client-side UX lockout counter (only counts actual credential failures, never network errors)
    private var failedLoginAttempts = 0
    private var lockoutEndTime = 0L
    private var lockoutTimerJob: Job? = null
    @Volatile
    private var logoutJob: Job? = null

    private val _failedAttempts = MutableStateFlow(0)
    val failedAttempts: StateFlow<Int> = _failedAttempts.asStateFlow()

    private val _lockoutRemainingSeconds = MutableStateFlow(0L)
    val lockoutRemainingSeconds: StateFlow<Long> = _lockoutRemainingSeconds.asStateFlow()

    init {
        SupabaseClient.setTokenRefreshCallback { refreshAccessTokenSync() }
        if (autoRestore) {
            restoreSession()
        }
    }

    fun toggleTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    fun refreshRwUnits() {
        scope.launch {
            rwUnitRepository.syncWithSupabase()
        }
    }

    fun onProfileSynced(user: User) {
        val previousRole = _activeRole.value
        _currentUser.value = user
        if (user.role != previousRole) {
            _activeRole.value = user.role
            if (user.role.privilegeRank < previousRole.privilegeRank) {
                _roleChangeNotice.value = "Hak akses akun Anda berubah"
            }
        }
    }

    /** Email sesi ikut diperbarui agar sinkronisasi berikutnya tidak menampilkan email lama. */
    fun onOwnEmailChanged(newEmail: String) {
        val user = _currentUser.value ?: return
        _currentUser.value = user.copy(email = newEmail)
        val access = tokenStore.getAccessToken() ?: return
        tokenStore.saveSession(access, tokenStore.getRefreshToken(), user.id, newEmail)
    }

    fun consumeRoleChangeNotice() {
        _roleChangeNotice.value = null
    }

    internal fun restoreSession(): Job {
        return scope.launch {
            _isRestoringSession.value = true
            try {
                val savedRefresh = tokenStore.getRefreshToken()
                val savedAccess = tokenStore.getAccessToken()
                val savedUserId = tokenStore.getUserId()
                val savedEmail = tokenStore.getUserEmail().orEmpty()

                if (savedRefresh.isNullOrBlank() || savedUserId.isNullOrBlank()) {
                    clearSessionTokensOnly()
                    _currentUser.value = null
                    _isLoggedIn.value = false
                    return@launch
                }

                try {
                    val refreshed = api.refreshTokenAuth(RefreshTokenRequestDto(savedRefresh))
                    val newAccess = refreshed.accessToken
                    val uid = refreshed.user?.id ?: savedUserId
                    val email = refreshed.user?.email ?: savedEmail

                    if (newAccess.isNullOrBlank()) {
                        clearSessionTokensOnly()
                        _currentUser.value = null
                        _isLoggedIn.value = false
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

                    if (user == null) {
                        clearSessionTokensOnly()
                        _currentUser.value = null
                        _isLoggedIn.value = false
                        return@launch
                    }

                    _currentUser.value = user
                    _activeRole.value = user.role
                    _isLoggedIn.value = true
                } catch (_: IOException) {
                    // Offline restore from encrypted token + Room cache
                    val cachedUser = runCatching { userRepository.getUserByIdSync(savedUserId) }.getOrNull()
                    if (!savedAccess.isNullOrBlank() && cachedUser != null) {
                        SupabaseClient.setAccessToken(savedAccess)
                        _currentUser.value = cachedUser
                        _activeRole.value = cachedUser.role
                        _isLoggedIn.value = true
                    } else {
                        _currentUser.value = null
                        _isLoggedIn.value = false
                    }
                } catch (e: HttpException) {
                    if (e.code() in listOf(400, 401, 403)) {
                        clearSessionTokensOnly()
                        _currentUser.value = null
                        _isLoggedIn.value = false
                    } else {
                        val cachedUser = runCatching { userRepository.getUserByIdSync(savedUserId) }.getOrNull()
                        if (!savedAccess.isNullOrBlank() && cachedUser != null) {
                            SupabaseClient.setAccessToken(savedAccess)
                            _currentUser.value = cachedUser
                            _activeRole.value = cachedUser.role
                            _isLoggedIn.value = true
                        } else {
                            clearSessionTokensOnly()
                            _currentUser.value = null
                            _isLoggedIn.value = false
                        }
                    }
                } catch (e: Exception) {
                    logger.warning("Gagal memulihkan sesi: ${e.javaClass.simpleName}")
                    val cachedUser = runCatching { userRepository.getUserByIdSync(savedUserId) }.getOrNull()
                    if (!savedAccess.isNullOrBlank() && cachedUser != null) {
                        SupabaseClient.setAccessToken(savedAccess)
                        _currentUser.value = cachedUser
                        _activeRole.value = cachedUser.role
                        _isLoggedIn.value = true
                    } else {
                        clearSessionTokensOnly()
                        _currentUser.value = null
                        _isLoggedIn.value = false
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

    private val passwordRecoveryManager = PasswordRecoveryManager(api)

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
                    withContext(mainDispatcher) {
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
                withContext(mainDispatcher) {
                    onResult(false, "Alamat email tidak boleh kosong!")
                }
                return@launch
            }
            if (!trimmedEmail.contains("@") || !trimmedEmail.contains(".")) {
                withContext(mainDispatcher) {
                    onResult(false, "Gunakan alamat email terdaftar (login nomor HP belum didukung).")
                }
                return@launch
            }
            if (passwordInput.isBlank()) {
                withContext(mainDispatcher) {
                    onResult(false, "Kata sandi tidak boleh kosong!")
                }
                return@launch
            }
            if (passwordInput.length < MIN_PASSWORD_LENGTH) {
                withContext(mainDispatcher) {
                    onResult(false, "Kata sandi minimal $MIN_PASSWORD_LENGTH karakter!")
                }
                return@launch
            }

            _isAuthLoading.value = true
            try {
                logoutJob?.join()
                val authRes = try {
                    api.loginAuth(AuthRequestDto(email = trimmedEmail, password = passwordInput))
                } catch (_: IOException) {
                    // Network error: never count toward credential lockout
                    withContext(mainDispatcher) {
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
                    withContext(mainDispatcher) {
                        onResult(false, message)
                    }
                    return@launch
                } catch (e: Exception) {
                    logger.warning("Unexpected auth response error: ${e.javaClass.simpleName}")
                    withContext(mainDispatcher) {
                        onResult(false, "Terjadi kesalahan saat memproses respons autentikasi. Coba lagi.")
                    }
                    return@launch
                }

                val authUserId = authRes.user?.id
                val accessToken = authRes.accessToken
                if (authUserId.isNullOrBlank() || accessToken.isNullOrBlank()) {
                    withContext(mainDispatcher) {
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

                val remoteProfiles = try {
                    api.queryProfiles("eq.$authUserId")
                } catch (e: Exception) {
                    logger.warning("Gagal memuat profil setelah login: ${e.javaClass.simpleName}")
                    clearSessionTokensOnly()
                    _currentUser.value = null
                    _isLoggedIn.value = false
                    withContext(mainDispatcher) {
                        onResult(false, "Gagal memuat profil akun. Periksa koneksi lalu coba lagi.")
                    }
                    return@launch
                }

                val remoteMatch = remoteProfiles.firstOrNull()
                if (remoteMatch == null) {
                    clearSessionTokensOnly()
                    _currentUser.value = null
                    _isLoggedIn.value = false
                    withContext(mainDispatcher) {
                        onResult(false, "Profil akun tidak ditemukan. Hubungi admin.")
                    }
                    return@launch
                }

                val matchedUser = remoteMatch.toDomain(userEmail).also {
                    userRepository.saveLocalUser(it)
                }

                _currentUser.value = matchedUser
                _activeRole.value = matchedUser.role
                _isLoggedIn.value = true

                withContext(mainDispatcher) {
                    onResult(true, null)
                }
            } catch (e: Exception) {
                logger.warning("Unexpected login error: ${e.javaClass.simpleName}")
                clearSessionTokensOnly()
                _currentUser.value = null
                _isLoggedIn.value = false
                withContext(mainDispatcher) {
                    onResult(false, "Terjadi kesalahan sistem saat masuk. Silakan coba lagi.")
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
            // Prevent rapid double taps from starting concurrent signup requests.
            if (_isAuthLoading.value) return@launch

            val cleanName = name.trim()
            val cleanEmail = email.trim().lowercase()
            val cleanAddress = address.trim()

            if (cleanName.isBlank() || cleanEmail.isBlank() || phone.isBlank() || rwUnitId.isBlank() || cleanAddress.isBlank()) {
                withContext(mainDispatcher) {
                    onComplete(false, "Semua data pendaftaran wajib diisi!")
                }
                return@launch
            }

            val cleanPhone = PhoneNormalizer.normalize(phone)
            if (cleanPhone == null) {
                withContext(mainDispatcher) {
                    onComplete(false, "Format nomor WhatsApp tidak valid! Gunakan awalan 08 atau +62 (10-15 digit).")
                }
                return@launch
            }

            if (password.length < 8) {
                withContext(mainDispatcher) {
                    onComplete(false, "Kata sandi minimal 8 karakter!")
                }
                return@launch
            }

            _isAuthLoading.value = true
            try {
                logoutJob?.join()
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

                // Email yang sudah terdaftar dibalas 200 dengan identities kosong, tanpa email verifikasi
                if (signUpRes.user == null && signUpRes.identities?.isEmpty() == true) {
                    withContext(mainDispatcher) {
                        onComplete(false, "Email sudah terdaftar! Silakan masuk menggunakan akun Anda.")
                    }
                    return@launch
                }

                val registeredId = signUpRes.user?.id ?: signUpRes.id
                if (registeredId.isNullOrBlank()) {
                    withContext(mainDispatcher) {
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
                    withContext(mainDispatcher) {
                        onComplete(true, null)
                    }
                } else {
                    withContext(mainDispatcher) {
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
                    rawErr.contains("email_address_not_authorized", ignoreCase = true) ->
                        "Email konfirmasi ditolak oleh pengirim bawaan Supabase. Atur SMTP khusus agar registrasi dapat mengirim ke alamat Gmail."
                    e.code() == 429 && (
                        rawErr.contains("over_email_send_rate_limit", ignoreCase = true) ||
                            rawErr.contains("email rate limit", ignoreCase = true)
                    ) ->
                        "Kuota email konfirmasi Supabase tercapai. Tunggu satu jam atau atur SMTP khusus pada project Supabase."
                    e.code() == 429 && rawErr.contains("over_request_rate_limit", ignoreCase = true) ->
                        "Terlalu banyak percobaan registrasi dari jaringan ini. Tunggu beberapa menit sebelum mencoba lagi."
                    e.code() == 429 ->
                        "Permintaan registrasi dibatasi server (HTTP 429). Tunggu beberapa menit lalu coba lagi."
                    rawErr.contains("Database error saving new user", ignoreCase = true) &&
                        (e.code() >= 500 || e.code() == 422) ->
                        "Nomor WhatsApp atau email sudah terdaftar. Periksa kembali data Anda."
                    rawErr.contains("already registered", ignoreCase = true) ||
                        rawErr.contains("User already exists", ignoreCase = true) ->
                        "Email sudah terdaftar! Silakan masuk menggunakan akun Anda."
                    rawErr.contains("invalid", ignoreCase = true) && rawErr.contains("email", ignoreCase = true) ->
                        "Format email tidak valid!"
                    rawErr.contains("password", ignoreCase = true) ->
                        "Kata sandi minimal 8 karakter dan tidak terlalu lemah."
                    else -> "Registrasi gagal (HTTP ${e.code()}). Periksa kembali data Anda."
                }
                withContext(mainDispatcher) {
                    onComplete(false, message)
                }
            } catch (_: IOException) {
                withContext(mainDispatcher) {
                    onComplete(false, "Gagal terhubung ke server. Periksa koneksi internet Anda.")
                }
            } catch (e: Exception) {
                withContext(mainDispatcher) {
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
                withContext(mainDispatcher) {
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
                withContext(mainDispatcher) {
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

    fun logout(): Job {
        val currentToken = tokenStore.getAccessToken() ?: SupabaseClient.getAccessToken()
        clearSessionTokensOnly()
        _currentUser.value = null
        _activeRole.value = UserRole.WARGA
        _isLoggedIn.value = false
        _roleChangeNotice.value = null
        val previousLogoutJob = logoutJob
        val job = scope.launch {
            previousLogoutJob?.join()
            if (!currentToken.isNullOrBlank()) {
                runCatching { api.logoutAuth("Bearer $currentToken") }
            }
            runCatching { clearUserCacheAction() }
        }
        logoutJob = job
        return job
    }

    companion object {
        private const val MIN_PASSWORD_LENGTH = 8
        private const val MAX_LOGIN_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L

        @Volatile
        private var INSTANCE: AuthManager? = null

        fun getInstance(context: Context): AuthManager {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                val db = AppDatabase.getInstance(appContext)
                val api = SupabaseClient.apiService
                val instance = AuthManager(
                    tokenStore = EncryptedSessionStorage(appContext),
                    api = api,
                    userRepository = UserRepository(db.userDao(), api),
                    rwUnitRepository = RwUnitRepository(db.rwUnitDao(), api),
                    clearUserCacheAction = { db.clearUserCache() }
                )
                INSTANCE = instance
                instance
            }
        }

        internal fun createForTest(
            tokenStore: TokenStore,
            api: SupabaseApiService,
            userRepository: UserRepository,
            rwUnitRepository: RwUnitRepository,
            clearUserCacheAction: suspend () -> Unit = {},
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
            autoRestore: Boolean = false
        ): AuthManager = AuthManager(
            tokenStore = tokenStore,
            api = api,
            userRepository = userRepository,
            rwUnitRepository = rwUnitRepository,
            clearUserCacheAction = clearUserCacheAction,
            ioDispatcher = ioDispatcher,
            mainDispatcher = mainDispatcher,
            autoRestore = autoRestore
        )
    }
}
