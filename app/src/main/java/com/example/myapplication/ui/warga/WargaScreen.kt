package com.example.myapplication.ui.warga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.ui.components.OfflineBanner
import com.example.myapplication.ui.components.ScheduleFormatter
import com.example.myapplication.ui.theme.BankSampahTheme
import kotlinx.coroutines.launch

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatRupiah(amount: Double): String {
    val formatter = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"))
    return "Rp ${formatter.format(amount.toLong())}"
}

private fun formatMutationDate(timestamp: Long): String {
    return try {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(timestamp))
    } catch (_: Exception) {
        "-"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WargaScreen(
    viewModel: WargaViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onLogoutClick: () -> Unit,
    onEditProfile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val wasteCatalog by viewModel.wasteCatalog.collectAsState()
    val rwUnits by viewModel.rwUnits.collectAsState()
    val myPickups by viewModel.myPickups.collectAsState()
    val myMutations by viewModel.myMutations.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isSubmitting by viewModel.isSubmitting.collectAsState()
    val hasMoreMutations by viewModel.hasMoreMutations.collectAsState()
    val isLoadingMoreMutations by viewModel.isLoadingMoreMutations.collectAsState()
    val isOffline by viewModel.isOffline.collectAsState()
    val syncError by viewModel.syncError.collectAsState()

    val hasRwUnit = !currentUser?.rwUnitId.isNullOrBlank()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showPickupDialog by remember { mutableStateOf(false) }
    var showWithdrawalDialog by remember { mutableStateOf(false) }
    var pendingCancelPickup by remember { mutableStateOf<PickupRequest?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(currentUser?.id) {
        if (currentUser != null) {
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
                    icon = { Icon(Icons.Default.Home, contentDescription = "Beranda") },
                    label = { Text("Beranda") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Sell, contentDescription = "Katalog") },
                    label = { Text("Katalog Harga") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = {
                        val pendingCount = myPickups.count { it.status == PickupStatus.PENDING || it.status == PickupStatus.ASSIGNED }
                        if (pendingCount > 0) {
                            BadgedBox(badge = { Badge { Text(pendingCount.toString()) } }) {
                                Icon(Icons.Default.LocalShipping, contentDescription = "Penjemputan")
                            }
                        } else {
                            Icon(Icons.Default.LocalShipping, contentDescription = "Penjemputan")
                        }
                    },
                    label = { Text("Penjemputan") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.History, contentDescription = "Mutasi") },
                    label = { Text("Mutasi") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == 0 || selectedTab == 2) {
                FloatingActionButton(
                    onClick = {
                        if (hasRwUnit) {
                            showPickupDialog = true
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar("Pilih Unit RW Anda terlebih dahulu sebelum mengajukan penjemputan.")
                            }
                        }
                    },
                    containerColor = if (hasRwUnit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (hasRwUnit) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Ajukan")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Jemput Sampah", fontWeight = FontWeight.Bold)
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

                when (selectedTab) {
                    0 -> WargaHomeTab(
                        user = currentUser,
                        pickups = myPickups,
                        wasteCatalog = wasteCatalog,
                        rwUnits = rwUnits,
                        isSubmitting = isSubmitting,
                        onSelectRwUnit = { rwId ->
                            viewModel.selectRwUnit(
                                rwUnitId = rwId,
                                onSuccess = {
                                    scope.launch { snackbarHostState.showSnackbar("Unit RW berhasil disimpan!") }
                                },
                                onError = { err ->
                                    scope.launch { snackbarHostState.showSnackbar(err) }
                                }
                            )
                        },
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = onToggleTheme,
                        onLogoutClick = onLogoutClick,
                        onEditProfile = onEditProfile,
                        onSeeCatalogClick = { selectedTab = 1 }
                    )
                    1 -> WargaCatalogTab(
                        catalog = wasteCatalog,
                        selectedCategory = selectedCategory,
                        onCategorySelect = { viewModel.setSelectedCategory(it) }
                    )
                    2 -> WargaPickupsTab(
                        pickups = myPickups,
                        hasRwUnit = hasRwUnit,
                        isSubmitting = isSubmitting,
                        onAjukanClick = { showPickupDialog = true },
                        onCancelClick = { pendingCancelPickup = it }
                    )
                    3 -> WargaMutationsTab(
                        mutations = myMutations,
                        hasMoreMutations = hasMoreMutations,
                        isLoadingMore = isLoadingMoreMutations,
                        onLoadMoreMutations = { viewModel.loadMoreMutations() },
                        onTarikSaldoClick = { showWithdrawalDialog = true }
                    )
                }
            }
        }
    }

    if (showPickupDialog) {
        PickupRequestDialog(
            currentUser = currentUser,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) showPickupDialog = false },
            onSubmit = { wasteSummary, estimatedWeightKg, scheduledAtIso, timeSlot, notes ->
                viewModel.submitPickupRequest(
                    wasteSummary = wasteSummary,
                    estimatedWeightKg = estimatedWeightKg,
                    scheduledAtIso = scheduledAtIso,
                    timeSlot = timeSlot,
                    notes = notes,
                    onSuccess = {
                        showPickupDialog = false
                        scope.launch {
                            snackbarHostState.showSnackbar("Permintaan penjemputan berhasil dikirim!")
                        }
                    },
                    onError = { err ->
                        scope.launch {
                            snackbarHostState.showSnackbar(err)
                        }
                    }
                )
            }
        )
    }

    if (showWithdrawalDialog) {
        WithdrawalDialog(
            currentUser = currentUser,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) showWithdrawalDialog = false },
            onSubmit = { amount, accountDetails ->
                viewModel.requestWithdrawal(
                    amount = amount,
                    accountDetails = accountDetails,
                    onSuccess = {
                        showWithdrawalDialog = false
                        scope.launch {
                            snackbarHostState.showSnackbar("Permintaan penarikan saldo berhasil diajukan!")
                        }
                    },
                    onError = { err ->
                        scope.launch {
                            snackbarHostState.showSnackbar(err)
                        }
                    }
                )
            }
        )
    }
    if (pendingCancelPickup != null) {
        val target = pendingCancelPickup!!
        AlertDialog(
            onDismissRequest = { if (!isSubmitting) pendingCancelPickup = null },
            title = { Text("Batalkan Penjemputan?") },
            text = {
                Text("Permintaan penjemputan (${target.wasteTypeSummary}) akan dibatalkan dan tidak dapat dipulihkan.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.cancelPickup(
                            pickupId = target.id,
                            onSuccess = {
                                pendingCancelPickup = null
                                scope.launch { snackbarHostState.showSnackbar("Penjemputan berhasil dibatalkan.") }
                            },
                            onError = { err ->
                                pendingCancelPickup = null
                                scope.launch { snackbarHostState.showSnackbar(err) }
                            }
                        )
                    },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isSubmitting) "Membatalkan..." else "Ya, Batalkan")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingCancelPickup = null },
                    enabled = !isSubmitting
                ) {
                    Text("Tutup")
                }
            }
        )
    }
}

