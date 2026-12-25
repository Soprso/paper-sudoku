# Championship integration — production readiness

## December 26 IST — cancellations complete; awaiting deployment approval

Both approved production events were voided separately via the original
`Events.voidUnpublished` using a temporary local launcher. Verified the
Firebase operator identity, production project and transaction permissions.
The launcher passed short-lived credentials in memory, checked the empty
roster inside each transaction and was removed after independent REST reads.

| Event | Verified audit incident | Firestore commit (UTC) |
|---|---|---|
| 2026-12-19 | PS-PRELAUNCH-20261219 | 2026-12-25T18:40:53.386353Z |
| 2026-12-26 | PS-PRELAUNCH-20261226 | 2026-12-25T18:42:51.585400Z |

Fresh pre/post checks found zero participation, obligations, awards or seals.
Each root has `void=true`, no `pending` field and the expected new `audit/void`.
All other fields and original child update times matched. Existing archives
prevent recreation and the roots are excluded from reconciliation and history.
No deployment, activation or settings change. Earlier pending-void notes
below are historical. Next: approved fast-forward of master from `a0b10fa`
with Render On Commit, deletion on, Saturday off, new capacity default 50.

## Confirmed production baseline — December 25, 2026

Operator evidence supersedes the open Render questions below. The existing
Free Docker service `paper-sudoku-production` runs `Soprso/paper-sudoku`
`master` at `a0b10fa`, root context `.`, `championship-server/Dockerfile`,
no command override or linked groups. **Auto-Deploy is On Commit: a master
push is a deployment trigger.** Keep master untouched until consolidated approval;
do not launch a duplicate manual deploy. Do not sync the Blueprint.

Startup at 11:07:38 IST and prior entries confirm `project=sudoku-5469d
purchaseKey=true publisher=true deletion=true saturday=false`. Both credential
files are configured. Publisher construction confirms credential loading, not
a successful Play lookup. Preserve all dashboard settings, mounts and keys.
The missing limit is fine: integrated `Settings` defaults to 50 and new events
store that value. No retrofit or Render edit. The live SHA confirms the deferred
relay gap is pre-existing; SSV and reversal modules are unchanged.

The local backend `installDist` succeeded offline. The reviewed `void-unpublished`
entrypoint requires a production service-account JSON via `ServiceAccountCredentials`;
the authorized Firebase CLI operator session is not that credential. No matching
local file found. Render Shell is not required. Obtain an existing authorized
local credential path or separate authorization for a one-shot local operator
launcher using the same `Events.voidUnpublished` transaction. Never export a
Render key into chat or mint a key for this task. Both cancellations remain
pending; refresh event checks immediately before each approved transaction.

## Release execution handoff

The operator accepts the existing Play reversal limitation for this release
**provided live behavior is preserved**. No relay implementation is planned.
The December voids are approved, not executed. Keep Saturday off, deletion
on and limit 50. January 9 requires separate activation approval.

Remote master `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366` is already an
ancestor of the clean integration branch. GitHub confirms push access but
provides no Render deployment SHA. Production health and readiness returned
200/API 1. Obtain existing service deployment, environment, startup and
callback evidence before assuming parity. The Firebase CLI operator passed
project permission checks for database get and entity get/list/create/update;
this does not establish the Render principal's access. The supported standalone
CLI requires a matching Admin service-account credential, not the CLI user
session. No local production Admin file found. Verify a protected execution
host before the just-in-time event checks and separate voids below.

## Final blocker investigation · 2026-12-25

**HOLD: no production writes, deployment or activation.** The operator approved
the disposition of both empty December events, conditional on verified targets,
runtime and administrative prerequisites. No second disposition decision is
needed. Neither event has been voided. This section supersedes earlier approval
requests. Phase 5.2 staging deletion evidence is accepted; no retest required.

### Play reversal finding

- Remote master `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366` and integration
  `1abfcbf` both contain `GooglePlayVoidAdapter` in `PlayReconciliation.kt`.
  Both `Main.kt` entrypoints optionally pass `playVoid` but omit `playRelay`,
  audience, project and caller identity. There is no production implementation
  wired for the OIDC and Play reversal verification interfaces. `Api.kt`
  rejects a well-shaped `POST /internal/play/void` with 503
  `VERIFICATION_NOT_CONFIGURED`. A secret alone cannot enable this route.
  This is a pre-existing limitation, not an integration regression.
