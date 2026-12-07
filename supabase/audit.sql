-- supabase/audit.sql
-- Audit keamanan skema, RLS, policy, trigger, fungsi, constraint, dan integritas profil.

\echo '=== 1. STATUS RLS SEMUA TABEL PUBLIC ==='
SELECT
    to_regclass('public.rw_units') AS rw_units_table,
    to_regclass('public.profiles') AS profiles_table,
    EXISTS (
        SELECT 1
        FROM pg_trigger t
        JOIN pg_class c ON c.oid = t.tgrelid
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'auth'
          AND c.relname = 'users'
          AND t.tgname = 'on_auth_user_created'
          AND NOT t.tgisinternal
    ) AS auth_profile_trigger_installed;

SELECT
    tablename,
    rowsecurity AS rls_enabled
FROM pg_tables
WHERE schemaname = 'public'
ORDER BY tablename;

\echo '=== 2. DAFTAR POLICY RLS ==='
SELECT
    tablename,
    policyname,
    roles,
    cmd,
    qual,
    with_check
FROM pg_policies
WHERE schemaname = 'public'
ORDER BY tablename, policyname;

\echo '=== 3. HAK TULIS ANON (HARUS KOSONG) ==='
SELECT
    table_name,
    privilege_type
FROM information_schema.role_table_grants
WHERE grantee = 'anon'
  AND table_schema = 'public'
  AND privilege_type IN ('INSERT', 'UPDATE', 'DELETE', 'TRUNCATE')
ORDER BY table_name, privilege_type;

\echo '=== 4. DAFTAR TRIGGER ==='
SELECT
    n.nspname AS table_schema,
    c.relname AS table_name,
    t.tgname AS trigger_name,
    p.proname AS function_name,
    t.tgenabled
FROM pg_trigger t
JOIN pg_class c ON c.oid = t.tgrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
JOIN pg_proc p ON p.oid = t.tgfoid
WHERE NOT t.tgisinternal
  AND (n.nspname = 'public' OR (n.nspname = 'auth' AND c.relname = 'users'))
ORDER BY n.nspname, c.relname, t.tgname;

\echo '=== 5. FUNGSI SECURITY DEFINER & SEARCH_PATH ==='
SELECT
    p.proname AS function_name,
    p.prosecdef AS security_definer,
    p.proconfig AS config_settings
FROM pg_proc p
JOIN pg_namespace n ON n.oid = p.pronamespace
WHERE n.nspname = 'public'
ORDER BY p.proname;

\echo '=== 6. CONSTRAINT (CHECK, FK, UNIQUE, PK) ==='
SELECT
    c.relname AS table_name,
    con.conname AS constraint_name,
    con.contype AS constraint_type,
    con.convalidated AS is_validated,
    pg_get_constraintdef(con.oid) AS definition
FROM pg_constraint con
JOIN pg_class c ON c.oid = con.conrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
ORDER BY c.relname, con.contype, con.conname;

\echo '=== 7. INDEX KHUSUS (CEK uq_savings_ledger_pickup_credit) ==='
SELECT
    tablename,
    indexname,
    indexdef
FROM pg_indexes
WHERE schemaname = 'public'
  AND indexname = 'uq_savings_ledger_pickup_credit';

\echo '=== 8. CEK PROFIL YATIM (HARUS 0) ==='
SELECT
    COUNT(*) AS orphan_profiles_count
FROM public.profiles p
WHERE NOT EXISTS (
    SELECT 1 FROM auth.users u WHERE u.id = p.id
);

\echo '=== 9. EXECUTE FUNGSI UNTUK anon (HARUS KOSONG) ==='
SELECT routine_name, grantee FROM information_schema.routine_privileges
WHERE routine_schema = 'public' AND grantee = 'anon' AND privilege_type = 'EXECUTE';
