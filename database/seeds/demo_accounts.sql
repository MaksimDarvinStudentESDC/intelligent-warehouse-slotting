-- Run through a local demo loader with demo_account_mode set to standard, defense or admin.
BEGIN;

SELECT pg_advisory_xact_lock(hashtext('warehouse-demo-accounts')) AS locked \gset
SELECT (NOT EXISTS (SELECT FROM pg_extension WHERE extname = 'pgcrypto')) AS install_crypto \gset
\if :install_crypto
CREATE EXTENSION pgcrypto WITH SCHEMA public;
\endif

SELECT n.nspname AS crypto_schema
FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace
WHERE e.extname = 'pgcrypto' \gset

CREATE TEMP TABLE demo_created_accounts AS
WITH requested(login, full_name, role) AS (
    VALUES ('demo_operator', 'Demo Operator', 'operator'),
           ('demo_manager', 'Demo Manager', 'manager'),
           ('demo_planner', 'Demo Planner', 'planner'),
           ('demo_admin', 'Demo Admin', 'admin')
),
generated AS MATERIALIZED (
    SELECT login, full_name, role, replace(gen_random_uuid()::text, '-', '') AS password
    FROM requested
    WHERE ((role <> 'admin' AND :'demo_account_mode' IN ('standard', 'defense'))
        OR (role = 'admin' AND :'demo_account_mode' IN ('defense', 'admin')
            AND current_database() = 'warehouse_slotting_defense'))
      AND NOT EXISTS (SELECT FROM public.users u WHERE lower(u.login) = requested.login)
),
inserted AS (
    INSERT INTO public.users (login, full_name, password_hash, role)
    SELECT login, full_name, :"crypto_schema".crypt(password, :"crypto_schema".gen_salt('bf', 10)),
           role::public.user_role
    FROM generated
    ON CONFLICT ((lower(login))) DO NOTHING
    RETURNING login
)
SELECT generated.login, generated.password
FROM generated JOIN inserted USING (login);

\if :install_crypto
DROP EXTENSION pgcrypto;
\endif

COMMIT;

SELECT login, password FROM demo_created_accounts ORDER BY login;
