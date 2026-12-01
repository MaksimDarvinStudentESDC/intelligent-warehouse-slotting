#!/bin/sh

set -eu

: "${DB_APP_USERNAME:?DB_APP_USERNAME is required}"
: "${DB_APP_PASSWORD:?DB_APP_PASSWORD is required}"
: "${DB_MIGRATOR_USERNAME:?DB_MIGRATOR_USERNAME is required}"
: "${DB_MIGRATOR_PASSWORD:?DB_MIGRATOR_PASSWORD is required}"

if [ "$DB_APP_USERNAME" != "warehouse_app" ] ||
   [ "$DB_MIGRATOR_USERNAME" != "warehouse_migrator" ]; then
    echo "Unexpected database role names" >&2
    exit 1
fi

echo "Initializing warehouse database roles..."

psql \
    --username "$POSTGRES_USER" \
    --dbname "$POSTGRES_DB" \
    --set=ON_ERROR_STOP=1 \
    --set=db_name="$POSTGRES_DB" <<'SQL'

BEGIN;

\getenv app_password DB_APP_PASSWORD
\getenv migrator_password DB_MIGRATOR_PASSWORD

CREATE ROLE warehouse_owner
    NOLOGIN
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOREPLICATION
    NOBYPASSRLS;

CREATE ROLE warehouse_migrator
    LOGIN
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOREPLICATION
    NOBYPASSRLS
    INHERIT
    PASSWORD :'migrator_password';

CREATE ROLE warehouse_app
    LOGIN
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOREPLICATION
    NOBYPASSRLS
    INHERIT
    PASSWORD :'app_password';

GRANT warehouse_owner TO warehouse_migrator
    WITH ADMIN FALSE, INHERIT TRUE, SET TRUE;

REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;

GRANT CONNECT ON DATABASE :"db_name"
    TO warehouse_app, warehouse_migrator;

ALTER SCHEMA public OWNER TO warehouse_owner;

REVOKE ALL ON SCHEMA public FROM PUBLIC;

GRANT USAGE ON SCHEMA public TO warehouse_app;

ALTER DEFAULT PRIVILEGES
    FOR ROLE warehouse_owner
    IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE
    ON TABLES TO warehouse_app;

ALTER DEFAULT PRIVILEGES
    FOR ROLE warehouse_owner
    IN SCHEMA public
    GRANT USAGE, SELECT
    ON SEQUENCES TO warehouse_app;

COMMIT;

SQL

echo "Warehouse database roles initialized successfully."