-- 002_schema_hardening.sql
-- Fase 1 (a-f): ALTER existing tables, add new tables, constraints, indexes, and hardened triggers.
-- Idempotent: safe to re-run.

-- 1d. New table: rw_units (created first so profiles.rw_unit_id FK can reference it)
CREATE TABLE IF NOT EXISTS public.rw_units (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL UNIQUE,
    name text NOT NULL,
    kelurahan text NOT NULL,
    kecamatan text NOT NULL,
    city text NOT NULL DEFAULT 'Kota Bandung',
    assigned_courier_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
    assigned_courier_name text,
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- 1a + 1d. Alter profiles: FK to auth.users(id), rw_unit_id FK, total_waste_kg
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'public.profiles'::regclass
          AND conname = 'profiles_id_fkey'
    ) THEN
        ALTER TABLE public.profiles
            ADD CONSTRAINT profiles_id_fkey
            FOREIGN KEY (id) REFERENCES auth.users(id) ON DELETE CASCADE;
    END IF;
END $$;

ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS rw_unit_id uuid REFERENCES public.rw_units(id) ON DELETE SET NULL;

ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS total_waste_kg numeric(12,2) NOT NULL DEFAULT 0;

-- Migrate legacy profiles.rw_unit text column if present
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'profiles' AND column_name = 'rw_unit'
    ) THEN
        UPDATE public.profiles p
        SET rw_unit_id = rw.id
        FROM public.rw_units rw
        WHERE p.rw_unit_id IS NULL
          AND p.rw_unit IS NOT NULL
          AND (lower(rw.code) = lower(p.rw_unit) OR lower(rw.name) = lower(p.rw_unit));

        ALTER TABLE public.profiles DROP COLUMN rw_unit;
    END IF;
END $$;

-- 1e. Alter pickup_requests: replace scheduled_date (text) with scheduled_at timestamptz + time_slot
ALTER TABLE public.pickup_requests
    ADD COLUMN IF NOT EXISTS scheduled_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.pickup_requests
    ADD COLUMN IF NOT EXISTS time_slot text NOT NULL DEFAULT '08:00 - 10:00 WIB';

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'pickup_requests' AND column_name = 'scheduled_time_slot'
    ) THEN
        UPDATE public.pickup_requests
        SET time_slot = COALESCE(NULLIF(trim(scheduled_time_slot), ''), time_slot)
        WHERE scheduled_time_slot IS NOT NULL;

        ALTER TABLE public.pickup_requests DROP COLUMN scheduled_time_slot;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'pickup_requests' AND column_name = 'scheduled_date'
    ) THEN
        UPDATE public.pickup_requests
        SET time_slot = COALESCE(NULLIF(trim(scheduled_date), ''), time_slot)
        WHERE scheduled_date IS NOT NULL;

        ALTER TABLE public.pickup_requests DROP COLUMN scheduled_date;
    END IF;
END $$;

-- Ensure waste_categories has updated_by -> profiles(id)
ALTER TABLE public.waste_categories
    ADD COLUMN IF NOT EXISTS updated_by uuid REFERENCES public.profiles(id);

-- 1d. New tables: withdrawal_requests, factory_shipments, audit_logs
CREATE TABLE IF NOT EXISTS public.withdrawal_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    warga_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    amount_rp numeric(14,2) NOT NULL CHECK (amount_rp > 0),
    destination text NOT NULL,
    status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','approved','rejected')),
    ledger_id uuid REFERENCES public.savings_ledger(id),
    decided_by uuid REFERENCES public.profiles(id),
    decided_at timestamptz,
    rejection_reason text,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.factory_shipments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    waste_category_id uuid NOT NULL REFERENCES public.waste_categories(id) ON DELETE RESTRICT,
    weight_kg numeric(12,2) NOT NULL CHECK (weight_kg > 0),
    unit_price_rp numeric(12,2) NOT NULL CHECK (unit_price_rp >= 0),
    total_revenue_rp numeric(14,2) GENERATED ALWAYS AS (weight_kg * unit_price_rp) STORED,
    destination text NOT NULL,
    notes text,
    shipped_by uuid NOT NULL REFERENCES public.profiles(id),
    shipped_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.audit_logs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
    actor_name text NOT NULL,
    actor_role text NOT NULL,
    action text NOT NULL,
    entity_type text,
    entity_id text,
    details text NOT NULL,
    status text NOT NULL DEFAULT 'SUCCESS' CHECK (status IN ('SUCCESS','WARNING','INFO','ERROR')),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- 1b. CHECK constraints (idempotent, NOT VALID + VALIDATE)
