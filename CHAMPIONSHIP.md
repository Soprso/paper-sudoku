# Saturday Championship — trust boundary and rollout

**LOCAL IMPLEMENTATION VALIDATED — PRODUCTION DEPLOYMENT DEFERRED.** See [server operations](championship-server/README.md)
and the [versioned API](championship-server/API.md). The Ktor host, Admin adapters and
reconciliation are implemented. Android includes a gated HTTPS client, contest
board and encrypted journal. Both default variants show rules and a local
calendar preview. Do not enable official play based on this build.
The release APK excludes the `championship` JVM service. The debug variant compiles
the same reducers for an isolated simulation only. Its results have no authority.

### Development milestone closure

The zero-cost local validation milestone completed on 2026-12-20. No hosting,
cloud billing, production Firebase project, production rules, real player account
or Google Play publication was used.

Passing automated tests:

| Suite | Tests |
|---|---:|
| `:championship:test` | 13 |
| `:championship-server:test` | 50 |
| Android championship client tests (`ChampionshipClientTest`, `ContestDraftTest`, `ClientScenarioTest`) | 14 |
| Firestore rules emulator suite | 5 |
| **Total** | **82** |

The JVM suites and Android tests were run with:

```sh
./gradlew --offline :championship-server:test :championship:test --console=plain
./gradlew --offline :app:testDebugUnitTest \
  --tests '*ChampionshipClientTest' \
  --tests '*ContestDraftTest' \
  --tests '*ClientScenarioTest' --console=plain
./gradlew --offline -p championship-server \
  test :championship:test installDist --console=plain
```

The Firestore rules suite uses only the local emulator and the demo project ID:

```sh
DEPS=$(mktemp -d)
npm install --prefix "$DEPS" --no-save --no-package-lock \
  @firebase/rules-unit-testing@3 firebase@10
NODE_PATH="$DEPS/node_modules" \
  node --test tools/firestore/sync.test.cjs
rm -rf "$DEPS"
```

Start the emulator first with Firebase CLI, using no credentials:

```sh
firebase emulators:start --only firestore --project demo-paper-sudoku
```

In another shell, reproduce the complete isolated two-week rehearsal:

```sh
./gradlew --offline --no-daemon -p championship-server \
  rehearseChampionship --console=plain
```

The rehearsal uses Firestore at `127.0.0.1:18787`, synthetic identities,
controlled time, and a disposable `championshipRehearsals/test-<UUID>` subtree.
It passed paper preparation, registration, four-round play, drafts, restart
recovery, lost-response recovery, idempotent submissions, incorrect submissions,
withdrawal, validation, ranking, publication, credits, medals, settlement retry,
duplicate-award prevention and preparation of the next event.

Known validation limitations remain:

* Docker image/runtime validation is pending because the current user cannot
  access the local Docker socket. The Dockerfile itself remains unchanged.
* Physical Android championship validation remains outstanding; no device was
  connected during this milestone.
* Server RSS, cloud-provider behavior and concurrent capacity at 100 participants
  remain unverified. The documented 100-registration limit is an operational
  pilot bound, not a measured capacity guarantee.
* The server accepts a valid client-supplied IANA timezone. Extreme valid zones
  can create approximately a 26-hour difference in registration closing instants.
  The deadline is frozen at registration, and round timers remain server
  authoritative. Resolve this fairness concern before official play.
* A reliable zero-cost always-on host has not been established. Render Free may
  sleep during an active round, so production deployment remains deferred.

Future deployment still requires approved always-on hosting, isolated staging,
restricted credentials, deployed-and-compared rules, monitoring, resource/load
validation and physical Android acceptance. No production Firebase changes are
part of this milestone.

## Android client and staging gate

`app/build.gradle` accepts separate `championshipDevelopmentOrigin` and
`championshipProductionOrigin` Gradle properties (HTTPS origin only, no path,
credentials or trailing slash). Both default to empty. Debug additionally requires
`championshipDevelopmentEnabled=true`; release is hard-disabled in source even
when an origin is supplied. There is no user-facing switch. After separate approval,
pair a reviewed development endpoint **only** with the corresponding staging
Firebase Android configuration, Google sign-in client and signing fingerprint.
Changing the origin does not change the Firebase project. Never point a build
using production Firebase sessions at a test host.