- Read-only Pub/Sub list requests in `sudoku-5469d` both returned 200: zero
  topics, zero subscriptions, no further pages. This does not exclude another
  project, a separate consumer or Voided Purchases polling. Live Render SHA,
  overrides and actual handling remain unknown. No callback was sent.
- The intended flow authenticates the caller and independently verifies the
  void, original purchase, owner and quantity before HMAC, expiry and replay
  checks and atomic `Pencils.voidPurchase`. Raw RTDN is not this signed envelope.
  Missing delivery leaves already granted `fast_pencil_5`, `fast_pencil_10`
  and `fast_pencil_20` credits, paid debt and recovered settlements potentially
  stale after Play voids, including qualifying refunds or chargebacks. It does
  not issue money refunds. Normal Publisher verification, credit deduplication,
  consumption and recovery are separate. Free credits are not reversal targets.
- `challenge_vault_unlock` is not handled by this reconciler. Online redemption
  and restore recheck Play, but rejection is not automatic removal of a prior
  entitlement or offline cache. A Vault revocation policy needs separate review.
  AdMob SSV cosmetics, Championship rewards and Future Sight are independent.
- No regression expected **if** live uses the same entrypoint and all external
  paths are preserved. Compare the actual deployed SHA, command and configuration
  first. If an external processor works, preserve it. If an existing trusted
  relay targets this route, supply verified OIDC/Play implementations and
  nonempty expected identities in the existing backend after separate review.
  If there is no source, consider bounded, checkpointed Voided Purchases
  reads on the existing host instead of new infrastructure. Require verified
  token-to-owner mapping, pack units (one Play item is not one Pencil),
  idempotency and manual review for unresolved/deleted owners. No paid host
  inherently required; verify quotas and sleep/retry limits. No fix implemented.

### Outstanding evidence and order

1. Render → existing production service → Settings, Events, Environment and
   Logs: capture live and rollback SHA, service ID, repo/branch, manual deploy
   and Blueprint linkage, Docker context/command, JVM, flags and masked mounts
   per [Phase 5.2 §4](PHASE_5_2_FINAL_PRODUCTION_VERIFICATION_REPORT.md).
   Verify the actual runtime principal and effective rights, not operator IAM.
2. Play Console → Users and permissions and Monetization setup: confirm
   package-specific Publisher lookup access, RTDN destination or absence.
   Trace the actual subscription or polling job to sanitized downstream
   outcomes. Verify AdMob rewarded unit and signed SSV continuity separately.
   Preserve all existing identities, key versions, receipts and entitlements.
   If there is no working reversal path, record the gap and obtain a risk
   decision or approval for a scoped correction before deployment.
3. Independently clear and **report** the cancellation preflight below before
   any writes. Keep all schedulers disabled. Do not wait for a Championship
   activation to cancel. The standalone operator path needs no Play relay.
4. After separate deployment approval follow Phase 5.2 §5 with Saturday off,
   deletion on and capacity 50. Require both voids before any activation.
   January 3 IST remains the preferred separately approved preparation window
   for January 9; recheck existing roots first. No push, merge or deploy here.

### Approved disposition — unexecuted operator runbook

**Stop until verified:** identify `https://paper-sudoku-production.onrender.com`
and every worker/replica. Confirm no other scheduler or reconciliation process,
`SATURDAY_CHAMPIONSHIP_ENABLED=false`, `ACCOUNT_DELETION_ENABLED=true`,
capacity 50. Verify a protected, already-authorized one-shot host and reviewed
distribution with the same code and `/srv/lib` layout. Confirm production
`CHAMPIONSHIP_ENV=production`, `FIREBASE_PROJECT_ID=PRODUCTION_PROJECT_ID=sudoku-5469d`,
default Firestore database, `CHAMPIONSHIP_BIND_HOST=0.0.0.0`, valid port,
no local launcher, clock file or emulator variables. Check matching mounted
Admin identity, existing valid membership binding key and real UTC. The
argument branch in `Main.kt` returns before HTTP, workers, Play and purchase
key initialization; do not copy service secrets or change the web start command.

Confirm the executing identity can read roots and seals, transact, update
existing roots and create audit documents. No delete access needed for void.
Immediately before **each** operation repeat Phase 5.2 §1 targeted reads,
record UTC, operator, image/SHA, root update time and sanitized original fields.
Require pending true, void false, no publishedAt, seal, prior void or published
audit, zero roster, registrations, attempts, drafts, submissions, rewards,
credit/medal obligations or validation rows. Preserve December 19's existing
empty validation and December 26's absent validation. Stop on any drift,
unknown target, live scheduler or incomplete evidence. The CLI checks pending
and no settlement, **not** the zero counts. Report preflight before proceeding.

