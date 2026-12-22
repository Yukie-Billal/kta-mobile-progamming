package com.example.myapplication.ui.superadmin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.myapplication.auth.PasswordRecoveryManager.Companion.MIN_PASSWORD_LENGTH
import com.example.myapplication.auth.PhoneNormalizer
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.UserRole

@Composable
fun AddUserDialog(
    rwUnits: List<RwUnit>,
    isSubmitting: Boolean,
    serverError: String?,
    onDismiss: () -> Unit,
    onSubmit: (name: String, email: String, phone: String, password: String, role: UserRole, rwUnitId: String, address: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(UserRole.WARGA) }
    var unit by remember { mutableStateOf<RwUnit?>(null) }
    var inputError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Akun") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Field("Nama lengkap", name, isSubmitting) { name = it }
                Field("Email", email, isSubmitting, KeyboardType.Email) { email = it }
                Field("Nomor HP", phone, isSubmitting, KeyboardType.Phone) { phone = it }
                Field("Kata sandi awal", password, isSubmitting, KeyboardType.Password) { password = it }
                Picker("Role: ${role.displayName}", UserRole.entries, isSubmitting, { it.displayName }) { role = it }
                Picker(unit?.rwName ?: "Pilih unit RW", rwUnits, isSubmitting, { it.rwName }) { unit = it }
                Field("Alamat", address, isSubmitting) { address = it }
                (inputError ?: serverError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSubmitting,
                onClick = {
                    val normalizedPhone = PhoneNormalizer.normalize(phone)
                    inputError = when {
                        name.isBlank() -> "Nama wajib diisi."
                        !email.trim().matches(Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""")) -> "Format email tidak valid."
                        normalizedPhone == null -> "Nomor HP tidak valid. Gunakan awalan 08 atau +62."
                        password.length < MIN_PASSWORD_LENGTH -> "Kata sandi minimal $MIN_PASSWORD_LENGTH karakter."
                        unit == null && role in setOf(UserRole.WARGA, UserRole.PETUGAS_LAPANGAN) -> "Pilih unit RW."
                        address.isBlank() -> "Alamat wajib diisi."
                        else -> null
                    }
                    if (inputError == null && normalizedPhone != null) {
                        onSubmit(
                            name.trim(), email.trim().lowercase(), normalizedPhone, password,
                            role, unit?.id.orEmpty(), address.trim()
                        )
                    }
                }
            ) { Text(if (isSubmitting) "Menyimpan..." else "Simpan Akun") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSubmitting) { Text("Batal") } }
    )
}

@Composable
fun ResetPasswordDialog(
    userName: String,
    isSubmitting: Boolean,
    serverError: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset Kata Sandi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Atur kata sandi baru untuk $userName, lalu sampaikan langsung kepada pemilik akun.")
                Field("Kata sandi baru", password, isSubmitting, KeyboardType.Password) { password = it }
                serverError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSubmitting && password.length >= MIN_PASSWORD_LENGTH,
                onClick = { onSubmit(password) }
            ) { Text(if (isSubmitting) "Menyimpan..." else "Reset") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSubmitting) { Text("Batal") } }
    )
}

@Composable
private fun Field(
    label: String,
    value: String,
    isSubmitting: Boolean,
    type: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = if (type == KeyboardType.Password) {
            { Text("Minimal $MIN_PASSWORD_LENGTH karakter") }
        } else null,
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        singleLine = true,
        enabled = !isSubmitting,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun <T> Picker(
    label: String,
    options: List<T>,
    isSubmitting: Boolean,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = !isSubmitting, modifier = Modifier.fillMaxWidth()) {
            Text(label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(optionLabel(option)) }, onClick = {
                    onPick(option)
                    expanded = false
                })
            }
        }
    }
}
