# Bootstrap & Setup Database Supabase

Panduan ini menjelaskan urutan setup database dari nol (atau cleanup database lama), menjalankan migrasi skema, mengisi data awal RW & kategori sampah, dan mempromosikan akun `super_admin` pertama.

## Cara cepat: satu file untuk proyek baru

Untuk database Supabase **baru** yang masih kosong dan khusus development/staging, buka SQL Editor di dashboard proyek lalu jalankan seluruh isi [`supabase/setup_complete.sql`](../supabase/setup_complete.sql) sekaligus. File itu menggabungkan migrasi `001`–`005`, master seed, dan akun uji empat role dalam satu transaksi. Jika ada statement yang gagal, transaksi akan dibatalkan. File ini dihasilkan oleh `supabase/build_setup.sh`; ubah migrasi atau seed, lalu jalankan ulang skrip tersebut.

Setelah SQL berhasil:

1. **Deploy Edge Function** `manage-accounts` (tambah akun, ubah email, reset kata sandi oleh super admin). Tanpa ini, ketiga fitur tersebut gagal; edit nama/no HP/alamat/unit tetap berjalan.
   ```bash
   npx supabase login
   npx supabase functions deploy manage-accounts --project-ref <project-ref>
   ```
   Alternatif tanpa CLI: **Dashboard → Edge Functions → Deploy a new function → Via Editor**, beri nama `manage-accounts`, tempel isi [`supabase/functions/manage-accounts/index.ts`](../supabase/functions/manage-accounts/index.ts), lalu nonaktifkan **Verify JWT** (function memeriksa JWT sendiri). `service_role`/secret key tersedia otomatis di dalam function; jangan menaruhnya di aplikasi.
2. **Atur template email Reset Password** agar menampilkan `{{ .Token }}` ([forgot-password.md](forgot-password.md)).
3. Ganti `SUPABASE_URL` dan `SUPABASE_ANON_KEY` di `local.properties`, lalu build ulang APK.

Jangan gunakan file ini pada production: ia membuat empat akun demo dengan password bersama yang tertulis di file. Supabase juga menyarankan akun hosted dibuat lewat Auth Admin API; bagian seed akun memakai tabel internal Auth agar satu file SQL dapat menyiapkan login demo.

## GitHub Actions

Workflow Android membaca konfigurasi Supabase dari environment Gradle. Agar APK hasil `push` atau `workflow_dispatch` dapat login, tambahkan repository Actions secrets bernama `SUPABASE_URL` dan `SUPABASE_ANON_KEY` di **Settings → Secrets and variables → Actions**. Workflow memvalidasi keduanya tanpa menampilkan nilainya. Build pull request tetap dapat menjalankan test tanpa secret; workflow tidak memasang APK ke emulator, hanya mengunggah artifact debug APK.

## 1. Prasyarat Akses (Jangan Simpan di Git)
- Siapkan koneksi admin PostgreSQL via environment variable sesi `SUPABASE_DB_URL` (ambil dari *Supabase Dashboard -> Project Settings -> Database -> Connection string*).
  - **Catatan jaringan IPv4**: Host langsung `db.<project-ref>.supabase.co` hanya memiliki record IPv6 (`AAAA`). Jika dijalankan dari Windows/jaringan IPv4-only, gunakan host **Session Pooler** (`aws-0-<region>.pooler.supabase.com:5432` dengan user `postgres.<project-ref>`).
- Jangan pernah menulis `SUPABASE_DB_URL`, password database, atau `service_role` key ke file mana pun yang dilacak Git.
- Untuk aplikasi Android, simpan hanya URL dan **anon/publishable key** di `local.properties` (sudah di-`.gitignore`):

```properties
SUPABASE_URL=https://<project-ref>.supabase.co
SUPABASE_ANON_KEY=<publishable-or-anon-key>
```

## 2. Fase 0 — Cleanup Data Seed Yatim (Khusus DB Lama)
Jika dijalankan pada database lama yang memiliki 5 baris seed yatim di `public.profiles` tanpa akun `auth.users`:

1. **Backup ke luar direktori Git** (mis. `/tmp/bsb_backup` atau folder lokal di luar repo):
   ```bash
   mkdir -p /tmp/bsb_backup
   psql "$SUPABASE_DB_URL" -c "\copy (SELECT p.* FROM public.profiles p WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = p.id)) TO '/tmp/bsb_backup/orphan_profiles.csv' CSV HEADER"
   psql "$SUPABASE_DB_URL" -c "\copy (SELECT sl.* FROM public.savings_ledger sl WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = sl.warga_id)) TO '/tmp/bsb_backup/orphan_savings_ledger.csv' CSV HEADER"
   psql "$SUPABASE_DB_URL" -c "\copy (SELECT pr.* FROM public.pickup_requests pr WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = pr.warga_id)) TO '/tmp/bsb_backup/orphan_pickup_requests.csv' CSV HEADER"
   psql "$SUPABASE_DB_URL" -c "\copy (SELECT pi.* FROM public.pickup_items pi JOIN public.pickup_requests pr ON pr.id = pi.pickup_id WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = pr.warga_id)) TO '/tmp/bsb_backup/orphan_pickup_items.csv' CSV HEADER"
   ```