Run only in a separate authorized execution phase. First, in the protected
runtime using the reviewed distribution:

```sh
java -cp '/srv/lib/*' paper.server.MainKt void-unpublished 2026-12-19 PS-PRELAUNCH-20261219
```

Verify the postconditions below, then repeat preflight for December 26 before:

```sh
java -cp '/srv/lib/*' paper.server.MainKt void-unpublished 2026-12-26 PS-PRELAUNCH-20261226
```

For each, record exit status and sanitized `event_void` log; independently
confirm `void=true`, `pending` **absent**, `audit/void` with matching incident
and timestamp, original paper, validation state, roster, capacity fields and
audit intact; no new awards, seal or publication. Never set `pending=false`
(published history). The preserved root/archive prevent recreation; participation
rejects `EVENT_VOID`, history excludes it, direct status may display `VOID`.
The transactions are separate. On error or lost response read back first,
stop on mismatch, never undo the first void or edit documents by hand.
An already-void retry is a no-op, so the log alone cannot prove the incident.

## Historical Phase 5.2 decision

**Phase 5.2 · 2026-12-25 · NO-GO for deployment or activation.**
[Final verification and outstanding actions](PHASE_5_2_FINAL_PRODUCTION_VERIFICATION_REPORT.md)
supersede the earlier checklists. Frozen source through `de19f20` is unchanged.

- Both December roots are pending, empty and unsealed. Existing operator-only
  `void-unpublished` supports audited cancellation without publication. Neither
  has been cancelled. Require fresh checks and explicit approval before writing.
- Retained staging evidence now confirms both seat tombstones and the January 9
  anonymized settlement with unchanged rank, score, timings and reward. Public
  rendering was not observed. No additional destructive test is warranted.
- Verify the actual Render SHA, service settings, runtime access, persistent keys,
  Publisher and callback paths. Master is a comparison baseline, not proof of
  deployment. The integrated entrypoint lacks the authenticated Play void adapter.
- Deploy only after clearance with deletion on, Championship off and limit 50.
  January 9 remains conditional on both audited voids and separate activation
  approval, preferably January 3 IST. No production changes made.

## Historical Phase 5.1 decision

**Phase 5.1 · 2026-12-25 · NO-GO for deployment or activation.**
See [Phase 5.1](PHASE_5_1_PRODUCTION_BLOCKER_RESOLUTION_REPORT.md) for the
controlling decision, commit references, evidence and single operator checklist.

- Frozen implementation `c2d17df`, release/Render configuration `00fbf80`,
  prior evidence `32b732b`. Remote master is already an ancestor. No push or merge.
- Production Firebase project, Google provider, exact live rules match and
  default indexes verified. Render runtime, effective IAM, Publisher, callback
  wiring, Play certificates and next release version still need confirmation.
- Phase 4.2 deletion completed; exact live anonymization and sealed accounting
  were not compared after deletion. Phase 4.3 focused evidence accepted.
- **Activation blocker:** production December 19 and 26 roots are pending,
  empty and unsealed. Reconciliation could publish both. Obtain a disposition
  before enabling jobs. Keep Championship off, deletion on, capacity 50.
  January 3 IST is the preferred activation day for January 9 only after
  clearance. Validation can start January 9 at 22:00.

## Archived checkpoints — superseded, not operating instructions

The following records describe earlier working trees and blockers.

Branch `release/championship-integration`, HEAD
`000a8b750c31c95afb84a0f08cfb2f4798e6effa`. Working tree: 20 modified,
13 untracked files including reports, none staged. The installed
APK includes uncommitted work and is not reproducible from HEAD alone. No staged
changes, push, merge or deployment. Actual deployed SHA is unverified.

- Phase 3 integration and 4.1 audio approval retained. Approved startup, Future
  Sight and Fast Pencil lock included. Staging credits require debug package,
  staging project and authenticated UID. Release provides no Sight inventory;
  no purchase UI or billing product was added.
- Phase 4.2: authenticated fixture-B deletion passed end to end, including
  closure, cleanup, Auth-last deletion and local sign-out. See
  `PHASE_4_2_AUTHENTICATED_ACCOUNT_DELETION_REPORT.md`.
- Phase 4.3: see `PHASE_4_3_CAPACITY_AND_CONCURRENCY_REPORT.md`. No Render
  throughput claim. Clock and existing lifecycle reports preserved.

## Regression evidence