* `ChampionshipDestination` uses the existing guide. Guests request only the
  current or selected event. Signed-in users get `/me`, eligibility and a
  server-read Global alias before explicit registration. The registration POST
  accepts only the IANA zone and paper version; the server freezes the name.
  `/registration` checks ambiguous registration outcomes. Withdrawal is permanent.
* The ViewModel starts one slot and reloads `/me` for its clues, timer and
  optional checkpoint. `ContestPlay` shares the sandbox's keypad and confirmation
  dialog. Dirty drafts save every 45 seconds while playing, on request and best
  effort on pause/back. A stale revision requires explicit discard/reload.
  Only acknowledged checkpoints survive loss of the process. A countdown is
  recomputed from `serverNow`, the deadline and elapsed realtime, never wall time.
* `ChampionshipApiClient` uses platform HTTPS on IO, no redirects or response
  cache, 15 s connect and 70 s socket read timeouts, a coroutine deadline of
  90 s and a bounded response. Protected calls obtain an ID token for the
  expected account and force refresh once on 401. No request logging. Sign-out
  or account changes cancel screen work and clear visible state; a dispatched
  operation can still commit as the original user.
* The paper, receipts, history, personal and public results, credit pages and
  medal pages are server snapshots. No polling of standings. The history list
  comes from published events only. Weekly points never update gameplay stats;
  history is informational, not another source to add to the credit projection.

### Durable submission recovery

`SubmissionJournal` stores one AES-256-GCM record per origin/UID/event/round
under `noBackupFilesDir/contest-v1`, using hashed paths bound as authenticated
data and an Android Keystore key. Files contain the owner, event, paper version,
round, UUID key, creation time (diagnostic only) and state. Pending records include
the exact 81-digit grid. Before HTTP dispatch the encrypted temporary file is
synced and atomically renamed. An unreadable journal fails closed. Do not reset
it to work around a keystore error. Tokens and solutions from the host are never
persisted here.

On reopening the championship, sign in as the original owner. The guide lists
outstanding records including prior weeks. Current-week recovery checks server
state before editing. `/me` may already contain a receipt; otherwise check the
receipt endpoint. Only `404 NO_RECEIPT` plus an active attempt permits an
explicit same-grid, same-key retry, with both checks repeated. No background
repost. A durable receipt replaces the answer and is removed on acknowledgment.
Repeated confirmed expiry replaces the answer with a non-retryable marker;
a delayed receipt still takes precedence. Ambiguous failures retain the request.
After reinstall or keystore loss, use the original account's server attempt,
receipt and saved draft where available. Unsent device-only edits, keys and
grids cannot be reconstructed by the service.

## Local developer testing

Use **Global → Weekly Contest → Developer testing** in a debug build. There is no
production test route. `src/debug` contains the panel and its entire storage adapter;
`src/release` renders only the guide. No Firebase, account, Room, DataStore, scheduler
or payment interface is used by the sandbox. Test IDs have a `test-` UUID namespace;
the official host must derive the date ID internally, never take an arbitrary key
from a client. Avoid copying real data or secrets into debug builds.

1. Create a test championship. This generates and verifies four real grids off the UI thread.
2. Review the rules, select an IANA zone and register Test Solver. Or start the
   championship first and register late. No timer runs until a puzzle starts.
3. Choose normal, 30 or 60 seconds, then a grid. The accelerated clock rate is
   calculated from that grid's full allocation and also advances other started timers.
   The expiry control jumps to the deadline. Enter a complete solution manually and
   submit; there is no pass, reveal or solve button.
4. Close worldwide, validate on simulated Sunday, then publish on simulated Monday.
   The single test participant ranks first only after four verified solves.
   A receipt is only an in-memory value; it never modifies lifetime score.
5. Creating another event keeps previous test summaries for this panel session.
   Reset discards this panel's drafts, notes, event and test history. Leaving the
   navigation entry permanently or killing the process may discard the sandbox.
    This interactive simulation does not use a live identity or persistent store.

**Submission tests:** Fill all cells, then confirm permanently or keep playing.
Cycle **Test connection** before confirming to drop a request or lose the response.
Check the stored receipt first; only an unreceived, unexpired grid is retried.
Reopen a locked result from the paper. **Run isolated submission checks** uses
a separate disposable paper and a solver only for that paper. It tests incorrect,
correct, incomplete, modified-clue, duplicate, replay, lost reply, expiry and closure
cases without reading or filling the interactive grid. It also runs the real
Android repository against a fake transport, synthetic identities, an ephemeral
AES key and a disposable cache directory to test token refresh, client recreation,
account isolation and lost-response recovery. **Preview championship medals**
renders locked cards and repeated podium finishes using presentation-only labels.
No preview creates a medal document or modifies the player's achievements.

