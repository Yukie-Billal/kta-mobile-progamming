package com.example.myapplication.data.model

enum class UserRole(val displayName: String, val description: String) {
    WARGA("Warga (Resident)", "Setor sampah, lihat saldo, & ajukan penjemputan"),
    PETUGAS_LAPANGAN("Petugas Lapangan (Courier)", "Jadwal penjemputan & validasi timbangan"),
    ADMIN_GUDANG("Admin Gudang (Warehouse)", "Kelola stok gudang, harga, & verifikasi penarikan"),
    SUPER_ADMIN("Super Admin", "Kelola pengguna, unit RW, & log sistem audit")
}
