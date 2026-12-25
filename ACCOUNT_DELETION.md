# Paper Sudoku account deletion — release and privacy review

## Direct production rollout — 2026-12-21 preflight

**Production safeguards released; authenticated deletion route active.** No staging rollout. Target: existing Render service
`https://paper-sudoku-production.onrender.com`, `Soprso/paper-sudoku` branch
`master`, Firebase `sudoku-5469d` (default database). The development service
and disabled auto-deploy in `render.yaml` are not evidence of production settings.
Use the existing dashboard service, not a new Blueprint. No new infrastructure.
Firestore reads, writes and deletes count against existing quotas.

### Production record — 2026-12-21 UTC

- `master` verified at `8511191f365eed41ba05970aea730ca583bf2cb7`.
  Operator confirmed this SHA Live, automatic deployment on, free instance
  retained, production project, purchase key and Publisher loaded, both
  deletion and Saturday initially disabled.
- Released `projects/sudoku-5469d/rulesets/c6ec1991-c9df-44e7-b33c-5d001e431065`
  at 10:50:47.505426Z. Exact source readback matched `8511191`. The local
  emulator denied stale writes and protected the marker while allowing the
  other owner. The remote simulation API returned 403; no production test
  documents were created.
- Readiness returned 503 once, then 200 before and after the rules release.
  Final probes at 10:51 UTC: health/readiness 200, both purchase redemption
  routes 401 without credentials, deletion and Championship 404. No authenticated
  purchase or account deletion was attempted.
- After activation approval, 11:16 UTC probes returned 200 for health/readiness,
  401 for unauthenticated deletion, both redemptions and Vault recovery, and 404
  for Championship. The signed production APK (1.0.0, code 4) was verified.
  End-to-end deletion is reserved for operator testing with a disposable identity.

Baseline Git revision `4a872fe0e33494b5fba6e9d652355ef120bdf8f4`; production
ruleset `projects/sudoku-5469d/rulesets/4a1838ab-dca7-4902-8a50-a1f1d7fb6fa5`.
The previous live rules matched the base exactly; the release changed only the
two owner/Google checks.
The local production Admin service account passed project `testIamPermissions`
for Firebase Auth get/delete, Firestore entity get/list/create/update/delete,
database get/metadata and Rules release get/update and ruleset get/create.
Confirm the Render secret file uses that same identity. No user records were
read or mutated for this check.

1. Before pushing **any** code, confirm the existing service source, branch,
   Dockerfile `championship-server/Dockerfile`, root build context, auto-deploy,
   `CHAMPIONSHIP_ENV=production`, `FIREBASE_PROJECT_ID=PRODUCTION_PROJECT_ID=sudoku-5469d`
   (both variables individually) and existing Firebase and Publisher secret files.
   In Render Environment, keep all credentials and binding secrets intact. Add the
   dedicated `PURCHASE_IDENTITY_KEY` via secure paste, set `ACCOUNT_DELETION_ENABLED=false`
   and `SATURDAY_CHAMPIONSHIP_ENABLED=false`, and **Save only**. Never overwrite
   an existing identity key. Production now refuses to start without the key.
2. Push the reviewed backend commit only after configuration confirmation.
   Verify the deployed SHA and `configuration/startup` log shows `project=sudoku-5469d
   purchaseKey=true publisher=true deletion=false saturday=false`. Expect GET
   `/health` and `/ready` 200, unauthenticated POST `/v1/pencils/redeem` and
   `/v1/challenge-vault/redeem` 401, POST `/v1/account/delete` 404 while disabled,
   GET `/v1/weeks/current` 404. Do not send actual purchase tokens.
3. Re-read the live ruleset, stop on drift, then publish only the reviewed
   `firestore.rules` to `sudoku-5469d`. The marker is absent for active accounts,
   so older Android clients keep their existing permissions. Read back and compare
   the release; verify write denial against simulated closure data, never a real
   production user. This must precede activation, not the disabled deployment.
4. **Stop for explicit approval.** Only after all checks, change just
   `ACCOUNT_DELETION_ENABLED` to `true` in Render and redeploy the verified SHA.
   Recheck startup flags and smoke checks; unauthenticated deletion must now be
   401. Destructive verification requires separate approval and a new disposable
   identity. No tester or existing account should be used.

### Rollback

Before activation, use Render Events → previous known-good deployment → Rollback
(`4a872fe` baseline). Keep secrets and both flags false. Recheck health, readiness
and unauthorized purchase probes. Keep compatible write guards in place. If the
rules themselves regress and **no closure has ever begun**, restore the recorded
ruleset via the Firebase Rules release API after reviewing intervening changes.
Confirm the branch/auto-deploy setting after rollback. After activation, never
revert to an unfenced writer or stop the retry worker while closures are pending.
Use a compatible known-good version or roll forward with new submissions paused,
keeping the same secret, recovery records and fences. Deletion cannot be undone.

## Access and rollout

1. Compare the actual Firebase console rules with `firestore.rules`. Merge the
   `accountClosures` check into **every** applicable client grant, including
   public leaderboard writes. Keep closure, receipt, proof and settlement
   collections Admin-only. Publish and verify the fence before enabling the API.
   The repository is not evidence of live configuration. Old clients must also
   be denied. Never roll back the fence while jobs or valid pre-deletion tokens exist.
2. Verify the existing Firebase Admin identity has `firebaseauth.users.get`,
   `firebaseauth.users.delete` and Firestore document read/list, query, transaction,
   collection enumeration, create, update and delete permissions. Test discovery
   of nested collections, including missing ancestor documents. Check that the
   single-field UID receipt/refund, Vault `closing` and pending-job indexes are enabled.
   The separate Play Publisher identity needs purchase verification only.
