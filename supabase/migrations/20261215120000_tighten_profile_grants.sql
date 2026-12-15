-- The first migration (pulled from the dashboard) granted every table privilege
-- on profiles to anon and authenticated, including TRUNCATE, which Row Level
-- Security does not cover. The app only needs:
--   * anon: nothing (sign-up fills profiles through the handle_new_user trigger,
--     and is_username_available() is SECURITY DEFINER)
--   * authenticated: SELECT, INSERT, UPDATE (limited by the RLS policies)
-- There is no DELETE policy on profiles, so revoking DELETE changes no behaviour.
-- Rollback: supabase/rollbacks/20261215120000_tighten_profile_grants.down.sql

REVOKE ALL ON TABLE public.profiles FROM anon;
REVOKE DELETE, TRUNCATE, TRIGGER, REFERENCES, MAINTAIN ON TABLE public.profiles FROM authenticated;