## Hosting boundary

This repository targets Render Free with an external JVM using Spark. There is no
deployed trusted compute service in this change. The reported deployment is Phase 2; compare the live
rules in Console against `firestore.rules` before any release. Local source does not
prove what is deployed. The current app is allowed to change its own private statistics.
Global checks a public score against that private snapshot; it is not proof of a solve.

Firestore rules can reject writes, bind a path to `request.auth.uid`, compare
`request.time` with a stored deadline and constrain atomic changes. They cannot run
scheduled jobs, classify puzzles, arbitrate an entire leaderboard, or pay winners.
Never distribute Admin credentials, solutions, seeds or payout capabilities in the APK.

1. **Always-on alternative:** an operator-controlled JVM host with HTTPS,
   synchronized UTC clock and cron. Use Firebase Admin SDK for token verification and
   Firestore transactions. Keep the Firebase project on Spark subject to quotas. This
   requires an actual host, service identity, secure credential provisioning, maintenance,
   logs, retry alerts and a decision about hosting costs. No such host was supplied.
2. **Managed alternative, approval required:** Cloud Run JVM service and authenticated
   Cloud Scheduler trigger, or Functions with scheduled execution. Linking billing
   upgrades Spark to Blaze. No-cost allowances do not cap spending: compute, network,
   builds, storage, scheduler and Firestore operations can be charged. Use one
   reconciliation job, bounded instances, budget alerts and application rate limits.
   [Plans](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans) ·
   [Scheduled functions](https://firebase.google.com/docs/functions/schedule-functions).

No billing changes, new hosted resources, keys or live data are needed to run the tests.

## Library and calendar

* `ChampionshipWeek` uses the **Saturday date in Asia/Kolkata** (`YYYY-MM-DD`) as
  immutable event ID. Opening is 08:00 there. Compute closing with the registered zone's
  `nextOrSame(SATURDAY)` from the local opening date at 22:00. No device offsets.
  For 2026-12-19, opening is 02:30Z, Los Angeles Friday 18:30 and closing Sunday
  06:00Z. `Paper.validationAt` takes the latest closing across the server's IANA
  registry (Sunday 10:00Z for that event). Persist this cutoff, the allowed zone
  definitions/deadlines and version at preparation. Pin the time-zone database for
  the event. Monday release is 08:00 **India time**, displayed in each viewer's zone.
* `RegistrationService` accepts explicit registration once a paper is prepared,
  including after opening, strictly before that participant's Saturday 22:00.
  Validate the IANA identifier, snapshot the Global alias and persist the derived closing
  instant, verified Firebase UID, event/version, membership generation and acceptance.
  `RegistrationStore.registerOnce` must atomically check the event/UID registration,
  withdrawal tombstone and existing attempt, even after an app reinstall or account
  change. Never delete or reuse a withdrawn registration. Retry by reading `/me`.
  Registration never alters allocation or postpones closing. Compare the current private Global member ID
  **and Firestore createTime** with the enrollment binding every operation. Generate
  an opaque, event-scoped binding (e.g. HMAC over both and event ID). Withdrawal
  forfeits unfinalized eligibility; a recreated membership cannot resume or start
  again. Preserve private progress, final rank and receipts; redact historical names
  after withdrawal. Rejoining does not duplicate payouts.
* `PaperGenerator.prepare` uses secure random seeds, Classic `SudokuGenerator`,
  independent `SudokuSolver` solution counting and exact technique classification.
  It rejects incomplete, duplicated, ambiguous or mislabeled papers. Use an immutable
  create-only `PaperArchive` transaction before opening; concurrent losers read the
  winner. Archive the four grids, SHA-256 paper version and engine revision privately.
  Reconstruct unique answers against that revision on load, not a later classifier.
  Never derive seeds from a predictable week ID. Reveal only the selected clues
  after the start transaction commits.
* Run reconciliation hourly and at release boundaries. Prepare next Saturday at
  least 48 hours ahead; retry failures with bounded backoff, alert on missing papers
  or late validation. If opening passes without a complete paper, mark unavailable,
  never publish late or replace it. Catch up missed validation and settlement jobs
  in event order. No client WorkManager clock or administrator-generated weekly paper.
* `ChampionshipService` handles start/resume, submission and receipt recovery. Each timer spans
  `[startedAt, min(startedAt + round limit, participantClose))`. A started timer
  never pauses. Switching away does not stop any started timer. Solved, incorrect and expired
  rounds are terminal. Expiration is derived on reads; no background ticker is needed.
  A late start has less time and a proportionally lower maximum bonus.
* The server captures the complete request's arrival time in milliseconds once
  before Firestore retries, then injects a fixed clock into the service. Bonus in cents
  is `(base * 100 * floor(remainingSeconds) + allowedSeconds / 2) / allowedSeconds`
  with integer division, capped to the base. Half up once per round. A correct
  on-time solve with less than one second left still earns its base. At the deadline
  it earns zero. Easy 72s → 16.80, Medium 180s → 36.00, Hard 300s → 48.00.
  Four instant solves → 20,000 hundredths. Never add these points to normal games.
* Only after worldwide closing, `Paper.validate` rebuilds accepted results from private records. Compare total
  cents descending, sum of solved intervals in milliseconds ascending, latest
  accepted submission instant ascending, then event-scoped opaque ID ascending
  for an exact tie. Incomplete scores are private; they have no
  official qualifying position. Published projections contain only position, alias,
  existing Global grade, cents, completion count and viewer-relative self flag.
  Even trusted grid checks cannot prove a human solved it without outside help.

## Host API and storage (not deployed)

Verify Firebase ID tokens, issuer, audience, expiry, revocation, and Google provider;
derive UID exclusively from the verified token. Use TLS, strict JSON schemas rejecting
unknown fields, rate limits and bounded request sizes. There are no HTTP scheduler
or admin routes. Use a restricted host service account and secret manager or
workload identity; Admin calls bypass rules. Never log grids, tokens or account IDs.

See [API.md](championship-server/API.md) for exact paths, types, errors and retry semantics.

Use a single Firestore transaction per accepted operation. Check the event, binding,
frozen eligibility and attempt under the same transaction. Reject invalid format,
altered clues and late requests. An on-time clue-preserving full grid is final **even
when incorrect**. Store the private grid, key, server timestamp, verdict and receipt
atomically. Only return `SubmissionResult` (round, verdict, submission instant, whole
seconds remaining and score), never error positions or answers. A retry with the
same key and payload reads the original receipt even after expiry. A different key
or payload cannot replace it. Reject later draft writes. On confirmation the Android
transport durably journals the frozen request scoped to UID/event/version/round
before dispatch. On recreation read authoritative state before enabling input;
recover a committed result, show expiry, or permit retry of the exact request while
active. Never mint a fresh key on a timeout. The sandbox models the journal in
memory only. Capture the dashboard `serverNow` at response.
The Android `ContestCountdown` is a conservative display estimate using monotonic
elapsed time and a fresh server sample after process death, reboot or foregrounding.
No pause or local result acceptance. The championship ViewModel uses `ContestDraft`
with Classic `SudokuBoard` only, mistake/conflict/highlight and hint props disabled.
Do not instantiate normal `GameViewModel`, `PlaySession`, solver, automatic notes,
completion rewards or hint UI. Keep drafts keyed by UID/event/version/round. Clear
in-memory state on account change. Permit local edits during an outage only for
already-open, unconfirmed grids. Server receipt before expiry is mandatory; show failed submissions
explicitly. Only the debug simulation exposes a contest board.

Server-only paths:

```
championships/{event}                         schedule, phase, version, sealed revision
championships/{event}/private/paper           immutable grids, frozen deadlines and engine revision
championships/{event}/registrations/{uid}     create-only registration or permanent withdrawal tombstone
championships/{event}/attempts/{uid}          frozen enrollment, four timers and solves
championships/{event}/drafts/{uid}            private edits per round, revisions
championships/{event}/private/validation      private Sunday snapshot
championships/{event}/private/settlement      final rows and payout marker
championships/{event}/audit/{action}          prepared, validated, published or void
users/{uid}/championship/credits              server-only cumulative credits
users/{uid}/championship/credits/events/{id}  one receipt per event
```

The pilot bounds the roster at 100 registrations, uses the domain comparator in
memory, and pages the immutable final snapshot by bounded offset. No live listeners,
rank polling or participant progress feeds. Recheck membership at validation and
release; Phase 2 clients can withdraw directly. `ResultArchive.history` requires
both Monday 08:00 IST and the committed publication marker. Return only redacted
entries to clients. Keep dated results available independently of the current week.

## Validation and lifetime-credit migration

Sunday, after the last zone closes, revalidate every attempt and current enrollment.
Fail closed on corrupt records, pass eligible sorted entries through `officialResults`,
write private staging results atomically, and seal only after a complete scan.
Revalidate membership before release; if eligibility changed, rebuild the affected
snapshot and podium before sealing. Never expose a partial snapshot as final.
On Monday `MondaySettlement` requires a sealed validation result, including an explicit
empty podium if appropriate. Implement `SettlementStore.settleOnce` as one Admin
transaction reading the marker, sealed podium, membership generations, existing receipts
and totals before writing. Create at most three unique receipts (+10,000/+5,000/+2,500),
increment each private credit total once and mark finalized atomically. Return saved
receipts on retries. A conflicting receipt without a matching marker is an incident;
fail closed. Resolve named historical displays at read time.

**Medals:** The same publication transaction must create the separate, immutable
`users/{uid}/championshipMedals/{Saturday}` record and `globalMedals/{publicId}/events/{Saturday}`
projection for each validated podium member. Both contain only `place` (1–3) and
`awardedAt` (epoch milliseconds). Create/reserve the parent `globalMedals/{publicId}`
in the same transaction to prevent ID reuse. Use the current verified Global ID,
not the private event binding. Reject conflicting records. Never update gameplay
points, ordinary badge IDs or credit totals for a medal. `MondaySettlement` derives
the three medal types alongside the unchanged credit list, only for calendar IDs.
The date document key preserves repeat wins and prevents duplicate awards. No
documents are visible before publication. Owner reads require the matching account;
public reads follow existing Global membership/profile visibility. Withdrawal hides
the public projection. A future Admin reconciliation must republish private history
under a verified new Global identity when rejoining. Android reads server snapshots
only; do not enable awards before deploying and testing the rules and Admin writer.

**Local credit migration (requires coordinated rollout):** Phase 2 `meta/statistics.totalScore` is
client-recomputed gameplay only. Keep it that way. A new server-owned credit total
must be added exactly once in the public publication contract and the account-scoped
Profile/grade/achievement calculation. Do not upload that combined value back as the
gameplay baseline. Update Phase 2 `validPublication` and its Android transaction in
lockstep to require gameplay plus server credit, with a missing credit document worth
zero. Permit only narrowly scoped owner receipt reads via the API. During settlement,
also update an existing public score from the current baseline plus new credit; never
recreate withdrawn entries. Decide old-client rollout/version gating and whether
statistics reset retains earned receipts (recommended: retain). Keep guest claims
separate. Existing gameplay totals remain self-reported and cannot prove honest solves.
The owner-only `championshipSummary/current` projection exposes the cumulative total
without making ledger documents client-readable. See the server README for consumers.

## Verification and deployment gates

Local JVM/Robolectric checks use a fake token source, injected transport and
temporary AES keys, not a device or a Firebase project. To exercise just the
client and debug-panel regression cases:

```
./gradlew :app:testDebugUnitTest --tests '*ChampionshipClientTest' --tests '*ClientScenarioTest'
```

Run the full suite before inspecting APK boundaries:

```
./gradlew :championship-server:test :championship-server:installDist :championship:test :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
python3 tools/check_championship_variants.py
node --check tools/firestore/sync.test.cjs
```

`firestore.rules` explicitly denies SDK reads and writes under both reserved trees;
Phase 2's catch-all already denied them. No new composite indexes, public permissions
or Firebase changes are necessary for the guide. Review the full live rules diff.
With the prerequisites in `tools/firestore/README.md` and test dependencies on
`NODE_PATH`, run:

```
firebase emulators:exec --only firestore --project demo-paper-sudoku "node --test tools/firestore/sync.test.cjs"
```

Rules include the score projection migration and are not deployed. Test the Admin
adapters, API, scheduling, withdrawal and credit migration before enabling payouts.
Verify Android networking, Keystore and gameplay in staging. Test real concurrent transactions, retries after lost
responses, revoked credentials, membership deletion/recreation, deadlines during network
partitions, quota failures, partial validation and crashed payout jobs in staging.
The in-memory tests prove library behavior, not production authorization or durability.
