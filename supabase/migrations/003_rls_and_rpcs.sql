-- 003_rls_and_rpcs.sql
-- Fase 1 (g-h): Drop old policies, enable RLS on all tables, define strict policies, and create RPCs.
-- Idempotent: safe to re-run.

-- 1. Drop ALL existing policies in public schema before recreating
DO $$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT schemaname, tablename, policyname
        FROM pg_policies
        WHERE schemaname = 'public'
    LOOP
        EXECUTE format('DROP POLICY IF EXISTS %I ON %I.%I', r.policyname, r.schemaname, r.tablename);
    END LOOP;
END $$;

-- 2. Enable RLS on ALL public tables
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.rw_units ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.waste_categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.pickup_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.pickup_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.savings_ledger ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.warehouse_inventory_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.withdrawal_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.factory_shipments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_logs ENABLE ROW LEVEL SECURITY;

-- 3. Lock down table privileges: anon has ZERO write access anywhere
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM anon;
GRANT USAGE ON SCHEMA public TO anon, authenticated;

-- anon may ONLY read active rw_units for registration dropdown
GRANT SELECT ON public.rw_units TO anon;

-- authenticated privileges (RLS enforces row-level access; sensitive writes go via RPC)
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM authenticated;
GRANT SELECT ON public.profiles, public.rw_units, public.waste_categories,
    public.pickup_requests, public.pickup_items, public.savings_ledger,
    public.warehouse_inventory_logs, public.withdrawal_requests,
    public.factory_shipments, public.audit_logs TO authenticated;
GRANT UPDATE (full_name, phone_number, address, rw_unit_id) ON public.profiles TO authenticated;
GRANT INSERT, UPDATE ON public.pickup_requests TO authenticated;
GRANT INSERT, UPDATE, DELETE ON public.rw_units TO authenticated;

-- Helper functions for cross-table RLS checks (avoiding RLS recursion)
CREATE OR REPLACE FUNCTION public.pickup_warga_rw_unit_id(p_warga_id uuid)
RETURNS uuid
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT rw_unit_id FROM public.profiles WHERE id = p_warga_id;
$$;

CREATE OR REPLACE FUNCTION public.can_petugas_view_profile(p_profile_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.profiles p
        WHERE p.id = p_profile_id
          AND p.role = 'warga'
          AND p.rw_unit_id = (SELECT rw_unit_id FROM public.profiles WHERE id = auth.uid())
    )
    OR EXISTS (
        SELECT 1 FROM public.pickup_requests pr
        WHERE pr.petugas_id = auth.uid() AND pr.warga_id = p_profile_id
    );
$$;

CREATE OR REPLACE FUNCTION public.can_warga_view_profile(p_profile_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.pickup_requests pr
        WHERE pr.warga_id = auth.uid() AND pr.petugas_id = p_profile_id
    );
$$;

-- 4. RLS Policies

-- profiles
CREATE POLICY profiles_select_policy ON public.profiles
    FOR SELECT TO authenticated
    USING (
        id = auth.uid()
        OR public.current_user_role() IN ('admin', 'super_admin')
        OR (public.current_user_role() = 'petugas' AND public.can_petugas_view_profile(profiles.id))
        OR (public.current_user_role() = 'warga' AND public.can_warga_view_profile(profiles.id))
    );

CREATE POLICY profiles_update_self_policy ON public.profiles
    FOR UPDATE TO authenticated
    USING (id = auth.uid())
    WITH CHECK (id = auth.uid());

-- rw_units
CREATE POLICY rw_units_select_anon_policy ON public.rw_units
    FOR SELECT TO anon
    USING (is_active = true);

CREATE POLICY rw_units_select_auth_policy ON public.rw_units
    FOR SELECT TO authenticated
    USING (is_active = true OR public.current_user_role() = 'super_admin');

CREATE POLICY rw_units_insert_super_admin_policy ON public.rw_units
    FOR INSERT TO authenticated
    WITH CHECK (public.current_user_role() = 'super_admin');

CREATE POLICY rw_units_update_super_admin_policy ON public.rw_units
    FOR UPDATE TO authenticated
    USING (public.current_user_role() = 'super_admin')
    WITH CHECK (public.current_user_role() = 'super_admin');