DO $$
DECLARE
    v_tbl text;
    v_con text;
    v_expr text;
    v_checks text[][] := ARRAY[
        ARRAY['public.profiles', 'chk_profiles_role', 'role IN (''warga'',''petugas'',''admin'',''super_admin'')'],
        ARRAY['public.profiles', 'chk_profiles_balance', 'current_balance >= 0'],
        ARRAY['public.profiles', 'chk_profiles_total_waste', 'total_waste_kg >= 0'],
        ARRAY['public.pickup_requests', 'chk_pickup_requests_status', 'status IN (''pending'',''assigned'',''in_progress'',''completed'',''cancelled'')'],
        ARRAY['public.pickup_requests', 'chk_pickup_requests_est_weight', 'total_estimated_weight_kg >= 0'],
        ARRAY['public.pickup_requests', 'chk_pickup_requests_act_weight', 'total_actual_weight_kg >= 0'],
        ARRAY['public.pickup_requests', 'chk_pickup_requests_earned', 'total_earned_rp >= 0'],
        ARRAY['public.savings_ledger', 'chk_savings_ledger_tx_type', 'tx_type IN (''credit'',''debit'')'],
        ARRAY['public.savings_ledger', 'chk_savings_ledger_amount', 'amount_rp > 0'],
        ARRAY['public.savings_ledger', 'chk_savings_ledger_bal_before', 'balance_before_rp >= 0'],
        ARRAY['public.savings_ledger', 'chk_savings_ledger_bal_after', 'balance_after_rp >= 0'],
        ARRAY['public.warehouse_inventory_logs', 'chk_warehouse_logs_tx_type', 'tx_type IN (''inbound_pickup'',''outbound_factory_sale'',''adjustment'')'],
        ARRAY['public.waste_categories', 'chk_waste_cat_price', 'price_per_kg >= 0'],
        ARRAY['public.waste_categories', 'chk_waste_cat_factory_price', 'factory_price_per_kg >= 0'],
        ARRAY['public.waste_categories', 'chk_waste_cat_max_cap', 'max_capacity_kg > 0'],
        ARRAY['public.waste_categories', 'chk_waste_cat_stock_range', 'current_stock_kg >= 0 AND current_stock_kg <= max_capacity_kg'],
        ARRAY['public.pickup_items', 'chk_pickup_items_est_weight', 'estimated_weight_kg >= 0'],
        ARRAY['public.pickup_items', 'chk_pickup_items_act_weight', 'actual_weight_kg >= 0'],
        ARRAY['public.pickup_items', 'chk_pickup_items_locked_price', 'locked_price_per_kg >= 0']
    ];
    i integer;
BEGIN
    FOR i IN 1..array_length(v_checks, 1) LOOP
        v_tbl := v_checks[i][1];
        v_con := v_checks[i][2];
        v_expr := v_checks[i][3];
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint
            WHERE conrelid = v_tbl::regclass
              AND conname = v_con
        ) THEN
            EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I CHECK (%s) NOT VALID', v_tbl, v_con, v_expr);
            EXECUTE format('ALTER TABLE %s VALIDATE CONSTRAINT %I', v_tbl, v_con);
        END IF;
    END LOOP;
END $$;

-- 1c. Unique partial index preventing double credit for the same pickup
CREATE UNIQUE INDEX IF NOT EXISTS uq_savings_ledger_pickup_credit
    ON public.savings_ledger (pickup_id)
    WHERE tx_type = 'credit' AND pickup_id IS NOT NULL;

