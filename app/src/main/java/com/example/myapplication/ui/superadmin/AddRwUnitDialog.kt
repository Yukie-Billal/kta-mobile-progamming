package com.example.myapplication.ui.superadmin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.HomeWork
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PersonPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.myapplication.data.model.User

@Composable
fun AddRwUnitDialog(
    couriers: List<User> = emptyList(),
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (code: String, rwName: String, kelurahan: String, kecamatan: String, city: String, assignedCourier: String, assignedCourierId: String?) -> Unit
) {
    var code by remember { mutableStateOf("") }
    var rwName by remember { mutableStateOf("") }
    var kelurahan by remember { mutableStateOf("") }
    var kecamatan by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("Kota Bandung") }
    var selectedCourier by remember { mutableStateOf<User?>(null) }
    var courierDropdownExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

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
                    Column {
                        Text(
                            text = "Tambah Master Unit RW",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Wilayah Operasional Bandung Raya",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !isSubmitting) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it
                        errorMessage = null
                    },
                    label = { Text("Kode Unit RW") },
                    placeholder = { Text("Contoh: rw_07_pasteur") },
                    leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = rwName,
                    onValueChange = {
                        rwName = it
                        errorMessage = null
                    },
                    label = { Text("Nama Unit RW") },
                    placeholder = { Text("Contoh: RW 07 Pasteur") },
                    leadingIcon = { Icon(Icons.Default.HomeWork, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = kelurahan,
                    onValueChange = {
                        kelurahan = it
                        errorMessage = null
                    },
                    label = { Text("Kelurahan") },
                    placeholder = { Text("Contoh: Pasteur") },
                    leadingIcon = { Icon(Icons.Default.Map, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = kecamatan,
                    onValueChange = {
                        kecamatan = it
                        errorMessage = null
                    },
                    label = { Text("Kecamatan") },
                    placeholder = { Text("Contoh: Sukajadi") },
                    leadingIcon = { Icon(Icons.Default.Map, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("Kota / Kabupaten") },
                    leadingIcon = { Icon(Icons.Default.LocationCity, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Box {
                    OutlinedTextField(
                        value = selectedCourier?.name ?: "Belum Diatur",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Kurir Penanggung Jawab (Opsional)") },
                        leadingIcon = { Icon(Icons.Default.PersonPin, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(enabled = !isSubmitting) { courierDropdownExpanded = true }
                    )
                    DropdownMenu(
                        expanded = courierDropdownExpanded,
                        onDismissRequest = { courierDropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Belum Diatur") },
                            onClick = {
                                selectedCourier = null
                                courierDropdownExpanded = false
                            }
                        )
                        couriers.forEach { courier ->
                            DropdownMenuItem(
                                text = {
                                    Text("${courier.name} (${courier.rwUnitName.ifBlank { courier.rwUnitId.ifBlank { "Petugas" } }})")
                                },
                                onClick = {
                                    selectedCourier = courier
                                    courierDropdownExpanded = false
                                }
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

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        val normalizedCode = code.trim().lowercase().ifBlank {
                            rwName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                        }
                        if (rwName.isBlank() || kelurahan.isBlank() || kecamatan.isBlank() || normalizedCode.isBlank()) {
                            errorMessage = "Silakan lengkapi nama RW, kelurahan, dan kecamatan"
                        } else {
                            onSubmit(
                                normalizedCode,
                                rwName.trim(),
                                kelurahan.trim(),
                                kecamatan.trim(),
                                city.trim(),
                                selectedCourier?.name.orEmpty(),
                                selectedCourier?.id
                            )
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
                        text = if (isSubmitting) "Menyimpan..." else "Tambah Unit RW Master",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}
