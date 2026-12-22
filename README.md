# Bank Sampah Bersinar 🌿♻️
> **Aplikasi Operasional & Buku Kas Digital Bandung Raya**

Bank Sampah Bersinar adalah aplikasi Android berbasis **Jetpack Compose (Material Design 3)** yang dirancang untuk mengelola seluruh rantai pasok daur ulang sampah kering di wilayah Bandung Raya. Aplikasi menggunakan **Supabase (PostgreSQL + GoTrue Auth + RLS + RPC)** sebagai *single source of truth*, dengan **Room** sebagai *read-only offline cache* dan **EncryptedSharedPreferences** untuk penyimpanan token sesi terenkripsi.

---

## ⚡ Konfigurasi Backend (Supabase)

Aplikasi membaca kredensial publik Supabase dari `local.properties` (tidak dilacak oleh Git) yang di-inject ke `BuildConfig`:

```properties
SUPABASE_URL=https://<project-ref>.supabase.co
SUPABASE_ANON_KEY=<publishable-or-anon-key>
```

> Jangan pernah menyimpan URL proyek privat, `service_role` key, atau password database di dalam source code, test, maupun repositori Git.
> - Panduan setup & bootstrap `super_admin`: [docs/bootstrap.md](docs/bootstrap.md)
> - Konfigurasi OTP Lupa Kata Sandi: [docs/forgot-password.md](docs/forgot-password.md)
> - Diagram skema database (ERD): [docs/erd.md](docs/erd.md)
> - Catatan audit & hasil verifikasi: [docs/audit-notes.md](docs/audit-notes.md)
> - Skrip audit RLS/trigger/constraint: [supabase/audit.sql](supabase/audit.sql)
> - Skrip uji RLS/RPC (staging): [supabase/tests/rls_scenarios.sql](supabase/tests/rls_scenarios.sql)
> - Seed master data manual: [supabase/seed.sql](supabase/seed.sql)
> - Akun uji untuk empat role (local/staging saja): [supabase/seed_test_accounts.sql](supabase/seed_test_accounts.sql)
> - Setup satu file untuk database Supabase baru (schema + security + semua seed): [supabase/setup_complete.sql](supabase/setup_complete.sql)

### 🗄️ PostgreSQL Database Schema & Security
1. **`rw_units`**: Master data unit RW binaan Bandung Raya (`code`, `name`, `kelurahan`, `kecamatan`, `city`, kurir penanggung jawab).
2. **`profiles`**: Terhubung 1:1 (`ON DELETE CASCADE`) dengan `auth.users(id)` melalui trigger `handle_new_user()`, menyimpan `role` (`warga`, `petugas`, `admin`, `super_admin`), `rw_unit_id`, `current_balance`, dan `total_waste_kg`.
3. **`waste_categories`**: Katalog harga warga (`price_per_kg`), harga jual pabrik (`factory_price_per_kg`), stok gudang (`current_stock_kg`), dan kapasitas (`max_capacity_kg`).
4. **`pickup_requests` & `pickup_items`**: Permintaan penjemputan dengan `scheduled_at` (`timestamptz`) & `time_slot`, serta rincian item timbangan per kategori (`subtotal_rp` generated column).
5. **`savings_ledger`**: Buku kas digital warga (`credit` setoran sampah / `debit` penarikan saldo) dengan indeks unik parsial per `pickup_id` untuk mencegah kredit ganda.
6. **`withdrawal_requests`**: Antrean pengajuan penarikan saldo warga yang diproses melalui RPC `request_withdrawal` dan `decide_withdrawal`.
7. **`factory_shipments` & `warehouse_inventory_logs`**: Pencatatan pengiriman stok ke pabrik (`ship_to_factory`) dan histori pergerakan stok gudang.
8. **`audit_logs`**: Log audit *append-only* yang hanya dapat dibaca oleh `super_admin`.
9. **SQL Trigger (`trg_on_pickup_completed`)**: Menghitung total berat & rupiah dari `pickup_items`, mengunci baris profil warga (`FOR UPDATE`), mengkredit saldo & `total_waste_kg`, mencatat `savings_ledger`, menambah stok `waste_categories` + `warehouse_inventory_logs`, serta merekam `audit_logs`.
10. **Security Hardening (`004_security_hardening.sql`)**:
    - Menutup hak `UPDATE` langsung client ke `pickup_requests`; pembatalan hanya melalui RPC `cancel_pickup` dan penugasan/penyelesaian melalui `assign_courier`/`complete_pickup`.
    - Membatasi kolom `INSERT` `pickup_requests` dan mewajibkan role `warga`, memiliki `rw_unit_id`, serta batas maksimal 3 penjemputan terbuka (`pending`/`assigned`/`in_progress`).
    - Mengunci `profiles.rw_unit_id` dari `UPDATE` langsung client; perubahan RW warga hanya lewat RPC `set_my_rw_unit` (saat tidak ada penjemputan terbuka) dan perubahan oleh `super_admin` lewat `admin_set_user_rw`.
    - Pemisahan tugas penarikan saldo: hanya `warga` yang dapat memanggil `request_withdrawal`, dan `admin`/`super_admin` dilarang menyetujui/menolak pengajuan miliknya sendiri di `decide_withdrawal`.
    - Mencabut hak `EXECUTE` seluruh fungsi `public` dari `anon` (termasuk `ALTER DEFAULT PRIVILEGES`).
