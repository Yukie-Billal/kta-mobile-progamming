-- Bank Sampah Bersinar: one-shot setup for a NEW Supabase project/database.
-- FILE INI DIHASILKAN OLEH supabase/build_setup.sh. Jangan diedit langsung.
-- Jalankan seluruh isi file sekali di Supabase SQL Editor pada proyek baru.
-- Isi: schema, GRANT, RLS/RPC (migrasi 001-005), master data, dan akun UJI empat role.
-- Akun uji memakai kata sandi demo yang tertulis di file ini. Jangan dipakai di production.
-- Semua statement berjalan dalam satu transaksi: jika ada error, tidak ada yang tersimpan.
-- Setelah ini, deploy Edge Function manage-accounts (lihat docs/bootstrap.md).

BEGIN;

-- ============================================================================
-- BERKAS: migrations/001_base_schema.sql
-- ============================================================================
-- 001_base_schema.sql
-- Idempotent base schema for Bank Sampah Bersinar (6 initial public tables + trigger)

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS public.profiles (
    id uuid PRIMARY KEY,
    full_name text NOT NULL,
    phone_number text UNIQUE,
    role text NOT NULL DEFAULT 'warga',
    rw_unit text,
    address text,
    current_balance numeric(14,2) NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.waste_categories (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL UNIQUE,
    name text NOT NULL,
    category_group text NOT NULL,
    price_per_kg numeric(12,2) NOT NULL CHECK (price_per_kg >= 0),
    factory_price_per_kg numeric(12,2) NOT NULL DEFAULT 0,
    unit text NOT NULL DEFAULT 'kg',
    current_stock_kg numeric(12,2) NOT NULL DEFAULT 0,
    max_capacity_kg numeric(12,2) NOT NULL DEFAULT 1000,
    is_active boolean NOT NULL DEFAULT true,
    updated_by uuid REFERENCES public.profiles(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.pickup_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    warga_id uuid NOT NULL REFERENCES public.profiles(id),
    petugas_id uuid REFERENCES public.profiles(id),
    scheduled_date text,
    scheduled_time_slot text DEFAULT '08:00 - 10:00 WIB',
    pickup_address text NOT NULL,
    notes text,
    status text NOT NULL DEFAULT 'pending',
    total_estimated_weight_kg numeric(12,2) NOT NULL DEFAULT 0,
    total_actual_weight_kg numeric(12,2) NOT NULL DEFAULT 0,
    total_earned_rp numeric(14,2) NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    completed_at timestamptz
);

CREATE TABLE IF NOT EXISTS public.pickup_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    pickup_id uuid NOT NULL REFERENCES public.pickup_requests(id) ON DELETE CASCADE,
    waste_category_id uuid NOT NULL REFERENCES public.waste_categories(id),
    estimated_weight_kg numeric(12,2) NOT NULL DEFAULT 0,
    actual_weight_kg numeric(12,2) NOT NULL DEFAULT 0,
    locked_price_per_kg numeric(12,2) NOT NULL,
    subtotal_rp numeric(14,2) GENERATED ALWAYS AS (actual_weight_kg * locked_price_per_kg) STORED
);

CREATE TABLE IF NOT EXISTS public.savings_ledger (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    warga_id uuid NOT NULL REFERENCES public.profiles(id),
    pickup_id uuid REFERENCES public.pickup_requests(id),
    tx_type text NOT NULL,
    amount_rp numeric(14,2) NOT NULL CHECK (amount_rp > 0),
    balance_before_rp numeric(14,2) NOT NULL,
    balance_after_rp numeric(14,2) NOT NULL,
    description text NOT NULL,
    created_by uuid REFERENCES public.profiles(id),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.warehouse_inventory_logs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    waste_category_id uuid NOT NULL REFERENCES public.waste_categories(id),
    pickup_id uuid REFERENCES public.pickup_requests(id),
    tx_type text NOT NULL,
    weight_change_kg numeric(12,2) NOT NULL,
    stock_after_kg numeric(12,2) NOT NULL,
    notes text,
    recorded_by uuid REFERENCES public.profiles(id),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- ============================================================================
-- BERKAS: migrations/002_schema_hardening.sql
-- ============================================================================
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

-- ============================================================================
-- BERKAS: migrations/003_rls_and_rpcs.sql
-- ============================================================================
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

-- ============================================================================
-- BERKAS: migrations/004_security_hardening.sql
-- ============================================================================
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

-- ============================================================================
-- BERKAS: migrations/005_profile_account_management.sql
-- ============================================================================
-- 005_profile_account_management.sql
-- Memperbaiki "permission denied for table profiles" saat menyimpan profil, dan menyiapkan
-- pengelolaan akun (tambah akun, ubah email, reset kata sandi) lewat Edge Function manage-accounts.
--
-- Penyebab: aplikasi mengirim PATCH langsung ke public.profiles termasuk kolom rw_unit_id,
-- padahal 004 hanya memberi GRANT UPDATE (full_name, phone_number, address). Admin juga tidak
-- punya policy UPDATE untuk baris orang lain. Solusinya BUKAN melonggarkan GRANT/RLS, melainkan
-- satu RPC yang memeriksa hak pemanggil di server.
-- Idempotent: safe to re-run.

-- ============================================================================
-- 1. Semua perubahan profil lewat RPC; tidak ada lagi UPDATE langsung dari client
-- ============================================================================
REVOKE INSERT, UPDATE, DELETE ON public.profiles FROM anon, authenticated;
REVOKE UPDATE (full_name, phone_number, address, rw_unit_id) ON public.profiles FROM authenticated;
DROP POLICY IF EXISTS profiles_update_self_policy ON public.profiles;

-- Aturan tunggal "siapa boleh mengelola profil siapa" (dipakai RPC dan Edge Function):
--   pemilik akun  -> dirinya sendiri
--   super_admin   -> semua akun
--   admin         -> hanya warga & petugas (mencegah admin mengambil alih akun admin/super_admin)
CREATE OR REPLACE FUNCTION public.can_manage_profile(p_user_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT COALESCE((
        SELECT auth.uid() = t.id
            OR public.current_user_role() = 'super_admin'
            OR (public.current_user_role() = 'admin' AND t.role IN ('warga', 'petugas'))
        FROM public.profiles t
        WHERE t.id = p_user_id
          AND auth.uid() IS NOT NULL
    ), false);
$$;

CREATE OR REPLACE FUNCTION public.update_profile(
    p_user_id uuid,
    p_full_name text,
    p_phone_number text,
    p_address text,
    p_rw_unit_id uuid DEFAULT NULL
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_actor public.profiles%ROWTYPE;
    v_target public.profiles%ROWTYPE;
    v_name text := trim(COALESCE(p_full_name, ''));
    v_phone text := regexp_replace(COALESCE(p_phone_number, ''), '[\s()-]', '', 'g');
    v_address text := trim(COALESCE(p_address, ''));
    v_old_unit text;
    v_new_unit text;
    v_changes text[] := '{}';
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Autentikasi diperlukan' USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_target FROM public.profiles WHERE id = p_user_id FOR UPDATE;

    -- Pesan sama untuk "tidak ada" dan "tidak berhak" agar ID akun tidak bisa ditebak-tebak.
    IF NOT FOUND OR NOT public.can_manage_profile(p_user_id) THEN
        RAISE EXCEPTION 'Anda tidak berhak mengubah profil ini' USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_actor FROM public.profiles WHERE id = v_uid;

    IF length(v_name) NOT BETWEEN 1 AND 100 THEN
        RAISE EXCEPTION 'Nama wajib diisi (maksimal 100 karakter)';
    END IF;

    v_phone := CASE
        WHEN v_phone LIKE '08%' THEN '+62' || substr(v_phone, 2)
        WHEN v_phone LIKE '62%' THEN '+' || v_phone
        ELSE v_phone
    END;
    IF v_phone !~ '^\+628[0-9]{7,12}$' THEN
        RAISE EXCEPTION 'Nomor HP tidak valid. Gunakan awalan 08 atau +62';
    END IF;

    IF length(v_address) NOT BETWEEN 1 AND 300 THEN
        RAISE EXCEPTION 'Alamat wajib diisi (maksimal 300 karakter)';
    END IF;

    IF p_rw_unit_id IS DISTINCT FROM v_target.rw_unit_id THEN
        IF p_rw_unit_id IS NULL AND v_target.role IN ('warga', 'petugas') THEN
            RAISE EXCEPTION 'Unit RW wajib dipilih';
        END IF;

        IF p_rw_unit_id IS NOT NULL THEN
            SELECT name INTO v_new_unit FROM public.rw_units WHERE id = p_rw_unit_id AND is_active;
            IF NOT FOUND THEN
                RAISE EXCEPTION 'Unit RW tidak ditemukan atau tidak aktif';
            END IF;
        END IF;

        IF EXISTS (
            SELECT 1 FROM public.pickup_requests
            WHERE (warga_id = p_user_id AND status IN ('pending', 'assigned', 'in_progress'))
               OR (petugas_id = p_user_id AND status IN ('assigned', 'in_progress'))
        ) THEN
            RAISE EXCEPTION 'Unit RW tidak dapat diganti saat masih ada penjemputan yang belum selesai';
        END IF;

        SELECT name INTO v_old_unit FROM public.rw_units WHERE id = v_target.rw_unit_id;
        v_changes := v_changes || format('unit: %s -> %s', COALESCE(v_old_unit, '-'), COALESCE(v_new_unit, '-'));
    END IF;

    IF v_name IS DISTINCT FROM v_target.full_name THEN
        v_changes := v_changes || format('nama: %s -> %s', v_target.full_name, v_name);
    END IF;
    IF v_phone IS DISTINCT FROM v_target.phone_number THEN
        v_changes := v_changes || format('no HP: %s -> %s', COALESCE(v_target.phone_number, '-'), v_phone);
    END IF;
    IF v_address IS DISTINCT FROM v_target.address THEN
        v_changes := v_changes || format('alamat: %s -> %s', COALESCE(v_target.address, '-'), v_address);
    END IF;

    IF cardinality(v_changes) = 0 THEN
        RETURN;
    END IF;

    BEGIN
        UPDATE public.profiles
        SET full_name = v_name,
            phone_number = v_phone,
            address = v_address,
            rw_unit_id = p_rw_unit_id,
            updated_at = now()
        WHERE id = p_user_id;
    EXCEPTION WHEN unique_violation THEN
        RAISE EXCEPTION 'Nomor HP sudah dipakai akun lain';
    END;

    INSERT INTO public.audit_logs (
        actor_id, actor_name, actor_role, action, entity_type, entity_id, details, status
    )
    VALUES (
        v_uid, v_actor.full_name, v_actor.role, 'UPDATE_PROFILE', 'profiles', p_user_id::text,
        format('Mengubah profil %s (%s)', v_target.full_name, array_to_string(v_changes, '; ')),
        'SUCCESS'
    );
END;
$$;

-- ============================================================================
-- 2. Email tersimpan di auth.users. Admin membacanya lewat RPC, bukan kolom profiles,
--    supaya warga/petugas yang boleh melihat sebagian profil tidak ikut melihat email.
-- ============================================================================
CREATE OR REPLACE FUNCTION public.list_account_emails()
RETURNS TABLE (id uuid, email text)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT u.id, u.email::text
    FROM auth.users u
    JOIN public.profiles p ON p.id = u.id
    WHERE public.current_user_role() IN ('admin', 'super_admin');
$$;

REVOKE ALL ON FUNCTION public.can_manage_profile(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.update_profile(uuid, text, text, text, uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.list_account_emails() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_manage_profile(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.update_profile(uuid, text, text, text, uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.list_account_emails() TO authenticated;

-- ============================================================================
-- 3. Hak minimum Edge Function (service_role). Ditulis eksplisit karena proyek Supabase
--    baru tidak selalu memberi GRANT otomatis pada tabel public.
-- ============================================================================
GRANT USAGE ON SCHEMA public TO service_role;
GRANT SELECT ON public.profiles TO service_role;
GRANT SELECT, INSERT ON public.audit_logs TO service_role;

NOTIFY pgrst, 'reload schema';

-- ============================================================================
-- BERKAS: seed.sql
-- ============================================================================
-- supabase/seed.sql
-- Master data awal (RW Units & Kategori Sampah) untuk dijalankan secara MANUAL oleh admin.
-- JANGAN memasukkan profil yatim tanpa akun auth.users.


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


-- Untuk data demo pengguna:
-- 1. Daftarkan user melalui layar Registrasi di aplikasi (atau Supabase Auth Admin).
-- 2. Promosikan super_admin pertama:
--    UPDATE public.profiles SET role = 'super_admin' WHERE id = '<uuid-super-admin>';
-- 3. Atur role petugas/admin melalui portal Super Admin di aplikasi atau RPC set_user_role().

-- ============================================================================
-- BERKAS: seed_test_accounts.sql
-- ============================================================================
-- supabase/seed_test_accounts.sql
-- TEST/DEVELOPMENT ONLY. Creates confirmed Supabase Auth users with known passwords.
-- Do not run against production. These accounts and passwords are intentionally public.
-- Run only after migrations 001-005 and seed.sql.


DO $$
DECLARE
    v_rw_unit_id uuid;
    v_account record;
    v_user_id uuid;
    v_password constant text := 'BsbTest!2026';
BEGIN
    SELECT id INTO v_rw_unit_id
    FROM public.rw_units
    WHERE code = 'rw_05_sukajadi' AND is_active = true;

    IF v_rw_unit_id IS NULL THEN
        RAISE EXCEPTION 'Unit RW test tidak ditemukan. Jalankan supabase/seed.sql terlebih dahulu.';
    END IF;

    FOR v_account IN
        SELECT * FROM (VALUES
            ('warga.test@bsb.id', 'Akun Uji Warga', 'warga', '+6281300000001'),
            ('petugas.test@bsb.id', 'Akun Uji Petugas', 'petugas', '+6281300000002'),
            ('admin.test@bsb.id', 'Akun Uji Admin Gudang', 'admin', '+6281300000003'),
            ('superadmin.test@bsb.id', 'Akun Uji Super Admin', 'super_admin', '+6281300000004')
        ) AS accounts(email, full_name, role, phone_number)
    LOOP
        SELECT id INTO v_user_id
        FROM auth.users
        WHERE lower(email) = lower(v_account.email)
        ORDER BY created_at
        LIMIT 1;

        IF v_user_id IS NULL THEN
            v_user_id := gen_random_uuid();

            INSERT INTO auth.users (
                instance_id,
                id,
                aud,
                role,
                email,
                encrypted_password,
                email_confirmed_at,
                raw_app_meta_data,
                raw_user_meta_data,
                created_at,
                updated_at,
                confirmation_token,
                email_change,
                email_change_token_new,
                recovery_token,
                is_sso_user,
                is_anonymous
            ) VALUES (
                '00000000-0000-0000-0000-000000000000'::uuid,
                v_user_id,
                'authenticated',
                'authenticated',
                v_account.email,
                crypt(v_password, gen_salt('bf')),
                now(),
                '{"provider":"email","providers":["email"]}'::jsonb,
                jsonb_build_object(
                    'full_name', v_account.full_name,
                    'phone_number', v_account.phone_number,
                    'rw_unit_id', v_rw_unit_id,
                    'address', 'Unit test Bank Sampah Bersinar'
                ),
                now(),
                now(),
                '',
                '',
                '',
                '',
                false,
                false
            );
        ELSE
            UPDATE auth.users
            SET instance_id = '00000000-0000-0000-0000-000000000000'::uuid,
                aud = 'authenticated',
                role = 'authenticated',
                encrypted_password = crypt(v_password, gen_salt('bf')),
                email_confirmed_at = COALESCE(email_confirmed_at, now()),
                raw_app_meta_data = COALESCE(raw_app_meta_data, '{}'::jsonb)
                    || '{"provider":"email","providers":["email"]}'::jsonb,
                raw_user_meta_data = COALESCE(raw_user_meta_data, '{}'::jsonb)
                    || jsonb_build_object(
                        'full_name', v_account.full_name,
                        'phone_number', v_account.phone_number,
                        'rw_unit_id', v_rw_unit_id,
                        'address', 'Unit test Bank Sampah Bersinar'
                    ),
                updated_at = now()
            WHERE id = v_user_id;
        END IF;

        -- Supabase Auth needs an email identity for password sign-in.
        INSERT INTO auth.identities (
            provider_id,
            user_id,
            identity_data,
            provider,
            last_sign_in_at,
            created_at,
            updated_at
        ) VALUES (
            v_user_id::text,
            v_user_id,
            jsonb_build_object('sub', v_user_id::text, 'email', v_account.email, 'email_verified', true),
            'email',
            NULL,
            now(),
            now()
        )
        ON CONFLICT (provider_id, provider) DO UPDATE
        SET user_id = EXCLUDED.user_id,
            identity_data = EXCLUDED.identity_data,
            updated_at = now();

        -- The auth.users trigger creates the profile for new users; this upsert also
        -- repairs a missing profile when the seed is rerun on a partially seeded DB.
        INSERT INTO public.profiles (
            id, full_name, phone_number, role, rw_unit_id, address,
            current_balance, total_waste_kg
        ) VALUES (
            v_user_id, v_account.full_name, v_account.phone_number, v_account.role,
            v_rw_unit_id, 'Unit test Bank Sampah Bersinar', 0, 0
        )
        ON CONFLICT (id) DO UPDATE
        SET full_name = EXCLUDED.full_name,
            phone_number = EXCLUDED.phone_number,
            role = EXCLUDED.role,
            rw_unit_id = EXCLUDED.rw_unit_id,
            address = EXCLUDED.address,
            updated_at = now();
    END LOOP;
END $$;


-- Login for all four accounts with password: BsbTest!2026
-- warga.test@bsb.id       -> warga
-- petugas.test@bsb.id     -> petugas
-- admin.test@bsb.id       -> admin
-- superadmin.test@bsb.id  -> super_admin

COMMIT;
