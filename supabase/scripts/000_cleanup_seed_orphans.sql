-- Fase 0: Cleanup data seed yatim (profiles tanpa akun di auth.users)
--
-- 1. BACKUP SEBELUM HAPUS (jalankan dari shell di luar direktori git, mis. /tmp):
--    mkdir -p /tmp/bsb_backup
--    psql "$SUPABASE_DB_URL" -c "\copy (SELECT p.* FROM public.profiles p WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = p.id)) TO '/tmp/bsb_backup/orphan_profiles.csv' CSV HEADER"
--    psql "$SUPABASE_DB_URL" -c "\copy (SELECT sl.* FROM public.savings_ledger sl WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = sl.warga_id)) TO '/tmp/bsb_backup/orphan_savings_ledger.csv' CSV HEADER"
--    psql "$SUPABASE_DB_URL" -c "\copy (SELECT pr.* FROM public.pickup_requests pr WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = pr.warga_id)) TO '/tmp/bsb_backup/orphan_pickup_requests.csv' CSV HEADER"
--    psql "$SUPABASE_DB_URL" -c "\copy (SELECT pi.* FROM public.pickup_items pi JOIN public.pickup_requests pr ON pr.id = pi.pickup_id WHERE NOT EXISTS (SELECT 1 FROM auth.users u WHERE u.id = pr.warga_id)) TO '/tmp/bsb_backup/orphan_pickup_items.csv' CSV HEADER"
--
-- 2. EKSEKUSI CLEANUP DALAM SATU TRANSAKSI:
--    psql "$SUPABASE_DB_URL" -v ON_ERROR_STOP=1 -f supabase/scripts/000_cleanup_seed_orphans.sql

BEGIN;

DO $$
DECLARE
    v_expected_orphans uuid[] := ARRAY[
        'a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11'::uuid,
        'b0eebc99-9c0b-4ef8-bb6d-6bb9bd380a22'::uuid,
        'c0eebc99-9c0b-4ef8-bb6d-6bb9bd380a33'::uuid,
        'd0eebc99-9c0b-4ef8-bb6d-6bb9bd380a44'::uuid,
        'e0eebc99-9c0b-4ef8-bb6d-6bb9bd380a55'::uuid
    ];
    v_found_orphans uuid[];
    v_unexpected_orphans uuid[];
    v_cnt_sl_created_by integer := 0;
    v_cnt_wil_recorded_by integer := 0;
    v_cnt_wc_updated_by integer := 0;
    v_cnt_pr_petugas integer := 0;
    v_cnt_sl_deleted integer := 0;
    v_cnt_pr_deleted integer := 0;
    v_cnt_profiles_deleted integer := 0;
BEGIN
    IF to_regclass('public.profiles') IS NULL THEN
        RAISE NOTICE 'Tabel public.profiles belum ada (database baru). Tidak ada baris yatim yang perlu dibersihkan.';
        RETURN;
    END IF;

    SELECT COALESCE(array_agg(p.id ORDER BY p.id), ARRAY[]::uuid[])
    INTO v_found_orphans
    FROM public.profiles p
    WHERE NOT EXISTS (
        SELECT 1 FROM auth.users u WHERE u.id = p.id
    );

    IF cardinality(v_found_orphans) = 0 THEN
        RAISE NOTICE 'Tidak ditemukan profil yatim di public.profiles. Selesai tanpa perubahan.';
        RETURN;
    END IF;

    -- Guardrail: pastikan tidak ada profil yatim di luar 5 UUID seed
    SELECT COALESCE(array_agg(x), ARRAY[]::uuid[])
    INTO v_unexpected_orphans
    FROM unnest(v_found_orphans) AS x
    WHERE NOT (x = ANY(v_expected_orphans));

    IF cardinality(v_unexpected_orphans) > 0 THEN
        RAISE EXCEPTION 'ABORT: Ditemukan profil yatim selain 5 UUID seed: %', v_unexpected_orphans;
    END IF;

    -- Guardrail ketat: pastikan himpunan yatim persis berisi 5 UUID seed
    IF cardinality(v_found_orphans) <> 5 THEN
        RAISE EXCEPTION 'ABORT: Jumlah profil yatim (%) tidak sama dengan 5 UUID seed yang diharapkan: %',
            cardinality(v_found_orphans), v_found_orphans;
    END IF;

    -- Null-kan referensi audit/operator yang menunjuk profil yatim
    IF to_regclass('public.savings_ledger') IS NOT NULL THEN
        UPDATE public.savings_ledger
        SET created_by = NULL
        WHERE created_by = ANY(v_found_orphans);
        GET DIAGNOSTICS v_cnt_sl_created_by = ROW_COUNT;
    END IF;

    IF to_regclass('public.warehouse_inventory_logs') IS NOT NULL THEN
        UPDATE public.warehouse_inventory_logs
        SET recorded_by = NULL
        WHERE recorded_by = ANY(v_found_orphans);
        GET DIAGNOSTICS v_cnt_wil_recorded_by = ROW_COUNT;
    END IF;

    IF to_regclass('public.waste_categories') IS NOT NULL THEN
        UPDATE public.waste_categories
        SET updated_by = NULL
        WHERE updated_by = ANY(v_found_orphans);
        GET DIAGNOSTICS v_cnt_wc_updated_by = ROW_COUNT;
    END IF;

    IF to_regclass('public.pickup_requests') IS NOT NULL THEN
        UPDATE public.pickup_requests
        SET petugas_id = NULL
        WHERE petugas_id = ANY(v_found_orphans)
          AND NOT (warga_id = ANY(v_found_orphans));
        GET DIAGNOSTICS v_cnt_pr_petugas = ROW_COUNT;
    END IF;

    -- Hapus savings_ledger milik yatim
    IF to_regclass('public.savings_ledger') IS NOT NULL THEN
        DELETE FROM public.savings_ledger
        WHERE warga_id = ANY(v_found_orphans);
        GET DIAGNOSTICS v_cnt_sl_deleted = ROW_COUNT;
    END IF;

    -- Hapus pickup_requests milik yatim (pickup_items ikut cascade)
    IF to_regclass('public.pickup_requests') IS NOT NULL THEN
        DELETE FROM public.pickup_requests
        WHERE warga_id = ANY(v_found_orphans);
        GET DIAGNOSTICS v_cnt_pr_deleted = ROW_COUNT;
    END IF;

    -- Hapus profil yatim
    DELETE FROM public.profiles
    WHERE id = ANY(v_found_orphans);
    GET DIAGNOSTICS v_cnt_profiles_deleted = ROW_COUNT;

    RAISE NOTICE 'Cleanup Fase 0 selesai: savings_ledger.created_by->NULL=%, warehouse_inventory_logs.recorded_by->NULL=%, waste_categories.updated_by->NULL=%, pickup_requests.petugas_id->NULL=%, savings_ledger deleted=%, pickup_requests deleted=%, profiles deleted=%',
        v_cnt_sl_created_by,
        v_cnt_wil_recorded_by,
        v_cnt_wc_updated_by,
        v_cnt_pr_petugas,
        v_cnt_sl_deleted,
        v_cnt_pr_deleted,
        v_cnt_profiles_deleted;
END $$;

COMMIT;
