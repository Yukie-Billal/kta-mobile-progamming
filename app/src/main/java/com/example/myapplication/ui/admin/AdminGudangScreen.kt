package com.example.myapplication.ui.admin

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PriceChange
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.Mutation
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.ui.components.OfflineBanner
import com.example.myapplication.ui.components.ScheduleFormatter
import com.example.myapplication.ui.theme.BankSampahTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminGudangScreen(
    viewModel: AdminGudangViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onLogoutClick: () -> Unit,
    onEditProfile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentAdmin by viewModel.currentAdmin.collectAsState()
    val wasteItems by viewModel.wasteItems.collectAsState()
    val pendingWithdrawals by viewModel.pendingWithdrawals.collectAsState()
    val allPickups by viewModel.allPickups.collectAsState()
    val couriers by viewModel.couriers.collectAsState()
    val rwUnits by viewModel.rwUnits.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isSubmitting by viewModel.isSubmitting.collectAsState()
    val isOffline by viewModel.isOffline.collectAsState()
    val syncError by viewModel.syncError.collectAsState()

    var selectedTab by remember(currentAdmin?.id) { mutableIntStateOf(0) }
    var selectedStockForEdit by remember { mutableStateOf<WasteItem?>(null) }
    var selectedWasteForEdit by remember { mutableStateOf<WasteItem?>(null) }
    var showShipToFactoryDialog by remember { mutableStateOf(false) }
    var pendingRejectWithdrawal by remember { mutableStateOf<Mutation?>(null) }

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
                    icon = { Icon(Icons.Default.Inventory, contentDescription = "Stok Gudang") },
                    label = { Text("Stok Gudang") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.PriceChange, contentDescription = "Harga") },
                    label = { Text("Edit Harga") },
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
                        if (pendingWithdrawals.isNotEmpty()) {
                            BadgedBox(badge = { Badge { Text(pendingWithdrawals.size.toString()) } }) {
                                Icon(Icons.Default.Payments, contentDescription = "Penarikan")
                            }
                        } else {
                            Icon(Icons.Default.Payments, contentDescription = "Penarikan")
                        }
                    },
                    label = { Text("Buku Kas") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = {
                        val unassigned = allPickups.count { it.status == PickupStatus.PENDING }
                        if (unassigned > 0) {
                            BadgedBox(badge = { Badge { Text(unassigned.toString()) } }) {
                                Icon(Icons.Default.LocalShipping, contentDescription = "Penugasan")
                            }
                        } else {
                            Icon(Icons.Default.LocalShipping, contentDescription = "Penugasan")
                        }
                    },
                    label = { Text("Rute Kurir") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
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

                // Admin Header Card with Integrated Theme Switcher & Logout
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
                                imageVector = Icons.Default.Storefront,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Admin Gudang - ${currentAdmin?.name ?: "Admin"}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Gudang Utama BSB Bandung Raya",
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
                    0 -> AdminInventoryTab(
                        wasteItems = wasteItems,
                        onEditStock = { selectedStockForEdit = it },
                        onFactorySaleClick = { showShipToFactoryDialog = true }
                    )
                    1 -> AdminPriceCatalogTab(
                        wasteItems = wasteItems,
                        onEditPrice = { selectedWasteForEdit = it }
                    )
                    2 -> AdminWithdrawalQueueTab(
                        withdrawals = pendingWithdrawals,
                        isSubmitting = isSubmitting,
                        onApprove = { mutation ->
                            viewModel.approveWithdrawal(
                                mutation = mutation,
                                onSuccess = {
                                    scope.launch { snackbarHostState.showSnackbar("Penarikan disetujui & dicatat di Buku Kas Warga!") }
                                },
                                onError = { err ->
                                    scope.launch { snackbarHostState.showSnackbar(err) }
                                }
                            )
                        },
                        onReject = { mutation ->
                            pendingRejectWithdrawal = mutation
                        }
                    )
                    3 -> AdminCourierAssignmentTab(
                        pickups = allPickups,
                        couriers = couriers,
                        rwUnits = rwUnits,
                        isSubmitting = isSubmitting,
                        onAssign = { pickupId, courier ->
                            viewModel.assignCourier(
                                pickupId = pickupId,
                                courier = courier,
                                onSuccess = {
                                    scope.launch { snackbarHostState.showSnackbar("Kurir ${courier.name} berhasil ditugaskan!") }
                                },
                                onError = { err ->
                                    scope.launch { snackbarHostState.showSnackbar(err) }
                                }
                            )
                        }
                    )
                }
            }
        }
    }

    if (selectedStockForEdit != null) {
        EditStockDialog(
            item = selectedStockForEdit!!,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) selectedStockForEdit = null },
            onSubmit = { stockKg, maxCapacityKg ->
                viewModel.adjustStock(
                    categoryId = selectedStockForEdit!!.id,
                    stockKg = stockKg,
                    maxCapacityKg = maxCapacityKg,
                    onSuccess = {
                        selectedStockForEdit = null
                        scope.launch { snackbarHostState.showSnackbar("Kapasitas & stok berhasil diperbarui!") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    if (selectedWasteForEdit != null) {
        EditPriceDialog(
            wasteItem = selectedWasteForEdit!!,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) selectedWasteForEdit = null },
            onSubmit = { newPrice, newFactoryPrice ->
                viewModel.updatePrice(
                    categoryId = selectedWasteForEdit!!.id,
                    newPrice = newPrice,
                    newFactoryPrice = newFactoryPrice,
                    onSuccess = {
                        selectedWasteForEdit = null
                        scope.launch { snackbarHostState.showSnackbar("Harga sampah berhasil diperbarui!") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    if (showShipToFactoryDialog) {
        ShipToFactoryDialog(
            wasteItems = wasteItems,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) showShipToFactoryDialog = false },
            onSubmit = { categoryId, weightKg, destination, notes ->
                viewModel.shipToFactory(
                    categoryId = categoryId,
                    weightKg = weightKg,
                    destination = destination,
                    notes = notes,
                    onSuccess = {
                        showShipToFactoryDialog = false
                        scope.launch { snackbarHostState.showSnackbar("Pengiriman ke pabrik $destination berhasil dicatat!") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    if (pendingRejectWithdrawal != null) {
        val target = pendingRejectWithdrawal!!
        RejectWithdrawalDialog(
            mutation = target,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) pendingRejectWithdrawal = null },
            onConfirm = { reason ->
                viewModel.rejectWithdrawal(
                    mutation = target,
                    reason = reason,
                    onSuccess = {
                        pendingRejectWithdrawal = null
                        scope.launch { snackbarHostState.showSnackbar("Penarikan saldo ditolak!") }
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
private fun RejectWithdrawalDialog(
    mutation: Mutation,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (reason: String?) -> Unit
) {
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tolak Penarikan Saldo?") },
        text = {
            Column {
                Text(
                    text = "${mutation.userName} • Rp ${mutation.amount.toInt()}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { if (it.length <= 200) reason = it },
                    label = { Text("Alasan Penolakan (Opsional)") },
                    placeholder = { Text("Contoh: Nomor rekening tidak sesuai") },
                    supportingText = { Text("${reason.length}/200 karakter") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim().ifBlank { null }) },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(if (isSubmitting) "Memproses..." else "Tolak Penarikan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun AdminInventoryTab(
    wasteItems: List<WasteItem>,
    onEditStock: (WasteItem) -> Unit,
    onFactorySaleClick: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                text = "Kapasitas & Stok Gudang Operasional",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Stok real-time dari server & estimasi nilai jual pabrik",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Overview Summary Cards
        item {
            val totalStockKg = wasteItems.sumOf { it.currentStockKg }
            val totalCapacityKg = wasteItems.sumOf { it.maxCapacityKg }.coerceAtLeast(1.0)
            val capacityPct = ((totalStockKg / totalCapacityKg) * 100).toInt()
            val totalFactoryValue = wasteItems.sumOf { it.currentStockKg * it.factoryPricePerKg }.toLong()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Total Stok Terpilah", style = MaterialTheme.typography.labelSmall)
                        Text("${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f", totalStockKg)} kg", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("Okupansi: $capacityPct%", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Estimasi Nilai Pabrik", style = MaterialTheme.typography.labelSmall)
                        Text("Rp ${java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("id-ID")).format(totalFactoryValue)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Outbound Factory Release Button
        item {
            Button(
                onClick = onFactorySaleClick,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.Factory, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Kirim Stok ke Pabrik Daur Ulang", fontWeight = FontWeight.Bold)
            }
        }

        items(wasteItems) { item ->
            val ratio = if (item.maxCapacityKg > 0) (item.currentStockKg / item.maxCapacityKg).toFloat().coerceIn(0f, 1f) else 0f
            val isCapacityWarning = ratio >= 0.8f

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
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (isCapacityWarning) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(Icons.Default.Warning, contentDescription = "Peringatan", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }

                        IconButton(onClick = { onEditStock(item) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.primary)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Stok: ${item.currentStockKg} / ${item.maxCapacityKg} ${item.unit}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "${(ratio * 100).toInt()}% Kapasitas",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isCapacityWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (isCapacityWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = Color(0xFFDCFCE7)
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminPriceCatalogTab(
    wasteItems: List<WasteItem>,
    onEditPrice: (WasteItem) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                text = "Editor Katalog Harga Sampah",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Perbandingan Harga Warga vs Harga Pabrik Daur Ulang",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(wasteItems) { waste ->
            val hargaPabrik = waste.factoryPricePerKg.toInt()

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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = waste.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(text = "Kategori: ${waste.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Harga Pabrik: Rp $hargaPabrik / ${waste.unit}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(text = "Harga Warga:", style = MaterialTheme.typography.labelSmall)
                            Text(text = "Rp ${waste.pricePerKg.toInt()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(text = "/ ${waste.unit}", style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(onClick = { onEditPrice(waste) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Harga", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminWithdrawalQueueTab(
    withdrawals: List<Mutation>,
    isSubmitting: Boolean = false,
    onApprove: (Mutation) -> Unit,
    onReject: (Mutation) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val totalPendingRp = withdrawals.sumOf { it.amount }.toLong()
            Text(
                text = "Verifikasi Penarikan (Buku Kas)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Antrean Penarikan (${withdrawals.size}): Rp ${java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("id-ID")).format(totalPendingRp)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        if (withdrawals.isEmpty()) {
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
                        Text("Tidak Ada Antrean Penarikan Saldo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        items(withdrawals) { mutation ->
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
                        Text(text = mutation.userName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(text = "PENDING", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(text = mutation.description, style = MaterialTheme.typography.bodySmall)
                    Text(text = "Nominal: Rp ${mutation.amount.toInt()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onReject(mutation) },
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tolak")
                        }

                        Button(
                            onClick = { onApprove(mutation) },
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1.5f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Setujui & Catat Debit Buku Kas", fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminCourierAssignmentTab(
    pickups: List<PickupRequest>,
    couriers: List<User>,
    rwUnits: List<RwUnit> = emptyList(),
    isSubmitting: Boolean = false,
    onAssign: (pickupId: String, courier: User) -> Unit
) {
    val unassignedList = pickups.filter { it.status == PickupStatus.PENDING }
    val rwById = remember(rwUnits) { rwUnits.associateBy { it.id } }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                text = "Penugasan Kurir Lapangan (Rute)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Pilih kurir dari dropdown untuk menugaskan penjemputan",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (unassignedList.isEmpty()) {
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
                        Text("Semua Penjemputan Telah Terjadwal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        items(unassignedList) { pickup ->
            var dropdownExpanded by remember { mutableStateOf(false) }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val rwInfo = rwById[pickup.rwUnitId]
                    Text(text = "Warga: ${pickup.residentName} (${pickup.rwUnitName.ifBlank { pickup.rwUnitId }})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(text = "Ringkasan: ${pickup.wasteTypeSummary} (${pickup.estimatedWeightKg} kg)", style = MaterialTheme.typography.bodySmall)
                    Text(text = "Jadwal: ${ScheduleFormatter.formatPickupSchedule(pickup.scheduledAt, pickup.timeSlot)}", style = MaterialTheme.typography.labelSmall)
                    if (rwInfo != null && rwInfo.assignedCourier != "Belum Diatur") {
                        Text(
                            text = "Kurir RW: ${rwInfo.assignedCourier}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Box {
                        Button(
                            onClick = { dropdownExpanded = true },
                            enabled = !isSubmitting,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Pilih & Tugaskan Kurir", fontWeight = FontWeight.Bold)
                        }

                        DropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false }
                        ) {
                            couriers.forEach { courier ->
                                DropdownMenuItem(
                                    text = { Text("${courier.name} (${courier.rwUnitName.ifBlank { courier.rwUnitId }})") },
                                    onClick = {
                                        dropdownExpanded = false
                                        onAssign(pickup.id, courier)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AdminGudangScreenPreview() {
    BankSampahTheme {
        // Preview placeholder
    }
}
