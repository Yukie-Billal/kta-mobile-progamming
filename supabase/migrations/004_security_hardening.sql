-- 004_security_hardening.sql
-- Fase 1 (S1-S5): Security hardening for RLS, column-level privileges, RPC separation of duties,
-- and revoking anon function execution privileges.
-- Idempotent: safe to re-run.

-- ============================================================================
-- 1. [S1] Tutup UPDATE langsung ke pickup_requests & batasi kolom INSERT
-- ============================================================================
REVOKE UPDATE ON public.pickup_requests FROM authenticated;
DROP POLICY IF EXISTS pickup_requests_update_policy ON public.pickup_requests;

REVOKE INSERT ON public.pickup_requests FROM authenticated;
GRANT INSERT (warga_id, scheduled_at, time_slot, pickup_address, notes, total_estimated_weight_kg)
    ON public.pickup_requests TO authenticated;

-- RPC pembatalan pickup (pengganti UPDATE langsung dari warga/admin)
CREATE OR REPLACE FUNCTION public.cancel_pickup(p_pickup_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_name text;
    v_p public.pickup_requests%ROWTYPE;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Autentikasi diperlukan';
    END IF;

    SELECT * INTO v_p
    FROM public.pickup_requests
    WHERE id = p_pickup_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Penjemputan tidak ditemukan';
    END IF;

    IF COALESCE(v_role, '') IN ('admin', 'super_admin') THEN
        IF v_p.status NOT IN ('pending', 'assigned') THEN
            RAISE EXCEPTION 'Penjemputan berstatus "%" tidak dapat dibatalkan', v_p.status;
        END IF;
    ELSIF v_p.warga_id = v_uid THEN
        IF v_p.status <> 'pending' THEN
            RAISE EXCEPTION 'Hanya penjemputan berstatus menunggu yang dapat dibatalkan';
        END IF;
    ELSE
        RAISE EXCEPTION 'Anda tidak berhak membatalkan penjemputan ini';
    END IF;

    UPDATE public.pickup_requests
    SET status = 'cancelled'
    WHERE id = p_pickup_id;

    SELECT full_name INTO v_name FROM public.profiles WHERE id = v_uid;
    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_name, 'Pengguna'),
        COALESCE(v_role, 'warga'),
        'CANCEL_PICKUP',
        'pickup_requests',
        p_pickup_id::text,
        format('Membatalkan penjemputan %s', p_pickup_id),
        'INFO'
    );
END;
$$;

-- ============================================================================
-- 2. [S3] Perketat INSERT pickup_requests (harus role warga, punya RW, max 3 open)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.count_my_open_pickups()
RETURNS integer
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT count(*)::int
    FROM public.pickup_requests
    WHERE warga_id = auth.uid()
      AND status IN ('pending', 'assigned', 'in_progress');
$$;

DROP POLICY IF EXISTS pickup_requests_insert_warga_policy ON public.pickup_requests;
CREATE POLICY pickup_requests_insert_warga_policy ON public.pickup_requests
    FOR INSERT TO authenticated
    WITH CHECK (
        warga_id = auth.uid()
        AND public.current_user_role() = 'warga'
        AND public.current_user_rw_unit_id() IS NOT NULL
        AND status = 'pending'
        AND petugas_id IS NULL
        AND total_actual_weight_kg = 0
        AND total_earned_rp = 0
        AND public.count_my_open_pickups() < 3
    );

-- ============================================================================
-- 3. [S2] Kunci profiles.rw_unit_id dari UPDATE langsung; sediakan RPC terkontrol
-- ============================================================================
REVOKE UPDATE ON public.profiles FROM authenticated;
GRANT UPDATE (full_name, phone_number, address) ON public.profiles TO authenticated;

