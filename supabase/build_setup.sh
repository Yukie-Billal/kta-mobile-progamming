#!/usr/bin/env bash
# Menyusun ulang supabase/setup_complete.sql dari migrations/ + seed. Jalankan setelah mengubah salah satunya.
set -euo pipefail
cd "$(dirname "$0")"
out=setup_complete.sql
strip_tx() { tr -d '\r' < "$1" | sed -E '/^(BEGIN|COMMIT);$/d'; }
{
cat <<'H'
-- Bank Sampah Bersinar: one-shot setup for a NEW Supabase project/database.
-- FILE INI DIHASILKAN OLEH supabase/build_setup.sh. Jangan diedit langsung.
-- Jalankan seluruh isi file sekali di Supabase SQL Editor pada proyek baru.
-- Isi: schema, GRANT, RLS/RPC (migrasi 001-005), master data, dan akun UJI empat role.
-- Akun uji memakai kata sandi demo yang tertulis di file ini. Jangan dipakai di production.
-- Semua statement berjalan dalam satu transaksi: jika ada error, tidak ada yang tersimpan.
-- Setelah ini, deploy Edge Function manage-accounts (lihat docs/bootstrap.md).

BEGIN;
H
for f in migrations/*.sql seed.sql seed_test_accounts.sql; do
  printf '\n-- ============================================================================\n-- BERKAS: %s\n-- ============================================================================\n' "$f"
  strip_tx "$f"
done
printf '\nCOMMIT;\n'
} > "$out"
echo "$out: $(wc -l < "$out") baris"
