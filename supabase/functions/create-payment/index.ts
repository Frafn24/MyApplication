// Balances -> Pay: starts a card payment of what the caller owes one person in a group.
//
// Request:  { "group_id": uuid, "to_user_id": uuid }
// Response: { "status": "requires_payment", "payment_intent_id", "client_secret",
//             "publishable_key", "amount_in_cents", "receiver_name" }
//        or { "status": "already_paid" } when an earlier card payment that was never
//             recorded (e.g. the app closed during payment) already settled the balance.
//
// The amount comes from get_my_balances() on the server, never from the app.

import {
  authenticate,
  json,
  publishableKey,
  recordIfSucceeded,
  requireUuid,
  serve,
  stripe,
  UserError,
} from "../_shared/payments.ts";

// Stripe's smallest charge in DKK.
const MIN_AMOUNT_CENTS = 250;

interface BalanceRow {
  group_id: string;
  other_user_id: string;
  other_name: string;
  amount: number | string;
}

serve(async (req) => {
  const caller = await authenticate(req);
  const body = await req.json().catch(() => ({}));
  const groupId = requireUuid(body.group_id, "group");
  const toUserId = requireUuid(body.to_user_id, "person");

  // Record earlier payments to this person that went through but were not recorded.
  const { data: open, error: openError } = await caller.adminClient
    .from("stripe_payments")
    .select("payment_intent_id")
    .eq("payer_id", caller.userId)
    .eq("group_id", groupId)
    .eq("receiver_id", toUserId)
    .eq("status", "pending");
  if (openError) throw openError;
  for (const row of open ?? []) {
    await recordIfSucceeded(caller, row.payment_intent_id);
  }

  const { data: balances, error: balanceError } = await caller.userClient.rpc("get_my_balances");
  if (balanceError) throw balanceError;
  const balance = (balances as BalanceRow[]).find(
    (b) => b.group_id === groupId && b.other_user_id === toUserId,
  );
  // Negative amount: the caller owes the other person.
  const owedCents = balance ? Math.round(-Number(balance.amount) * 100) : 0;
  if (owedCents <= 0) {
    if (open && open.length > 0) return json({ status: "already_paid" });
    throw new UserError("You don't owe this person anything in this group.");
  }
  if (owedCents < MIN_AMOUNT_CENTS) {
    throw new UserError("Card payments must be at least 2.50 DKK. Pay this one another way.");
  }

  const intent = await stripe().paymentIntents.create({
    amount: owedCents,
    currency: "dkk",
    automatic_payment_methods: { enabled: true },
    description: `Expense Sharing: payment to ${balance!.other_name}`,
    metadata: { group_id: groupId, payer_id: caller.userId, receiver_id: toUserId },
  });

  const { error: insertError } = await caller.adminClient.from("stripe_payments").insert({
    payment_intent_id: intent.id,
    group_id: groupId,
    payer_id: caller.userId,
    receiver_id: toUserId,
    amount: owedCents / 100,
  });
  if (insertError) {
    await stripe().paymentIntents.cancel(intent.id).catch(() => {});
    throw insertError;
  }

  return json({
    status: "requires_payment",
    payment_intent_id: intent.id,
    client_secret: intent.client_secret,
    publishable_key: publishableKey(),
    amount_in_cents: owedCents,
    receiver_name: balance!.other_name,
  });
});
