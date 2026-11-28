# Bank Sampah Bersinar 🌿♻️
> **Aplikasi Operasional & Buku Kas Digital Bandung Raya**

Bank Sampah Bersinar adalah aplikasi Android berbasis **Jetpack Compose (Material Design 3)** yang dirancang untuk mengelola seluruh rantai pasok daur ulang sampah kering di wilayah Bandung Raya. Aplikasi ini terhubung langsung dengan backend **Supabase Database (PostgreSQL)**, menyediakan sistem pencatatan digital (Digital Ledger Card), validasi penimbangan sampah on-site oleh kurir, pengelolaan stok gudang & harga daur ulang, otorisasi peran berjenjang (RBAC), serta pencatatan audit log sistem secara real-time.

---

## ⚡ Backend Database (Supabase PostgreSQL)

Aplikasi ini telah terhubung langsung dengan server database **Supabase Real-time**:
- **Supabase URL**: `https://yyxiykacwuwfkehjbedu.supabase.co`
- **Publishable Anon Key**: `sb_publishable_9w6oRfR7i5W_yVJFJRTsdQ_fPRCOlg8`
- **Rest Endpoint**: `https://yyxiykacwuwfkehjbedu.supabase.co/rest/v1/`

### 🗄️ PostgreSQL Database Schema & Tables
1. **`profiles`**: Menyimpan profil pengguna, nomor HP, alamat, peran (`warga`, `petugas`, `admin`, `super_admin`), dan saldo buku kas digital (`current_balance`).
2. **`waste_categories`**: Katalog harga sampah real-time (harga beli warga `price_per_kg` & harga jual pabrik `factory_price_per_kg`), stok gudang `current_stock_kg`, dan kapasitas `max_capacity_kg`.
3. **`pickup_requests`**: Logistik penjemputan sampah warga (alamat, jadwal slot waktu, status penjemputan, total berat aktual, dan total rupiah yang diperoleh).
4. **`pickup_items`**: Detail item sampah per penjemputan (berat estimasi, berat aktual timbangan, dan harga terkunci).
5. **`savings_ledger`**: Buku kas digital warga (`credit` setoran sampah / `debit` penarikan saldo, saldo sebelum & sesudah transaksi).
6. **`warehouse_inventory_logs`**: Log pergerakan stok gudang (`inbound_pickup`, `outbound_factory_sale`).
7. **SQL Trigger (`trg_on_pickup_completed`)**: Otomatis menghitung total berat aktual, menambah saldo warga di `profiles`, mencatat entri ke `savings_ledger`, dan memperbarui stok di `waste_categories` saat status penjemputan berubah menjadi `completed`.

---

## 🎨 Theme & Palette (Monochromatic Green)

Aplikasi dibangun dengan tema **Material Design 3 Monochromatic Green Palette** yang mencerminkan semangat ekologis dan keberlanjutan:
- **Light Theme (Default)**: Bright background (`#F0FDF4`), Forest Green headers (`#166534`), Vibrant Leaf accents (`#16A34A`), and Light Green Progress Tracks (`#DCFCE7`).
- **Dark Theme**: Deep Emerald surface (`#064E3B`), Dark Green container (`#14532D`), and High-Contrast Green indicators (`#22C55E`).
- **Dynamic Sun/Moon Theme Switcher**: Dilengkapi dengan tombol pengubah tema dinamis (Sun / Moon icon) di header seluruh layar untuk berganti mode Terang/Gelap secara instan.

---

## 🔐 Auth & Role Navigation Flow

1. **Gate Awal (Logged-Out State)**: Aplikasi dibuka pertama kali di **Authentication Screen** (`AuthScreen.kt`).
2. **Single-Gate Authentication**:
   - Form masuk menggunakan No. WhatsApp / Email dan Kata Sandi.
   - **Simulasi Redirect 4 Role**: 4 tombol jalan pintas cepat untuk pengujian multi-peran instan (Warga, Petugas Lapangan, Admin Gudang, Super Admin).
   - Form **Registrasi Nasabah Baru** dengan pilihan Unit RW Binaan se-Bandung Raya.
