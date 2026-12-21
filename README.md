# Expense Sharing

An Android app for sharing expenses in a group (a trip, a shared flat, a dinner).
Members add what they paid, the app splits it equally, and everyone can see who
owes whom. It works offline: changes are saved on the phone and uploaded when the
connection is back.

## Features

- **Account**: sign up, sign in, reset password, and a profile (name, phone,
  email, notifications). Profile pictures show the person's initials.
- **Groups**: create a group, invite members by email, see each group's balance
  and expenses. Admins can add and remove members.
- **Expenses**: add, edit and delete expenses, split equally between the members
  you choose (leftover øre go to the first people, so the split always adds up).
  - **Receipt (optional, preview only)**: on Add Expense and Edit Expense you
    can pick a receipt image with the Android Photo Picker, see a small preview,
    and replace or remove it. The receipt is kept only while the form is open:
    it is **not** saved on the phone, uploaded to Supabase or synchronised, and
    the expense is saved exactly as before (with or without a receipt). Persistent
    receipt storage, uploads, syncing and OCR are outside the current implementation.
- **Balances**: what you owe and are owed, per person and group, with the
  expenses behind each balance.
  - **Pay**: opens a payment page where you pay by card (Stripe, test mode). The
    server checks with Stripe that the money was paid, then settles the balance.
    "I paid another way" still records a MobilePay or cash payment.
  - **Received**: records that someone paid you.
  - **Remind**: sends a payment reminder notification (at most once an hour).
- **Notifications**: new expenses, new members and reminders, in the app and as
  Android notifications, with an unread badge.
- **Offline first**: everything is read from a local database. Changes made
  offline are queued and uploaded in the background; a banner shows when the
  phone is offline, and unsynced items are marked "Waiting to sync".

A payment is stored as an expense paid by the person who owed the money and split
only with the person they paid. That cancels the debt with the same balance
calculation as every other expense, and it shows up in the group's expense list.

## Architecture

MVVM with an offline-first data layer:

```text
Compose screen  ──>  ViewModel  ──>  Repository  ──>  Room (local database)
                                                        ^           |
                                     SyncCoordinator ───┘           v
                                     (pulls from Supabase)    SyncWorker (WorkManager)
                                                              uploads queued changes
```

| Package         | Contents                                                                 |
| --------------- | ------------------------------------------------------------------------ |
| `feature/*`     | One folder per screen: the Compose screen and its ViewModel              |
| `navigation`    | Routes, the nav graph and the bottom bar                                 |
| `data/model`    | Plain data classes shared by the layers                                  |
| `data/repository` | Repository interfaces and their Room implementations                   |
| `data/local`    | Room database, tables (entities) and DAOs                                |
| `data/remote`   | Supabase client and all server calls (`AppRepository`)                   |
| `data/sync`     | `SyncWorker` (upload), `SyncCoordinator` (download), equal splits        |
| `ui`            | Theme, shared components (e.g. `Avatar`) and formatting                  |

- Screens only show state and forward taps; ViewModels hold the screen state as
  `StateFlow` and call the repositories.
- Repositories read and write Room only, and mark local changes in the
  `sync_metadata` table. `SyncWorker` uploads them when there is a network
  connection, and retries with backoff.
- `SyncCoordinator` pulls the server's data into Room. A local change waiting for
  upload is never overwritten by a pull, and uploads and pulls never run at the
  same time (`SyncLock`).
- The cache belongs to one account. Signing in as someone else clears it, and
  signing out warns first if changes have not been uploaded yet.

## Getting started

