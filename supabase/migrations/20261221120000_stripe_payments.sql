-- Balances -> "Pay": card payments through Stripe (test mode).
--   * stripe_payments: one row per Stripe PaymentIntent the app created, so a
--     payment is recorded as a settling expense exactly once.
--   * record_stripe_payment(): creates that expense (service role only).
-- Rows are written only by the Edge Functions create-payment / confirm-payment
-- (service role). The payer and the receiver can read their own rows.
-- Rollback: supabase/rollbacks/20261221120000_stripe_payments.down.sql

CREATE TABLE public.stripe_payments (
  payment_intent_id text PRIMARY KEY,
  group_id uuid NOT NULL REFERENCES public.groups (id) ON DELETE CASCADE,
  payer_id uuid NOT NULL REFERENCES public.profiles (id) ON DELETE CASCADE,
  receiver_id uuid NOT NULL REFERENCES public.profiles (id) ON DELETE CASCADE,
  amount numeric(12, 2) NOT NULL CHECK (amount > 0),
  -- pending: created, not paid (yet). recorded: the settling expense exists.
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'recorded')),
  expense_id uuid REFERENCES public.expenses (id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX stripe_payments_payer_pending_idx
  ON public.stripe_payments (payer_id, group_id, receiver_id)
  WHERE status = 'pending';

ALTER TABLE public.stripe_payments ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Se egne kortbetalinger" ON public.stripe_payments
  FOR SELECT TO authenticated
  USING (payer_id = (select auth.uid()) OR receiver_id = (select auth.uid()));

REVOKE ALL ON TABLE public.stripe_payments FROM anon, authenticated;
GRANT SELECT ON TABLE public.stripe_payments TO authenticated;
GRANT SELECT, INSERT, UPDATE ON TABLE public.stripe_payments TO service_role;

-- Turns a paid PaymentIntent into the settling expense: paid by the payer and
-- split only with the receiver, like "Pay" without a card. Idempotent: the row
-- lock means two calls for the same payment record it once.
-- Only the Edge Functions (service role) may call it, after Stripe has said the
-- payment succeeded; users must not be able to mark a payment as paid.
CREATE OR REPLACE FUNCTION public.record_stripe_payment(p_payment_intent_id text)
  RETURNS uuid
  LANGUAGE plpgsql
  SECURITY DEFINER
  SET search_path TO ''
  AS $function$
declare
  v_payment public.stripe_payments;
  v_receiver_name text;
  v_expense_id uuid;
begin
  select * into v_payment
  from public.stripe_payments
  where payment_intent_id = p_payment_intent_id
  for update;
  if not found then
    raise exception 'Unknown payment';
  end if;
  if v_payment.status = 'recorded' then
    return v_payment.expense_id;
  end if;

  select coalesce(nullif(p.full_name, ''), p.username, 'Unknown') into v_receiver_name
  from public.profiles p
  where p.id = v_payment.receiver_id;

  insert into public.expenses (group_id, paid_by, description, amount, created_by)
  values (
    v_payment.group_id,
    v_payment.payer_id,
    left('Card payment to ' || coalesce(v_receiver_name, 'Unknown'), 200),
    v_payment.amount,
    v_payment.payer_id
  )
  returning id into v_expense_id;

  insert into public.expense_splits (expense_id, user_id, amount)
  values (v_expense_id, v_payment.receiver_id, v_payment.amount);

  update public.stripe_payments
  set status = 'recorded', expense_id = v_expense_id
  where payment_intent_id = p_payment_intent_id;

  return v_expense_id;
end;
$function$;
REVOKE ALL ON FUNCTION public.record_stripe_payment(text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.record_stripe_payment(text) TO service_role;
