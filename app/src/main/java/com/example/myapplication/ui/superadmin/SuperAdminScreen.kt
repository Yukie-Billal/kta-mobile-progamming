package com.example.myapplication.ui.superadmin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HomeWork
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.AuditLog
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.ui.components.OfflineBanner
import com.example.myapplication.ui.theme.BankSampahTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuperAdminScreen(
    viewModel: SuperAdminViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onLogoutClick: () -> Unit,
    onEditProfile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentAdmin by viewModel.currentSuperAdmin.collectAsState()
    val allUsers by viewModel.allUsers.collectAsState()
    val couriers by viewModel.couriers.collectAsState()
    val rwUnits by viewModel.rwUnits.collectAsState()
    val auditLogs by viewModel.auditLogs.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isSubmitting by viewModel.isSubmitting.collectAsState()
    val isLoadingMoreLogs by viewModel.isLoadingMoreLogs.collectAsState()
    val hasMoreAuditLogs by viewModel.hasMoreAuditLogs.collectAsState()
    val isOffline by viewModel.isOffline.collectAsState()
    val syncError by viewModel.syncError.collectAsState()

    var selectedTab by remember(currentAdmin?.id) { mutableIntStateOf(0) }
    var selectedUserForRoleChange by remember { mutableStateOf<User?>(null) }
    var showAddRwDialog by remember { mutableStateOf(false) }
    var showAddUserDialog by remember { mutableStateOf(false) }
    var selectedUserForPasswordReset by remember { mutableStateOf<User?>(null) }
    var accountError by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(currentAdmin?.id) {
        if (currentAdmin != null) {
            viewModel.refreshData()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.ManageAccounts, contentDescription = "Akun & Role") },
                    label = { Text("Akun & Role") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.HomeWork, contentDescription = "Unit RW") },
                    label = { Text("Unit RW") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Security, contentDescription = "Audit & DB") },
                    label = { Text("Audit & DB") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(
                    onClick = {
                        accountError = null
                        showAddUserDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tambah Akun", fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (selectedTab == 1) {
                FloatingActionButton(
                    onClick = { showAddRwDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Tambah RW")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tambah RW", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refreshData() },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                OfflineBanner(
                    isOffline = isOffline,
                    errorMessage = syncError,
                    onRetry = { viewModel.refreshData() }
                )

                // Super Admin Header Card with Integrated Theme Switcher & Logout
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Administrator Aplikasi - ${currentAdmin?.name ?: "Super Admin"}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Portal RBAC & Master Data Bandung Raya",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onToggleTheme) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                    contentDescription = "Toggle Theme",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }

                            IconButton(onClick = onEditProfile) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Profil")
                            }
                            IconButton(onClick = onLogoutClick) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Keluar",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (selectedTab) {
                    0 -> SuperAdminUsersTab(
                        users = allUsers,
                        currentUserId = currentAdmin?.id,
                        onUserRoleChange = { user -> selectedUserForRoleChange = user },
                        onResetPassword = { user ->
                            accountError = null
                            selectedUserForPasswordReset = user
                        }
                    )
                    1 -> SuperAdminRwTab(
                        rwUnits = rwUnits,
                        users = allUsers,
                        onAddRwClick = { showAddRwDialog = true }
                    )
                    2 -> SuperAdminAuditLogsTab(
                        auditLogs = auditLogs,
                        hasMoreLogs = hasMoreAuditLogs,
                        isLoadingMore = isLoadingMoreLogs,
                        onRefreshLogs = { viewModel.refreshData() },
                        onLoadMoreLogs = { viewModel.loadMoreAuditLogs() }
                    )
                }
            }
        }
    }

    if (selectedUserForRoleChange != null) {
        ChangeRoleDialog(
            user = selectedUserForRoleChange!!,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) selectedUserForRoleChange = null },
            onSubmit = { newRole ->
                viewModel.updateUserRole(
                    userId = selectedUserForRoleChange!!.id,
                    newRole = newRole,
                    onSuccess = {
                        selectedUserForRoleChange = null
                        scope.launch { snackbarHostState.showSnackbar("Otorisasi role berhasil diperbarui ke ${newRole.name}!") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    if (showAddUserDialog) {
        AddUserDialog(
            rwUnits = rwUnits.filter { it.isActive },
            isSubmitting = isSubmitting,
            serverError = accountError,
            onDismiss = { if (!isSubmitting) showAddUserDialog = false },
            onSubmit = { name, email, phone, password, role, rwUnitId, address ->
                accountError = null
                viewModel.createAccount(name, email, phone, password, role, rwUnitId, address,
                    onSuccess = {
                        showAddUserDialog = false
                        scope.launch { snackbarHostState.showSnackbar("Akun $name berhasil ditambahkan.") }
                    },
                    onError = { accountError = it }
                )
            }
        )
    }

    selectedUserForPasswordReset?.let { user ->
        ResetPasswordDialog(
            userName = user.name,
            isSubmitting = isSubmitting,
            serverError = accountError,
            onDismiss = { if (!isSubmitting) selectedUserForPasswordReset = null },
            onSubmit = { newPassword ->
                accountError = null
                viewModel.resetPassword(user.id, newPassword,
                    onSuccess = {
                        selectedUserForPasswordReset = null
                        scope.launch { snackbarHostState.showSnackbar("Kata sandi ${user.name} berhasil direset.") }
                    },
                    onError = { accountError = it }
                )
            }
        )
    }

    if (showAddRwDialog) {
        AddRwUnitDialog(
            couriers = couriers,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) showAddRwDialog = false },
            onSubmit = { code, rwName, kelurahan, kecamatan, city, assignedCourier, assignedCourierId ->
                viewModel.addRwUnit(
                    code = code,
                    rwName = rwName,
                    kelurahan = kelurahan,
                    kecamatan = kecamatan,
                    city = city,
                    assignedCourier = assignedCourier,
                    assignedCourierId = assignedCourierId,
                    onSuccess = {
                        showAddRwDialog = false
                        scope.launch { snackbarHostState.showSnackbar("Unit RW Master baru berhasil diaktifkan!") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }
}

@Composable
private fun SuperAdminUsersTab(
    users: List<User>,
    currentUserId: String?,
    onUserRoleChange: (User) -> Unit,
    onResetPassword: (User) -> Unit
) {
    // Ruang bawah agar tombol "Tambah Akun" tidak menutupi kartu terakhir
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item {
            Text(
                text = "Direktori Akun & Otorisasi RBAC",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Kelola pengguna, kurir, dan otoritas sistem Bank Sampah Bersinar",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Dynamic Directory Counters
        item {
            val wargaCount = users.count { it.role == UserRole.WARGA }
            val courierCount = users.count { it.role == UserRole.PETUGAS_LAPANGAN }
            val adminCount = users.count { it.role == UserRole.ADMIN_GUDANG || it.role == UserRole.SUPER_ADMIN }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$wargaCount Akun", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("Nasabah Warga", style = MaterialTheme.typography.labelSmall, fontSize = 10.dp.value.sp)
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$courierCount Kurir", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("Petugas Lapangan", style = MaterialTheme.typography.labelSmall, fontSize = 10.dp.value.sp)
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$adminCount Admin", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("Gudang & System", style = MaterialTheme.typography.labelSmall, fontSize = 10.dp.value.sp)
                    }
                }
            }
        }

        items(users) { user ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = user.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = user.role.name,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(text = "Email: ${user.email} | HP: ${user.phone}", style = MaterialTheme.typography.bodySmall)
                    Text(text = "Unit RW: ${user.rwUnitName.ifBlank { user.rwUnitId }} | Saldo: Rp ${user.balance.toInt()}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = { onUserRoleChange(user) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Otorisasi Role (petugas/admin/warga/super_admin)", fontWeight = FontWeight.Bold, fontSize = 10.dp.value.sp)
                    }
                    if (user.id != currentUserId) {
                        TextButton(onClick = { onResetPassword(user) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Reset Kata Sandi")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuperAdminRwTab(
    rwUnits: List<RwUnit>,
    users: List<User>,
    onAddRwClick: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Master Data Unit RW (Bandung Raya)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Aktivasi & daftar wilayah RW binaan Bank Sampah Bersinar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Button(
                    onClick = onAddRwClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Aktivasi RW")
                }
            }
        }

        items(rwUnits) { rw ->
            val residentCount = users.count { it.rwUnitId == rw.id && it.role == UserRole.WARGA }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = rw.rwName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(text = "$residentCount Warga Aktif", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(text = "Wilayah: Kel. ${rw.kelurahan}, Kec. ${rw.kecamatan}, ${rw.city}", style = MaterialTheme.typography.bodySmall)
                    Text(text = "Kurir Penanggung Jawab: ${rw.assignedCourier}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SuperAdminAuditLogsTab(
    auditLogs: List<AuditLog>,
    hasMoreLogs: Boolean = false,
    isLoadingMore: Boolean = false,
    onRefreshLogs: () -> Unit,
    onLoadMoreLogs: () -> Unit = {}
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM, HH:mm:ss", Locale.forLanguageTag("id-ID")) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                text = "Status Server & Database Health",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Supabase PostgreSQL (Single Source of Truth)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text("Trigger SQL: trg_on_pickup_completed & handle_new_user", style = MaterialTheme.typography.bodySmall)
                    Text("Row Level Security & Append-Only Audit Log: Aktif", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Audit Trail Logs System (Append-Only)",
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                OutlinedButton(
                    onClick = onRefreshLogs,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Muat Ulang", maxLines = 1, softWrap = false)
                }
            }
        }

        items(auditLogs) { log ->
            val dateStr = try { dateFormat.format(Date(log.timestamp)) } catch (e: Exception) { "-" }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "${log.actorName} (${log.actorRole.name})", modifier = Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = when (log.status) {
                                "SUCCESS" -> Color(0xFFDCFCE7)
                                "WARNING" -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            }
                        ) {
                            Text(text = log.status, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(text = "Aksi: ${log.action}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(text = log.details, style = MaterialTheme.typography.bodySmall)
                    Text(text = dateStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (hasMoreLogs) {
            item {
                OutlinedButton(
                    onClick = onLoadMoreLogs,
                    enabled = !isLoadingMore,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (isLoadingMore) "Memuat log berikutnya..." else "Muat lebih banyak")
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SuperAdminScreenPreview() {
    BankSampahTheme {
        // Preview placeholder
    }
}
