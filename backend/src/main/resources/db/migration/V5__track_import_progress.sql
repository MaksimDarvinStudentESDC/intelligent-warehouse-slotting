SET ROLE warehouse_owner;

ALTER TABLE import_jobs
    ADD COLUMN skipped_rows integer NOT NULL DEFAULT 0,
    ADD COLUMN failure_reason text,
    ADD CONSTRAINT chk_import_skipped_rows CHECK (
        skipped_rows >= 0 AND imported_rows + skipped_rows + error_rows <= total_rows
    );
