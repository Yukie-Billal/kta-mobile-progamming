# Bootstrap & Setup Database Supabase

Panduan ini menjelaskan urutan setup database dari nol (atau cleanup database lama), menjalankan migrasi skema, mengisi data awal RW & kategori sampah, dan mempromosikan akun `super_admin` pertama.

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
```

## 4. Isi Master Data Awal (Unit RW & Kategori Sampah)
Jalankan `supabase/seed.sql` secara manual agar dropdown Unit RW di layar registrasi dan katalog harga sampah terisi:

```bash
psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/seed.sql
```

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
- **Penting**: Setelah seluruh setup dan pengujian selesai, segera lakukan **rotasi password database, anon/publishable key, dan service-role key** melalui Supabase Dashboard.
