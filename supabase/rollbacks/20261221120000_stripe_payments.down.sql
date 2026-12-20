-- Down for migrations/20261221120000_stripe_payments.sql
-- WARNING: deletes the record of every card payment. The settling expenses
-- themselves stay, so balances do not change.
BEGIN;

DROP FUNCTION IF EXISTS public.record_stripe_payment(text);
DROP TABLE IF EXISTS public.stripe_payments;

COMMIT;
