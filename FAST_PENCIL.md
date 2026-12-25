# Fast Pencil inventory and Play Billing

Fast Pencil is one account wallet shared by all ordinary game sessions, including Daily,
Shop and persistent Classic replays. Competitive championship rounds use a separate manual-only control
surface and rules. Mini currently means 6×6 with 2×3 boxes.

## Configuration (manual, before enabling sales)

* The app uses Play Billing 8.3.0.
  Create these **one-time products** in Google Play Console for `com.paper.sudoku`:

  | Product | Units | US target |
  |---|---:|---:|
  | `fast_pencil_5` | 5 | $2.00 |
  | `fast_pencil_10` | 10 | $3.00 |
  | `fast_pencil_20` | 20 | $5.00 |

  Configure one backward-compatible buy option per product, disable multi-quantity,
  set regional availability and prices, and activate the products/options. The cards
  use Play's formatted local prices. No fallback dollar price or simulated checkout.
* The existing Ktor service must include the `/v1/pencils` endpoints. Its existing
  Firebase identity verifier and Admin Firestore transactions must target the same
  project as the Android build. Keep top-level `pencilWallets` and `pencilReceipts`
  inaccessible to client SDKs (default deny); do not include them in progress reset,
  user-editable backups, TTL policies or championship cleanup. No client rules change.
* Purchases require the Google Play Android Developer API enabled and a dedicated
  service identity with access to this app and the Play permissions required to
  read purchases (View financial data and Manage orders and subscriptions).
  Supply a **server-only** protected file path via `PLAY_PUBLISHER_CREDENTIALS`.
  The production service advertises sales only with this configured. Development
  services disable Play purchases. Do not include this file in the repository,
  build context or APK. Verify access and consumption with Play license testers
  before enabling real sales.
* Release pins `pencilProductionOrigin` in `gradle.properties` to the reviewed
  production HTTPS service; missing or different values fail configuration.
  Set `pencilDevelopmentOrigin` (ordinary debug) only in private Gradle
  properties. These are independent of Championship UI enablement. An origin
  receives Firebase bearer tokens: only use a reviewed service for that build's
  Firebase project. Championship-only staging keeps pencils disabled.
  Empty debug origins fail closed: gameplay and sign-in work but balances, spends and
  checkout are unavailable. The one-time credit is created on the first successful
  authenticated inventory sync, including existing signed-in users after upgrade.

## Pencil-only Android staging

From the repository root, with `~/.config/paper-sudoku/staging/google-services.json`
for `com.paper.sudoku.staging`, run:

```sh
./gradlew :app:assembleDebug -PpencilStagingEnabled=true \
  -PpencilStagingOrigin=https://paper-sudoku-staging.onrender.com
```

The pencil flag selects isolated debug Firebase and app data for inventory testing.
Leave `championshipDevelopmentOrigin` unset: Pencil staging rejects a combined
configuration and keeps Championship disabled. The staging-only property is
ignored by ordinary debug and release builds.

For Play Internal testing use the `com.paper.sudoku` release bundle, not
`.staging`. Use the existing purchase-enabled wallet origin matching the
build's Firebase project. Enroll the purchasing account in the internal track
and license testing. Check localized prices, pending/cancelled payments,
interruption and restart, repeat purchases and account switching. A missing
origin or `shop=false` disables checkout even if Play returns prices.

## Accounting and recovery

* The authoritative wallet is created with five free and zero paid uses inside a
  Firestore transaction. Its revision is checked when reserving a use. One live
  reservation at a time blocks competing devices. There is no offline credit.
  Sign-in, foreground, connectivity recovery, game and Items entry refresh the
  balance; a stale revision fails and refreshes instead of spending twice. This
  is request-based sync, not a live push to every idle device.
* `pencilWallets/{uid}/operations/{uuid}` is the permanent server ledger.
  Each row binds the authenticated UID and immutable operation ID to an attempt
  hash, input board fingerprint, input and recoverable result (visible grid
  followed by four hex digits of notes per cell), requested wallet revision,
  bucket, creation and expiration times. It contains no solution or Play
  information. Both grids contain player-entered progress; treat these records
  as private account data. Never log request or receipt bodies.
  `RESERVED` → `COMMITTED`, `CANCELLED` or `EXPIRED` is terminal. Finalization
  records the time and resulting revision. Expiry is evaluated transactionally
  on access, not by deleting rows. Never apply a TTL to these records.
* The app saves current manual edits and writes `PREPARED` to Room's per-account
  `pencil_outbox` **before** reserve. Recovery cancels an undecided reservation.
  After the exact reservation is confirmed, the durable `RESERVED` intent means
  retry commit with this ID only. No notes are applied on expiry, cancellation,
  an ambiguous response or an unverified receipt. An unknown commit after an
  acknowledged reservation requires investigation; it is not silently discarded.
* A single server transaction debits free first, commits the immutable result
  and sets `delivery` on the wallet. This is the accounting boundary. Another
  reservation must wait for delivery acknowledgement. `ALREADY_COMMITTED`
  returns the original receipt without another charge. The game checks the
  receipt and persists `CONFIRMED` before applying the one-step undoable action.
  The server independently calculates the result from the visible grid using
  the shared geometry rules. Invalid inputs and no-op fills cannot reserve.
  Neither the app nor server can prove that a modified client is displaying
  that particular puzzle or prevent it from computing notes independently.
