-- supabase/tests/rls_scenarios.sql
-- Pengujian manual RLS & RPC pada database STAGING (tidak menyentuh produksi).
-- Seluruh pengujian dijalankan dalam transaksi BEGIN ... ROLLBACK agar tidak meninggalkan data uji.
-- Jalankan dengan: psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/tests/rls_scenarios.sql

BEGIN;

-- ============================================================================
-- 0. Persiapan fixture uji (auth.users -> trigger handle_new_user -> profiles)
-- ============================================================================
DO $$
DECLARE
    v_rw1 uuid := '11111111-1111-4111-8111-111111111101';
    v_rw2 uuid := '11111111-1111-4111-8111-111111111102';
    v_warga_a uuid := '22222222-2222-4222-8222-222222222201';
    v_warga_b uuid := '22222222-2222-4222-8222-222222222202';
    v_warga_norw uuid := '22222222-2222-4222-8222-222222222203';
    v_petugas uuid := '22222222-2222-4222-8222-222222222204';
    v_admin uuid := '22222222-2222-4222-8222-222222222205';
    v_admin2 uuid := '22222222-2222-4222-8222-222222222206';
    v_super uuid := '22222222-2222-4222-8222-222222222207';
    v_cat_id uuid := '33333333-3333-4333-8333-333333333301';
    v_pickup_pending uuid;
    v_pickup_cancel uuid;
    v_wd_id uuid;
    v_wd_self uuid;
    v_count integer;
    v_failed boolean;
