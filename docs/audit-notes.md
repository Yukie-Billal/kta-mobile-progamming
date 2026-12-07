# Catatan Audit & Perbaikan — Bank Sampah Bersinar (BSS)

Dokumen ini merangkum seluruh perbaikan yang diterapkan dari `PROMPT_PERBAIKAN_BSS.md`, daftar item yang sengaja tidak diubah/ditunda beserta alasannya, hasil verifikasi otomatis, dan daftar uji manual *end-to-end* untuk lingkungan *staging*.

---

## 1. Ringkasan Perubahan per Fase

### Fase 1 — Database & Keamanan RLS/RPC
- **`supabase/migrations/004_security_hardening.sql`** (idempotent, tanpa mengubah `001`–`003`):
  - **[S1]** Mencabut hak `UPDATE` langsung ke `public.pickup_requests` dari `authenticated`, menghapus `pickup_requests_update_policy`, membatasi kolom `INSERT` ke `(warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)`, serta menambahkan RPC `cancel_pickup(p_pickup_id)` (`SECURITY DEFINER`).
  - **[S3]** Menambahkan fungsi `count_my_open_pickups()` dan memperketat `pickup_requests_insert_warga_policy` (hanya `warga`, wajib memiliki `rw_unit_id`, nilai awal terkunci, maksimal 3 pickup terbuka).
  - **[S2]** Mencabut hak `UPDATE` langsung ke `profiles.rw_unit_id` (`GRANT UPDATE (full_name, phone_number, address)`), serta menambahkan RPC `set_my_rw_unit(p_rw_unit_id)` (khusus `warga` tanpa pickup terbuka) dan `admin_set_user_rw(p_user_id, p_rw_unit_id)` (khusus `super_admin`).
  - **[S4]** Memperbarui `request_withdrawal` (hanya role `warga`) dan `decide_withdrawal` (melarang admin/super_admin memverifikasi penarikan miliknya sendiri).
  - **[S5]** Mencabut `EXECUTE` dari `PUBLIC` dan `anon` untuk seluruh fungsi di skema `public`, serta mengatur `ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE EXECUTE ON FUNCTIONS FROM anon`.
- **`supabase/tests/rls_scenarios.sql`**: skrip uji transaksi `BEGIN; ... ROLLBACK;` untuk database *staging* (9 skenario gagal + skenario sukses).
- **`supabase/audit.sql`**: menambahkan Seksi 9 untuk memverifikasi tidak ada hak `EXECUTE` bagi `anon` pada fungsi `public`.
- **`docs/bootstrap.md`**: memperbarui urutan migrasi (`004_security_hardening.sql`) dan langkah uji *staging*.

### Fase 2 — Integritas Data & Role (P0, Kotlin)
- **[L1] `RemoteMappers.kt`**: menambahkan `normalizeFraction` agar pecahan detik (mikrodetik PostgreSQL seperti `.718452`) dinormalisasi tepat menjadi 3 digit milidetik sebelum `SimpleDateFormat`, menambahkan `parseIsoTimestampOrNull`, serta mencatat warning via `java.util.logging.Logger` (tanpa data sensitif) saat format gagal diparse.
- **[L2] `AuthManager.kt`**: menghapus fallback tebakan `UserRole.WARGA` pada `loginWithEmail` dan `restoreSession`. Kegagalan atau hasil kosong dari `queryProfiles` saat login membatalkan login dan membersihkan token lokal + `SupabaseClient`. Saat `restoreSession`, cache Room hanya dipakai bila sudah tersimpan di perangkat.
- **[L9] `AuthManager.kt`**: menambahkan `CoroutineExceptionHandler` pada `scope` serta blok `catch (e: Exception)` dengan pesan generik aman pada `loginWithEmail` dan `restoreSession`.

