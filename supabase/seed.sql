-- supabase/seed.sql
-- Master data awal (RW Units & Kategori Sampah) untuk dijalankan secara MANUAL oleh admin.
-- JANGAN memasukkan profil yatim tanpa akun auth.users.

BEGIN;

INSERT INTO public.rw_units (code, name, kelurahan, kecamatan, city, assigned_courier_name, is_active)
VALUES
    ('rw_05_sukajadi', 'RW 05 Sukajadi', 'Pasteur', 'Sukajadi', 'Kota Bandung', 'Belum Diatur', true),
    ('rw_01_coblong', 'RW 01 Coblong', 'Lebak Siliwangi', 'Coblong', 'Kota Bandung', 'Belum Diatur', true),
    ('rw_03_lengkong', 'RW 03 Lengkong', 'Malabar', 'Lengkong', 'Kota Bandung', 'Belum Diatur', true),
    ('rw_08_cicendo', 'RW 08 Cicendo', 'Arjuna', 'Cicendo', 'Kota Bandung', 'Belum Diatur', true),
    ('rw_12_bojonagara', 'RW 12 Bojonagara', 'Sarijadi', 'Sukasari', 'Kota Bandung', 'Belum Diatur', true)
ON CONFLICT (code) DO NOTHING;

INSERT INTO public.waste_categories (
    code, name, category_group, price_per_kg, factory_price_per_kg, unit, current_stock_kg, max_capacity_kg, is_active
)
VALUES
    ('PLASTIK-PET', 'Botol Plastik PET Bersih', 'Plastik', 4500.00, 5500.00, 'kg', 0.00, 1000.00, true),
    ('PLASTIK-HDPE', 'Plastik Keras / Tutup Botol (HDPE)', 'Plastik', 3200.00, 4200.00, 'kg', 0.00, 800.00, true),
    ('KERTAS-KARDUS', 'Kardus / Karton Cokelat', 'Kertas', 2500.00, 3300.00, 'kg', 0.00, 1200.00, true),
    ('LOGAM-ALUM', 'Kaleng Aluminium (Minuman)', 'Logam', 14000.00, 17000.00, 'kg', 0.00, 500.00, true),
    ('KACA-BOTOL', 'Kaca & Botol Kecap', 'Kaca', 1200.00, 1800.00, 'kg', 0.00, 600.00, true),
    ('MINYAK-JELANTAH', 'Minyak Jelantah', 'Minyak', 7500.00, 9500.00, 'L', 0.00, 500.00, true)
ON CONFLICT (code) DO NOTHING;

COMMIT;

-- Untuk data demo pengguna:
-- 1. Daftarkan user melalui layar Registrasi di aplikasi (atau Supabase Auth Admin).
-- 2. Promosikan super_admin pertama:
--    UPDATE public.profiles SET role = 'super_admin' WHERE id = '<uuid-super-admin>';
-- 3. Atur role petugas/admin melalui portal Super Admin di aplikasi atau RPC set_user_role().