CREATE POLICY rw_units_delete_super_admin_policy ON public.rw_units
    FOR DELETE TO authenticated
    USING (public.current_user_role() = 'super_admin');

-- waste_categories
CREATE POLICY waste_categories_select_auth_policy ON public.waste_categories
    FOR SELECT TO authenticated
    USING (true);

-- pickup_requests
CREATE POLICY pickup_requests_select_policy ON public.pickup_requests
    FOR SELECT TO authenticated
    USING (
        warga_id = auth.uid()
        OR public.current_user_role() IN ('admin', 'super_admin')
        OR (
            public.current_user_role() = 'petugas'
            AND (
                petugas_id = auth.uid()
                OR (
                    status = 'pending'
                    AND public.pickup_warga_rw_unit_id(pickup_requests.warga_id) = public.current_user_rw_unit_id()
                )
            )
        )
    );

CREATE POLICY pickup_requests_insert_warga_policy ON public.pickup_requests
    FOR INSERT TO authenticated
    WITH CHECK (
        warga_id = auth.uid()
        AND status = 'pending'
        AND petugas_id IS NULL
        AND total_actual_weight_kg = 0
        AND total_earned_rp = 0
    );

CREATE POLICY pickup_requests_update_policy ON public.pickup_requests
    FOR UPDATE TO authenticated
    USING (
        public.current_user_role() IN ('admin', 'super_admin')
        OR (warga_id = auth.uid() AND status = 'pending')
        OR (
            public.current_user_role() = 'petugas'
            AND (
                petugas_id = auth.uid()
                OR (
                    status = 'pending'
                    AND public.pickup_warga_rw_unit_id(pickup_requests.warga_id) = public.current_user_rw_unit_id()
                )
            )
        )
    )
    WITH CHECK (
        public.current_user_role() IN ('admin', 'super_admin')
        OR (warga_id = auth.uid() AND status = 'cancelled')
        OR (public.current_user_role() = 'petugas' AND petugas_id = auth.uid())
    );

-- pickup_items (read-only for authorized viewers; writes go through complete_pickup RPC)
CREATE POLICY pickup_items_select_policy ON public.pickup_items
    FOR SELECT TO authenticated
    USING (
        EXISTS (
            SELECT 1 FROM public.pickup_requests pr
            WHERE pr.id = pickup_items.pickup_id
              AND (
                  pr.warga_id = auth.uid()
                  OR pr.petugas_id = auth.uid()
                  OR public.current_user_role() IN ('admin', 'super_admin')
              )
        )
    );

-- savings_ledger (read-only for owner and admin/super_admin; writes only via trigger & RPC)
CREATE POLICY savings_ledger_select_policy ON public.savings_ledger
    FOR SELECT TO authenticated
    USING (
        warga_id = auth.uid()
        OR public.current_user_role() IN ('admin', 'super_admin')
    );

-- warehouse_inventory_logs (read-only for admin/super_admin)
CREATE POLICY warehouse_logs_select_policy ON public.warehouse_inventory_logs
    FOR SELECT TO authenticated
    USING (public.current_user_role() IN ('admin', 'super_admin'));

-- withdrawal_requests (read-only for owner and admin/super_admin; writes via RPC)
CREATE POLICY withdrawal_requests_select_policy ON public.withdrawal_requests
    FOR SELECT TO authenticated
    USING (
        warga_id = auth.uid()
        OR public.current_user_role() IN ('admin', 'super_admin')
    );

-- factory_shipments (read-only for admin/super_admin; writes via RPC)
CREATE POLICY factory_shipments_select_policy ON public.factory_shipments
    FOR SELECT TO authenticated
    USING (public.current_user_role() IN ('admin', 'super_admin'));

-- audit_logs (append-only; SELECT strictly for super_admin)
CREATE POLICY audit_logs_select_super_admin_policy ON public.audit_logs
    FOR SELECT TO authenticated
    USING (public.current_user_role() = 'super_admin');

-- Audit trigger for rw_units changes
CREATE OR REPLACE FUNCTION public.audit_rw_units_change()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_actor_name text;
    v_role text;