### Fase 3 — Logika Role, Sesi, & Sinkronisasi (P1)
- **[L3] `AuthManager.kt`, `UserRole.kt`, `MainActivity.kt`, 4 ViewModel**: menambahkan `onProfileSynced(user)` untuk memperbarui `currentUser` dan `activeRole` saat role berubah di server, serta menampilkan snackbar `"Hak akses akun Anda berubah"` di level `MainActivity` jika privilege role turun.
- **[L10] `SupabaseClient.kt`, `AuthManager.kt`, 4 ViewModel**: menambahkan `POST auth/v1/logout` (best-effort dengan bearer token yang sedang keluar), menyimpan `logoutJob` agar `loginWithEmail`/`registerWarga` menunggu `logoutJob?.join()` sebelum menulis sesi baru, serta mereset state ViewModel saat `currentUser.id` berganti.
- **[L4] `MutationRepository`, `PickupRepository`, `WasteRepository`, `UserRepository`, `RwUnitRepository`**: mengubah sinkronisasi pasca-RPC menjadi *best-effort* (`runCatching`) dengan penanda `lastSyncStale` agar aksi server yang sudah sukses tidak dilaporkan gagal saat sinkronisasi tampilan tertunda.
- **[L5] 4 ViewModel + 8 Dialog + `PetugasScreen` + `AdminGudangScreen`**: menambahkan `isSubmitting: StateFlow<Boolean>` untuk mencegah *double-submit*, menonaktifkan tombol saat request berjalan, dan menampilkan indikator loading.

### Fase 4 — Logika Bisnis & UX (P1/P2)
- **[L6] `PickupRequestDialog.kt`, `PickupRepository.kt`, `ScheduleFormatter.kt`**: menyimpan `time_slot` tanpa kata relatif ("Hari ini/Besok/Lusa"), menyembunyikan slot hari ini yang jam akhirnya sudah lewat (zona `Asia/Jakarta`), menampilkan tanggal dari `scheduledAt` pada kartu pickup Warga/Petugas/Admin, dan menghapus `"status" to "pending"` dari payload `INSERT`.
- **[L7] `PetugasViewModel.kt`, `PetugasScreen.kt`**: menghitung `todayLoadKg` hanya dari pickup `COMPLETED` milik kurir aktif pada hari ini (`Asia/Jakarta`), menggunakan konstanta `DEFAULT_VEHICLE_CAPACITY_KG = 150.0`, dan mengubah label menjadi `"Muatan hari ini"`.
- **[L8] `PhoneNormalizer.kt`, `AuthScreen.kt`, `AuthManager.kt`**: normalisasi nomor WhatsApp (`08…` / `62…` → `+62…`, regex `^\+62\d{8,13}$`) dan pemetaan error GoTrue `"Database error saving new user"` (HTTP 5xx/422) ke pesan duplikat yang jelas.
- **[L11] `WithdrawalDialog.kt`, `EditPriceDialog.kt`, `ThousandsVisualTransformation.kt`**: memfilter input nominal menjadi digit saja dengan format pemisah ribuan visual.
- **[L12] `AdminGudangScreen.kt`**: menambahkan `RejectWithdrawalDialog` dengan alasan opsional (maks. 200 karakter) yang diteruskan ke `rejectWithdrawal`.
- **[L13] `SupabaseClient.kt`, `PickupRepository.kt`, `WargaViewModel.kt`, `WargaScreen.kt`**: menambahkan RPC `cancel_pickup` dan tombol konfirmasi `"Batalkan Penjemputan"` untuk status `PENDING`.
- **[L14] `SupabaseClient.kt`, `UserRepository.kt`, `WargaViewModel.kt`, `WargaScreen.kt`**: menonaktifkan pengajuan jemput saat `rwUnitId` kosong dan menampilkan kartu `"Pilih Unit RW Anda"` yang memanggil `rpc/set_my_rw_unit`.
- **[L15] `PetugasViewModel.kt`, `WeighingValidationDialog.kt`**: memetakan error `"Kapasitas gudang"` menjadi pesan ramah pengguna dan menampilkan peringatan stok hampir penuh (`>= 85%`) di dialog timbang.
- **[L16] `AddRwUnitDialog.kt`, `SuperAdminViewModel.kt`, `RwUnitRepository.kt`, `AdminGudangScreen.kt`**: mengganti input kurir bebas menjadi dropdown petugas (`syncCouriers()`) dengan penyimpanan `assigned_courier_id` dan menampilkannya pada tab penugasan Admin Gudang.
- **[L17] `SupabaseClient.kt`, `AuditRepository.kt`, `MutationRepository.kt`, `SuperAdminViewModel.kt`, `SuperAdminScreen.kt`**: menambahkan `limit=50` + `offset` serta tombol `"Muat lebih banyak"` dengan `insert` (bukan `replaceAll`) untuk halaman lanjutan.
- **[L18] `AppDatabase.kt`**: menambahkan `.fallbackToDestructiveMigration(dropAllTables = true)` sambil mempertahankan `MIGRATION_1_2`.
- **`SupabaseErrorParser.kt`**: mengganti `org.json.JSONObject` dengan Moshi agar parsing error JSON berjalan identik pada JVM unit test maupun Android.

