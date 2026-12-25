# Phase 5.1 — production blocker resolution

**2026-12-25 · NO-GO for production deployment or activation.** Local preparation
passed. The live rules match, but two old events could publish on startup with
Championship enabled. Render settings, runtime identity, purchase callbacks,
Play signing and release approval remain open. This report supersedes Phase 5.

## Source and local revisions

`release/championship-integration` started at `000a8b750c31c95afb84a0f08cfb2f4798e6effa`.
`git ls-remote` returned `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366` for master;
`git merge-base --is-ancestor origin/master HEAD` passed. No catch-up merge
needed at inspection. Recheck before any later publication.

| Local commit | Contents |
|---|---|
| `c2d17df6a0ad23dd83f740a237a056523fccdc61` | Frozen application, schema, tests and exclusions |
| `00fbf8028fff4448e67d9813d1e115a779adeb3d` | Production service reference and release origins |
| `32b732be03abaed4b73ca3fd3ede15e495b60f6a` | Historical evidence and corrected deletion scope |
| `git log -1 --format=%H -- PHASE_5_1_PRODUCTION_BLOCKER_RESOLUTION_REPORT.md` | Resolve the closing report commit locally; no self-referential SHA |

Review of the initial 23 modified and 14 individually enumerated untracked files:

- **Application:** 21 modified Kotlin files and five new implementation files:
  auth diagnostics, two Sight layers and debug/release inventory providers.
  Preserved startup, auth owner propagation, deletion retry and cleanup, data
  migration, assisted scoring, UI and Fast Pencil lock. Release inventory is
  null; QA grants require debug, staging package/project and authenticated UID.
- **Backend:** no pending runtime edits. Championship, closure, purchase,
  cosmetic security and approved audio were already in the base history.
  Only the deployment reference changed in Phase 5.1.
- **Tests:** existing persistence/concurrency and deadline fixture changes;
  new verification and Sight/startup tests. Prior passes reused, not rerun.
- **Documentation:** six incoming reports including final readiness; removed
  device serial and account email before committing. Added this report and
  aligned Fast Pencil configuration guidance.
- **Generated:** Room `AppDatabase/12.json` is the versioned migration schema,
  intentionally included. No build tree, APK, AAB or cache staged.
- **Local configuration / sensitive credentials:** none in the incoming diff.
  Firebase client JSON and local properties are ignored, signing and keys
  external. Reviewed `.dockerignore`, checked exclusions and source secret
  markers; strengthened `.gitignore` for nested signing properties, Publisher
  files, key containers, fixture backups and clock state. No unrelated work
  discarded. Fresh Android checkouts need the trusted Gradle 9.4.1 tooling
  (wrapper JAR ignored locally); the Docker build uses its own Gradle image.

**Clean-tree gate: PASS.** After committing the reports,
`git status --porcelain=v1 -uall` returned no entries and
`git diff --check origin/master..HEAD` passed. The handoff records the closing SHA.

## Configuration prepared locally

**PASS — repository; UNVERIFIED — effective Render deployment.** `render.yaml`
maps the existing `https://paper-sudoku-production.onrender.com` service, not
a provisioning request. Do not create or sync a Blueprint. For a manual service
the entries correspond to Settings and Environment below. Name/URL do not
establish service ownership. Verify the immutable service ID, linked Blueprint
and auto-sync status before pushing: a renamed Blueprint resource could create
a second service even with Git auto-deploy off.

- Existing Dockerfile: root context, Gradle/JDK 21 tests and installDist,
  Temurin 21 non-root `paper.server.MainKt`, SerialGC, 2 processors, 32/210 MiB
  initial/max heap, 512 KiB stack, 64 MiB direct memory, exit on OOM. Use
  Render `PORT`; `/health` for liveness, `/ready` for cached Firestore read.
  Phase 5 saw HTTP 200 on both; neither proves runtime configuration.
- Production project pins, deletion on, Saturday off, 50 seats. `sync: false`
  means supply/retain existing values out of band, not evidence they exist.
  Admin and Publisher variables point to mounted files. No secret generation
  or rotation. `Main.kt` rejects a local launcher, clock file or emulator host
  in production; development requires the distinct staging project and identity.
- **PASS:** parsed YAML, checked single free service, flags, secret placeholders
  and runtime input coverage. Only injected `PORT` and forbidden local clock
  inputs were absent. No Render changes or remote Blueprint validation.
- **PASS:** `gradle.properties` pins both `championshipProductionOrigin` and
  `pencilProductionOrigin` to the exact HTTPS URL above. `app/build.gradle`
  rejects absent, empty or different effective values during configuration.
  The release client is capable; server-off returns `503 CHAMPIONSHIP_DISABLED`
  for weeks, with no Championship jobs. Deletion uses Pencil independently.
  Staging retains its own Firebase override and isolated debug endpoints.
  Offline Gradle `:app:help` succeeded for normal and staging configuration;
  an isolated check of the actual Groovy resolver passed both defaults and
  12 negative cases. No APK/AAB built. R8 and resource shrinking remain on.
