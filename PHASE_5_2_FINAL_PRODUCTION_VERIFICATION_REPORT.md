# Phase 5.2 — final production verification

**2026-12-25 · NO-GO for deployment; NO-GO for activation.** The two old
events can be cancelled with existing tooling. They remain pending. Resolve
the live Render baseline, runtime permissions and callback continuity before
shipping. No implementation change, production write, void, deploy, activation,
purchase, callback, build, push or merge was performed.

## 1. Historical production events — eligible for audited void, not yet voided

Authorized Firestore reads used field masks, collection listings and name-only
collection-group queries. Only `private` and `audit` subcollections were present
on either root. Listings were complete. No puzzle contents were retrieved.

| Production evidence | 2026-12-19 | 2026-12-26 |
|---|---|---|
| `pending / void / publishedAt` | true / false / absent | true / false / absent |
| Roster / registrations / attempts / drafts / submissions / rewards | 0 / 0 / 0 / 0 / 0 / 0 | 0 / 0 / 0 / 0 / 0 / 0 |
| Private records | paper, validation (0 rows) | paper only; validation absent |
| Audit records | prepared, validated | prepared only |
| Settlement / publication audit | absent / absent | absent / absent |

**PASS at inspection:** no pending awards or settlement obligations found.
The `events` group (including credit ledger and global medal events) and
`championshipMedals` group each returned zero documents. `Publication.kt`
derives awards from eligible roster entries and commits awards, seal and
published state atomically; there is no separate pending payout queue in this
implementation. December 26 is still upcoming at inspection. These independent
reads are not a lock; repeat the targeted precondition check before each void.

**Supported disposition:** private `Main.kt` CLI → `Events.voidUnpublished`.
Use the pinned distribution on a protected, authorized operator host, not a
public endpoint, Render start-command change or manual Firestore edit. It
exits before starting workers. No new cancellation implementation is needed.

- With all scheduling instances disabled, require `pending=true`, `void=false`,
  no seal, no publication and unchanged zero participation/obligations. The
  transaction checks pending and absence of a seal, **not emptiness**. Abort on
  drift, unexpected audit records or uncertain project/runtime identity.
- After separate written authorization only, pass `void-unpublished`,
  the exact event ID and a distinct approved incident ID (`[A-Za-z0-9_-]{4,64}`)
  as three arguments, one event at a time. Verify December 19 before December 26.
  They are separate transactions; stop on partial failure. No flag flip needed.
- The transaction preserves the root and subcollections, removes the `pending`
  field (never set it to false), sets `void=true` and creates `audit/void`
  with incident and server time. Repeating a void is a no-op; a sealed event
  cannot be voided. Verify these fields, unchanged original audit/archive,
  no settlement, no new validation/publication or award. No supported undo.
- `Events.reconcile` queries `pending=true`; `/v1/history` selects
  `pending=false`. Neither matches an absent field. `Participation.state`
  and publication check `void` via `checkEvent`; play and registration are
  rejected. Results require a seal. Direct status can still say `VOID`
  (cancelled); historical metadata is not erased. `PaperGenerator.prepare`
  reuses the archive and `createBeforeOpening` only creates a missing root.
  Never remove the root or paper. Existing `PersistenceTest` XML confirms
  void/restart, history exclusion, retained attempt, no credits and rejection.

## 2. Purchase and client compatibility

**PASS against source baseline only.** Local integration `de19f207fc5dec3353ea2b58a65a6f9dbda74eac`
was clean. `git ls-remote` confirmed master `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366`.
No authorized Render API/CLI session or live SHA evidence was available.
Do not infer the deployed revision from master, a healthy endpoint or prior
release notes. Recompare the actual deployed SHA before approving a push.

The reviewed Android billing and inventory clients, server SSV, cosmetic and
Play reconciliation implementations are unchanged versus master. `Api.kt`,
`Main.kt`, `Pencils.kt` and `ChallengeVault.kt` preserve purchase request and
response shapes; recent-auth checks use real UTC, and deletion/recovery can
coexist with Championship. Google Firebase bearer tokens are checked for
revocation and provider on protected routes. Existing API v1 JSON includes
`api:1` and `serverNow` on ordinary successful client requests.