BEGIN
    IF v_uid IS NOT NULL THEN
        SELECT full_name, role INTO v_actor_name, v_role FROM public.profiles WHERE id = v_uid;
        INSERT INTO public.audit_logs (
            actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
        )
        VALUES (
            v_uid,
            COALESCE(v_actor_name, 'Super Admin'),
            COALESCE(v_role, 'super_admin'),
            CASE WHEN TG_OP = 'INSERT' THEN 'ADD_RW_UNIT' ELSE 'UPDATE_RW_UNIT' END,
            'rw_units',
            NEW.id::text,
            format('%s Unit RW: %s (%s, %s)', CASE WHEN TG_OP = 'INSERT' THEN 'Menambahkan' ELSE 'Memperbarui' END, NEW.name, NEW.kelurahan, NEW.city),
            'SUCCESS'
        );
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_audit_rw_units_change ON public.rw_units;
CREATE TRIGGER trg_audit_rw_units_change
    AFTER INSERT OR UPDATE ON public.rw_units
    FOR EACH ROW
    EXECUTE FUNCTION public.audit_rw_units_change();

-- 5. RPC Functions (1h)

-- 5.1 complete_pickup(p_pickup_id, p_items)
CREATE OR REPLACE FUNCTION public.complete_pickup(
    p_pickup_id uuid,
    p_items jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_pickup public.pickup_requests%ROWTYPE;
    v_item jsonb;
    v_cat_id uuid;
    v_est_kg numeric(12,2);
    v_act_kg numeric(12,2);
    v_locked_price numeric(12,2);
    v_valid_count integer := 0;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Autentikasi diperlukan';
    END IF;

    IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
        RAISE EXCEPTION 'Item timbangan kosong: pilih minimal satu kategori sampah';
    END IF;

    SELECT * INTO v_pickup
    FROM public.pickup_requests
    WHERE id = p_pickup_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Permintaan penjemputan % tidak ditemukan', p_pickup_id;
    END IF;

    IF v_pickup.petugas_id IS DISTINCT FROM v_uid AND COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
        RAISE EXCEPTION 'Hanya petugas yang ditugaskan yang dapat menyelesaikan penjemputan ini';
    END IF;

    IF v_pickup.status NOT IN ('assigned', 'in_progress') THEN
        RAISE EXCEPTION 'Penjemputan berstatus "%" tidak dapat diselesaikan', v_pickup.status;
    END IF;

    DELETE FROM public.pickup_items WHERE pickup_id = p_pickup_id;

    FOR v_item IN SELECT * FROM jsonb_array_elements(p_items)
    LOOP
        v_cat_id := (v_item->>'waste_category_id')::uuid;
        v_est_kg := COALESCE((v_item->>'estimated_weight_kg')::numeric, 0);
        v_act_kg := COALESCE((v_item->>'actual_weight_kg')::numeric, 0);

        IF v_act_kg < 0 OR v_est_kg < 0 THEN
            RAISE EXCEPTION 'Berat sampah tidak boleh negatif';
        END IF;

        IF v_act_kg > 0 THEN
            SELECT price_per_kg INTO v_locked_price
            FROM public.waste_categories
            WHERE id = v_cat_id AND is_active = true;

            IF NOT FOUND THEN
                RAISE EXCEPTION 'Kategori sampah % tidak ditemukan atau tidak aktif', v_cat_id;
            END IF;

            INSERT INTO public.pickup_items (
                pickup_id,
                waste_category_id,
                estimated_weight_kg,
                actual_weight_kg,
                locked_price_per_kg
            )
            VALUES (
                p_pickup_id,
                v_cat_id,
                v_est_kg,
                v_act_kg,
                v_locked_price
            );
            v_valid_count := v_valid_count + 1;
        END IF;
    END LOOP;

    IF v_valid_count = 0 THEN
        RAISE EXCEPTION 'Item timbangan kosong: minimal satu kategori harus memiliki berat > 0 kg';
    END IF;

    -- Trigger trg_on_pickup_completed akan menghitung total, mengkredit saldo, menambah stok, dan mencatat ledger + audit_logs
    UPDATE public.pickup_requests
    SET status = 'completed'
    WHERE id = p_pickup_id
    RETURNING * INTO v_pickup;

    RETURN jsonb_build_object(
        'pickup_id', v_pickup.id,
        'status', v_pickup.status,
        'total_actual_weight_kg', v_pickup.total_actual_weight_kg,
        'total_earned_rp', v_pickup.total_earned_rp
    );
END;
$$;

-- 5.2 request_withdrawal(p_amount, p_destination)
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

-- 5.3 decide_withdrawal(p_withdrawal_id, p_approve, p_reason)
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

-- 5.4 ship_to_factory(p_category_id, p_weight_kg, p_destination, p_notes)
CREATE OR REPLACE FUNCTION public.ship_to_factory(
    p_category_id uuid,
    p_weight_kg numeric,
    p_destination text,
    p_notes text DEFAULT NULL
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_admin_name text;
    v_cat public.waste_categories%ROWTYPE;
    v_stock_after numeric(12,2);
    v_shipment_id uuid;
BEGIN
    IF v_uid IS NULL OR COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
        RAISE EXCEPTION 'Hanya admin atau super_admin yang dapat mengirim stok ke pabrik';
    END IF;

    IF p_weight_kg IS NULL OR p_weight_kg <= 0 THEN
        RAISE EXCEPTION 'Berat pengiriman harus lebih dari 0 kg';
    END IF;

    IF p_destination IS NULL OR length(trim(p_destination)) = 0 THEN
        RAISE EXCEPTION 'Tujuan pabrik wajib diisi';
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_cat
    FROM public.waste_categories
    WHERE id = p_category_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Kategori sampah % tidak ditemukan', p_category_id;
    END IF;

    IF v_cat.current_stock_kg < p_weight_kg THEN
        RAISE EXCEPTION 'Stok "%" tidak mencukupi (tersedia % kg, diminta % kg)',
            v_cat.name, v_cat.current_stock_kg, p_weight_kg;
    END IF;

    v_stock_after := v_cat.current_stock_kg - p_weight_kg;

    UPDATE public.waste_categories
    SET
        current_stock_kg = v_stock_after,
        updated_by = v_uid,
        updated_at = now()
    WHERE id = p_category_id;

    INSERT INTO public.factory_shipments (
        waste_category_id,
        weight_kg,
        unit_price_rp,
        destination,
        notes,
        shipped_by
    )
    VALUES (
        p_category_id,
        p_weight_kg,
        v_cat.factory_price_per_kg,
        trim(p_destination),
        NULLIF(trim(p_notes), ''),
        v_uid
    )
    RETURNING id INTO v_shipment_id;

    INSERT INTO public.warehouse_inventory_logs (
        waste_category_id,
        pickup_id,
        tx_type,
        weight_change_kg,
        stock_after_kg,
        notes,
        recorded_by
    )
    VALUES (
        p_category_id,
        NULL,
        'outbound_factory_sale',
        -p_weight_kg,
        v_stock_after,
        format('Kirim ke pabrik %s', trim(p_destination)),
        v_uid
    );

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_admin_name, 'Admin'),
        v_role,
        'SHIP_TO_FACTORY',
        'factory_shipments',
        v_shipment_id::text,
        format('Mengirim %s %s %s ke %s', p_weight_kg, v_cat.unit, v_cat.name, trim(p_destination)),
        'SUCCESS'
    );

    RETURN v_shipment_id;
