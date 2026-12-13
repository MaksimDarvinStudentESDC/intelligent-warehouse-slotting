-- Standalone psql entry point. The PowerShell loader supports -AdminOnly.
DO $$
BEGIN
    IF current_database() <> 'warehouse_slotting_defense' THEN
        RAISE EXCEPTION 'This seed requires warehouse_slotting_defense';
    END IF;
END $$;

\set demo_account_mode admin
\ir demo_accounts.sql