CREATE OR REPLACE FUNCTION public.set_my_rw_unit(p_rw_unit_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_profile public.profiles%ROWTYPE;
    v_rw public.rw_units%ROWTYPE;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Autentikasi diperlukan';
    END IF;

    IF p_rw_unit_id IS NULL THEN
        RAISE EXCEPTION 'Unit RW wajib dipilih';
    END IF;

    SELECT * INTO v_profile
    FROM public.profiles
    WHERE id = v_uid
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Profil pengguna tidak ditemukan';
    END IF;

    IF v_profile.role <> 'warga' THEN
        RAISE EXCEPTION 'Hanya nasabah (warga) yang dapat memilih unit RW sendiri';
    END IF;

    IF public.count_my_open_pickups() > 0 THEN
        RAISE EXCEPTION 'Tidak dapat mengganti unit RW saat masih memiliki penjemputan terbuka';
    END IF;

    SELECT * INTO v_rw
    FROM public.rw_units
    WHERE id = p_rw_unit_id AND is_active = true;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Unit RW tidak ditemukan atau tidak aktif';
    END IF;

    UPDATE public.profiles
    SET
        rw_unit_id = p_rw_unit_id,
        updated_at = now()
    WHERE id = v_uid;

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_profile.full_name, 'Warga'),
        v_profile.role,
        'SET_MY_RW_UNIT',
        'profiles',
        v_uid::text,
        format('Memilih unit RW %s (%s)', v_rw.name, v_rw.code),
        'INFO'
    );
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_set_user_rw(
    p_user_id uuid,
    p_rw_unit_id uuid
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_caller_role text := public.current_user_role();
    v_admin_name text;
    v_target public.profiles%ROWTYPE;
    v_rw public.rw_units%ROWTYPE;
    v_rw_label text := 'Kosong';
BEGIN
    IF v_uid IS NULL OR COALESCE(v_caller_role, '') <> 'super_admin' THEN
        RAISE EXCEPTION 'Hanya super_admin yang berhak mengatur unit RW pengguna';
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_target
    FROM public.profiles
    WHERE id = p_user_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Profil pengguna % tidak ditemukan', p_user_id;
    END IF;

    IF p_rw_unit_id IS NOT NULL THEN
        SELECT * INTO v_rw
        FROM public.rw_units
        WHERE id = p_rw_unit_id AND is_active = true;

        IF NOT FOUND THEN
            RAISE EXCEPTION 'Unit RW tidak ditemukan atau tidak aktif';
        END IF;

        v_rw_label := format('%s (%s)', v_rw.name, v_rw.code);
    END IF;

    UPDATE public.profiles
    SET
        rw_unit_id = p_rw_unit_id,
        updated_at = now()
    WHERE id = p_user_id;

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_admin_name, 'Super Admin'),
        'super_admin',
        'ADMIN_SET_USER_RW',
        'profiles',
        p_user_id::text,
        format('Mengatur unit RW %s menjadi %s', v_target.full_name, v_rw_label),
        'SUCCESS'
    );
END;
$$;