### Fase 5 — Cleanup, Dokumentasi, & CI
- Menghapus dependensi tak terpakai di `app/build.gradle.kts` dan `build.gradle.kts` (`accompanist.permissions`, `androidx.camera.*`, `play.services.location`, `navigation3.*`, `compose.adaptive*`, `datastore.preferences`, `coil.compose`, plugin/`kotlinx-serialization`).
- Menghapus endpoint/DTO yang tidak terpakai di `SupabaseClient.kt` (`updateProfile`, `getPickupItems`, `PickupItemDto`, `getFactoryShipments`, `FactoryShipmentDto`).
- **[L20]** Menyamakan batas minimum kata sandi menjadi **8 karakter** pada `AuthManager.loginWithEmail` dan `AuthScreen.LoginView`, serta mengubah label field login menjadi `"Email"`.
- Memperbarui `.github/workflows/android-build.yml` dengan langkah non-blocking `./gradlew lintDebug`.
- Memperbarui `README.md` dengan ringkasan keamanan `004_security_hardening.sql`, instruksi build/test, dan *known limitations*.

---

## 2. Item yang Sengaja Tidak Diubah / Ditunda

1. **[S6] Pembatasan kolom `factory_price_per_kg` & `current_stock_kg` di `waste_categories`**:
   - **Alasan**: Seluruh pengguna yang login di Supabase PostgREST memakai satu role Postgres yang sama (`authenticated`), sehingga column-level `GRANT SELECT` tidak bisa membedakan `warga` vs `admin`. Memindahkan seluruh bacaan ke RPC `get_waste_catalog()` ditunda agar tidak memecah klien/sinkronisasi yang ada dan didokumentasikan sebagai *known limitation* di `README.md`.
2. **Status `in_progress` / RPC `start_pickup`**:
   - **Alasan**: Alur operasional saat ini cukup menggunakan `assigned -> completed` via `complete_pickup` tanpa tombol tambahan "Mulai Jemput". Enum `PickupStatus.IN_PROGRESS` dan pemetaan `in_progress` di `RemoteMappers` tetap dipertahankan untuk kompatibilitas jika backend mengirim status tersebut.
3. **Room `exportSchema = true` & uji migrasi Room**:
   - **Alasan**: Cache Room bersifat *read-only* dan dapat dibangun ulang dari Supabase; `.fallbackToDestructiveMigration(dropAllTables = true)` bersama `MIGRATION_1_2` sudah memadai sesuai opsi pada rencana perbaikan.
4. **UI Test Compose (`androidTest`)**:
   - **Alasan**: Fokus verifikasi ditempatkan pada unit test JVM + MockWebServer yang cepat dan deterministik; `ExampleInstrumentedTest` tetap dipertahankan tanpa penghapusan.
5. **Eksekusi SQL ke database produksi**:
   - **Alasan**: Sesuai aturan wajib, SQL hanya ditulis sebagai migrasi (`004_security_hardening.sql`) dan skrip uji staging (`rls_scenarios.sql`), belum dijalankan langsung dari workspace ini ke database live.

---

## 3. Hasil Verifikasi Otomatis

Dijalankan setelah perubahan terakhir pada Fase 5 menggunakan JDK 21 (`Android Studio JBR`):

- `./gradlew :app:testDebugUnitTest`: **PASS** — **43 test selesai, 0 gagal, 0 error, 0 dilewati**:
  - `AuthManagerRoleUnitTest`: 8 passed
  - `AuthSecurityUnitTest`: 5 passed
  - `ExampleUnitTest`: 1 passed
  - `PasswordRecoveryUnitTest`: 5 passed
  - `PetugasViewModelTest`: 3 passed
  - `PhoneNormalizerTest`: 3 passed
  - `RemoteMappersUnitTest`: 8 passed
  - `RepositoryBestEffortSyncTest`: 4 passed
  - `SupabaseRpcUnitTest`: 3 passed
  - `WargaViewModelTest`: 3 passed
- `./gradlew :app:assembleDebug`: **PASS**
- `./gradlew :app:lintDebug`: **PASS**
- Migrasi `001_base_schema.sql`, `002_schema_hardening.sql`, `003_rls_and_rpcs.sql`: **tidak diubah**.
- Tidak ada secret (`SUPABASE_URL`, anon key, `service_role`, password DB) yang dilacak di Git.

