-- supabase/seed_test_accounts.sql
-- TEST/DEVELOPMENT ONLY. Creates confirmed Supabase Auth users with known passwords.
-- Do not run against production. These accounts and passwords are intentionally public.
-- Run only after migrations 001-005 and seed.sql.

BEGIN;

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

COMMIT;

-- Login for all four accounts with password: BsbTest!2026
-- warga.test@bsb.id       -> warga
-- petugas.test@bsb.id     -> petugas
-- admin.test@bsb.id       -> admin
-- superadmin.test@bsb.id  -> super_admin