| Flow | Contract and continuity evidence |
|---|---|
| Fast Pencil | `POST /v1/pencils/redeem` with `product,token`; `fast_pencil_5`, `fast_pencil_10`, `fast_pencil_20`. Publisher verifies a new receipt; digest, UID, pack and refund accounting prevent double credit. `free,paid,revision` and reserve/commit/delivered/cancel contracts retained. Android consumes only after fulfillment. `POST /v1/pencils` can recover released matching paid balances with recent Google auth (0–300 s); it is **not** a read-only probe. |
| Challenge Vault | `POST /v1/challenge-vault/redeem` or `/v1/challenge-vault/recover` with `token`; `challenge_vault_unlock`. Publisher rechecks ownership. `uid,product,unlocked,outcome` (`UNLOCKED`, `ALREADY_UNLOCKED`, `RECOVERED`). Android persists verified access then acknowledges, never consumes. Deleted-account transfer needs recent matching Google identity and released receipt; unbound cases require review. Preserve existing Vault release opt-in. |
| Publisher / identity | Dedicated Android Publisher scoped credential, products GET for `com.paper.sudoku`; requires purchased, unconsumed, quantity one and matching obfuscated owner/product. Keep the original purchase key, separate membership key, provider-specific bindings, wallets, receipts, debt, settlements and entitlements intact. Startup `publisher=true` proves instantiation, not Play authorization. |
| Cosmetic rewards | Google-authenticated `POST /v1/cosmetics/reward-session` with `cosmeticId` returns `alreadyUnlocked` or session details (`sessionId,adUnit,expiresAt`). AdMob `GET /v1/cosmetics/ssv` uses the unmodified signed query, not a Firebase bearer. Signature/key, unit, session, earning/delivery times, closure and transaction replay checked. Success `accepted:true,api:1`. Signed verification probes do not grant. Preserve grant and verification switches independently. |
| Refund / RTDN | **BLOCKER if relied upon.** `POST /internal/play/void` expects an authenticated normalized relay, not raw Pub/Sub. Adapter requires OIDC audience/project/service account and verified Play purchase identity; reconciliation checks HMAC, freshness and replay. Master and integrated `Main.kt` pass `playVoid` but no `playRelay`; valid-shaped requests reach `503 VERIFICATION_NOT_CONFIGURED`. HMAC alone cannot enable it. Establish the actual working alternate route or obtain approval for a separate wiring fix before replacing any functioning deployment. |

**UNVERIFIED live:** actual installed client mix, production verification,
refund delivery and SSV continuity. Prior 1.1.0/API v1 contracts are compatible
by inspection; this is not an all-version runtime result. Existing local XML:
`PersistenceTest` 11, `AccountDeletionTest` 13, `ApiTest` 8, `SettingsTest` 12,
all passed with no skips. Coverage includes recovery, anonymization and
fail-closed relay tests. Pencil, Vault and cosmetic test sources are additional
contract evidence, not fresh execution or proof of real provider delivery.

## 3. Account deletion — retained staging evidence closes the accounting gap

Read-only staging inspection matched exactly one completed closure to the
previously recorded B fingerprint. Derived the expected per-event tombstones
in memory. Both published roots contained exactly that event's tombstone
and capacity 50; neither settlement contained the original UID.

| Event | Comparison with recorded pre-deletion state |
|---|---|
| January 2 | No B award before; zero rows, total reward 0 after. Rank comparison not applicable. |
| January 9 | Sole row matched B's tombstone; `name` and `binding` absent. Position 1, 19,767 cents, 82,986 active ms, submitted 1799462093490 and reward 10,000 all unchanged. Reward sum 10,000; no other recipient. |

**PASS for retained live staging records**, independent of the synthetic test.
`History.results` projects an inactive member as `Withdrawn`; no authenticated
public API/UI observation was made after deletion. No new deletion or fixture
recreation is needed for backend approval. If display evidence is required,
use an already-authorized different Global member to view the retained January
9 result read-only in staging; expect anonymized rank 1 and the same reward.
Do not infer general multi-player behavior or Auth timestamps from this snapshot.

## 4. Outstanding operator actions only

Inspect only. Redact secret values, credentials, identifiers and request data.
No new permissions or paid shell required. Use an existing authorized operator
for runtime evidence; do not send credentials.

### Screenshots sufficient for configuration