---

## 4. Checklist Uji Manual End-to-End (Staging Supabase)

> Status: **Menunggu eksekusi manual** setelah `001`–`004` dan `seed.sql` dijalankan pada instance Supabase *staging*.

- [ ] **0. SQL Audit & RLS Scenarios**: jalankan `psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/tests/rls_scenarios.sql` dan `supabase/audit.sql` (Seksi 9 `anon` EXECUTE harus kosong).
- [ ] **1. Registrasi**: daftar akun Warga A dengan nomor WA baru (`0813…`) → berhasil; daftar ulang dengan nomor WA sama → pesan `"Nomor WhatsApp atau email sudah terdaftar. Periksa kembali data Anda."` (bukan HTTP 500 mentah).
- [ ] **2. Login/Logout**: login ke 4 role (`warga`, `petugas`, `admin`, `super_admin`) → dashboard sesuai; logout lalu login akun lain → cache user sebelumnya bersih.
- [ ] **3. Warga**: bila belum punya RW, kartu `"Pilih Unit RW Anda"` tampil & FAB jemput terkunci; setelah pilih RW, ajukan pickup pada slot aktif → tampil tanggal + jam; batalkan pickup `pending` → status `Dibatalkan`; ajukan ke-4 saat 3 masih terbuka → ditolak RLS.
- [ ] **4. Petugas**: hanya melihat pickup `pending` di RW sendiri; ambil tugas; timbang 2 kategori → saldo Warga A & stok gudang bertambah, mutasi tampil dengan timestamp akurat; bar `"Muatan hari ini"` hanya menghitung pickup hari ini.
- [ ] **5. Keamanan REST**: dengan JWT Petugas P, coba `PATCH /rest/v1/pickup_requests` atau `PATCH /rest/v1/profiles` (`rw_unit_id`) → ditolak server (`401`/`403`/`42501`).
- [ ] **6. Penarikan**: Warga A ajukan `"50.000"` → pending; ajukan melebihi sisa saldo tersedia → ditolak; Admin X tolak dengan alasan → alasan tampil di mutasi Warga A; Admin X setujui pengajuan lain → saldo berkurang & debit ledger tercipta; Admin tidak dapat menyetujui penarikan miliknya sendiri.
- [ ] **7. Admin**: ubah harga (pickup lama tidak berubah, penimbangan baru memakai harga terbaru), sesuaikan stok, kirim ke pabrik melebihi stok → ditolak.
- [ ] **8. Super Admin**: ubah role Petugas P → UI Petugas P berpindah dashboard saat refresh; turunkan `super_admin` terakhir → ditolak; tambah RW dengan kode duplikat → pesan jelas; audit log memuat seluruh aksi & tombol `"Muat lebih banyak"` berfungsi.
- [ ] **9. Offline**: matikan internet → banner Mode Offline + data cache tampil; aksi tulis memberi pesan jaringan; nyalakan internet → refresh normal.

---

## 5. Round 2

### Perubahan yang Diterapkan

1. **Perbaikan #1 (P1) — Antrean Penarikan Admin Lengkap & Pagination Mutasi Warga**
   - **`SupabaseClient.kt`**: menambahkan `getPendingWithdrawals()` dan `getPendingWithdrawalsByWarga(...)` tanpa `limit`/`offset` dengan filter `status=eq.pending` dan relasi `warga:profiles!...` yang sama dengan `getWithdrawalRequests`.
   - **`MutationRepository.kt`**:
     - Pada `syncWithSupabase(...)` mode `!append` (halaman pertama), turut mengambil daftar `pending` via endpoint baru dan menggabungkannya ke `withdrawalDtos` dengan `distinctBy { it.id }` sebelum `mutationDao.replaceAll(...)`, sehingga pengajuan `pending` yang lebih lama dari 50 baris terbaru tidak terhapus dari Room.
     - Menambahkan `lastSyncHasMore` (berdasarkan `ledgerDtos.size >= limit || pagedWithdrawalDtos.size >= limit`) serta `loadMoreMutations(wargaId, page, pageSize = 50)` yang menghitung `offset = page * pageSize`, menyisipkan data lewat `mutationDao.insertMutations(...)` (*append*), dan mengembalikan `Result<Boolean>` apakah masih ada halaman berikutnya.
   - **`WargaViewModel.kt` & `WargaScreen.kt`**: menambahkan state paginasi (`_mutationPage`, `hasMoreMutations`, `isLoadingMoreMutations`, `loadMoreMutations()` dengan guard *double-call*) dan tombol `"Muat lebih banyak"` / `"Memuat riwayat berikutnya..."` pada `WargaMutationsTab`. `AdminGudangViewModel.pendingWithdrawals` tetap membaca dari Room karena sumbernya kini lengkap.