-- ============================================================================
-- 4. [S4] Pisahkan tugas pada penarikan saldo (request_withdrawal & decide_withdrawal)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.request_withdrawal(
    p_amount numeric,
    p_destination text
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_profile public.profiles%ROWTYPE;
    v_pending_total numeric(14,2);
    v_available numeric(14,2);
    v_req_id uuid;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Autentikasi diperlukan';
    END IF;

    IF p_amount IS NULL OR p_amount < 10000 THEN
        RAISE EXCEPTION 'Minimal penarikan saldo adalah Rp 10.000';
    END IF;

    IF p_destination IS NULL OR length(trim(p_destination)) = 0 THEN
        RAISE EXCEPTION 'Tujuan transfer penarikan wajib diisi';
    END IF;

    SELECT * INTO v_profile
    FROM public.profiles
    WHERE id = v_uid
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Profil pengguna tidak ditemukan';
    END IF;

    IF v_profile.role <> 'warga' THEN
        RAISE EXCEPTION 'Hanya nasabah (warga) yang dapat mengajukan penarikan';
    END IF;

    SELECT COALESCE(SUM(amount_rp), 0) INTO v_pending_total
    FROM public.withdrawal_requests
    WHERE warga_id = v_uid AND status = 'pending';

    v_available := v_profile.current_balance - v_pending_total;
    IF v_available < p_amount THEN
        RAISE EXCEPTION 'Saldo tersedia tidak mencukupi (tersedia Rp %, tertahan pending Rp %)',
            v_available, v_pending_total;
    END IF;

    INSERT INTO public.withdrawal_requests (
        warga_id,
        amount_rp,
        destination,
        status
    )
    VALUES (
        v_uid,
        p_amount,
        trim(p_destination),
        'pending'
    )
    RETURNING id INTO v_req_id;

    INSERT INTO public.audit_logs (
        actor_id,
        actor_name,
        actor_role,
        action,
        entity_type,
        entity_id,
        details,
        status
    )
    VALUES (
        v_uid,
        v_profile.full_name,
        v_profile.role,
        'REQUEST_WITHDRAWAL',
        'withdrawal_requests',
        v_req_id::text,
        format('Mengajukan penarikan saldo Rp %s ke %s', p_amount, trim(p_destination)),
        'INFO'
    );

    RETURN v_req_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.decide_withdrawal(
    p_withdrawal_id uuid,
    p_approve boolean,
    p_reason text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_admin_name text;
    v_req public.withdrawal_requests%ROWTYPE;
    v_warga public.profiles%ROWTYPE;
    v_balance_after numeric(14,2);
    v_ledger_id uuid;
BEGIN
    IF v_uid IS NULL OR COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
        RAISE EXCEPTION 'Hanya admin atau super_admin yang dapat memverifikasi penarikan saldo';
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_req
    FROM public.withdrawal_requests
    WHERE id = p_withdrawal_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Permintaan penarikan % tidak ditemukan', p_withdrawal_id;
    END IF;

    IF v_req.warga_id = v_uid THEN
        RAISE EXCEPTION 'Tidak boleh memverifikasi penarikan milik sendiri';
    END IF;

    IF v_req.status <> 'pending' THEN
        RAISE EXCEPTION 'Permintaan penarikan sudah diproses dengan status "%"', v_req.status;
    END IF;

    SELECT * INTO v_warga
    FROM public.profiles
    WHERE id = v_req.warga_id
    FOR UPDATE;

    IF p_approve THEN
        IF v_warga.current_balance < v_req.amount_rp THEN
            RAISE EXCEPTION 'Saldo warga (%) tidak mencukupi untuk penarikan Rp %',
                v_warga.current_balance, v_req.amount_rp;
        END IF;

        v_balance_after := v_warga.current_balance - v_req.amount_rp;

        UPDATE public.profiles
        SET
            current_balance = v_balance_after,
            updated_at = now()
        WHERE id = v_warga.id;

        INSERT INTO public.savings_ledger (
            warga_id,
            pickup_id,
            tx_type,
            amount_rp,
            balance_before_rp,
            balance_after_rp,
            description,
            created_by
        )
        VALUES (
            v_warga.id,
            NULL,
            'debit',
            v_req.amount_rp,
            v_warga.current_balance,
            v_balance_after,
            format('Penarikan Saldo (%s)', v_req.destination),
            v_uid
        )
        RETURNING id INTO v_ledger_id;

        UPDATE public.withdrawal_requests
        SET
            status = 'approved',
            ledger_id = v_ledger_id,
            decided_by = v_uid,
            decided_at = now()
        WHERE id = p_withdrawal_id;

        INSERT INTO public.audit_logs (
            actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
        )
        VALUES (
            v_uid,
            COALESCE(v_admin_name, 'Admin'),
            v_role,
            'APPROVE_WITHDRAWAL',
            'withdrawal_requests',
            p_withdrawal_id::text,
            format('Menyetujui penarikan Rp %s untuk %s', v_req.amount_rp, v_warga.full_name),
            'SUCCESS'
        );

        RETURN jsonb_build_object(
            'withdrawal_id', p_withdrawal_id,
            'status', 'approved',
            'ledger_id', v_ledger_id,
            'balance_after_rp', v_balance_after
        );
    ELSE
        UPDATE public.withdrawal_requests
        SET
            status = 'rejected',
            rejection_reason = NULLIF(trim(p_reason), ''),
            decided_by = v_uid,
            decided_at = now()
        WHERE id = p_withdrawal_id;

        INSERT INTO public.audit_logs (
            actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
        )
        VALUES (
            v_uid,
            COALESCE(v_admin_name, 'Admin'),
            v_role,
            'REJECT_WITHDRAWAL',
            'withdrawal_requests',
            p_withdrawal_id::text,
            format('Menolak penarikan Rp %s untuk %s%s',
                v_req.amount_rp,
                v_warga.full_name,
                CASE WHEN NULLIF(trim(p_reason), '') IS NOT NULL THEN ': ' || trim(p_reason) ELSE '' END),
            'WARNING'
        );

        RETURN jsonb_build_object(
            'withdrawal_id', p_withdrawal_id,
            'status', 'rejected'
        );
    END IF;
END;
$$;

-- ============================================================================
-- 5. [S5] Cabut EXECUTE dari PUBLIC/anon & kunci default privileges
-- ============================================================================
REVOKE ALL ON FUNCTION public.cancel_pickup(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.count_my_open_pickups() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.set_my_rw_unit(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.admin_set_user_rw(uuid, uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.request_withdrawal(numeric, text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.decide_withdrawal(uuid, boolean, text) FROM PUBLIC, anon;

GRANT EXECUTE ON FUNCTION public.cancel_pickup(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.count_my_open_pickups() TO authenticated;
GRANT EXECUTE ON FUNCTION public.set_my_rw_unit(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.admin_set_user_rw(uuid, uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.request_withdrawal(numeric, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.decide_withdrawal(uuid, boolean, text) TO authenticated;

REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA public FROM anon;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE EXECUTE ON FUNCTIONS FROM anon;

-- Ensure PostgREST sees the final tables, columns, grants, and RPCs after bootstrap.
NOTIFY pgrst, 'reload schema';
