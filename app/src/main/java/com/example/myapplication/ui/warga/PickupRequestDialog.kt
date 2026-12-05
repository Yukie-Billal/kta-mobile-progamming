package com.example.myapplication.ui.warga

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Scale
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.myapplication.data.model.User
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private data class PickupSlotOption(
    val displayLabel: String,
    val timeSlotValue: String,
    val dayOffset: Int,
    val startHour: Int,
    val endHour: Int
)

private fun buildAvailablePickupSlots(nowCal: Calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"))): List<PickupSlotOption> {
    val currentHour = nowCal.get(Calendar.HOUR_OF_DAY)
    val allSlots = listOf(
        PickupSlotOption("Hari ini, 08:00 - 10:00 WIB", "08:00 - 10:00 WIB", 0, 8, 10),
        PickupSlotOption("Hari ini, 14:00 - 16:00 WIB", "14:00 - 16:00 WIB", 0, 14, 16),
        PickupSlotOption("Besok, 08:00 - 10:00 WIB", "08:00 - 10:00 WIB", 1, 8, 10),
        PickupSlotOption("Besok, 14:00 - 16:00 WIB", "14:00 - 16:00 WIB", 1, 14, 16),
        PickupSlotOption("Lusa, 09:00 - 11:00 WIB", "09:00 - 11:00 WIB", 2, 9, 11)
    )
    return allSlots.filter { slot ->
        slot.dayOffset > 0 || currentHour < slot.endHour
    }
}

private fun buildIsoScheduledAt(dayOffset: Int, hourOfDay: Int): String {
    val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
        add(Calendar.DAY_OF_YEAR, dayOffset)
        set(Calendar.HOUR_OF_DAY, hourOfDay)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return fmt.format(cal.time)
}

@Composable
fun PickupRequestDialog(
    currentUser: User?,
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (wasteSummary: String, estimatedWeightKg: Double, scheduledAtIso: String, timeSlot: String, notes: String?) -> Unit
) {
    val slotOptions = remember { buildAvailablePickupSlots() }

    var wasteSummary by remember { mutableStateOf("") }
    var estimatedWeightStr by remember { mutableStateOf("") }
    var selectedSlot by remember { mutableStateOf(slotOptions.first()) }
    var notes by remember { mutableStateOf("") }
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
                            text = "Ajukan Penjemputan",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Petugas akan mengambil sampah ke alamat Anda",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !isSubmitting) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Alamat Penjemputan (${currentUser?.rwUnitName?.ifBlank { currentUser.rwUnitId } ?: "-"})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = currentUser?.address ?: "-",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = wasteSummary,
                    onValueChange = {
                        wasteSummary = it
                        errorMessage = null
                    },
                    label = { Text("Rincian Jenis Sampah") },
                    placeholder = { Text("Contoh: PET (4kg), Kardus (6kg)") },
                    leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = estimatedWeightStr,
                    onValueChange = {
                        estimatedWeightStr = it
                        errorMessage = null
                    },
                    label = { Text("Estimasi Total Berat (Kg)") },
                    placeholder = { Text("Contoh: 8.0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    leadingIcon = { Icon(Icons.Default.Scale, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Jadwal Waktu Penjemputan",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))

                slotOptions.forEach { slot ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedSlot = slot }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (slot == selectedSlot),
                            onClick = { selectedSlot = slot }
                        )
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, end = 8.dp)
                        )
                        Text(
                            text = slot.displayLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (slot == selectedSlot) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan Tambahan untuk Kurir (Opsional)") },
                    placeholder = { Text("Contoh: Panggil saat di depan pagar") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    )
                )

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
                        val weight = estimatedWeightStr.replace(",", ".").toDoubleOrNull()
                        if (wasteSummary.isBlank()) {
                            errorMessage = "Silakan isi rincian sampah"
                        } else if (weight == null || weight <= 0) {
                            errorMessage = "Masukkan estimasi berat sampah yang valid"
                        } else {
                            val scheduledAtIso = buildIsoScheduledAt(selectedSlot.dayOffset, selectedSlot.startHour)
                            onSubmit(wasteSummary.trim(), weight, scheduledAtIso, selectedSlot.timeSlotValue, notes.ifBlank { null })
                        }
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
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
                        text = if (isSubmitting) "Mengirim..." else "Kirim Permintaan Penjemputan",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}
