// Balances -> Pay: called by the app after the card form reports success.
// Checks with Stripe that the money was paid, then records the settling expense.
//
// Request:  { "payment_intent_id": "pi_..." }
// Response: { "status": "recorded" }    the balance is settled
//        or { "status": "processing" }  Stripe is still processing; create-payment
//                                       records it the next time the user taps Pay

import { authenticate, json, recordIfSucceeded, serve, UserError } from "../_shared/payments.ts";

serve(async (req) => {
  const caller = await authenticate(req);
  const body = await req.json().catch(() => ({}));
  const paymentIntentId = body.payment_intent_id;
  if (typeof paymentIntentId !== "string" || !/^pi_[A-Za-z0-9]+$/.test(paymentIntentId)) {
    throw new UserError("Invalid payment.");
  }

  const { data: payment, error } = await caller.adminClient
    .from("stripe_payments")
    .select("payer_id, status")
    .eq("payment_intent_id", paymentIntentId)
    .maybeSingle();
  if (error) throw error;
  if (!payment || payment.payer_id !== caller.userId) throw new UserError("Payment not found.", 404);
  if (payment.status === "recorded") return json({ status: "recorded" });

  const status = await recordIfSucceeded(caller, paymentIntentId);
  if (status === "succeeded") return json({ status: "recorded" });
  if (status === "processing") return json({ status: "processing" });
  throw new UserError("The payment did not go through.");
});