END;
$$;

-- 5.5 assign_courier(p_pickup_id, p_courier_id)
CREATE OR REPLACE FUNCTION public.assign_courier(
    p_pickup_id uuid,
    p_courier_id uuid
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_actor_name text;
    v_pickup public.pickup_requests%ROWTYPE;
    v_warga_rw uuid;
    v_courier public.profiles%ROWTYPE;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Autentikasi diperlukan';
    END IF;

    SELECT full_name INTO v_actor_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_pickup
    FROM public.pickup_requests
    WHERE id = p_pickup_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Penjemputan % tidak ditemukan', p_pickup_id;
    END IF;

    IF v_pickup.status NOT IN ('pending', 'assigned') THEN
        RAISE EXCEPTION 'Tidak dapat menugaskan kurir pada penjemputan berstatus "%"', v_pickup.status;
    END IF;

    IF COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
        IF v_role = 'petugas' AND p_courier_id = v_uid AND v_pickup.status = 'pending' THEN
            SELECT rw_unit_id INTO v_warga_rw FROM public.profiles WHERE id = v_pickup.warga_id;
            IF v_warga_rw IS DISTINCT FROM public.current_user_rw_unit_id() THEN
                RAISE EXCEPTION 'Petugas hanya dapat mengambil tugas pending di unit RW-nya';
            END IF;
        ELSE
            RAISE EXCEPTION 'Hanya admin atau petugas RW terkait yang boleh menugaskan kurir';
        END IF;
    END IF;

    SELECT * INTO v_courier FROM public.profiles WHERE id = p_courier_id;
    IF NOT FOUND OR v_courier.role <> 'petugas' THEN
        RAISE EXCEPTION 'Pengguna target bukan petugas lapangan yang valid';
    END IF;

    UPDATE public.pickup_requests
    SET
        petugas_id = p_courier_id,
        status = 'assigned'
    WHERE id = p_pickup_id;

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_actor_name, 'Admin'),
        COALESCE(v_role, 'admin'),
        'ASSIGN_COURIER',
        'pickup_requests',
        p_pickup_id::text,
        format('Menugaskan kurir %s untuk penjemputan %s', v_courier.full_name, p_pickup_id),
        'SUCCESS'
    );