3. **Logout Flow ("Keluar")**:
   - Di setiap header dashboard peran (Warga, Petugas, Admin Gudang, Super Admin) terdapat tombol **"Keluar" (Logout)** dengan ikon pintu keluar merah.
   - Mengklik **Keluar** akan mereset sesi pengguna dan mengembalikan aplikasi ke layar Login (`AuthScreen.kt`).

---

## 👥 Alur Kerja 4 Peran (Multi-Role Workflows)

### 1. 🏡 Warga (Nasabah RW)
- **Buku Kas Digital**:
  - Saldo Digital Real-time (`Rp 383.000`)
  - Total Sampah Disetor (`52.5 kg`)
  - Kartu ID Buku Kas (`ID BSB-RW05-089`)
- **Katalog Harga & Kalkulator Estimasi**:
  - Filter kategori sampah (Plastik, Kertas, Logam, Kaca, Minyak).
  - Kalkulator estimasi hasil Rupiah sebelum sampah ditimbang.
- **Form Permintaan Penjemputan**:
  - Pilih tanggal/jam penjemputan ("Hari ini 14:00", "Besok 09:00").
  - Rincian jenis sampah & estimasi berat.
- **Riwayat Mutasi Saldo & Penarikan**:
  - Mutasi kredit setoran sampah (+Rp 66.000) dan debit penarikan (-Rp 50.000).
  - Modal pengajuan penarikan saldo ke bank/e-wallet.

### 2. 🛵 Petugas Lapangan (Kurir)
- **Header Rute & Progres Muatan Bak**:
  - Informasi nama kurir & wilayah binaan (e.g. "Petugas Lapangan RW 05 - Kang Dedi Supriadi").
  - Progres kapasitas muatan bak motor/tossa: `58% (87 / 150 kg)`.
- **Daftar Tugas Penjemputan**:
  - Filter tugas ("Tugas Saya", "Menunggu Kurir", "Selesai").
  - Kartu lokasi warga dengan tombol langsung **"Hubungi"** via telepon.
- **Validasi Timbangan Digital On-Site**:
  - Input kilogram aktual dari timbangan digital per kategori (PET Bening, Kardus, Aluminium).
  - Otomatis menghitung kalkulasi Rupiah sesuai katalog harga real-time.
  - Tombol **"Validasi & Simpan ke Buku Kas"**: Otomatis memperbarui saldo warga, menambah total berat, menambah stok gudang, mencatat mutasi kredit ke Supabase, dan merekam audit log.

### 3. 🏭 Admin Gudang (Operasional) - 4 Tab
- **Tab 1 - Stok Gudang**:
  - Monitoring total stok terpilah (`1.469,5 kg`) dan estimasi nilai pabrik (`Rp 7,18 Jt`).
  - Bar progres kapasitas per kategori dengan peringatan kapasitas >80%.
  - Tombol kirim stok pabrik ("Kirim 300 kg PET ke Pabrik Daur Ulang").
- **Tab 2 - Edit Harga**:
  - Perbandingan live harga warga vs harga jual pabrik daur ulang.
  - Editor harga instan terhubung Supabase `waste_categories`.
- **Tab 3 - Verifikasi Penarikan (Buku Kas)**:
  - Total saldo mengendap warga (`Rp 18.450.000`).
  - Antrean verifikasi penarikan saldo warga dengan tombol **"Setujui & Catat Debit Buku Kas"**.
- **Tab 4 - Penugasan Kurir (Rute)**:
  - Penugasan jadwal penjemputan warga ke kurir lapangan dari dropdown.

### 4. 🛡️ Super Admin (Administrator Aplikasi) - 3 Tab
- **Tab 1 - Akun & Role (RBAC)**:
  - Counter statistik (`324 Akun`, `8 Kurir`, `4 Admin`).
  - Direktori pengguna & dropdown otorisasi role (`petugas`, `admin_gudang`, `warga`, `super_admin`).
- **Tab 2 - Unit RW**:
  - Master data unit RW binaan Bandung Raya & form aktivasi RW baru.
- **Tab 3 - Audit & DB**:
  - Health check server Supabase PostgreSQL (`ONLINE 99.9%`), Trigger SQL `trg_on_pickup_completed` (`Aktif`), dan RLS (`Terlindungi`).
  - Timeline log audit aktivitas sistem & tombol **Trigger Backup Database**.