2. **Perbaikan #2 (P1) — Logout Lokal Per Perangkat**
   - **`SupabaseClient.kt`**: mengubah anotasi endpoint `logoutAuth` dari `@POST("auth/v1/logout")` menjadi `@POST("auth/v1/logout?scope=local")` agar logout di satu perangkat tidak mencabut *refresh token* sesi di perangkat lain.
   - **`AuthManager.kt`**: alur `logout()` tidak diubah (state lokal dibersihkan terlebih dahulu, panggilan server *best-effort*, `logoutJob` di-*join* sebelum login berikutnya). Pengecualian *authenticator* untuk jalur `/auth/v1/` tetap berlaku untuk `/auth/v1/logout?scope=local`.

### Test yang Ditambah / Diperbarui
- **`RepositoryBestEffortSyncTest.kt`**:
  - Menambah 3 test baru: `adminSync_keepsPendingWithdrawalsOlderThanFirstPage`, `wargaSync_mergesPendingWithoutDuplicate`, dan `loadMoreMutations_appendsAndReportsHasMore` (serta memperbarui `BestEffortMutationDao.insertMutations` agar *upsert* per `id` seperti Room).
- **`WargaViewModelTest.kt`**:
  - Menambah `loadMoreMutations_loadsNextPageAndGuardsDoubleCall` (serta memperbarui `TestWargaMutationDao.insertMutations` agar *upsert* per `id`).
- **`SupabaseRpcUnitTest.kt`**:
  - Menambah respons mock untuk panggilan endpoint pending pada `requestAndDecideWithdrawal_callsRpcsAndMergesPendingWithoutLedgerDuplication`.
- **`AuthManagerRoleUnitTest.kt`**:
  - Memperbarui assertion path pada `logout_callsServerLogoutEndpoint_clearsStateAndCache_andJoinsBeforeNextLogin` dari `"/auth/v1/logout"` menjadi `"/auth/v1/logout?scope=local"`.
  - Menambah `logout_whenServerReturnsErrorOrNetworkFails_doesNotThrowAndClearsLocalState` yang menguji respons HTTP 401 (dengan `enableAuthenticator = true` untuk memverifikasi *token refresh callback* tidak terpanggil), HTTP 500, dan `IOException`.

### Hasil Verifikasi Otomatis (Round 2)
- `./gradlew :app:testDebugUnitTest`: **PASS** — **48 test selesai, 0 gagal, 0 error, 0 dilewati**:
  - `AuthManagerRoleUnitTest`: 9 passed
  - `AuthSecurityUnitTest`: 5 passed
  - `ExampleUnitTest`: 1 passed
  - `PasswordRecoveryUnitTest`: 5 passed
  - `PetugasViewModelTest`: 3 passed
  - `PhoneNormalizerTest`: 3 passed
  - `RemoteMappersUnitTest`: 8 passed
  - `RepositoryBestEffortSyncTest`: 7 passed
  - `SupabaseRpcUnitTest`: 3 passed
  - `WargaViewModelTest`: 4 passed
- `./gradlew :app:assembleDebug`: **PASS**
- `./gradlew :app:lintDebug`: **PASS**
- Migrasi `001`–`004`: **tidak diubah** (`git diff --stat 0c52369..HEAD` hanya menyentuh berkas di `app/src/` dan `docs/audit-notes.md`).

### Checklist Uji Manual Staging (Round 2)
- [ ] **Antrean penarikan**: buat >50 baris `withdrawal_requests`, sisakan 1 yang `pending` paling lama → tampil di antrean Admin Gudang dan dapat disetujui.
- [ ] **Riwayat Warga**: akun warga dengan >50 mutasi → tombol `"Muat lebih banyak"` memuat halaman lanjutan tanpa duplikasi.
- [ ] **Logout lokal**: login akun sama di 2 perangkat/emulator, logout di perangkat A → perangkat B tetap login setelah *access token* di-refresh.