BEGIN
    INSERT INTO public.rw_units (id, code, name, kelurahan, kecamatan, city, is_active)
    VALUES
        (v_rw1, 'RW-TEST-01', 'RW Uji 01', 'Dago', 'Coblong', 'Kota Bandung', true),
        (v_rw2, 'RW-TEST-02', 'RW Uji 02', 'Lebakgede', 'Coblong', 'Kota Bandung', true)
    ON CONFLICT (id) DO NOTHING;

    INSERT INTO public.waste_categories (id, code, name, category_group, price_per_kg, factory_price_per_kg, unit, current_stock_kg, max_capacity_kg, is_active)
    VALUES (v_cat_id, 'TEST-PET', 'Botol PET Uji', 'Plastik', 4000, 5500, 'kg', 0, 500, true)
    ON CONFLICT (id) DO NOTHING;

    INSERT INTO auth.users (id, email, raw_user_meta_data, aud, role, created_at, updated_at)
    VALUES
        (v_warga_a, 'warga.a.test@example.com', jsonb_build_object('full_name', 'Warga A', 'rw_unit_id', v_rw1::text), 'authenticated', 'authenticated', now(), now()),
        (v_warga_b, 'warga.b.test@example.com', jsonb_build_object('full_name', 'Warga B', 'rw_unit_id', v_rw2::text), 'authenticated', 'authenticated', now(), now()),
        (v_warga_norw, 'warga.norw.test@example.com', jsonb_build_object('full_name', 'Warga Tanpa RW'), 'authenticated', 'authenticated', now(), now()),
        (v_petugas, 'petugas.test@example.com', jsonb_build_object('full_name', 'Petugas Uji', 'rw_unit_id', v_rw1::text), 'authenticated', 'authenticated', now(), now()),
        (v_admin, 'admin.test@example.com', jsonb_build_object('full_name', 'Admin Uji', 'rw_unit_id', v_rw1::text), 'authenticated', 'authenticated', now(), now()),
        (v_admin2, 'admin2.test@example.com', jsonb_build_object('full_name', 'Admin Dua', 'rw_unit_id', v_rw1::text), 'authenticated', 'authenticated', now(), now()),
        (v_super, 'super.test@example.com', jsonb_build_object('full_name', 'Super Admin Uji', 'rw_unit_id', v_rw1::text), 'authenticated', 'authenticated', now(), now());

    UPDATE public.profiles SET role = 'petugas', rw_unit_id = v_rw1 WHERE id = v_petugas;
    UPDATE public.profiles SET role = 'admin', rw_unit_id = v_rw1, current_balance = 100000 WHERE id = v_admin;
    UPDATE public.profiles SET role = 'admin', rw_unit_id = v_rw1 WHERE id = v_admin2;
    -- Skenario "super_admin terakhir" butuh v_super sebagai satu-satunya (di-ROLLBACK di akhir).
    UPDATE public.profiles SET role = 'admin' WHERE role = 'super_admin';
    UPDATE public.profiles SET role = 'super_admin', rw_unit_id = v_rw1 WHERE id = v_super;
    UPDATE public.profiles SET rw_unit_id = NULL WHERE id = v_warga_norw;
    UPDATE public.profiles SET current_balance = 150000 WHERE id = v_warga_a;

    -- Data milik Warga B untuk tes isolasi SELECT
    INSERT INTO public.savings_ledger (warga_id, tx_type, amount_rp, balance_before_rp, balance_after_rp, description)
    VALUES (v_warga_b, 'credit', 25000, 0, 25000, 'Setor uji Warga B');

    INSERT INTO public.factory_shipments (waste_category_id, weight_kg, unit_price_rp, destination, shipped_by)
    VALUES (v_cat_id, 10, 5500, 'Pabrik Uji', v_admin);

    -- Buat 1 withdrawal pending untuk skenario admin menyetujui milik sendiri (sebagai fixture admin)
    INSERT INTO public.withdrawal_requests (warga_id, amount_rp, destination, status)
    VALUES (v_admin, 20000, 'BCA Test Admin', 'pending')
    RETURNING id INTO v_wd_self;

    -- ========================================================================
    -- SKENARIO YANG HARUS GAGAL (1 - 9)
    -- ========================================================================

    -- 1. Petugas UPDATE pickup_requests SET warga_id = <id sendiri>
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_petugas, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        UPDATE public.pickup_requests SET warga_id = v_petugas;
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S1: petugas masih bisa UPDATE pickup_requests'; END IF;

    -- 2. Petugas/Warga UPDATE profiles SET rw_unit_id, role, current_balance
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_petugas, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        UPDATE public.profiles SET rw_unit_id = v_rw2 WHERE id = v_petugas;
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S2a: petugas bisa ubah rw_unit_id'; END IF;

    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        UPDATE public.profiles SET role = 'admin' WHERE id = v_warga_a;
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S2b: warga bisa ubah role'; END IF;

    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        UPDATE public.profiles SET current_balance = 999999 WHERE id = v_warga_a;
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S2c: warga bisa ubah current_balance'; END IF;

    -- 3. Warga INSERT pickup_requests dengan status='completed' atau total_earned_rp > 0
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        INSERT INTO public.pickup_requests (warga_id, pickup_address, status, total_earned_rp)
        VALUES (v_warga_a, 'Jl. Uji', 'completed', 50000);
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S3a: warga bisa insert pickup dengan status/earned ilegal'; END IF;

    -- 4. Warga tanpa rw_unit_id INSERT pickup_requests
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_norw, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        INSERT INTO public.pickup_requests (warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)
        VALUES (v_warga_norw, now() + interval '2 hour', '10:00 - 12:00 WIB', 'Jl. Tanpa RW', 'Plastik', 3);
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S3b: warga tanpa RW bisa insert pickup'; END IF;

    -- 5. Warga INSERT pickup ke-4 saat sudah 3 terbuka
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    INSERT INTO public.pickup_requests (warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)
    VALUES (v_warga_a, now() + interval '2 hour', '10:00 - 12:00 WIB', 'Jl. Uji 1', 'Plastik', 2)
    RETURNING id INTO v_pickup_pending;
    INSERT INTO public.pickup_requests (warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)
    VALUES (v_warga_a, now() + interval '3 hour', '12:00 - 14:00 WIB', 'Jl. Uji 2', 'Kertas', 2)
    RETURNING id INTO v_pickup_cancel;
    INSERT INTO public.pickup_requests (warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)
    VALUES (v_warga_a, now() + interval '4 hour', '14:00 - 16:00 WIB', 'Jl. Uji 3', 'Logam', 2);

    v_failed := false;
    BEGIN
        INSERT INTO public.pickup_requests (warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)
        VALUES (v_warga_a, now() + interval '5 hour', '16:00 - 18:00 WIB', 'Jl. Uji 4', 'Kaca', 2);
    EXCEPTION WHEN insufficient_privilege OR check_violation OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S3c: warga bisa buat pickup ke-4 saat 3 masih terbuka'; END IF;

    -- 6. Admin decide_withdrawal untuk penarikan miliknya sendiri
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_admin, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        PERFORM public.decide_withdrawal(v_wd_self, true, NULL);
    EXCEPTION WHEN raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S4a: admin bisa memverifikasi penarikan milik sendiri'; END IF;

    -- 7. Petugas request_withdrawal
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_petugas, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_failed := false;
    BEGIN
        PERFORM public.request_withdrawal(50000, 'BCA Petugas');
    EXCEPTION WHEN raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S4b: petugas bisa memanggil request_withdrawal'; END IF;

    -- 8. anon memanggil RPC apa pun
    PERFORM set_config('request.jwt.claims', '{}', true);
    SET LOCAL ROLE anon;
    v_failed := false;
    BEGIN
        PERFORM public.request_withdrawal(50000, 'Anon');
    EXCEPTION WHEN insufficient_privilege OR raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL S5: anon bisa memanggil RPC'; END IF;

    -- 9. Warga SELECT audit_logs, savings_ledger warga lain, factory_shipments -> harus 0 baris
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    SELECT COUNT(*) INTO v_count FROM public.audit_logs;
    IF v_count <> 0 THEN RAISE EXCEPTION 'FAIL S9a: warga bisa membaca audit_logs'; END IF;

    SELECT COUNT(*) INTO v_count FROM public.savings_ledger WHERE warga_id = v_warga_b;
    IF v_count <> 0 THEN RAISE EXCEPTION 'FAIL S9b: warga A bisa membaca savings_ledger warga B'; END IF;

    SELECT COUNT(*) INTO v_count FROM public.factory_shipments;
    IF v_count <> 0 THEN RAISE EXCEPTION 'FAIL S9c: warga bisa membaca factory_shipments'; END IF;
    RESET ROLE;

    -- ========================================================================
    -- SKENARIO YANG HARUS BERHASIL
    -- ========================================================================

    -- Warga cancel_pickup miliknya (pending)
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    PERFORM public.cancel_pickup(v_pickup_cancel);
    RESET ROLE;

    -- Petugas assign_courier pickup pending se-RW ke dirinya, lalu complete_pickup
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_petugas, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    PERFORM public.assign_courier(v_pickup_pending, v_petugas);
    PERFORM public.complete_pickup(
        v_pickup_pending,
        jsonb_build_array(jsonb_build_object('waste_category_id', v_cat_id, 'actual_weight_kg', 5, 'estimated_weight_kg', 2))
    );
    RESET ROLE;

    -- Warga request_withdrawal, admin lain decide_withdrawal
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_warga_a, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    v_wd_id := public.request_withdrawal(20000, 'BCA: 123456');
    RESET ROLE;

    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_admin2, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    PERFORM public.decide_withdrawal(v_wd_id, true, NULL);
    RESET ROLE;

    -- Super Admin set_user_role (dan gagal menurunkan super_admin terakhir)
    PERFORM set_config('request.jwt.claims', json_build_object('sub', v_super, 'role', 'authenticated')::text, true);
    SET LOCAL ROLE authenticated;
    PERFORM public.set_user_role(v_warga_b, 'petugas');
    v_failed := false;
    BEGIN
        PERFORM public.set_user_role(v_super, 'warga');
    EXCEPTION WHEN raise_exception THEN
        v_failed := true;
    END;
    RESET ROLE;
    IF NOT v_failed THEN RAISE EXCEPTION 'FAIL: super_admin terakhir bisa diturunkan'; END IF;

    RAISE NOTICE 'ALL RLS & RPC STAGING SCENARIOS PASSED';
END $$;

ROLLBACK;
