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
