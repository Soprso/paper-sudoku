# Paper Sudoku · Championship service

[Phase 3D staging setup, isolated rehearsal and approval gates](STAGING.md)

Local Phase 3B host with a gated Phase 3C Android client. There is no deployed service, production connection
or official Android play in this change. [HTTP contract](API.md) · [Domain and
rollout](../CHAMPIONSHIP.md). **Starting the real application can write papers
and settle overdue events.** Only run it against an explicitly approved project.
The automated tests use no credentials, external database, Android device or server account.

## Development milestone status

**LOCAL IMPLEMENTATION VALIDATED — PRODUCTION DEPLOYMENT DEFERRED**

On 2026-12-20, the local milestone completed with 82 passing tests:

* 13 championship domain tests
* 50 championship-server tests
* 14 Android championship client tests
* 5 Firestore rules emulator tests

The complete two-week local rehearsal also passed:

```sh
./gradlew --offline --no-daemon -p championship-server \
  rehearseChampionship --console=plain
```

Run it only after starting the local Firestore emulator with the documented
demo project:

```sh
firebase emulators:start --only firestore --project demo-paper-sudoku
```

The rehearsal uses synthetic identities, controlled time and a disposable
`championshipRehearsals/test-<UUID>` subtree. It does not contact Firebase
projects, use production credentials or issue real rewards. It covers two event
weeks, including preparation, four-round participation, drafts, restart and
receipt recovery, incorrect and duplicate submissions, withdrawal, validation,
ranking, publication, credits, medals, settlement retry and next-event
preparation.

Docker validation remains pending because the current user cannot access the
local Docker socket. Physical Android validation, measured server resource
requirements and measured 50-participant capacity also remain outstanding.
The accepted client-supplied timezone remains a future fairness issue; valid
extreme zones can change the registration deadline by approximately 26 hours.
No competition rule was changed.

Render Free or another sleeping/free host is not considered suitable for an
active timed competition. Until a reliable zero-cost always-on deployment is
established, official production participation must remain disabled.

## Build and separation

From the repository root with Java 21:

```sh
./gradlew -p championship-server test :championship:test installDist
```

This standalone Gradle settings file resolves only JVM modules from Maven Central.
The repository's ordinary Gradle build also accepts `:championship-server:test`
and `:championship-server:installDist`. The executable distribution under
`championship-server/build/install/championship-server/` includes the application
launcher and runtime libraries; neither the plain domain JAR nor server JAR alone
is a self-contained HTTP executable. No Android Gradle plugin, Android SDK or
google-services.json is required by the standalone build. The Dockerfile uses
the repository root as context and the same standalone build. The allowlisted
context excludes the Android UI, debug panel, configuration and local files.

After review, a local container build would use
`docker build -f championship-server/Dockerfile -t paper-championship .`.
The image runs unprivileged and stores no authoritative data locally. Verify the
secret file is readable by the runtime UID, never bake it into the image. The
Java heap limit is 210 MiB; direct buffers, thread stacks, metaspace, JIT,
Firebase gRPC and JVM native memory are additional. Measure total RSS, GC, API
latency and cold start on a real 512 MB instance before declaring capacity.

```
Android Firebase session ──HTTPS──> Render TLS edge ──> CIO / Api.kt
                                                         │
                            Firebase Admin verify(token, checkRevoked=true)
                                                         │
                  Events / Participation / History / Publication
                                  │             │
                          :championship    Database / Records
                                  │             │
                      startup + wake + timer    Firestore (Spark)
```

## Configuration

| Variable | Requirement |
|---|---|
| `PORT` | Render supplied; default 8080; bind 0.0.0.0 behind HTTPS only |
| `CHAMPIONSHIP_ENV` | `development` (Blueprint default) or `production` |
| `FIREBASE_PROJECT_ID` | Target Firebase project ID, also the accepted token audience |
| `PRODUCTION_PROJECT_ID` | Independently pinned real project ID; must match only in production |
| `GOOGLE_APPLICATION_CREDENTIALS` | Absolute path to server-only service account JSON, e.g. Render secret file `/etc/secrets/firebase-admin.json` |
| `MEMBERSHIP_BINDING_KEY` | Secret base64 encoding of at least 32 random bytes, separate per environment; stable across deploys |
| `CHAMPIONSHIP_PARTICIPANT_LIMIT` | Optional validated capacity for newly prepared events; defaults to `50`, supported range `1..1000` |

Use different projects, identities, key material and databases for development
and production. The service rejects a mismatched service account project, development
targeting the pinned production ID, demo production IDs, and emulator-host variables.
Guard the production project pin in deployment permissions. Do not copy production
accounts or secrets to development. The isolated Android sandbox has no write path
to this service. Only calendar Saturday IDs are accepted, never `test-` IDs or
user-selected seeds. No mock auth or test endpoint is packaged.

