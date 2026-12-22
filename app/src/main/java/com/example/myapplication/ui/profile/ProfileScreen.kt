package com.example.myapplication.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myapplication.data.model.RwUnit
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.RemoteMappers

@Composable
fun ProfileDialog(viewModel: ProfileViewModel, onClose: () -> Unit) {
    val current by viewModel.currentUser.collectAsState()
    val users by viewModel.allUsers.collectAsState()
    val units by viewModel.rwUnits.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    var listOpen by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val admin = current?.role in setOf(UserRole.ADMIN_GUDANG, UserRole.SUPER_ADMIN)
    fun back() {
        if (loading) return
        viewModel.clearError()
        notice = null
        when {
            selectedId != null -> selectedId = null
            listOpen -> listOpen = false
            else -> onClose()
        }
    }
    Dialog(
        onDismissRequest = { back() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { back() }, enabled = !loading) { Text("Kembali") }
                Text(
                    when {
                        selectedId != null -> "Edit Profil Pengguna"
                        listOpen -> "Daftar Pengguna"
                        else -> "Edit Profil"
                    },
                    style = MaterialTheme.typography.headlineSmall
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                if (listOpen && selectedId == null && admin) {
                    UserList(users.filter { viewModel.canEdit(it) }, current?.id, loading, onRefresh = { viewModel.refreshUsers() }) {
                        viewModel.clearError()
                        notice = null
                        selectedId = it.id
                    }
                } else {
                    val target = if (selectedId != null && admin) users.find { it.id == selectedId } else current
                    if (target != null) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        key(target.id, selectedId != null) {
                            ProfileForm(target, units, target.id == current?.id, loading, onSave = { name, email, password, phone, address, unit ->
                                notice = null
                                viewModel.save(target, name, email, password, phone, address, unit) {
                                    notice = "Profil berhasil disimpan."
                                    if (selectedId != null) selectedId = null
                                }
                            })
                        }
                        if (!listOpen && admin) {
                            OutlinedButton(onClick = {
                                viewModel.clearError()
                                notice = null
                                listOpen = true
                                viewModel.refreshUsers()
                            }, enabled = !loading) { Text("Kelola Profil Pengguna") }
                        }
                        }
                    } else Text("Profil tidak tersedia.")
                }
            }
        }
    }
}

@Composable
private fun ProfileForm(user: User, units: List<RwUnit>, isSelf: Boolean, loading: Boolean,
    onSave: (name: String, email: String, currentPassword: String, phone: String, address: String, unitId: String) -> Unit) {
    var name by rememberSaveable(user.id) { mutableStateOf(user.name) }
    var email by rememberSaveable(user.id, user.email) { mutableStateOf(user.email) }
    var currentPassword by remember(user.id, user.email) { mutableStateOf("") }
    var phone by rememberSaveable(user.id) { mutableStateOf(user.phone) }
    var address by rememberSaveable(user.id) { mutableStateOf(user.address) }
    var unitId by rememberSaveable(user.id) { mutableStateOf(user.rwUnitId) }
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("Nama lengkap") },
            enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it }, label = { Text("Email") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (isSelf && email.trim().lowercase() != user.email.lowercase()) {
            OutlinedTextField(currentPassword, { currentPassword = it }, label = { Text("Kata sandi saat ini") },
                supportingText = { Text("Diperlukan untuk mengganti email") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        OutlinedTextField(phone, { phone = it }, label = { Text("Nomor telepon") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            enabled = !loading, singleLine = true, modifier = Modifier.fillMaxWidth())
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = !loading && units.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()) {
                Text(units.find { it.id == unitId }?.rwName ?: "Pilih unit RW")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                units.filter { it.isActive || it.id == unitId }.forEach { unit ->
                    DropdownMenuItem(text = { Text(unit.rwName) }, onClick = {
                        unitId = unit.id
                        expanded = false
                    })
                }
            }
        }
        OutlinedTextField(address, { address = it }, label = { Text("Alamat") },
            enabled = !loading, minLines = 3, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onSave(name, email, currentPassword, phone, address, unitId) }, enabled = !loading,
            modifier = Modifier.fillMaxWidth()) { Text("Simpan Profil") }
    }
}

@Composable
private fun UserList(users: List<User>, currentId: String?, loading: Boolean, onRefresh: () -> Unit,
    onSelect: (User) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    OutlinedTextField(search, { search = it }, label = { Text("Cari nama atau nomor") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(role ?: "Semua role") }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("Semua role") }, onClick = { role = null; expanded = false })
            UserRole.values().forEach { item ->
                DropdownMenuItem(text = { Text(RemoteMappers.roleToDbValue(item)) }, onClick = {
                    role = RemoteMappers.roleToDbValue(item)
                    expanded = false
                })
            }
        }
    }
    TextButton(onClick = onRefresh, enabled = !loading) { Text("Muat ulang") }
    val filtered = users.filter {
        it.id != currentId && (role == null || RemoteMappers.roleToDbValue(it.role) == role) &&
            (it.name.contains(search.trim(), ignoreCase = true) || it.phone.contains(search.trim()))
    }
    if (filtered.isEmpty() && !loading) Text("Tidak ada pengguna ditemukan.")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(filtered, key = { it.id }) { user ->
            Card(Modifier.fillMaxWidth().clickable(enabled = !loading) { onSelect(user) }) {
                Column(Modifier.padding(16.dp)) {
                    Text(user.name, style = MaterialTheme.typography.titleMedium)
                    Text(RemoteMappers.roleToDbValue(user.role))
                    Text(user.phone)
                    Text("Edit profil", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