11. **Pengelolaan Akun & Profil (`005_profile_account_management.sql` + Edge Function `manage-accounts`)**:
    - Client tidak lagi punya hak `UPDATE` langsung ke `profiles`. Nama, no HP, alamat, dan unit diubah lewat RPC `update_profile`.
    - Siapa boleh mengubah siapa ditentukan satu fungsi, `can_manage_profile`: pemilik akun; `super_admin` untuk semua akun; `admin` hanya untuk `warga` dan `petugas`.
    - Tambah akun dan reset kata sandi (khusus `super_admin`) serta ubah email berjalan di Edge Function `manage-accounts`. Pemilik akun wajib memasukkan kata sandi saat ini untuk mengganti email.
    - Email akun hanya dapat dibaca `admin`/`super_admin` lewat RPC `list_account_emails`.

### ⚠️ Known Limitations (Sengaja Didokumentasikan)
- **[S6] Visibilitas kolom `waste_categories`**: Karena seluruh pengguna yang login berbagi satu role PostgreSQL `authenticated`, hak `SELECT` per kolom di tabel `waste_categories` tidak membedakan `warga`/`petugas` vs `admin`. Kolom `factory_price_per_kg` dan `current_stock_kg` tetap dapat dibaca melalui PostgREST oleh role `authenticated`. Mitigasi penuh membutuhkan RPC `get_waste_catalog()` (`SECURITY DEFINER`) dengan pembatasan akses tabel langsung.
- **Status `in_progress`**: Alur UI petugas saat ini langsung menyelesaikan penjemputan dari `assigned` → `completed` melalui `complete_pickup` tanpa tombol `start_pickup` terpisah, namun mapper Kotlin tetap mendukung status `in_progress` untuk kompatibilitas backend.

---

## 🔐 Alur Autentikasi & Keamanan

1. **Single-Gate Email Auth & Lupa Kata Sandi**: Masuk menggunakan email terdaftar dan kata sandi melalui Supabase GoTrue (`/auth/v1/token`). Login nomor HP belum didukung. Fitur **Lupa Kata Sandi** menggunakan alur OTP email (`/auth/v1/recover` → `/auth/v1/verify` → `PUT /auth/v1/user`) tanpa deep link.
2. **Registrasi Nasabah Baru**: Pilihan Unit RW diambil langsung dari tabel `rw_units`. Trigger `handle_new_user` otomatis membuat profil dengan role awal `warga` dan saldo `Rp 0`.
3. **Session Persistence & Auto-Refresh**: `access_token` dan `refresh_token` disimpan di `EncryptedSharedPreferences`, dipulihkan otomatis saat aplikasi dibuka, serta di-refresh otomatis via OkHttp `Authenticator`.
4. **Offline Read Cache**: Jika jaringan terputus, aplikasi menampilkan data cache Room terakhir beserta banner *Mode Offline*. Perubahan saldo, stok, atau status transaksi hanya dilakukan melalui RPC server.
5. **`android:allowBackup="false"`**: Menonaktifkan backup otomatis Android untuk melindungi data lokal dan sesi.

---

## 👥 Alur Kerja 4 Peran

1. **Warga**: Melihat saldo & total berat dari `profiles`, katalog harga real-time, mengajukan penjemputan (`pickup_requests`), melihat riwayat mutasi (`savings_ledger` + `withdrawal_requests`), serta mengajukan penarikan saldo (`rpc/request_withdrawal`).
2. **Petugas Lapangan**: Mengambil tugas pending di RW-nya (`rpc/assign_courier`) dan melakukan validasi timbangan per kategori (`rpc/complete_pickup`).
3. **Admin Gudang**: Memantau stok gudang dari `waste_categories`, mengirim stok ke pabrik (`rpc/ship_to_factory`), mengubah harga warga/pabrik (`rpc/update_waste_price`), memverifikasi penarikan saldo (`rpc/decide_withdrawal`), dan menugaskan kurir (`rpc/assign_courier`).
4. **Super Admin**: Menambah akun dan mereset kata sandi (`functions/v1/manage-accounts`), mengelola otorisasi role pengguna (`rpc/set_user_role`), mengelola master data `rw_units`, dan memantau `audit_logs` (*append-only*).

---

## 🛠️ Tech Stack
- **Backend**: Supabase (PostgreSQL, PostgREST, GoTrue Auth, RLS, Triggers, RPC)
- **Language**: Kotlin 2.2.10
- **UI**: Jetpack Compose + Material Design 3
- **Local Cache**: Room 2.7.0 (KSP)
- **Security**: AndroidX Security Crypto (`EncryptedSharedPreferences`)
- **HTTP & JSON**: Retrofit 2.12 + OkHttp 4.10 + Moshi Codegen

---

## 🚀 Cara Build & Test

1. Tambahkan `SUPABASE_URL` dan `SUPABASE_ANON_KEY` ke `local.properties`.
2. Jalankan unit test:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
3. Jalankan Android Lint:
   ```bash
   ./gradlew :app:lintDebug
   ```
4. Build Debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
5. (Staging DB) Verifikasi skenario RLS & RPC setelah menjalankan migrasi `001`–`005`:
   ```bash
   psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/tests/rls_scenarios.sql
   psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/audit.sql
   ```