| Dashboard → navigation | Expected evidence |
|---|---|
| [Render](https://dashboard.render.com/) → existing `paper-sudoku-production` → Events → latest **successful live** deploy → commit; Settings → Build & Deploy / Instance Type; workspace → Blueprints | URL `https://paper-sudoku-production.onrender.com`, service ID, live SHA, repository `Soprso/paper-sudoku`, intended branch `master`, Free, auto-deploy off. Confirm no Blueprint auto-sync or service replacement on push. Root context `.`, Dockerfile `./championship-server/Dockerfile`, no build/start override. Docker build runs `gradle -p championship-server --no-daemon --max-workers=2 test :championship:test installDist`; entrypoint `java … -cp /srv/lib/* paper.server.MainKt`, SerialGC, 2 CPUs, heap 32/210 MiB, direct 64 MiB, stack 512 KiB, exit on OOM. Health `/health`, readiness `/ready`. |
| [Render](https://dashboard.render.com/) → service → Environment → Environment Variables / linked groups / Secret Files; Logs → latest startup | `CHAMPIONSHIP_ENV=production`, both `FIREBASE_PROJECT_ID` and `PRODUCTION_PROJECT_ID` target `sudoku-5469d`, bind `0.0.0.0`, Render `PORT`, `ACCOUNT_DELETION_ENABLED=true`, `SATURDAY_CHAMPIONSHIP_ENABLED=false`, `CHAMPIONSHIP_PARTICIPANT_LIMIT=50`. No emulator, launcher, clock or JVM overrides. Masked presence of `GOOGLE_APPLICATION_CREDENTIALS`, `PLAY_PUBLISHER_CREDENTIALS` and corresponding mounted files, `PURCHASE_IDENTITY_KEY`, `MEMBERSHIP_BINDING_KEY`, `PLAY_RTDN_HMAC_SECRET` where used. Record existing `COSMETIC_ENTITLEMENTS_ENABLED`, `COSMETIC_SSV_VERIFICATION_ENABLED`, `COSMETIC_REWARDED_AD_UNIT_ID` unchanged. Startup expected `purchaseKey=true publisher=true deletion=true saturday=false`. |
| [Play Console](https://play.google.com/console/) → Paper Sudoku → Monetize with Play → Monetization setup → Real-time developer notifications; Products → One-time products; Test and release → App bundle explorer | Existing RTDN destination, four product IDs above, supported version range and highest used version code. Approve next unused higher code and version name before app release. |
| [AdMob](https://admob.google.com/) → Apps → Paper Sudoku → Ad units → cosmetic rewarded → Server-side verification | Dedicated unit ending `1391049117`, exact production `/v1/cosmetics/ssv` HTTPS URL without extra query parameters or redirects. |

### Authorized evidence or explicit decisions required

| Dashboard → navigation | Required result; screenshots alone insufficient |
|---|---|
| [Render](https://dashboard.render.com/) → service → Environment → Secret Files; [Cloud IAM](https://console.cloud.google.com/iam-admin/iam?project=sudoku-5469d) → IAM → actual mounted principal → Policy Troubleshooter | Privately correlate the deployed Admin identity with effective `firebaseauth.users.get/delete`, Firestore entity get/list/create/update/delete, transaction and collection enumeration access. Confirm mounted production files are readable and persistent key versions unchanged and distinct. Provide redacted pass/fail attestation, not key material. |
| [Play Console](https://play.google.com/console/) → Users and permissions → actual Publisher principal → App permissions; [Pub/Sub](https://console.cloud.google.com/cloudpubsub/subscription) → existing RTDN project → subscription → Metrics; [Render](https://dashboard.render.com/) → service → Logs | Confirm package-specific purchase lookup rights and existing successful verification, reversal processing and SSV delivery from sanitized records. Identify the deployed relay/alternate consumer and successful downstream handling; transport acknowledgement alone is insufficient. No test sends. |
| [Firestore](https://console.firebase.google.com/project/sudoku-5469d/firestore/databases/-default-/data) → `championships` → both December roots | Written authorization for the two audited voids with distinct incident references, conditional on fresh empty checks. No Console edits. Separate approval for Phase 6 push/deploy and later activation. |

## 5. Phase 6 sequence — gated, not executed

1. Capture live SHA/image, environment and key-version references, client baseline
   and rollback owner. Compare that SHA to the candidate, especially Publisher,
   relay, deletion, SSV and Docker entrypoint. Stop on unexplained divergence,
   automatic deploy/sync, missing permissions or loss of an existing callback.
2. After approval, fetch origin, check clean tree and ancestry again. If master
   moved, reconcile and review before proceeding. Push the reviewed integration
   branch first, then PR to `master` with normal protections. No force push.
   Record the exact resulting master SHA and verify its tree. Do not apply a
   Blueprint. Manual Render deployment only; stop if a push would auto-deploy.
3. Confirm **Saturday off on every instance, deletion on, capacity 50** before
   startup. Deploy the exact reviewed master SHA on the existing service via
   Manual Deploy → Deploy a specific commit. Never use an unpinned latest
   revision. Preserve existing secret files, credentials, flags and storage.
4. Verify live SHA, startup, HTTP 200 `/health` and `/ready` with API 1,
   `/v1/weeks/current` disabled (503 `CHAMPIONSHIP_DISABLED`), no reconciliation,
   functioning closure worker and no new permission/OOM failures. Observe
   existing-version traffic, redemption/recovery response compatibility,
   Publisher errors, SSV acknowledgements, duplicate/retry handling and RTDN
   backlog from normal traffic. No synthetic callback, receipt replay or
   destructive smoke test. Require evidence before rollout; silence is not success.
5. While still disabled, after explicit void approval use §1 on the pinned
   distribution. Confirm both audit records and no pending legacy roots.
   Keep disabled through client release review and availability. No activation
   bundled with deployment.
6. Under separate approval only, prefer **January 3 IST**, after January 2
   08:00 and before January 4 08:00 IST. Confirm no earlier pending/prepared
   event and verify `/v1/weeks/2027-01-09` directly after preparation (`current`
   can still preview the previous week). Free, 50 seats; registration January 4
   08:00, play January 9 08:00–22:00, validation from close through January 10,
   publication due January 11 08:00 IST. If late, stay off and replan.
7. **Rollback:** on compatibility, security, payment, worker or readiness failure,
   halt rollout, keep Saturday off and deletion on, restore the recorded compatible
   Render deploy with its original environment/key versions and verify again.
   A code rollback does not undo voids, purchases or ledger writes. Never reset
   keys, replay grants or edit event history. After activation, older master
   interlocks deletion with Championship and has different settlement cleanup:
   prefer a compatible forward fix; preserve outstanding jobs and incident evidence.