- **Release prerequisites:** source still `5 / 1.1.0`; approve a code above all
  Play tracks (6 only if unused and higher) and next name. Preserve the prior
  `-PchallengeVaultPurchaseEnabled=true` release opt-in and dedicated
  `cosmeticRewardAdUnitId` (local match). No billing catalogue changes.

## Read-only production evidence

Used the existing Firebase CLI login, not staging credentials. No production
writes. Only public certificate fingerprints and non-secret findings recorded.

| Check | Result and evidence |
|---|---|
| Firebase / Google | **PASS** Firebase Management and Firestore Admin returned `sudoku-5469d`, `(default)`; Android `com.paper.sudoku` ACTIVE. Identity Platform Google provider enabled. Ignored local JSON matches the registered app and includes Android and Web OAuth clients. |
| Rules | **PASS** Active `cloud.firestore` ruleset `2b7c304c-e997-4f82-85b9-81e852e02b60`, one file, exact byte match to `firestore.rules`, SHA-256 `a86fcb15eefd8d50ac9406f19f4d35f0940cb111228810a5de6caee665c638ae`. No rules deployment needed. Client access denied to Championship archive/solutions, ledgers and private recovery records; closed users fenced, medals/summary restricted, cosmetic entitlement owner-get only. Admin bypasses rules. |
| Indexes | **PASS for reviewed query shapes** No composite indexes or field exemptions; only default collection ascending, descending and array indexes, all READY. Complete lists. `Database.kt` and `LeaderboardRepository.kt` use single-field filters/order plus document IDs: pending, place, schema, score, expires, uid, closing, purchaser. No index change indicated; not a live workload test. |
| IAM / Admin | **PARTIAL** Project policy readable. One project-local service account has Firebase SDK service agent, App Check admin, Firebase Auth admin and service account token creator roles. No proof this is Render's principal or of its effective database access. No production Admin or Publisher JSON in local production directory. Do not infer runtime permissions from operator access. |
| Key continuity | **PASS locally / UNVERIFIED remotely** External production purchase and membership keys are distinct, valid Base64, each at least 32 decoded bytes; files mode 0600. Preserve both unchanged. Membership binds event identities; no separate event signing secret found. |
| Play and cosmetics | **UNVERIFIED** No authenticated Render or Play dashboard. `Main.kt` supplies `playVoid` but not `playRelay`; `Api.kt` defaults that adapter to null, so `/internal/play/void` fails closed even with HMAC configured. Confirm the existing reversal path before replacing the deployed revision. Preserve SSV flags and signed callback verification. |
| Upload certificate | **PASS locally / UNVERIFIED Play** Configured private-key entry matches the existing local AAB signer, expires 2054-05-05. Public SHA-256 `9F:03:BA:DA:CA:FE:E6:DC:71:96:3E:A9:E4:03:AD:1F:A8:49:8B:D1:71:9D:68:64:A1:12:40:76:30:B2:CF:7F`. Upload SHA-1 registered in Firebase, upload SHA-256 not listed. Play app-signing certificate is distinct in purpose; compare it before concluding a Google login mismatch. |

## Phase 4.2 evidence boundary

**PASS lifecycle:** reauthentication, forced refresh, accepted request, status,
`CLEANUP OK`, Auth lookup empty, closure DONE/ACCOUNT and proof present. Both
roots retained 1/50; registrations, attempts and drafts were empty. **Not
tested live:** exact roster tombstone, public anonymization, unrelated-account
before/after equality, or post-delete settlement amounts. Auth-last ordering
is supported by server code and tests, not a timestamped live trace.

January 2 had no matching award row (**not applicable**). January 9's pre-delete
rank 1, 19,767 cents, 82,986 active ms, submission 1799462093490 and reward
10,000 lack a captured after-row. Prior `AccountDeletionTest.publishedChampionshipIsAnonymizedWithoutChangingSettlement`
checks position, reward, stripped name/binding, tombstone and restart behavior
on a synthetic fixture. It does not establish the live comparison. No fixture
recreation or destructive retest. If live proof is required, separately authorize
a read-only comparison of retained staging projections.

## January 9 schedule and activation risk (IST)

**BLOCKED pending legacy-event decision.** A field-limited Firestore read
returned exactly two production roots. Both are pending, non-void, roster
count zero, no private settlement marker (404), no explicit capacity or
registration opening. December 19, 2026 is validated with zero eligible;
December 26 is unvalidated. Neither January 2 nor January 9 exists. These are
legacy schedules (capacity fallback 100); setting 50 does not retrofit them.

`Main.jobsFor` starts reconciliation on enabled startup. `Events.reconcile`
processes old pending roots first and can publish both into history even
with empty rosters. Timing cannot suppress that. Recheck before activation;
obtain explicit disposition for both. If unwanted, use only a separately
approved audited unpublished-event void procedure after checking eligibility
and seals; never delete or directly edit records. No such action taken.