1. Open the project in Android Studio.
2. Copy the lines from `local.properties.example` into `local.properties`
   (see [App configuration](#app-configuration)).
3. Run the `app` configuration on an emulator or phone (Android 7.0 / API 24 or newer).

## Development

| Command                                                   | What it does                                  |
| --------------------------------------------------------- | --------------------------------------------- |
| `./gradlew ktlintCheck`                                   | Check code style (rules in `.editorconfig`)   |
| `./gradlew ktlintFormat`                                  | Auto-fix code style where possible            |
| `./gradlew testDebugUnitTest`                             | JVM unit tests (`app/src/test`)               |
| `./gradlew lintDebug`                                     | Android Lint (fails the build on errors)      |
| `./gradlew assembleDebug assembleDebugAndroidTest`        | Build the app and the instrumented tests      |
| `./gradlew connectedDebugAndroidTest`                     | Run instrumented/Compose UI tests on a device |

Unit tests (`app/src/test`) cover amounts, splits, formatting, sign-in validation,
receipt preview sizing and the auth and Groups ViewModels. Instrumented tests
(`app/src/androidTest`) use an in-memory Room database and cover the offline sync,
payments and the local cache owner, plus Compose UI tests for the auth screens and the
optional receipt on the expense form.

### Continuous integration

`.github/workflows/ci.yml` runs on every pull request to `master` and every push to
`master`:

- **quality**: ktlint, unit tests, Android Lint, and a debug build of the app and the
  instrumented tests.
- **instrumented**: starts an Android emulator and runs the instrumented tests.

If a step fails, the reports in `app/build/reports/` are uploaded as a workflow
artifact. Run the same commands locally before opening a PR.

## Supabase Database

The app uses Supabase for authentication and the database. The schema is managed
with the [Supabase CLI](https://supabase.com/docs/guides/cli) and versioned as SQL
migrations, the same setup as in `mobile-app`.

```text
supabase/
├── config.toml     Supabase CLI config (local stack ports, auth settings)
├── migrations/     Schema changes ("up"), applied in timestamp order
└── rollbacks/      One "down" file per migration: <same name>.down.sql
```

### Up and down migrations

The Supabase CLI only knows "up" migrations and runs every `.sql` file in
`migrations/`, so the matching "down" files live in `rollbacks/`. Every new
migration should come with one:

```text
migrations/20261112120000_group_admins_members.sql        up
rollbacks/20261112120000_group_admins_members.down.sql    down
```

Down files undo their migration and run in one transaction. Several of them
delete data (marked `WARNING` at the top). To roll back, run them newest first
against the **local** database:

```bash
psql "postgresql://postgres:postgres@127.0.0.1:54322/postgres" \
  -f supabase/rollbacks/20261112120200_notifications_read_state.down.sql
```

Afterwards, delete or move the migration file before running `npx supabase db reset`. Otherwise the reset applies it again.

On the shared live database, never run a down file directly. That would leave the
migration history out of sync, and we don't run `migration repair` there. Instead,
create a new migration (`npx supabase migration new revert_<name>`), copy the
down file's contents into it, and push that.

### What each screen uses

| Screen                 | Tables / functions                                                                  |
| ---------------------- | ----------------------------------------------------------------------------------- |
| Sign up / Login        | `profiles`, `is_username_available()`                                               |
| Groups                 | `get_my_groups()`, `groups` (`description`)                                         |
| Create Group           | `groups` (`name`, `description`), `create_group()`, `add_group_member()` (by email) |
| Manage Members         | `group_members` (`role`), `get_group_members()`, `add_group_member()`, delete rows  |
| Add Expense            | `create_expense()` (equal split into `expense_splits`)                              |
| Expense Details / Edit | `get_group_expenses()`, `get_expense_details()`, `update_expense()`, `delete_expense()` (payer only) |
| Balances               | `get_my_balances()`, `send_payment_reminder()`, `create_expense()` (Received, paid another way) |
| Pay (by card)          | Edge Functions `create-payment` and `confirm-payment`, `stripe_payments`, `record_stripe_payment()` |
| Balances → details     | Computed on the phone from the cached expenses                                      |
| Notifications          | `notifications` (`read_at`, `expense_id`), `mark_notifications_read()`              |
| Profile                | `profiles` (`full_name`, `phone`, `notifications_enabled`)                          |

### App configuration

The app reads two values at build time (exposed as `BuildConfig` fields):

| `local.properties` key    | Environment variable fallback |
| ------------------------- | ----------------------------- |
| `supabase.url`            | `SUPABASE_URL`                |
| `supabase.publishableKey` | `SUPABASE_PUBLISHABLE_KEY`    |

Copy the lines from `local.properties.example` into `local.properties` and fill in
your project's values. `local.properties` is git-ignored. Never add a Supabase
secret key to the app.

Use the shared client `SupabaseProvider.client`
(`app/src/main/java/dk/expensesharing/app/data/remote/SupabaseProvider.kt`)
instead of creating new clients.

### Working with migrations

```bash
npx supabase login
npx supabase link --project-ref jbnkvycqrijqbjmstner   # once per machine

npx supabase migration new <name>   # creates supabase/migrations/<timestamp>_<name>.sql
npx supabase migration list --remote   # compare local files with the live database
npx supabase db push --remote --dry-run # show what would be applied
npx supabase db push --remote          # applies new migrations to the linked project
```

Without `--remote`, these commands target the local database (`supabase start`), not the live one.

The live database is shared with `mobile-app`. Never change a migration that has already been pushed;
add a new one instead. Don't run `supabase migration repair` on it.

### Local database

Requires Docker.

```bash
npx supabase start      # local stack, applies all migrations
npx supabase db reset   # re-create the local database from the migrations
```

### Card payments (Stripe, test mode)

Balances -> Pay opens Stripe's card form. Two Edge Functions in `supabase/functions/`
do the work, so the Stripe secret key never reaches the app:

1. `create-payment` reads what you owe from `get_my_balances()` (the app can't choose
   the amount), creates a Stripe PaymentIntent and stores it in `stripe_payments`.
2. After the card form succeeds, `confirm-payment` asks Stripe whether the payment
   went through and, if so, records it as a settling expense
   (`record_stripe_payment()`, once per payment). If the app closes during payment,
   the next `create-payment` for the same person records it instead of charging again.

Setup, once per Stripe account (switch the Stripe dashboard to **Test mode**):

```bash
cp supabase/functions/.env.example supabase/functions/.env   # fill in sk_test_ / pk_test_ keys
npx supabase db push --remote                                # adds stripe_payments
npx supabase secrets set --env-file supabase/functions/.env
npx supabase functions deploy create-payment
npx supabase functions deploy confirm-payment
```

Pay with the test card `4242 4242 4242 4242`, any future date and any CVC
([more test cards](https://docs.stripe.com/testing)). The functions refuse live keys:
in live mode the money would go to the app's Stripe account, not to the person who is
owed. Paying friends for real would need Stripe Connect.

### Security

- Enable Row Level Security (RLS) on every new table and add policies for it.
- Never put a Supabase secret key in the app or commit credentials.
