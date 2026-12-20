// Shared code for the card payment Edge Functions (create-payment, confirm-payment).
//
// Secrets (npx supabase secrets set ..., or supabase/functions/.env when running locally):
//   STRIPE_SECRET_KEY       sk_test_... from the Stripe dashboard (test mode)
//   STRIPE_PUBLISHABLE_KEY  pk_test_... sent to the app so it can show the card form
// SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY are set by Supabase.

import Stripe from "npm:stripe@18";
import { createClient, SupabaseClient } from "npm:@supabase/supabase-js@2";

/** A failure the app can show as it is. */
export class UserError extends Error {
  constructor(message: string, readonly status = 400) {
    super(message);
  }
}

function requireEnv(name: string): string {
  const value = Deno.env.get(name);
  if (!value) throw new Error(`Missing secret ${name}`);
  return value;
}

export function stripe(): Stripe {
  const key = requireEnv("STRIPE_SECRET_KEY");
  // Only test mode: in live mode the money would land in the app's own Stripe
  // account, not with the person who is owed. Paying friends out needs Stripe Connect.
  if (!key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
    throw new Error("STRIPE_SECRET_KEY must be a test mode key (sk_test_...)");
  }
  return new Stripe(key, { httpClient: Stripe.createFetchHttpClient() });
}

export function publishableKey(): string {
  return requireEnv("STRIPE_PUBLISHABLE_KEY");
}

export interface Caller {
  userId: string;
  /** Acts as the signed-in user: RLS and auth.uid() apply. */
  userClient: SupabaseClient;
  /** Service role: for stripe_payments and record_stripe_payment(). */
  adminClient: SupabaseClient;
}

export async function authenticate(req: Request): Promise<Caller> {
  const authorization = req.headers.get("Authorization");
  if (!authorization) throw new UserError("You are not signed in.", 401);

  const url = requireEnv("SUPABASE_URL");
  const apiKey = Deno.env.get("SUPABASE_ANON_KEY") ?? requireEnv("SUPABASE_PUBLISHABLE_KEY");
  const userClient = createClient(url, apiKey, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false },
  });
  const { data, error } = await userClient.auth.getUser(authorization.replace(/^Bearer /i, ""));
  if (error || !data.user) throw new UserError("You are not signed in.", 401);

  const adminClient = createClient(url, requireEnv("SUPABASE_SERVICE_ROLE_KEY"), {
    auth: { persistSession: false },
  });
  return { userId: data.user.id, userClient, adminClient };
}

/**
 * Records [paymentIntentId] as a settling expense if Stripe says it succeeded.
 * Returns the PaymentIntent's status. Safe to call more than once.
 */
export async function recordIfSucceeded(
  caller: Caller,
  paymentIntentId: string,
): Promise<Stripe.PaymentIntent.Status> {
  const intent = await stripe().paymentIntents.retrieve(paymentIntentId);
  // The row in stripe_payments is the source of truth for who paid whom;
  // the metadata check guards against a PaymentIntent from another app.
  if (intent.metadata.payer_id !== caller.userId) {
    throw new UserError("This payment belongs to someone else.", 403);
  }
  if (intent.status === "succeeded") {
    const { error } = await caller.adminClient.rpc("record_stripe_payment", {
      p_payment_intent_id: paymentIntentId,
    });
    if (error) throw new Error(`record_stripe_payment failed: ${error.message}`);
  }
  return intent.status;
}

export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

/** Wraps a handler: UserError becomes {"error": message}, anything else a generic 500. */
export function serve(handler: (req: Request) => Promise<Response>) {
  Deno.serve(async (req) => {
    if (req.method !== "POST") return json({ error: "Use POST." }, 405);
    try {
      return await handler(req);
    } catch (e) {
      if (e instanceof UserError) return json({ error: e.message }, e.status);
      console.error(e);
      return json({ error: "The payment service failed. Please try again." }, 500);
    }
  });
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function requireUuid(value: unknown, name: string): string {
  if (typeof value !== "string" || !UUID.test(value)) throw new UserError(`Invalid ${name}.`);
  return value;
}
