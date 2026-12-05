package com.example.myapplication.data.model

enum class UserRole(val displayName: String, val description: String, val privilegeRank: Int) {
    WARGA("Warga (Resident)", "Setor sampah, lihat saldo, & ajukan penjemputan", 0),
    PETUGAS_LAPANGAN("Petugas Lapangan (Courier)", "Jadwal penjemputan & validasi timbangan", 1),
    ADMIN_GUDANG("Admin Gudang (Warehouse)", "Kelola stok gudang, harga, & verifikasi penarikan", 2),
    SUPER_ADMIN("Super Admin", "Kelola pengguna, unit RW, & log sistem audit", 3)
}