Admin bypasses Firestore client rules. Restrict a dedicated identity to the
approved project/database. Review `roles/datastore.user` as a starting point;
prefer a custom role with only required database metadata, query/read, create,
update and transaction permissions (no deletes, indexes, IAM, billing or project
administration). Revocation checking needs Firebase Auth user-read permission
(`firebaseauth.users.get`, review Firebase Auth Viewer or a narrower custom role).
Validate the exact grant in staging. Firestore IAM is **not** a collection ACL:
compromise may affect other application documents. Restrict Render dashboard,
deploy and secret access. Audit access, enable MFA, rotate credentials, revoke
old keys and review provider log retention. Do not rotate the membership HMAC
secret in place: it would invalidate registrations and historical name bindings.
Plan a versioned transition retaining old verification keys first.

No HTTP job/admin surface. Structured stdout logs contain route templates,
durations, job status and error classes only. No bodies, UID, solutions, bearer
tokens or keys. Keep reverse proxy request logging free of credentials and
avoid logging query values. `/health` performs no network read or scheduled work;
`/ready` performs a cached dependency check. Owner monitoring is independent.
Do not rely on monitors to prevent sleep.

## Storage and guarantees

`Database.kt` maps the domain to Firestore server transactions. All transaction
reads precede writes. Native retries rerun deterministic operations against fresh
documents. An independently captured complete HTTP request time (millisecond UTC)
is fixed across transaction retries. Another HTTP attempt has a new arrival time:
only a committed identical request is guaranteed its original result. An ambiguous
timeout is never proof a transaction rolled back. Check the stored receipt.

All new private records use `schema:1`. Dates in paths are ISO Indian Saturdays.
Existing Global membership, profile, statistics and two-field medal documents
retain their original formats. The following paths are relative to `championships/{id}`:

| Path | Contents |
|---|---|
| root | version, opening, worldwide close, release, pending/validated/void flags, bounded roster |
| `private/paper` | engine 1, grids, version digest and frozen IANA→epoch-ms closing table |
| `registrations/{uid}` | UID, HMAC of event/UID/Global ID/Firestore creation generation, alias, zone, frozen cutoff, registration time, permanent withdrawal; deletion replaces the alias and withdraws pending entries |
| `attempts/{uid}` | frozen enrollment, version, map keyed by round; each includes start/deadline and optionally private grid, idempotency key and immutable response |
| `drafts/{uid}` | per-round optimistic revisions, editable grids and manual notes; never official evidence |
| `private/validation` | private Sunday validation stamp and ordered eligible rows |
| `private/settlement` | immutable Monday result rows and release marker; deleted published participants use stable non-identifying tombstones while positions and rewards remain |
| `audit/{prepared,validated,published,void}` | create-only transition evidence |

The archive persists unique grids instead of duplicating solutions. `Paper.verify`
rechecks version, unique solutions and classification on load; the in-process cache
is discardable. Engine 1 and its classifier must remain available for archived
papers. The new frozen closing table prevents a host tzdb update between
preparation and restart from moving a registration deadline. Validate JVM clock
synchronization and timezone data before use.

New events default to **50 registrations per week, including withdrawals**.
Older events without an explicit capacity retain the legacy 100-seat
interpretation. This is an operational guard, not a benchmark. Registration
updates one shared roster; burst joins contend there. Each normal play
transaction reads the event, membership, registration, closure fence and one
private attempt; it does not write the shared event. Sunday/Monday snapshots
are bounded by the event's frozen capacity. Revalidate all evidence, closure
fences and active memberships on Monday before writing one atomic publication,
including empty podiums. Invalid evidence fails closed for operator
investigation. Do not raise the default without load, payload and index
testing, a sharded roster and resumable validation.

### Event-aware account deletion

Account deletion creates `accountClosures/{uid}` in the same transaction that
freezes paid-account operations. Championship transactions read that document,
so a closure established before publication excludes the participant from both
validation and settlement. A pending registration is marked withdrawn, its
seat remains reserved, and drafts/attempt evidence are removed. A sealed
publication is never recalculated: its position and reward remain in the
private settlement, but the participant row and roster entry are replaced by a
stable tombstone and identifying fields are removed. User-owned credits and
medals are deleted with the account; they are not transferable or recoverable
through Fast Pencil or Challenge Vault recovery.

Cleanup is checkpointed and retryable. Firebase Auth deletion is still the final
step. A restart can resume any pending closure without recreating championship
records or paid entitlements.
Queries use document IDs and the pending flag; verify deployed index settings.

Global/Achievements integration:

