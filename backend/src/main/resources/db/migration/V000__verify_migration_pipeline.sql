-- Phase 0 intentionally creates no business tables. This no-op migration proves
-- that an empty PostgreSQL database can be reached and managed by Flyway. Phase 1
-- starts the authoritative metadata schema at V001__initial_schema.sql.
SELECT 1;