For **new preparation**, the scheduler picks the next Saturday until its
08:00 opening, then the following Saturday. Keep off until **January 2,
2027 08:00 IST inclusive** (02:30 UTC); aim for **January 3 daytime IST**
after clearance, with preparation confirmed **before January 4 08:00 IST**.
Earlier activation can create January 2. Missing Monday shortens registration;
it does not automatically skip January 9. If gates slip, keep off and replan.
After authorization check `/v1/weeks/2027-01-09` for prepared version, capacity
50 and expected times. `/v1/weeks/current` may preview January 2 until Monday.

Free registration January 4 08:00; competition January 9 08:00–22:00.
`Paper.validationAt` defaults to Saturday close: validation can run immediately
at 22:00 and spans January 10, not a Sunday-only start. Publication due
January 11 08:00, subject to host wake/retry. Health checks alone do not run
reconciliation. No flag, event or clock changed.

## Only operator actions needed

Use redacted screenshots only; hide all secret values, JSON, tokens and personal
identifiers. No access grants or setting changes requested.

| Dashboard and path | Inspect / expected | Screenshot sufficient? |
|---|---|---|
| [Render](https://dashboard.render.com/) → existing production web service → Events, Settings → Build & Deploy / Instance Type; Blueprint linkage | Match URL and service ID, record live SHA and rollback SHA, repo `Soprso/paper-sudoku`, intended `master`, auto-deploy off, no unexpected Blueprint sync, Free, root `.`, `./championship-server/Dockerfile`, default entrypoint/JVM above, `/health`. | Yes, settings and deploy detail. |
| [Render](https://dashboard.render.com/) → same service → Environment / Secret Files and Logs → startup | `CHAMPIONSHIP_ENV=production`, both project IDs `sudoku-5469d`, bind `0.0.0.0`, Saturday false, limit 50, deletion true; no clock/launcher/emulator or JVM overrides. Match every `render.yaml` placeholder, mounts and existing SSV/grant states. Startup `purchaseKey=true publisher=true deletion=true saturday=false`. | Yes for flags and presence; privately attest unchanged key versions and mounted identities. |
| [Cloud IAM](https://console.cloud.google.com/iam-admin/iam?project=sudoku-5469d) → IAM → filter actual Admin principal → View by principals / Policy Troubleshooter | Match mounted identity; verify effective Auth user get/delete and Firestore get/list, collection traversal, transactions and entity create/update/delete on default DB. | Yes, redacted effective permissions with consistent principal label. |
| [Play Console](https://play.google.com/console/) → Users and permissions → Publisher account → App permissions; Paper Sudoku → Monetize with Play → Monetization setup → Real-time developer notifications; [AdMob](https://admob.google.com/) → Apps → Paper Sudoku → Ad units → cosmetic rewarded → Server-side verification | Confirm package-scoped purchase verification/consumption rights, existing RTDN destination and functioning authenticated reversal route, dedicated cosmetic unit ending `1391049117`, production `/v1/cosmetics/ssv`. | Settings yes; reversal handling needs existing sanitized delivery evidence or documented alternate path. No test send. |
| [Play Console](https://play.google.com/console/) → Paper Sudoku → Test and release → Setup → App integrity → App signing; App bundle explorer. [Firebase](https://console.firebase.google.com/project/sudoku-5469d/settings/general) → Your apps → Android → SHA fingerprints | Compare upload SHA-256 above; match Play app-signing SHA-1/256 against Firebase. Confirm highest used code and approve next version. | Yes for public certificates/version history; decision in writing. |
| [Firestore](https://console.firebase.google.com/project/sudoku-5469d/firestore/databases/-default-/data) → championships → December 19 and 26 roots | Decide whether legacy publication is acceptable or separate incident handling is required; approve January 9 and Saturday-close validation semantics. | No, written decision; do not edit documents. |

## Phase 6 prerequisites and sequence

1. Close the operator checks, resolve any reversal-path mismatch and confirm
   release version. Recheck master, clean diff, trusted build inputs and service
   linkage. Obtain separate approval before publishing a pinned revision.
2. Preserve prior deploy, effective environment and ruleset. No current rules,
   index or IAM change indicated by this comparison. Deploy only to the existing
   service after approval, with Saturday **off**, deletion **on**, limit **50**.
3. Confirm startup, health/readiness, disabled response, closure worker,
   Publisher, reversal and SSV continuity. Roll back to a compatible prior SHA
   on regression; retain keys, deletion worker and all historical records.
4. Separately authorize signed release build and check Play identity, production
   origins, ads, Vault, shrinking and absence of staging/debug fixtures before
   rollout. Require client availability, legacy-event clearance and separate
   activation approval in the window above. No paid resources required.