* `users/{uid}/championship/credits/events/{id}` is a create-only payout
  receipt. Its parent is the private total. `users/{uid}/championshipSummary/current`
  is the owner-readable total projection. Credits survive statistics resets.
* `users/{uid}/championshipMedals/{id}` and `globalMedals/{publicId}/events/{id}`
  contain only `place` and `awardedAt`; the public parent reserves its ID against
  reuse. Only publication writes them. Medal counts never add points. Global
  withdrawal hides old projections. Backfill after rejoining with a different
  opaque ID is a separate operator migration; do not transfer unverified IDs.
* `StatisticsRepository.overview()` and `CloudSyncRepository.buildStatisticsSnapshot`
  remain gameplay-only. `AchievementsRepository` combines the owner projection
  with that baseline for rank and milestones. Profile uses that same rank score;
  game-mode breakdowns stay gameplay-only. Refresh on Profile / sync, cached
  owner data on local evaluations. Offline displays may lag or lack an uncached
  credit. Guest partitions do not read the projection.
* `LeaderboardRepository` reads the projection in its transaction; local
  `firestore.rules` requires the combined score, capped at Int.MAX_VALUE. Its
  legacy fallback supports installations still on Phase 2 rules. Roll out
  compatible clients **before** awarding points: old clients trying to write
  gameplay-only scores will be rejected. Monday updates the existing public
  score, never the baseline. A malformed legacy statistics number falls back to
  the last valid public baseline. Normal gameplay points remain client-derived.

## Timing, outages and operating limits

Preparation runs at startup and on the next due reconciliation. Always prepare
the next unopened week before Monday registration; a missed preparation can
recover until Saturday competitive opening, but never after it. Registration
opening, competition opening and expiry are derived from frozen UTC instants, not
device clocks or participant timezones.
Reconciliation wakes hourly while running or sooner at the validation/release
boundary; normal API traffic wakes overdue work, and startup scans pending
events oldest first. Failed work is retried after a delay. Sunday validation
follows the latest frozen deadline, and Monday release is **no earlier** than
08:00 IST. Sleep may delay both. No paid cron, self-ping, keepalive or exact-time
guarantee. A resume may need a second status read after catch-up.

Render Free can sleep during a 25-minute solve. **Timers do not pause.** An
unreceived grid, a device clock or a button tap cannot establish timely server
receipt. When widespread downtime compromises fairness, suspend participation,
preserve incident times and evidence and void the entire unpublished event by
authorized operator decision. The distribution's private `void-unpublished
YYYY-MM-DD INCIDENT_ID` command requires the same protected runtime IAM access.
It atomically tombstones an unpublished event; retries do nothing. No selective
extensions or retroactive awards. Published outcomes require separate audited
incident review. No ordinary user endpoint can invoke this command.

In-process ceilings are 16 concurrent operations, 600 API requests/minute,
100 public previews/minute, 40 per verified UID/minute and 6 full ranking pages
per UID/minute. They reset on restart; they neither guarantee fairness under load
nor enforce a global daily budget. Monitor abuse, Firestore read/write/index
usage, auth limits, latency, memory and pending audits. Spark quotas are shared
with the entire application. Stop the pilot before approaching hard limits.
Use TLS-only public ingress; never place a service-account secret in Android.
No service can prove that a person solved without external help.

## Later approval gates

1. Review diffs and credentials exclusions. Run standalone tests, APK checks and
   Firestore rule tests. Build the Docker image and exercise shutdown, startup,
   secret-file permissions and memory within the Render limit.
2. Only after approval, configure an isolated staging project with Google Auth,
   Firestore, IAM and secrets. Test concurrent transactions, revoked tokens,
   re-enrollment, interrupted submissions, cold starts, migration, withdrawal,
   void and a missed Monday. Confirm Firestore indexes, quotas and incident policy.
3. Review production rules against the actual deployed rules. Test old/new Android
   versions and score resets. Verify the [Android journal/transport](../CHAMPIONSHIP.md) in staging.
   Verify encrypted independent backups and rehearse restore without replaying
   receipts. Spark has no free managed point-in-time recovery; backup automation
   and external alerting are not implemented here.
4. Only after separate approvals: push reviewed files, connect Render, choose
   Free, provision secret file and environment, deploy staging, verify health
   and readiness and conduct load/failure rehearsals. Auto-deploy is off.
5. Before any production launch require explicit approval for rules, IAM,
   production configuration, service deployment and official play. Confirm
   stable time/latency, scheduled wake arrangements, roster limit, absence of
   test records and first paper before opening. If reliability is insufficient,
   keep official play disabled. Reconcile ledger, medals and publication after
   the first event. Never roll back by deleting a published settlement.