@Composable
private fun SelectRwUnitCard(
    rwUnits: List<RwUnit>,
    isSubmitting: Boolean,
    onSelectRwUnit: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var selectedRw by remember(rwUnits) { mutableStateOf<RwUnit?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Pilih Unit RW Anda",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Akun Anda belum terhubung ke Unit RW. Pilih RW agar petugas dapat melihat permintaan penjemputan Anda.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.height(10.dp))
            Box {
                OutlinedTextField(
                    value = selectedRw?.let { "${it.rwName} - Kel. ${it.kelurahan}" }.orEmpty(),
                    onValueChange = {},
                    readOnly = true,
                    placeholder = { Text(if (rwUnits.isEmpty()) "Daftar RW belum tersedia" else "Pilih Unit RW") },
                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(enabled = rwUnits.isNotEmpty() && !isSubmitting) { expanded = true }
                )
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    rwUnits.forEach { rw ->
                        DropdownMenuItem(
                            text = { Text("${rw.rwName} - Kel. ${rw.kelurahan}, ${rw.city}") },
                            onClick = {
                                selectedRw = rw
                                expanded = false
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { selectedRw?.let { onSelectRwUnit(it.id) } },
                enabled = !isSubmitting && selectedRw != null,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (isSubmitting) "Menyimpan..." else "Simpan Unit RW", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WargaHomeTab(
    user: User?,
    pickups: List<PickupRequest>,
    wasteCatalog: List<WasteItem>,
    rwUnits: List<RwUnit>,
    isSubmitting: Boolean,
    onSelectRwUnit: (String) -> Unit,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onLogoutClick: () -> Unit,
    onEditProfile: () -> Unit,
    onSeeCatalogClick: () -> Unit
) {
    val displayBalance = user?.balance ?: 0.0
    val displayWeight = user?.totalWasteKg ?: 0.0
    val memberCode = "BSB-${user?.id?.take(6)?.uppercase() ?: "USER"}"

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Native Header Banner with Theme Switcher & Logout
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Halo, ${user?.name ?: "Nasabah BSB"}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "ID $memberCode (${user?.rwUnitName?.ifBlank { user.rwUnitId } ?: "-"})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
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

        // Prompt RW selection when warga has no rw_unit_id yet
        if (user != null && user.rwUnitId.isBlank()) {
            item {
                SelectRwUnitCard(
                    rwUnits = rwUnits,
                    isSubmitting = isSubmitting,
                    onSelectRwUnit = onSelectRwUnit
                )
            }
        }

        // Digital Ledger Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Saldo Buku Kas Digital",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "ID $memberCode",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = formatRupiah(displayBalance),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Weight Metrics Card
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Scale, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Total Disetor", style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "$displayWeight kg",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Penjemputan Aktif", style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val activeCount = pickups.count { it.status == PickupStatus.PENDING || it.status == PickupStatus.ASSIGNED }
                        Text(
                            text = "$activeCount Jadwal",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Active Pickup Status Banner
        item {
            val activePickup = pickups.firstOrNull {
                it.status == PickupStatus.PENDING ||
                    it.status == PickupStatus.ASSIGNED ||
                    it.status == PickupStatus.IN_PROGRESS
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.LocalShipping, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (activePickup != null) "Jadwal Jemput Aktif" else "Status Penjemputan",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (activePickup != null) {
                            StatusBadge(activePickup.status)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (activePickup != null) {
                        Text(
                            text = "${activePickup.wasteTypeSummary} (${activePickup.estimatedWeightKg} kg)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Status: ${activePickup.status.label}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = "Belum ada penjemputan aktif saat ini",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tekan tombol 'Jemput Sampah' untuk menjadwalkan penjemputan",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        // Quick Waste Price Catalog Header & Items
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Katalog Harga Real-time",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Lihat Semua",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onSeeCatalogClick() }
                )
            }
        }

        items(wasteCatalog.take(3)) { waste ->
            WasteItemCard(waste = waste)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WargaCatalogTab(
    catalog: List<WasteItem>,
    selectedCategory: String,
    onCategorySelect: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var estimatorWeight by remember { mutableStateOf("8.0") }

    val categories = listOf("Semua", "Plastik", "Kertas", "Logam", "Kaca", "Minyak")
    val filteredCatalog = catalog.filter { item ->
        (selectedCategory == "Semua" || item.category.equals(selectedCategory, ignoreCase = true)) &&
                (searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true))
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Katalog Harga Sampah Real-time",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Harga per kg/liter terkini di Bank Sampah Bersinar",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari jenis sampah (PET, Kardus, Aluminium, dll)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                )
            )
        }

        // Category Filter Chips
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = (cat == selectedCategory),
                        onClick = { onCategorySelect(cat) },
                        label = { Text(cat) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
        }

        // Live Estimation Tool Before Weighing
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Kalkulator Estimasi Hasil Sebelum Timbang",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = estimatorWeight,
                            onValueChange = { estimatorWeight = it },
                            label = { Text("Estimasi (Kg)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(120.dp),
                            shape = RoundedCornerShape(10.dp)
                        )

                        val weight = estimatorWeight.replace(",", ".").toDoubleOrNull() ?: 0.0
                        val sampleItem = filteredCatalog.firstOrNull() ?: catalog.firstOrNull()
                        val sampleEarnings = (sampleItem?.pricePerKg ?: 0.0) * weight

                        Column {
                            Text(text = "Estimasi untuk ${sampleItem?.name ?: "Pilih kategori"}:", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = formatRupiah(sampleEarnings),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        items(filteredCatalog) { waste ->
            WasteItemCard(waste = waste)
        }
    }
}

@Composable
private fun WargaPickupsTab(
    pickups: List<PickupRequest>,
    hasRwUnit: Boolean,
    isSubmitting: Boolean,
    onAjukanClick: () -> Unit,
    onCancelClick: (PickupRequest) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Riwayat Penjemputan",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Daftar penjemputan sampah Anda",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = onAjukanClick,
                    enabled = hasRwUnit && !isSubmitting,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Jemput")
                }
            }
        }

        if (pickups.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Belum Ada Penjemputan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Klik 'Jemput' untuk mengajukan jadwal penjemputan sampah", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        items(pickups) { request ->
            PickupRequestCard(
                request = request,
                isSubmitting = isSubmitting,
                onCancelClick = { onCancelClick(request) }
            )
        }
    }
}

@Composable
private fun WargaMutationsTab(
    mutations: List<Mutation>,
    hasMoreMutations: Boolean,
    isLoadingMore: Boolean,
    onLoadMoreMutations: () -> Unit,
    onTarikSaldoClick: () -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Riwayat Mutasi Buku Kas",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Catatan transaksi setoran (kredit) dan penarikan (debit)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Button(
                    onClick = onTarikSaldoClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Tarik Saldo", maxLines = 1)
                }
            }
        }

        if (mutations.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Belum Ada Mutasi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Riwayat setoran sampah dan penarikan saldo Anda akan tampil di sini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        items(mutations) { mutation ->
            MutationItemCard(mutation = mutation)
        }

        if (hasMoreMutations) {
            item {
                OutlinedButton(
                    onClick = onLoadMoreMutations,
                    enabled = !isLoadingMore,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (isLoadingMore) "Memuat riwayat berikutnya..." else "Muat lebih banyak")
                }
            }
        }
    }
}

@Composable
fun WasteItemCard(waste: WasteItem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = waste.category,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = waste.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = waste.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatRupiah(waste.pricePerKg),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "/ ${waste.unit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PickupRequestCard(
    request: PickupRequest,
    isSubmitting: Boolean = false,
    onCancelClick: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ID: ${request.id}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusBadge(status = request.status)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = request.wasteTypeSummary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Estimasi Berat: ${request.estimatedWeightKg} kg",
                style = MaterialTheme.typography.bodySmall
            )
            if (request.actualWeightKg != null) {
                Text(
                    text = "Berat Validasi: ${request.actualWeightKg} kg",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (request.totalEarnings != null) {
                Text(
                    text = "Hasil Saldo: Rp ${request.totalEarnings.toInt()}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = "Jadwal: ${ScheduleFormatter.formatPickupSchedule(request.scheduledAt, request.timeSlot)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (request.assignedCourierName != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Kurir: ${request.assignedCourierName}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (request.status == PickupStatus.PENDING && onCancelClick != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onCancelClick,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Batalkan Penjemputan", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun MutationItemCard(mutation: Mutation) {
    val isCredit = mutation.type == MutationType.SETOR_SAMPAH
    val statusColor = when (mutation.status) {
        MutationStatus.COMPLETED, MutationStatus.APPROVED -> Color(0xFF166534)
        MutationStatus.PENDING -> Color(0xFFB45309)
        MutationStatus.REJECTED -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isCredit) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isCredit) Icons.Default.Add else Icons.Default.Payments,
                        contentDescription = null,
                        tint = if (isCredit) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = mutation.description,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${mutation.type.label} • ${formatMutationDate(mutation.timestamp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${if (isCredit) "+" else "-"}${formatRupiah(mutation.amount)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isCredit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Text(
                    text = mutation.status.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor
                )
            }
        }
    }
}

@Composable
fun StatusBadge(status: PickupStatus) {
    val (bgColor, fgColor) = when (status) {
        PickupStatus.PENDING -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        PickupStatus.ASSIGNED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        PickupStatus.IN_PROGRESS -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        PickupStatus.COMPLETED -> Color(0xFFDCFCE7) to Color(0xFF14532D)
        PickupStatus.CANCELLED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor
    ) {
        Text(
            text = status.label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fgColor
        )
    }
}

@Preview(showBackground = true)
@Composable
fun WargaScreenPreview() {
    BankSampahTheme {
        // Preview placeholder
    }
}
