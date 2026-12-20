package com.example.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.myapplication.ui.profile.ProfileDialog
import com.example.myapplication.ui.profile.ProfileViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.auth.AuthManager
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.ui.admin.AdminGudangScreen
import com.example.myapplication.ui.admin.AdminGudangViewModel
import com.example.myapplication.ui.auth.AuthScreen
import com.example.myapplication.ui.petugas.PetugasScreen
import com.example.myapplication.ui.petugas.PetugasViewModel
import com.example.myapplication.ui.superadmin.SuperAdminScreen
import com.example.myapplication.ui.superadmin.SuperAdminViewModel
import com.example.myapplication.ui.theme.BankSampahTheme
import com.example.myapplication.ui.warga.WargaScreen
import com.example.myapplication.ui.warga.WargaViewModel

class MainActivity : ComponentActivity() {

    private val profileViewModel: ProfileViewModel by viewModels()
    private val wargaViewModel: WargaViewModel by viewModels()
    private val petugasViewModel: PetugasViewModel by viewModels()
    private val adminGudangViewModel: AdminGudangViewModel by viewModels()
    private val superAdminViewModel: SuperAdminViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val authManager = remember { AuthManager.getInstance(context) }
            val activeRole by authManager.activeRole.collectAsState()
            val isLoggedIn by authManager.isLoggedIn.collectAsState()
            val isRestoringSession by authManager.isRestoringSession.collectAsState()
            val isDarkTheme by authManager.isDarkTheme.collectAsState()
            val failedAttempts by authManager.failedAttempts.collectAsState()
            val lockoutRemainingSeconds by authManager.lockoutRemainingSeconds.collectAsState()
            val isAuthLoading by authManager.isAuthLoading.collectAsState()
            val rwUnits by authManager.rwUnits.collectAsState(initial = emptyList())
            val roleChangeNotice by authManager.roleChangeNotice.collectAsState()
            var showProfile by rememberSaveable { mutableStateOf(false) }
            val globalSnackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(roleChangeNotice) {
                val msg = roleChangeNotice ?: return@LaunchedEffect
                globalSnackbarHostState.showSnackbar(msg)
                authManager.consumeRoleChangeNotice()
            }

            BankSampahTheme(darkTheme = isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    if (isRestoringSession) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (!isLoggedIn) {
                        AuthScreen(
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = { authManager.toggleTheme() },
                            rwUnits = rwUnits,
                            onRefreshRwUnits = { authManager.refreshRwUnits() },
                            failedAttempts = failedAttempts,
                            lockoutRemainingSeconds = lockoutRemainingSeconds,
                            isLoading = isAuthLoading,
                            onLoginSubmit = { input, password, onError ->
                                authManager.loginWithEmail(input, password) { success, err ->
                                    if (!success && err != null) {
                                        onError(err)
                                    }
                                }
                            },
                            onRegisterSubmit = { name, email, phone, password, rwUnitId, address, onResult ->
                                authManager.registerWarga(
                                    name = name,
                                    email = email,
                                    phone = phone,
                                    password = password,
                                    rwUnitId = rwUnitId,
                                    address = address,
                                    onComplete = onResult
                                )
                            },
                            onSendResetOtp = { email, onResult ->
                                authManager.sendPasswordResetOtp(email, onResult)
                            },
                            onResetPasswordWithOtp = { email, otp, newPass, confirmPass, onResult ->
                                authManager.resetPasswordWithOtp(email, otp, newPass, confirmPass, onResult)
                            }
                        )
                    } else {
                        AnimatedContent(
                            targetState = activeRole,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "RoleTransition"
                        ) { role ->
                            when (role) {
                                UserRole.WARGA -> {
                                    WargaScreen(
                                        viewModel = wargaViewModel,
                                        isDarkTheme = isDarkTheme,
                                        onToggleTheme = { authManager.toggleTheme() },
                                        onLogoutClick = { authManager.logout() },
                                        onEditProfile = { showProfile = true }
                                    )
                                }
                                UserRole.PETUGAS_LAPANGAN -> {
                                    PetugasScreen(
                                        viewModel = petugasViewModel,
                                        isDarkTheme = isDarkTheme,
                                        onToggleTheme = { authManager.toggleTheme() },
                                        onLogoutClick = { authManager.logout() },
                                        onEditProfile = { showProfile = true }
                                    )
                                }
                                UserRole.ADMIN_GUDANG -> {
                                    AdminGudangScreen(
                                        viewModel = adminGudangViewModel,
                                        isDarkTheme = isDarkTheme,
                                        onToggleTheme = { authManager.toggleTheme() },
                                        onLogoutClick = { authManager.logout() },
                                        onEditProfile = { showProfile = true }
                                    )
                                }
                                UserRole.SUPER_ADMIN -> {
                                    SuperAdminScreen(
                                        viewModel = superAdminViewModel,
                                        isDarkTheme = isDarkTheme,
                                        onToggleTheme = { authManager.toggleTheme() },
                                        onLogoutClick = { authManager.logout() },
                                        onEditProfile = { showProfile = true }
                                    )
                                }
                            }
                        }
                    }
                    if (isLoggedIn && showProfile) {
                        ProfileDialog(profileViewModel) { showProfile = false }
                    }
                    SnackbarHost(
                        hostState = globalSnackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 84.dp)
                    )
                    }
                }
            }
        }
    }
}