END;
$$;

-- 5.6 set_user_role(p_user_id, p_role)
CREATE OR REPLACE FUNCTION public.set_user_role(
    p_user_id uuid,
    p_role text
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
    v_other_super_admins integer;
BEGIN
    IF v_uid IS NULL OR COALESCE(v_caller_role, '') <> 'super_admin' THEN
        RAISE EXCEPTION 'Hanya super_admin yang berhak mengubah role pengguna';
    END IF;

    IF p_role NOT IN ('warga', 'petugas', 'admin', 'super_admin') THEN
        RAISE EXCEPTION 'Role "%" tidak valid', p_role;
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_target
    FROM public.profiles
    WHERE id = p_user_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Profil pengguna % tidak ditemukan', p_user_id;
    END IF;

    IF p_user_id = v_uid AND p_role <> 'super_admin' THEN
        SELECT COUNT(*) INTO v_other_super_admins
        FROM public.profiles
        WHERE role = 'super_admin' AND id <> v_uid;

        IF v_other_super_admins = 0 THEN
            RAISE EXCEPTION 'Tidak dapat menurunkan role super_admin terakhir';
        END IF;
    END IF;

    UPDATE public.profiles
    SET
        role = p_role,
        updated_at = now()
    WHERE id = p_user_id;

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_admin_name, 'Super Admin'),
        'super_admin',
        'UPDATE_ROLE',
        'profiles',
        p_user_id::text,
        format('Mengubah role %s dari %s menjadi %s', v_target.full_name, v_target.role, p_role),
        'SUCCESS'
    );
END;
$$;

-- 5.7 update_waste_price(p_category_id, p_price, p_factory_price)
CREATE OR REPLACE FUNCTION public.update_waste_price(
    p_category_id uuid,
    p_price numeric,
    p_factory_price numeric
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_admin_name text;
    v_cat public.waste_categories%ROWTYPE;
BEGIN
    IF v_uid IS NULL OR COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
        RAISE EXCEPTION 'Hanya admin atau super_admin yang dapat mengubah harga sampah';
    END IF;

    IF p_price IS NULL OR p_price < 0 OR p_factory_price IS NULL OR p_factory_price < 0 THEN
        RAISE EXCEPTION 'Harga warga dan harga pabrik tidak boleh negatif';
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_cat
    FROM public.waste_categories
    WHERE id = p_category_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Kategori sampah % tidak ditemukan', p_category_id;
    END IF;

    UPDATE public.waste_categories
    SET
        price_per_kg = p_price,
        factory_price_per_kg = p_factory_price,
        updated_by = v_uid,
        updated_at = now()
    WHERE id = p_category_id;

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_admin_name, 'Admin'),
        v_role,
        'UPDATE_PRICE',
        'waste_categories',
        p_category_id::text,
        format('Memperbarui harga %s: warga Rp %s, pabrik Rp %s', v_cat.name, p_price, p_factory_price),
        'SUCCESS'
    );
