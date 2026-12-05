package com.example.myapplication.ui.petugas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Scale
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.WasteItem
import com.example.myapplication.data.remote.CompletePickupItemParam

@Composable
fun WeighingValidationDialog(
    pickupRequest: PickupRequest,
    wasteCatalog: List<WasteItem>,
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmValidation: (items: List<CompletePickupItemParam>) -> Unit
) {
    val activeCatalog = remember(wasteCatalog) { wasteCatalog.filter { it.isAccepting } }
    val weightInputs = remember(activeCatalog) { mutableStateMapOf<String, String>() }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val totalWeightKg = activeCatalog.sumOf { item ->
        weightInputs[item.id]?.replace(",", ".")?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    }
    val estimatedEarnings = activeCatalog.sumOf { item ->
        val w = weightInputs[item.id]?.replace(",", ".")?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        w * item.pricePerKg
    }

    Dialog(onDismissRequest = { if (!isSubmitting) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Validasi Timbangan On-Site",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Input hasil penimbangan aktual per kategori dari server",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !isSubmitting) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${pickupRequest.residentName}${if (pickupRequest.residentPhone.isNotBlank()) " (${pickupRequest.residentPhone})" else ""}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = pickupRequest.address,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Hasil Penimbangan per Kategori:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (activeCatalog.isEmpty()) {
                    Text(
                        text = "Katalog kategori sampah belum tersedia. Muat ulang data terlebih dahulu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    activeCatalog.forEach { item ->
                        val nearFull = item.maxCapacityKg > 0 && (item.currentStockKg / item.maxCapacityKg) >= 0.85
                        OutlinedTextField(
                            value = weightInputs[item.id].orEmpty(),
                            onValueChange = { raw ->
                                weightInputs[item.id] = raw
                                errorMessage = null
                            },
                            label = { Text("${item.name} (${item.unit}) - Rp ${item.pricePerKg.toInt()}/${item.unit}") },
                            placeholder = { Text("0.0") },
                            supportingText = if (nearFull) {
                                {
                                    Text(
                                        text = "Gudang hampir penuh (${item.currentStockKg}/${item.maxCapacityKg} ${item.unit})",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            leadingIcon = { Icon(Icons.Default.Scale, contentDescription = null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Estimasi Hasil Timbangan",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Total Berat Aktual:", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${String.format(java.util.Locale.US, "%.2f", totalWeightKg)} kg",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Perkiraan Kredit:", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Rp ${estimatedEarnings.toInt()}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        val hasNegative = activeCatalog.any { item ->
                            val parsed = weightInputs[item.id]?.replace(",", ".")?.toDoubleOrNull()
                            parsed != null && parsed < 0.0
                        }
                        if (hasNegative) {
                            errorMessage = "Berat tidak boleh bernilai negatif"
                            return@Button
                        }
                        val items = activeCatalog.mapNotNull { item ->
                            val w = weightInputs[item.id]?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
                            if (w > 0.0) {
                                CompletePickupItemParam(
                                    wasteCategoryId = item.id,
                                    actualWeightKg = w,
                                    estimatedWeightKg = w
                                )
                            } else {
                                null
                            }
                        }
                        if (items.isEmpty()) {
                            errorMessage = "Item timbangan kosong: isi minimal satu kategori (> 0 kg)"
                        } else {
                            onConfirmValidation(items)
                        }
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isSubmitting) "Menyimpan..." else "Validasi & Simpan ke Buku Kas",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}
