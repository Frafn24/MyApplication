-- Down for migrations/20261215120000_tighten_profile_grants.sql
-- Restores the original (too broad) grants.
BEGIN;

GRANT DELETE, INSERT, MAINTAIN, REFERENCES, SELECT, TRIGGER, TRUNCATE, UPDATE
  ON TABLE public.profiles TO anon, authenticated;

COMMIT;
