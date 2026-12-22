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