`PHASE_7_4_4_7_4_5_CHAMPIONSHIP_LIFECYCLE_RETEST_REPORT.md` documents four
server receipts (29.43, 29.53, 59.30, 79.41), start-on-selection timing,
validation before publication, rank 1 at 197.67, one 10,000-credit entry and
Grand Champion medal, stable after restart and repeated reads. The current
January 9 sealed row agrees. `CHAMPIONSHIP.md` records emulator draft/restart,
lost-response and settlement-retry coverage. Current client tests include
restored drafts, timer/revision handling, lost responses and award handling.
`PHASE_3_RELEASE_INTEGRATION_REPORT.md` records prior flag and API checks;
no production flag behavior was exercised. The open regression risks are live
closure, release endpoint configuration, owner-specific local cleanup including
Sight receipts, and preservation of both event rosters and sealed accounting.

## Sequence after the identity gate

1. Operator selects only B in staging Profile. Reverify identity, complete
   recent Google verification, verify live closure and compare both events.
2. Run isolated Phase 4.3, then finalize Phase 5 checks. Review and pin the
   complete source including untracked files before any deployment decision.
3. Manual dashboard gates: Render revision, service environment, production
   project, required secret bindings and Publisher credentials, feature flags
   initially off and capacity 50; Firebase project, rules and indexes. Verify
   release package/signing, HTTPS origins, no test clock, credits or debug code.
4. Only after separate authorization: deploy the pinned backend with features
   off, verify health and readiness, validate client compatibility, then review
   deletion and Championship activation separately. No activation authorized here.

## Latest checkpoint update

Fixture B was reverified exactly and safely, but Phase 4.2 could not resume:
Profile reports B while Settings reports signed out and hides Delete Account.
No destructive request was issued. No `PaperVerification` log was generated.
The required manual step is to restore the app’s consistent signed-in Settings
state and, if Credential Manager appears, select only fixture B. Phase 4.3
focused server tests passed for Persistence, API, Settings and AccountDeletion;
no live load was run. A full standalone test invocation separately exposed one
existing unrelated Championship clock/deadline failure, so this remains a
checkpoint rather than a final GO.

**Decision remains NO-GO.** Production readiness cannot begin until the
read-only production configuration gates below are verified against the
deployed service.

The auth-state correction compiled, passed focused tests, and was included in
one installed staging APK (`b3f78b9ac1d6ef38f5b8bc704d0209fc3508efb5f48ed16198a728766363b9f8`).
The corrected Settings destination now observes the authoritative repository,
but physical process recreation currently shows the app genuinely signed out.
This requires manual fixture-B sign-in before deletion can resume. Phase 4.2:
**NOT TESTED live**. Phase 4.3 focused concurrency: **PASS**. Deadline
boundary: **PASS after test-fixture correction**. APK/install: **PASS**.
Overall release gate: **NO-GO** pending authenticated deletion and final
identity/session persistence verification.

Latest physical verification: the corrected auth gate now reports both profile
and Settings owner state present, and Delete Account is visible. Credential
Manager launches, but fixture B is absent from its picker; it was cancelled
without choosing an unrelated account. Phase 4.2 remains **BLOCKED at manual
Credential Manager selection**, with no deletion mutation. Overall status is
still **NO-GO**.

## Final Phase 4.2 and read-only Phase 5 checkpoint

The stale physical checkpoints above are superseded by the completed
fixture-B run. The expanded Credential Manager flow selected only
the designated fixture. Reauthentication, forced refresh,
accepted deletion request, closure processing, Auth deletion, cleanup and
local sign-out passed. Both January event roots retain capacity 50 and one
reserved roster seat; fixture-B registration, attempt and draft documents were
removed. No unrelated account was selected; independent before/after data
for unrelated accounts was not captured.

Read-only Phase 5 assessment: **INCOMPLETE / NO-GO**. The repository manifest
still declares a development environment with Championship disabled, and no
deployed production revision or runtime configuration was inspected. Production
Firebase rules release, indexes, IAM, Admin credential, Publisher credential,
purchase identity, HTTPS origin, feature flags and release APK/signing remain
unverified. No production mutation, deployment or activation was performed.

The detailed Phase 5 evidence and manual checklist are recorded in
`PHASE_5_PRODUCTION_READINESS_REPORT.md`. Production `/health` and `/ready`
both returned HTTP 200, but this does not establish the deployed SHA or
effective configuration. Phase 6 remains blocked pending the listed manual
Render/Firebase checks and clean source integration.
