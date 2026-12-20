package com.example.myapplication.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.auth.PhoneNormalizer
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.ui.theme.BankSampahTheme

private enum class AuthRoute {
    LOGIN,
    REGISTER,
    FORGOT_PASSWORD,
    VERIFY_OTP
}

@Composable
fun AuthScreen(
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onLoginSubmit: (emailOrPhone: String, passwordInput: String, onError: (String) -> Unit) -> Unit,
    onRegisterSubmit: (
        name: String,
        email: String,
        phone: String,
        password: String,
        rwUnitId: String,
        address: String,
        onResult: (Boolean, String?) -> Unit
    ) -> Unit,
    onSendResetOtp: (email: String, onResult: (Boolean, String?) -> Unit) -> Unit = { _, cb -> cb(false, "Tidak tersedia") },
    onResetPasswordWithOtp: (
        email: String,
        otpToken: String,
        newPassword: String,
        confirmPassword: String,
        onResult: (Boolean, String?) -> Unit
    ) -> Unit = { _, _, _, _, cb -> cb(false, "Tidak tersedia") },
    rwUnits: List<RwUnit> = emptyList(),
    onRefreshRwUnits: () -> Unit = {},
    failedAttempts: Int = 0,
    lockoutRemainingSeconds: Long = 0L,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier
) {
    var currentRoute by remember { mutableStateOf(AuthRoute.LOGIN) }
    var loginInfoBanner by remember { mutableStateOf<String?>(null) }
    var recoveryEmail by remember { mutableStateOf("") }
    var recoveryInfoBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        onRefreshRwUnits()
    }

    AnimatedContent(
        targetState = currentRoute,
        modifier = modifier,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "AuthViewStateTransition"
    ) { route ->
        when (route) {
            AuthRoute.REGISTER -> {
                RegisterView(
                    isDarkTheme = isDarkTheme,
                    isLoading = isLoading,
                    rwUnits = rwUnits,
                    onRefreshRwUnits = onRefreshRwUnits,
                    onToggleTheme = onToggleTheme,
                    onBackToLogin = { currentRoute = AuthRoute.LOGIN },
                    onRegisterSubmit = { name, email, phone, password, rwUnit, address, onError ->
                        onRegisterSubmit(name, email, phone, password, rwUnit, address) { success, msg ->
                            if (success) {
                                loginInfoBanner = msg
                                currentRoute = AuthRoute.LOGIN
                            } else if (msg != null) {
                                onError(msg)
                            }
                        }
                    }
                )
            }
            AuthRoute.FORGOT_PASSWORD -> {
                ForgotPasswordScreen(
                    isDarkTheme = isDarkTheme,
                    isLoading = isLoading,
                    onToggleTheme = onToggleTheme,
                    onBackToLogin = { currentRoute = AuthRoute.LOGIN },
                    onSendOtpSubmit = onSendResetOtp,
                    onOtpSentSuccess = { email, msg ->
                        recoveryEmail = email
                        recoveryInfoBanner = msg
                        currentRoute = AuthRoute.VERIFY_OTP
                    }
                )
            }
            AuthRoute.VERIFY_OTP -> {
                VerifyOtpScreen(
                    email = recoveryEmail,
                    initialInfoMessage = recoveryInfoBanner,
                    isDarkTheme = isDarkTheme,
                    isLoading = isLoading,
                    onToggleTheme = onToggleTheme,
                    onBack = { currentRoute = AuthRoute.FORGOT_PASSWORD },
                    onResendOtp = onSendResetOtp,
                    onResetPasswordSubmit = onResetPasswordWithOtp,
                    onResetSuccess = {
                        loginInfoBanner = "Kata sandi berhasil diperbarui! Silakan masuk dengan kata sandi baru Anda."
                        currentRoute = AuthRoute.LOGIN
                    }
                )
            }
            AuthRoute.LOGIN -> {
                LoginView(
                    isDarkTheme = isDarkTheme,
                    failedAttempts = failedAttempts,
                    lockoutRemainingSeconds = lockoutRemainingSeconds,
                    isLoading = isLoading,
                    infoMessage = loginInfoBanner,
                    onDismissInfo = { loginInfoBanner = null },
                    onToggleTheme = onToggleTheme,
                    onLoginSubmit = onLoginSubmit,
                    onNavigateToForgotPassword = {
                        loginInfoBanner = null
                        currentRoute = AuthRoute.FORGOT_PASSWORD
                    },
                    onNavigateToRegister = {
                        loginInfoBanner = null
                        currentRoute = AuthRoute.REGISTER
                    }
                )
            }
        }
    }
}