---

## 🛠️ Tech Stack & Architecture

- **Backend**: Supabase Backend (PostgreSQL, REST API, Triggers, RLS)
- **Language**: Kotlin 2.2.10
- **UI Framework**: Jetpack Compose with Material Design 3 Expressive UI
- **Local Persistence & Cache**: Room 2.7.0 with KSP (Kotlin Symbol Processing)
- **HTTP Client & Serialization**: Retrofit 2.12 + OkHttp 4.10 + Moshi Kotlin Codegen
- **Architecture**: MVVM Clean Architecture with Reactive `StateFlow` and `Coroutines`
- **Build System**: Gradle 9.2 with Kotlin DSL (`build.gradle.kts`) and Version Catalog (`libs.versions.toml`)

---

## 📂 Source Code Structure

```text
app/src/main/java/com/example/myapplication/
├── MainActivity.kt                     # Single Activity with AnimatedContent Role Transitions
├── auth/
│   └── AuthManager.kt                  # State Manager for Auth, Active User, Roles, & Theme Toggle
├── data/
│   ├── local/
│   │   ├── AppDatabase.kt              # Room Database Configuration & Supabase Sync Initializer
│   │   ├── Converters.kt               # Room Type Converters
│   │   ├── DatabaseInitializer.kt      # Seed Data Fallback Initializer
│   │   ├── dao/                        # Room DAOs (User, RwUnit, Waste, Pickup, Mutation, Inventory, Audit)
│   │   └── entities/                   # Room Database Entities
│   ├── model/                          # Domain Data Classes (User, RwUnit, WasteItem, PickupRequest, etc.)
│   ├── remote/
│   │   └── SupabaseClient.kt           # Supabase REST API Service & OkHttp Auth Interceptor
│   └── repository/                     # Repositories sync Room Local Cache with Supabase Server
├── ui/
│   ├── admin/
│   │   ├── AdminGudangScreen.kt        # 4-Tab Warehouse Admin Dashboard
│   │   ├── AdminGudangViewModel.kt     # ViewModel for Warehouse Admin
│   │   ├── EditPriceDialog.kt          # Waste Price Editor Modal
│   │   └── EditStockDialog.kt          # Inventory Capacity Editor Modal
│   ├── auth/
│   │   └── AuthScreen.kt               # Single-Gate Auth & 4-Role Simulation Screen
│   ├── petugas/
│   │   ├── PetugasScreen.kt            # Courier Daily Route & Task List Screen
│   │   ├── PetugasViewModel.kt         # ViewModel for Field Courier
│   │   └── WeighingValidationDialog.kt # On-Site Digital Scale Weighing Modal
│   ├── superadmin/
│   │   ├── AddRwUnitDialog.kt          # New RW Unit Activation Modal
│   │   ├── ChangeRoleDialog.kt         # RBAC Role Authorization Modal
│   │   ├── SuperAdminScreen.kt         # 3-Tab Super Admin Portal
│   │   └── SuperAdminViewModel.kt      # ViewModel for Super Admin
│   ├── theme/
│   │   ├── Color.kt                    # M3 Green Color Definitions
│   │   ├── Theme.kt                    # BankSampahTheme Light & Dark Color Schemes
│   │   └── Type.kt                     # Typography Configuration
│   └── warga/
│       ├── PickupRequestDialog.kt      # Pickup Scheduling Modal
│       ├── WargaScreen.kt              # 4-Tab Resident Dashboard & Digital Ledger
│       ├── WargaViewModel.kt           # ViewModel for Resident Features
│       └── WithdrawalDialog.kt         # Cash Withdrawal Request Modal
```

---

## 🚀 How to Build and Run

1. **Clone & Open Project**:
   Buka direktori project di Android Studio.

2. **Assemble Debug APK**:
   ```bash
   ./gradlew :app:assembleDebug
   ```

3. **Run Unit Tests**:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```

---
*Dikembangkan dengan standar kualitas tinggi untuk Bank Sampah Bersinar Bandung Raya.* 🌿