-- Performance indexes for RLS & common queries
CREATE INDEX IF NOT EXISTS idx_profiles_rw_unit_id ON public.profiles (rw_unit_id);
CREATE INDEX IF NOT EXISTS idx_pickup_requests_warga_id ON public.pickup_requests (warga_id);
CREATE INDEX IF NOT EXISTS idx_pickup_requests_petugas_id ON public.pickup_requests (petugas_id);
CREATE INDEX IF NOT EXISTS idx_pickup_requests_status ON public.pickup_requests (status);
CREATE INDEX IF NOT EXISTS idx_pickup_items_pickup_id ON public.pickup_items (pickup_id);
CREATE INDEX IF NOT EXISTS idx_savings_ledger_warga_id ON public.savings_ledger (warga_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_withdrawal_requests_warga_id ON public.withdrawal_requests (warga_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_created_at ON public.audit_logs (created_at DESC);

-- Helper: current_user_role() and current_user_rw_unit_id()
CREATE OR REPLACE FUNCTION public.current_user_role()
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT role FROM public.profiles WHERE id = auth.uid();
$$;

CREATE OR REPLACE FUNCTION public.current_user_rw_unit_id()
RETURNS uuid
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT rw_unit_id FROM public.profiles WHERE id = auth.uid();
$$;

-- 1a. Trigger handle_new_user on auth.users INSERT
CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_full_name text;
    v_phone text;
    v_address text;
    v_rw_raw text;
    v_rw_unit_id uuid;
BEGIN
    v_full_name := COALESCE(
        NULLIF(trim(NEW.raw_user_meta_data->>'full_name'), ''),
        NULLIF(split_part(COALESCE(NEW.email, ''), '@', 1), ''),
        'Nasabah Baru'
    );
    v_phone := NULLIF(trim(NEW.raw_user_meta_data->>'phone_number'), '');
    v_address := COALESCE(
        NULLIF(trim(NEW.raw_user_meta_data->>'address'), ''),
        'Bandung Raya'
    );
    v_rw_raw := COALESCE(
        NULLIF(trim(NEW.raw_user_meta_data->>'rw_unit_id'), ''),
        NULLIF(trim(NEW.raw_user_meta_data->>'rw_unit'), '')
    );

    IF v_rw_raw IS NOT NULL THEN
        IF v_rw_raw ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN
            SELECT id INTO v_rw_unit_id FROM public.rw_units WHERE id = v_rw_raw::uuid;
        END IF;
        IF v_rw_unit_id IS NULL THEN
            SELECT id INTO v_rw_unit_id
            FROM public.rw_units
            WHERE lower(code) = lower(v_rw_raw) OR lower(name) = lower(v_rw_raw)
            LIMIT 1;
        END IF;
    END IF;

    INSERT INTO public.profiles (
        id,
        full_name,
        phone_number,
        role,
        rw_unit_id,
        address,
        current_balance,
        total_waste_kg
    )
    VALUES (
        NEW.id,
        v_full_name,
        v_phone,
        'warga',
        v_rw_unit_id,
        v_address,
        0,
        0
    )
    ON CONFLICT (id) DO NOTHING;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
    AFTER INSERT ON auth.users
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_new_user();

-- Protect sensitive profile columns against direct client tampering
CREATE OR REPLACE FUNCTION public.protect_profile_sensitive_fields()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    IF current_user IN ('anon', 'authenticated') THEN
        IF NEW.role IS DISTINCT FROM OLD.role
           OR NEW.current_balance IS DISTINCT FROM OLD.current_balance
           OR NEW.total_waste_kg IS DISTINCT FROM OLD.total_waste_kg THEN
            RAISE EXCEPTION 'Tidak diizinkan mengubah role, saldo, atau total berat secara langsung';
        END IF;
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_protect_profile_sensitive_fields ON public.profiles;
CREATE TRIGGER trg_protect_profile_sensitive_fields
    BEFORE UPDATE ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION public.protect_profile_sensitive_fields();

-- Enforce append-only on audit_logs
CREATE OR REPLACE FUNCTION public.prevent_audit_log_mutation()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    RAISE EXCEPTION 'Tabel audit_logs bersifat append-only dan tidak dapat diubah atau dihapus';
END;
$$;

DROP TRIGGER IF EXISTS trg_prevent_audit_log_mutation ON public.audit_logs;
CREATE TRIGGER trg_prevent_audit_log_mutation
    BEFORE UPDATE OR DELETE ON public.audit_logs
    FOR EACH ROW
    EXECUTE FUNCTION public.prevent_audit_log_mutation();

-- 1f. Strengthen handle_completed_pickup() (preserve and harden)
CREATE OR REPLACE FUNCTION public.handle_completed_pickup()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid;
    v_role text;
    v_actor_name text;
    v_total_weight numeric(12,2);
    v_total_earned numeric(14,2);
    v_item_count integer;
    v_balance_before numeric(14,2);
    v_balance_after numeric(14,2);
    v_waste_before numeric(12,2);
    v_item record;
    v_new_stock numeric(12,2);
    v_max_cap numeric(12,2);
BEGIN
    IF NEW.status = 'completed' AND OLD.status IS DISTINCT FROM 'completed' THEN
        -- 1. Validasi transisi status
        IF OLD.status NOT IN ('assigned', 'in_progress') THEN
            RAISE EXCEPTION 'Transisi status tidak valid: penjemputan berstatus "%" tidak dapat langsung diselesaikan', OLD.status;
        END IF;

        -- 2. Validasi pemanggil (petugas yang ditugaskan atau admin/super_admin)
        v_uid := auth.uid();
        v_role := public.current_user_role();
        IF v_uid IS NULL THEN
            RAISE EXCEPTION 'Autentikasi diperlukan untuk menyelesaikan penjemputan';
        END IF;
        IF v_uid <> COALESCE(NEW.petugas_id, OLD.petugas_id)
           AND COALESCE(v_role, '') NOT IN ('admin', 'super_admin') THEN
            RAISE EXCEPTION 'Hanya petugas yang ditugaskan atau admin yang boleh menyelesaikan penjemputan';
        END IF;

        SELECT full_name INTO v_actor_name FROM public.profiles WHERE id = v_uid;

        -- 3. Hitung ulang total berat & rupiah dari pickup_items (timpa nilai dari client)
        SELECT
            COUNT(*),
            COALESCE(SUM(actual_weight_kg), 0),
            COALESCE(SUM(subtotal_rp), 0)
        INTO v_item_count, v_total_weight, v_total_earned
        FROM public.pickup_items
        WHERE pickup_id = NEW.id;

        IF v_item_count = 0 OR v_total_weight <= 0 OR v_total_earned <= 0 THEN
            RAISE EXCEPTION 'Item timbangan kosong: minimal satu kategori sampah harus ditimbang (> 0 kg)';
        END IF;

        NEW.total_actual_weight_kg := v_total_weight;
        NEW.total_earned_rp := v_total_earned;
        NEW.completed_at := COALESCE(NEW.completed_at, now());

        -- 4. Kunci baris profil warga dan kreditkan saldo + total_waste_kg
        SELECT current_balance, total_waste_kg
        INTO v_balance_before, v_waste_before
        FROM public.profiles
        WHERE id = NEW.warga_id
        FOR UPDATE;

        IF NOT FOUND THEN
            RAISE EXCEPTION 'Profil warga % tidak ditemukan', NEW.warga_id;
        END IF;

        v_balance_after := v_balance_before + v_total_earned;

        UPDATE public.profiles
        SET
            current_balance = v_balance_after,
            total_waste_kg = v_waste_before + v_total_weight,
            updated_at = now()
        WHERE id = NEW.warga_id;

        -- 5. Catat mutasi kredit di savings_ledger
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
            NEW.warga_id,
            NEW.id,
            'credit',
            v_total_earned,
            v_balance_before,
            v_balance_after,
            format('Setor Sampah (%s kg)', v_total_weight),
            v_uid
        );

        -- 6. Tambah stok gudang per item & catat warehouse_inventory_logs
        FOR v_item IN
            SELECT
                pi.waste_category_id,
                SUM(pi.actual_weight_kg) AS total_kg,
                wc.name AS category_name,
                wc.current_stock_kg,
                wc.max_capacity_kg
            FROM public.pickup_items pi
            JOIN public.waste_categories wc ON wc.id = pi.waste_category_id
            WHERE pi.pickup_id = NEW.id
              AND pi.actual_weight_kg > 0
            GROUP BY pi.waste_category_id, wc.name, wc.current_stock_kg, wc.max_capacity_kg
            ORDER BY pi.waste_category_id
        LOOP
            SELECT current_stock_kg, max_capacity_kg
            INTO v_new_stock, v_max_cap
            FROM public.waste_categories
            WHERE id = v_item.waste_category_id
            FOR UPDATE;

            v_new_stock := v_new_stock + v_item.total_kg;
            IF v_new_stock > v_max_cap THEN
                RAISE EXCEPTION 'Kapasitas gudang untuk kategori "%" terlampaui (stok baru % kg > maks % kg)',
                    v_item.category_name, v_new_stock, v_max_cap;
            END IF;

            UPDATE public.waste_categories
            SET
                current_stock_kg = v_new_stock,
                updated_by = v_uid,
                updated_at = now()
            WHERE id = v_item.waste_category_id;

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
                v_item.waste_category_id,
                NEW.id,
                'inbound_pickup',
                v_item.total_kg,
                v_new_stock,
                format('Inbound penjemputan %s', NEW.id),
                v_uid
            );
        END LOOP;

        -- 7. Catat audit log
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
            COALESCE(v_actor_name, 'Petugas'),
            COALESCE(v_role, 'petugas'),
            'COMPLETE_PICKUP',
            'pickup_requests',
            NEW.id::text,
            format('Selesai penjemputan %s: %s kg, kredit Rp %s', NEW.id, v_total_weight, v_total_earned),
            'SUCCESS'
        );
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_on_pickup_completed ON public.pickup_requests;
CREATE TRIGGER trg_on_pickup_completed
    BEFORE UPDATE ON public.pickup_requests
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_completed_pickup();