END;
$$;

-- 5.8 adjust_waste_stock(p_category_id, p_new_stock_kg, p_max_capacity_kg, p_notes)
CREATE OR REPLACE FUNCTION public.adjust_waste_stock(
    p_category_id uuid,
    p_new_stock_kg numeric,
    p_max_capacity_kg numeric,
    p_notes text DEFAULT NULL
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_role text := public.current_user_role();
    v_admin_name text;
    v_cat public.waste_categories%ROWTYPE;
    v_diff numeric(12,2);
BEGIN
    IF v_uid IS NULL OR COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
        RAISE EXCEPTION 'Hanya admin atau super_admin yang dapat menyesuaikan stok gudang';
    END IF;

    IF p_max_capacity_kg IS NULL OR p_max_capacity_kg <= 0 THEN
        RAISE EXCEPTION 'Kapasitas maksimum harus lebih dari 0';
    END IF;

    IF p_new_stock_kg IS NULL OR p_new_stock_kg < 0 OR p_new_stock_kg > p_max_capacity_kg THEN
        RAISE EXCEPTION 'Stok baru harus antara 0 dan kapasitas maksimum (%)', p_max_capacity_kg;
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_uid;

    SELECT * INTO v_cat
    FROM public.waste_categories
    WHERE id = p_category_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Kategori sampah % tidak ditemukan', p_category_id;
    END IF;

    v_diff := p_new_stock_kg - v_cat.current_stock_kg;

    UPDATE public.waste_categories
    SET
        current_stock_kg = p_new_stock_kg,
        max_capacity_kg = p_max_capacity_kg,
        updated_by = v_uid,
        updated_at = now()
    WHERE id = p_category_id;

    INSERT INTO public.warehouse_inventory_logs (
        waste_category_id,
        pickup_id,
        tx_type,
        weight_change_kg,
        stock_after_kg,
        notes,
        recorded_by
    )
    VALUES (
        p_category_id,
        NULL,
        'adjustment',
        v_diff,
        p_new_stock_kg,
        COALESCE(NULLIF(trim(p_notes), ''), 'Penyesuaian stok/kapasitas gudang'),
        v_uid
    );

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid,
        COALESCE(v_admin_name, 'Admin'),
        v_role,
        'ADJUST_STOCK',
        'waste_categories',
        p_category_id::text,
        format('Menyesuaikan stok %s menjadi %s / %s %s', v_cat.name, p_new_stock_kg, p_max_capacity_kg, v_cat.unit),
        'INFO'
    );
END;
$$;

-- Restrict RPC execute permissions to authenticated users only (never anon)
REVOKE ALL ON FUNCTION public.current_user_role() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.current_user_rw_unit_id() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.pickup_warga_rw_unit_id(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.can_petugas_view_profile(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.can_warga_view_profile(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.complete_pickup(uuid, jsonb) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.request_withdrawal(numeric, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.decide_withdrawal(uuid, boolean, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.ship_to_factory(uuid, numeric, text, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.assign_courier(uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.set_user_role(uuid, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.update_waste_price(uuid, numeric, numeric) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.adjust_waste_stock(uuid, numeric, numeric, text) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.current_user_role() TO authenticated;
GRANT EXECUTE ON FUNCTION public.current_user_rw_unit_id() TO authenticated;
GRANT EXECUTE ON FUNCTION public.pickup_warga_rw_unit_id(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.can_petugas_view_profile(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.can_warga_view_profile(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.complete_pickup(uuid, jsonb) TO authenticated;
GRANT EXECUTE ON FUNCTION public.request_withdrawal(numeric, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.decide_withdrawal(uuid, boolean, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.ship_to_factory(uuid, numeric, text, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.assign_courier(uuid, uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.set_user_role(uuid, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.update_waste_price(uuid, numeric, numeric) TO authenticated;
GRANT EXECUTE ON FUNCTION public.adjust_waste_stock(uuid, numeric, numeric, text) TO authenticated;