2. **Jalankan skrip cleanup transaksional** (memiliki guardrail ketat: berhenti otomatis bila ditemukan profil yatim selain 5 UUID seed):
   ```bash
   psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/scripts/000_cleanup_seed_orphans.sql
   ```

> Pada database baru yang masih kosong, langkah ini aman dilewati (atau akan keluar dengan `NOTICE` tanpa mengubah apa pun).

## 3. Fase 1 — Jalankan Migrasi Skema, RLS, & RPC
Jalankan seluruh file di `supabase/migrations/` secara berurutan (semua skrip bersifat **idempotent**):

```bash
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/migrations/001_base_schema.sql
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/migrations/002_schema_hardening.sql
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/migrations/003_rls_and_rpcs.sql
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/migrations/004_security_hardening.sql
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/migrations/005_profile_account_management.sql
```

## 4. Isi Master Data Awal (Unit RW & Kategori Sampah)
Jalankan `supabase/seed.sql` secara manual agar dropdown Unit RW di layar registrasi dan katalog harga sampah terisi:

```bash
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/seed.sql
```

### Akun uji per role (khusus local/staging)

Setelah migrasi `001`–`005` dan `seed.sql`, jalankan `supabase/seed_test_accounts.sql` hanya pada database development atau staging. Skrip ini membuat akun Auth yang emailnya sudah terkonfirmasi dan profil untuk keempat role. Email dan passwordnya memang kredensial demo yang diketahui umum; jangan pernah jalankan seed ini pada production.

| Role | Email | Password |
| --- | --- | --- |
| Warga | `warga.test@bsb.id` | `BsbTest!2026` |
| Petugas | `petugas.test@bsb.id` | `BsbTest!2026` |
| Admin Gudang | `admin.test@bsb.id` | `BsbTest!2026` |
| Super Admin | `superadmin.test@bsb.id` | `BsbTest!2026` |

```bash
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/seed_test_accounts.sql
```

Sesudah migrasi dan seed, jalankan `supabase/audit.sql`. Pada bagian pertama, pastikan `rw_units_table` dan `profiles_table` tidak `NULL`, serta `auth_profile_trigger_installed` bernilai `true`. Jika aplikasi masih menerima `PGRST205` untuk `public.rw_units`, pastikan migrasi `002`–`004` sudah dijalankan dan muat ulang schema cache PostgREST (migrasi `004` mengirim notifikasi reload).

Skrip ini menyentuh `auth.users` dan `auth.identities` untuk membentuk kredensial lokal yang dapat dipakai login langsung; Supabase dapat mengubah struktur internal tabel Auth. Untuk proyek hosted, pembuatan akun resmi dilakukan lewat Dashboard/Auth Admin API, lalu role disetel dari aplikasi Super Admin atau query admin yang terkontrol.

## 5. Registrasi & Promosi `super_admin` Pertama
1. Buka aplikasi Android **Bank Sampah Bersinar**, masuk ke menu **Registrasi Nasabah Baru**, lalu daftarkan 1 akun asli menggunakan email aktif.
   Trigger `handle_new_user` akan otomatis membuat baris di `public.profiles` dengan `role = 'warga'`.
2. Cek `id` akun baru tersebut di Supabase:
   ```sql
   SELECT id, full_name, phone_number, role, created_at
   FROM public.profiles
   ORDER BY created_at DESC;
   ```
3. Promosikan akun tersebut menjadi `super_admin`:
   ```sql
   update public.profiles set role='super_admin' where id='<uuid>';
   ```
4. Setelah akun `super_admin` aktif, penetapan role (`petugas`, `admin`, `warga`, `super_admin`) untuk pengguna berikutnya dilakukan langsung melalui portal **Super Admin** di aplikasi (yang memanggil RPC `set_user_role`).

## 6. Verifikasi & Rotasi Key
- Jalankan audit skema & RLS:
  ```bash
  psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/audit.sql
  ```
- (Khusus database **staging**) jalankan skenario uji RLS & RPC:
  ```bash
  psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/tests/rls_scenarios.sql
  ```
- (Khusus Supabase **lokal**) jalankan tes end-to-end akun & profil untuk empat role, setelah `setup_complete.sql` diterapkan pada database lokal yang bersih:
  ```bash
  API_URL=http://127.0.0.1:54321 ANON_KEY=<anon-lokal> MAIL_URL=http://127.0.0.1:54324 node supabase/tests/e2e_accounts.mjs
  ```
- **Penting**: Setelah seluruh setup dan pengujian selesai, segera lakukan **rotasi password database, anon/publishable key, dan service-role key** melalui Supabase Dashboard.