@Composable
private fun LoginView(
    isDarkTheme: Boolean,
    failedAttempts: Int,
    lockoutRemainingSeconds: Long,
    isLoading: Boolean,
    infoMessage: String?,
    onDismissInfo: () -> Unit,
    onToggleTheme: () -> Unit,
    onLoginSubmit: (emailOrPhone: String, passwordInput: String, onError: (String) -> Unit) -> Unit,
    onNavigateToForgotPassword: () -> Unit,
    onNavigateToRegister: () -> Unit
) {
    var phoneOrEmailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val isLockedOut = lockoutRemainingSeconds > 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        // Top Brand Hero Header
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
            color = Color(0xFF14532D) // Deep Forest Green
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 28.dp, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Toggle Theme",
                            tint = Color.White
                        )
                    }
                }

                // Green Logo Container Box
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF16A34A)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Recycling,
                        contentDescription = "BSB Logo",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Bank Sampah Bersinar",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Aplikasi Operasional & Buku Kas Digital Bandung Raya",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {

            // Registration / Info Banner
            if (infoMessage != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFDCFCE7),
                    border = BorderStroke(1.dp, Color(0xFF86EFAC))
                ) {
                    Text(
                        text = infoMessage,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF14532D),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Lockout Banner or Brute-force Warning Counter
            if (isLockedOut) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Terlalu banyak percobaan gagal (5/5). Login diblokir sementara selama $lockoutRemainingSeconds detik.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else if (errorMessage != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else if (failedAttempts > 0) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFEF3C7),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFB45309),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Peringatan: Percobaan login gagal $failedAttempts/5 (Sisa ${5 - failedAttempts} kali)",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF92400E),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Card 1: Masuk ke Akun (Single-Gate Auth)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Masuk ke Akun",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFDCFCE7)
                        ) {
                            Text(
                                text = "Single-Gate Auth",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF14532D)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Email",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = phoneOrEmailInput,
                        onValueChange = {
                            phoneOrEmailInput = it
                            errorMessage = null
                            onDismissInfo()
                        },
                        placeholder = { Text("Contoh: nama@email.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = null,
                                tint = Color(0xFF166534)
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF16A34A),
                            unfocusedBorderColor = Color(0xFF86EFAC)
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Masuk menggunakan email terdaftar (login nomor HP belum didukung).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Kata Sandi",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            errorMessage = null
                        },
                        placeholder = { Text("Masukkan kata sandi") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = Color(0xFF166534)
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) "Sembunyikan kata sandi" else "Lihat kata sandi",
                                    tint = Color(0xFF166534)
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF16A34A),
                            unfocusedBorderColor = Color(0xFF86EFAC)
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "Lupa kata sandi?",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF166534),
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable { onNavigateToForgotPassword() }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            errorMessage = null
                            val cleanEmail = phoneOrEmailInput.trim()
                            if (cleanEmail.isBlank()) {
                                errorMessage = "Alamat email tidak boleh kosong!"
                                return@Button
                            }
                            if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
                                errorMessage = "Gunakan alamat email terdaftar (login nomor HP belum didukung)."
                                return@Button
                            }
                            if (passwordInput.length < 8) {
                                errorMessage = "Kata sandi minimal 8 karakter!"
                                return@Button
                            }
                            onLoginSubmit(cleanEmail, passwordInput) { err ->
                                errorMessage = err
                            }
                        },
                        enabled = !isLockedOut && !isLoading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF166534))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Memverifikasi...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            } else if (isLockedOut) {
                                Text("Diblokir ($lockoutRemainingSeconds dtk)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Masuk Aplikasi", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Bottom Navigation Link
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Belum terdaftar di Unit Bank Sampah RW?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Registrasi Nasabah Baru",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF166534),
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { onNavigateToRegister() }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun RegisterView(
    isDarkTheme: Boolean,
    isLoading: Boolean,
    rwUnits: List<RwUnit>,
    onRefreshRwUnits: () -> Unit,
    onToggleTheme: () -> Unit,
    onBackToLogin: () -> Unit,
    onRegisterSubmit: (
        name: String,
        email: String,
        phone: String,
        password: String,
        rwUnit: String,
        address: String,
        onError: (String) -> Unit
    ) -> Unit
) {
    var nameInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var selectedRwUnit by remember { mutableStateOf<RwUnit?>(null) }
    var addressInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var dropdownExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (rwUnits.isEmpty()) {
            onRefreshRwUnits()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        // Top Header Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF14532D) // Deep Forest Green
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Back Arrow Button Box
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF16A34A))
                        .clickable { onBackToLogin() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Registrasi Nasabah Baru",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Pembukaan Buku Kas Digital Warga",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Toggle Theme",
                        tint = Color.White
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            // Error Message Box
            if (errorMessage != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Form Field 1: Nama Lengkap Sesuai KTP
            Text(
                text = "Nama Lengkap Sesuai KTP",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = nameInput,
                onValueChange = {
                    nameInput = it
                    errorMessage = null
                },
                placeholder = { Text("Contoh: Ahmad Fauzi") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF16A34A),
                    unfocusedBorderColor = Color(0xFF86EFAC)
                )
            )

            Text("Nama tidak dapat diubah setelah akun dibuat, pastikan sudah benar", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(14.dp))

            // Form Field 2: Email Aktif
            Text(
                text = "Email Aktif",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = emailInput,
                onValueChange = {
                    emailInput = it
                    errorMessage = null
                },
                placeholder = { Text("Contoh: ahmad.fauzi@email.com") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = null,
                        tint = Color(0xFF166534)
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF16A34A),
                    unfocusedBorderColor = Color(0xFF86EFAC)
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Form Field 3: Nomor WhatsApp Aktif
            Text(
                text = "Nomor WhatsApp Aktif",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = phoneInput,
                onValueChange = {
                    phoneInput = it
                    errorMessage = null
                },
                placeholder = { Text("Contoh: 081398765432") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF16A34A),
                    unfocusedBorderColor = Color(0xFF86EFAC)
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Form Field 4: Pilih Unit RW Binaan (Bandung Raya)
            Text(
                text = "Pilih Unit RW Binaan (Bandung Raya)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box {
                OutlinedTextField(
                    value = selectedRwUnit?.let { "${it.rwName} - Kel. ${it.kelurahan}" }.orEmpty(),
                    onValueChange = {},
                    readOnly = true,
                    placeholder = { Text(if (rwUnits.isEmpty()) "Memuat daftar Unit RW..." else "Pilih Unit RW Binaan") },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = Color(0xFF166534)
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF16A34A),
                        unfocusedBorderColor = Color(0xFF86EFAC)
                    )
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable {
                            if (rwUnits.isEmpty()) onRefreshRwUnits()
                            dropdownExpanded = true
                        }
                )

                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    if (rwUnits.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Belum ada data RW (ketuk untuk muat ulang)") },
                            onClick = {
                                onRefreshRwUnits()
                                dropdownExpanded = false
                            }
                        )
                    } else {
                        rwUnits.forEach { rw ->
                            DropdownMenuItem(
                                text = { Text("${rw.rwName} - Kel. ${rw.kelurahan}, ${rw.city}") },
                                onClick = {
                                    selectedRwUnit = rw
                                    dropdownExpanded = false
                                    errorMessage = null
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Form Field 5: Alamat Lengkap Rumah (Titik Jemput)
            Text(
                text = "Alamat Lengkap Rumah (Titik Jemput)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = addressInput,
                onValueChange = {
                    addressInput = it
                    errorMessage = null
                },
                placeholder = { Text("Contoh: Jl. Cikoneng No. 22, RT 03 / RW 05") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF16A34A),
                    unfocusedBorderColor = Color(0xFF86EFAC)
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Form Field 6: Buat Kata Sandi
            Text(
                text = "Buat Kata Sandi",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = passwordInput,
                onValueChange = {
                    passwordInput = it
                    errorMessage = null
                },
                placeholder = { Text("Minimal 8 karakter") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (passwordVisible) "Sembunyikan kata sandi" else "Lihat kata sandi",
                            tint = Color(0xFF166534)
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF16A34A),
                    unfocusedBorderColor = Color(0xFF86EFAC)
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Light Green Info Box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFDCFCE7),
                border = BorderStroke(1.dp, Color(0xFF86EFAC))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CreditCard,
                        contentDescription = null,
                        tint = Color(0xFF166534),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Role otomatis diset sebagai warga dengan Saldo Awal Rp 0 di tabel profiles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF14532D),
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Submit Button: Daftar & Buka Buku Kas Digital
            Button(
                onClick = {
                    errorMessage = null
                    when {
                        nameInput.isBlank() -> {
                            errorMessage = "Nama lengkap tidak boleh kosong!"
                        }
                        emailInput.isBlank() || !emailInput.contains("@") || !emailInput.contains(".") -> {
                            errorMessage = "Masukkan alamat email yang valid!"
                        }
                        phoneInput.isBlank() -> {
                            errorMessage = "Nomor WhatsApp aktif tidak boleh kosong!"
                        }
                        PhoneNormalizer.normalize(phoneInput) == null -> {
                            errorMessage = "Format nomor WhatsApp tidak valid (contoh: 081398765432)"
                        }
                        selectedRwUnit == null -> {
                            errorMessage = "Silakan pilih Unit RW binaan!"
                        }
                        addressInput.isBlank() -> {
                            errorMessage = "Alamat lengkap rumah tidak boleh kosong!"
                        }
                        passwordInput.length < 8 -> {
                            errorMessage = "Kata sandi minimal 8 karakter!"
                        }
                        else -> {
                            onRegisterSubmit(
                                nameInput.trim(),
                                emailInput.trim(),
                                PhoneNormalizer.normalize(phoneInput)!!,
                                passwordInput,
                                selectedRwUnit!!.id,
                                addressInput.trim()
                            ) { err ->
                                errorMessage = err
                            }
                        }
                    }
                },
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF166534))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Mendaftarkan...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    } else {
                        Icon(
                            imageVector = Icons.Default.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Daftar & Buka Buku Kas Digital", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Bottom Text Link
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Sudah punya akun? Masuk di sini",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF166534),
                    modifier = Modifier.clickable { onBackToLogin() }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AuthScreenPreview() {
    BankSampahTheme {
        AuthScreen(
            isDarkTheme = false,
            onToggleTheme = {},
            onLoginSubmit = { _, _, _ -> },
            onRegisterSubmit = { _, _, _, _, _, _, _ -> }
        )
    }
}