3. Set `PURCHASE_IDENTITY_KEY` to a dedicated secret containing at least 32
   random bytes encoded as Base64. Never put it in Android, source, logs or the
   membership key. Preserve it across redeployments; do not rotate without a
   versioned migration. Provision before accepting purchases for automatic
   recovery. Unverifiable legacy receipts require manual support review.
4. Redeploy Ktor with `SATURDAY_CHAMPIONSHIP_ENABLED=false`. Enable
   `ACCOUNT_DELETION_ENABLED=true` only after the rules and IAM checks. This
   also runs the independent restart/retry worker. Do not turn it off with
   outstanding jobs. Render free instances can sleep: completion is not timed.
   Check retries, remaining jobs and free-tier quotas before wider rollout.
5. Use the existing signed Android build’s Pencil origin for account API calls.
   Validate with a new disposable identity only after approval.
   Do not restore the old Android backup policy: mixed-owner Room, preferences
   and SDK caches cannot be filtered by Android backup. This also excludes
   guest saves from OS backup/transfer; existing on-device guest saves remain.

## Protocol

`POST /v1/account/delete` requires a revoked-token-checked Google Firebase ID
token with `auth_time` within five minutes. The caller sends `expectedUid` as
a mismatch assertion only and a fresh random 256-bit hex `ticket`. Never log
the ticket or Authorization header. The verified principal supplies the only
target. A future website can use this same signed flow; an email address, order
ID or a support form alone is not authorization.

Account deletion remains available when Saturday Championship is enabled. The
initial transaction creates the `accountClosures/{uid}` fence. Championship
registration, round, draft, submission and publication transactions read that
fence. Before publication, cleanup withdraws the entry, removes playable
evidence and retains the occupied seat. After publication, cleanup preserves
the sealed position and reward accounting but replaces the participant with a
non-identifying tombstone and removes the public identity. Championship credits
and medals are deleted with the account and are not included in paid purchase
recovery.

The initial transaction freezes writes and reserves paid value. Cleanup removes
public projections, historical competition records, private trees and wallet
data, then removes Firebase Auth and only then releases Vault recovery records.
Admin writes bypass Rules: each wallet and Vault transaction checks the fence.
`POST /v1/account/status` uses the ticket and expected UID for read-only status;
it cannot start, authorize or retry deletion. `DONE` means remote work finished.
Android separately finishes pinned local cleanup before displaying success.
Failure to read status is not success. Offline devices cannot be remotely wiped;
older installs and older OS backups may contain local copies. Never reuse
deleted Firebase UIDs. No Google account or Play transaction is deleted.

`POST /v1/challenge-vault/recover` additionally requires fresh Google
authentication and the current Play token. Publisher checks the original
obfuscated purchaser ID, product, quantity, unconsumed and purchased status.
Only a matching provider-subject HMAC on a released receipt permits rebinding.
Before deletion the original owner may explicitly verify a legacy Vault receipt
using this endpoint: fresh original UID, matching existing entitlement and receipt,
original Play account binding and live Publisher check are all required. Ordinary
polling and deletion cannot enroll an identity. After deletion, unbound legacy
receipts remain support-only.
The receipt change and new entitlement are atomic. No restore from email,
Play ownership alone, local flags or newly supplied identity evidence.
Manual review should verify original ownership independently; never request
Google credentials or accept an order screenshot as sole proof.

New verified pack credits pin a separate provider-subject HMAC even with deletion
disabled. After activation a fresh Google sign-in (within five minutes) and normal
`POST /v1/pencils` balance refresh can claim released, matching settlements once.
Only remaining paid units net of debt move. Existing free credits never migrate;
the normal starter grant is independent. Undelivered paid operations and balances
without verified provenance remain for review. A late verified reversal follows
the settlement chain, deducting paid units or recording debt, never free units.
The existing production RTDN relay is not verified by these tests; the backend
does not itself provision a notification source.

## Retention proposals — not legal requirements

| Data | Purpose and proposed disposition |
| --- | --- |
| `accountClosures/{uid}` | Active until complete; completed UID and ticket digest swept after 30 days on a running host. |
| `closureProofs` | Opaque completion bit keyed by a digest combining the random ticket digest and UID. No raw ID, ticket or profile. Needed for delayed device cleanup. Propose removal after acknowledged cleanup; currently no expiry. |
| `closedPurchasers` | Pseudonymous Play account binding and close time prevent late refunds recreating wallets. Review annually; retain while old callbacks can be accepted. |
| `challengeVaultReceipts` | Token digest, original Play binding, product, keyed Google fingerprint where available and deletion flag. No deleted UID. Retain while permanent restoration is supported; review revoked/refunded cases annually. |
| `pencilReceipts`, `pencilRefunds`, `pencilRefundsByToken`, `pencilRefundNonces` | Retain minimized digest/ID, product, counts, timestamps and disposition as applicable. No puzzle data. Keep while replay/refund risk exists; review annually. Proposed nonce expiry after the accepted replay window; do not remove unresolved events. |
| `pencilSettlements`, `pencilBeneficiaries` | Restricted paid remainder, debt, eligibility HMAC and undelivered-paid flag; after recovery retain a pseudonymous forwarding link for refund handling. The active beneficiary UID mapping is removed at its deletion. Review annually while reversals are possible. |
| Late reversal reviews, local `purchase_review` | Outstanding token digests, product, phase and time. Hold until support resolution, then propose 30 days for dispute review. No automatic cash refunds or restoration of spent/free items. |

Only the completed job sweep is automated. Approve remaining periods, settlement
workflow, support contact, operator access, provider log/backups policy and
privacy disclosures before release. Hashes and keyed fingerprints are
pseudonymous, not guaranteed anonymous. No retention period above is a
determination of statutory obligations.