* Classic stores notes and `APPLIED` in one Room transaction. Mini and Hex
  store notes and the operation marker in one DataStore edit; a restart between
  that edit and the Room transition discovers the marker. `APPLIED` retries only
  delivery acknowledgement. An acknowledged result cannot be recharged by
  Undo, restart, or a delayed response. Unacknowledged results survive loss of
  local data via `delivery`. On reopening a game, restore only on the exact
  attempt/input or view the saved result read-only and explicitly mark viewed.
  Failure to save locally after commit leaves a recoverable paid result, not
  a refund. Recovery across devices requires the server and the original UID.
* A local guest attempt stays in guest storage after sign-in. The guest import
  policy still applies. Mini and Hex replays do not save progress and therefore
  explicitly disable Fast Pencil. Classic replays remain persistent.
* The gameplay merge tracks a note generation, independent of the wallet.
  Classic uses an optional `;vN` field after the 81 note fields (old decoders
  ignore it); numbered boards use `noteGeneration` in the existing payload.
  A newer generation wins over a stale same-attempt save even with clock skew.
  Undo and subsequent note changes advance the generation; timer saves do not.
  Divergent notes at the same protected revision retain each store's own copy
  until a later edit breaks the tie. No automatic note union is performed.
  Classic rechecks the Room snapshot inside the merge transaction and compares
  the Firestore document before upload. No purchase or operation IDs enter
  gameplay backups. Older clients do not enforce these conflict checks.
* This replaces the unreleased reservation protocol. Upgrade client and service
  together; a legacy ID alone has no recoverable result and is not a receipt.

## Purchase fulfillment and refunds

Consumable Play purchases have a separate local Room outbox,
`pencil_purchases(uid, token, product, quantity, state)`. The app writes
`CREDIT_PENDING` before asking the authenticated server to verify and credit
the purchase. A successful server response transitions it to `CREDITED`, and
only then calls Play `consumeAsync`. Process restart, callback loss and
temporary connectivity retry the same opaque token. `OK` and
`ITEM_NOT_OWNED` are terminal successful consumption outcomes; every other
result leaves the row for retry. The server's token receipt is the
idempotency boundary, so a repeated verification cannot grant twice.
Callbacks and owned-item queries only enqueue purchases. One application-scoped
reader processes the signed-in account's rows serially and sleeps when idle.
It retries unfinished work with bounded backoff (2–60 seconds), independently
of product details. A 30-second consumption timeout lets it move to the next
row; late callbacks cannot complete
the next attempt. A timed-out Play SDK request cannot be proven to have
stopped remotely: Google Play must resolve repeated token consumption
idempotently. Local fake-callback tests do not verify real Play behavior.
Normal process death preserves the Room row; recovery resumes **when the
app is next launched**. Android force-stop prevents background recovery
until the user relaunches. Reboot does not start recovery before app launch.

The server purchase receipt records the UID, product, original quantity,
credited time and refunded quantity. Verified void/refund events are stored
under `pencilRefunds/{eventId}` and are idempotent. Refunds deduct only
`paid`, never `free`. If purchased pencils have already been spent, the
undelivered remainder becomes `paidDebt`; future paid credits offset that
debt before increasing the paid balance. Balances never become negative.
Pending refunds are indexed by token hash until redemption; the redemption
transaction checks the index and every pending event's UID, SKU, token hash,
quantity and status before crediting the unrefunded remainder.

Refund notifications cross an authenticated deployment boundary before they
reach the server: the adapter must validate the Pub/Sub push OIDC audience,
Google Cloud project and service-account identity, then query the Android
Publisher API for package, product, token ownership and verified refund
quantity. The server accepts only the normalized identity returned by that
adapter; it does not trust a client-supplied UID, quantity or refund status.
Normalized events use canonical HMAC signing with constant-time comparison,
short-lived timestamps, expiry, durable nonces and idempotent event IDs.
The HTTP endpoint limits request bodies to 4 KiB and applies an
instance-local endpoint bucket (30 requests/minute). Production wiring must
provide the OIDC verifier, expected audience/project/service account and Play
API verifier; missing relay configuration fails closed. This repository
contains only the framework-neutral interfaces and test doubles, not live
Google Cloud/Play credential or deployment code.

`PlayVoidReconciler` is the backend boundary for RTDN or Voided Purchases API
adapters. The optional `/internal/play/void` route accepts a normalized,
HMAC-signed event. The deployment adapter must verify Pub/Sub/OIDC
authenticity and query the Play API for the purchase token/account before
creating the normalized event. No Play Console, Pub/Sub, credential or
production configuration is created by this repository.
* Play updates and owned INAPP queries share fulfillment. Pending, cancelled,
  unknown and mismatched-account purchases cannot grant. The server checks the
  Publisher product purchase for the fixed package, allowed SKU, paid state,
  unconsumed status, quantity and obfuscated account binding. The token digest
  and grant are recorded in one transaction. Retain these receipts indefinitely.
  After confirmation, `consumeAsync` also acknowledges the purchase. A lost reply
  or interrupted consume is recovered by querying unconsumed purchases on return
  to the same account. Consumed inventory is restored from the wallet, not Play
  history. Never log bearer tokens, purchase tokens or Publisher responses.
* Client consumption requires the app to come back online within Play's
  acknowledgement window. Before operating at scale, add server-side consumption
  retries and refund/void reconciliation using Play notifications and the Voided
  Purchases API. The current service does not claw back refunded grants.
