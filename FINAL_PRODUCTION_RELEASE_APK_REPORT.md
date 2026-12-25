# Final Production Release APK Audit Report

**Date:** 2026-12-25
**Verdict:** BLOCKED — no production APK was generated or installed.

This audit intentionally stopped before release packaging because the live
production backend does not expose Saturday Championship. Producing an APK
with the client feature enabled would point users at a non-functional endpoint.

## Release configuration audit

| Item | Status |
|---|---|
| Application ID | `com.paper.sudoku` |
| Version name | `1.1.0` |
| Version code | `5` |
| Production Firebase project | `sudoku-5469d` |
| Production signing keystore | Present and readable |
| Release optimization | Configured: R8/minification and resource shrinking |
| Production Championship origin | **Missing** (`championshipProductionOrigin` not configured) |
| Production Championship client flag | `false` without the origin |
| Production billing dependency | Google Play Billing `8.3.0` |
| APK generated | **No** |
| AAB generated/uploaded | **No** |

Release signing certificate:

`9F:03:BA:DA:CA:FE:E6:DC:71:96:3E:A9:E4:03:AD:1F:A8:49:8B:D1:71:9D:68:64:A1:12:40:76:30:B2:CF:7F`

## Six failing unit tests: investigation

The initial suite ran 419 tests and had six failures. Each was reproducible in
the suite’s isolated JUnit test cases. The failures were investigated against
the current source and `HEAD`.

### 1. `FontPreferenceTest`

**Test:** `default and unknown preferences fall back to Patrick Hand`

- **Failure:** expected `PATRICK_HAND`, received `MANROPE` at
  `FontPreferenceTest.kt:64`.
- **Root cause:** the test expected an obsolete default. Both `HEAD` and the
  current `AppSettings` define `MANROPE` as the default, and
  `AppFont.fromStorage()` falls back to `MANROPE`.
- **Baseline evidence:** `git show HEAD` contains the same `MANROPE` defaults;
  this was not introduced by the audio or Championship changes.
- **Release impact:** none; actual release behavior matches the source default.
- **Classification:** stale test assumption.
- **Action:** updated the test name and expectations to `MANROPE`. No production
  behavior changed.
- **Retest:** passed individually and in the complete suite.

### 2–5. `ChampionshipSandboxTest`

Failures:

1. `disposableSubmissionChecksExerciseRealValidation`
2. `lostReplyAndUndeliveredRequestRecoverAcrossClientRecreation`
3. `acceleratedExpiryUsesRealDeadlinesAndNeverRewardsIncompleteGrids`
4. `settlementAndResetAreConfinedToOneSandbox`

- **Failure:** `IllegalStateException: Check failed` at
  `ChampionshipSandbox.register()` or `ChampionshipSandbox.open()`.
- **Root cause:** the working tree correctly added an explicit
  `UPCOMING → REGISTRATION` phase and a registration-window guard to the
  debug-only `ChampionshipSandbox`. Existing debug scenarios still called
  `register()` immediately, before registration opened.
- **Baseline evidence:** `git diff` shows the sandbox lifecycle guard and
  `beginRegistration()` were added after `HEAD`; the scenario calls were not
  updated with them.
- **Release impact:** none directly. `ChampionshipSandbox` and its scenario
  panel are debug-only and are excluded from the release source set. The
  change nevertheless exposed stale lifecycle coverage relevant to Championship
  semantics, so it was corrected rather than ignored.
- **Classification:** debug test-fixture compatibility defect, not a production
  Championship defect.
- **Action:** added `beginRegistration()` to the affected scenario helpers and
  tests. Existing assertions for validation, recovery, expiry, settlement,
  isolation and rewards remain unchanged.
- **Retest:** all four passed individually and in the complete suite.

### 6. `ClientScenarioTest`

**Test:** `isolatedPanelExercisesTheClientAndDiscardsOnlyItsOwnFiles`

- **Failure:** `IllegalStateException: Check failed` from
  `ChampionshipSandbox.register()` via `clientRecoveryCheck()`.
- **Root cause:** same omitted registration transition as the four sandbox
  failures.
- **Baseline evidence:** `clientRecoveryCheck()` called `register()` directly
  while the modified sandbox now starts before registration.
- **Release impact:** none; this is a debug-only injected-transport scenario.
- **Classification:** debug test-fixture compatibility defect.
- **Action:** added `beginRegistration()` before registration. No production
  transport, authentication, scoring or persistence code changed.
- **Retest:** passed individually and in the complete suite.

## Automated verification

| Check | Result |
|---|---|
| Six targeted formerly failing tests | PASS |
| Complete app unit suite | PASS — 419/419 |
| Release lint | PASS |
| Championship-server tests | PASS |

Release lint initially found five errors. Minimal fixes were applied:

- Annotated API 27 navigation-bar attributes with `tools:targetApi`.
- Centralized the `LineWave` log tag.
- Replaced composition-time `StateFlow.value` access with
  `collectAsStateWithLifecycle()`.
- Used the `AnimatedContent` target state parameter.

The final lint run passed with warnings only (mostly existing deprecation
warnings).

## Production backend verification

Read-only probes against
`https://paper-sudoku-production.onrender.com` returned:

- `/health`: HTTP 200, `{"alive":true,"api":1}`
- `/ready`: HTTP 200, `{"ready":true,"api":1}`
- `GET /v1/weeks/current`: HTTP 404, `{"error":"NOT_FOUND","api":1}`
- Unauthenticated `POST /v1/account/delete`: HTTP 401,
  `{"error":"UNAUTHENTICATED","api":1}`

The 404 conclusively shows Saturday Championship is not currently exposed by
the production backend. The 401 confirms the deletion route is protected, but
does not verify an authenticated destructive deletion flow.

## Required deployment/configuration before APK generation

The production operator must first verify and deploy the reviewed backend with:

- `CHAMPIONSHIP_ENV=production`
- `FIREBASE_PROJECT_ID=sudoku-5469d`
- `PRODUCTION_PROJECT_ID=sudoku-5469d`
- `SATURDAY_CHAMPIONSHIP_ENABLED=true`
- `ACCOUNT_DELETION_ENABLED=true` only after the documented rules/IAM checks

The deployed startup configuration, backend SHA, Firestore rules, purchase
identity and Publisher identity must be verified before enabling either user
feature. No Render, Firebase, Firestore, account, schedule or production flag
was modified during this audit.

After the backend is explicitly approved and live, the release build should
use:

```sh
./gradlew :app:assembleRelease \
  -PchampionshipProductionOrigin=https://paper-sudoku-production.onrender.com \
  -PpencilProductionOrigin=https://paper-sudoku-production.onrender.com
```

The resulting signed APK must then be independently inspected for package,
version, certificate, release flags, Firebase project and endpoint before
installation.

## Feature readiness

### Saturday Championship

**NOT READY / BLOCKED.** Client lifecycle, validation, scoring, settlement and
idempotency tests pass, and staging physical-device lifecycle testing passed
for the isolated staging event. Production readiness is not verified because
the live production endpoint returns 404 and no production lifecycle test was
performed.

### Account deletion

**NOT READY / NOT FULLY VERIFIED.** Client deletion flow and unit coverage
exist, and unauthenticated access is rejected with 401. No disposable
authenticated production identity was used, so authenticated deletion,
cleanup, session invalidation and retention behavior remain unverified.

## APK/AAB parity

No APK or AAB was generated in this audit. Once unblocked, the release APK and
Play AAB will share the release variant, R8/resource shrinking, application
ID, Firebase project, production backend origins, billing dependency and
signing upload key. Expected unavoidable differences include:

- Google Play App Signing may re-sign the delivered artifact.
- Play-distributed installs receive Play Billing, Play Integrity and Play
  licensing context not available to a sideloaded APK.
- Google authentication behavior can differ on devices without Play services
  or with a different signing certificate registration.

## Outstanding blockers

1. Enable and deploy the production Saturday Championship backend after the
   required operator review.
2. Verify the production account-deletion flag, rules, IAM and retry worker.
3. Re-probe production health/readiness and authenticated disposable-account
   flows after deployment.
4. Configure `championshipProductionOrigin`.
5. Build, inspect and sign the release APK only after the above gates pass.

No production deployment, release APK, release AAB, Google Play upload,
Firestore mutation or account deletion was performed.

## Phase 1 production deployment preflight

This section records the subsequent read-only activation preflight. No
production configuration or data was changed.

### Source and deployed revision

- Local reviewed working-tree `HEAD`: `fb8030ee40a7130d3dd560dd6019f17aee1f8664`
  (`Record Paper Sudoku 1.1.0 production bundle`).
- GitHub `origin/master`: `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366`.
- The working tree contains extensive uncommitted changes, so there is no
  immutable clean production deployment commit that can be independently
  declared reviewed.
- Public Render health/readiness responses do not expose a commit SHA.
- No Render API/operator credential is available in this environment.

**Result:** deployed Render SHA is **not verified**. Deployment must stop until
the operator confirms the exact live SHA and maps it to a clean reviewed
backend commit.

### Production configuration and credentials

- The repository’s `render.yaml` is a development descriptor with
  `SATURDAY_CHAMPIONSHIP_ENABLED=false`; it is not evidence of live dashboard
  configuration.
- Local production files contain the upload keystore, membership binding key
  and purchase identity key. Their contents were not printed.
- No production Firebase Admin JSON or Google Play Publisher credential file is
  present in the local production configuration directory.
- The server startup contract requires matching
  `FIREBASE_PROJECT_ID=PRODUCTION_PROJECT_ID=sudoku-5469d`,
  `CHAMPIONSHIP_ENV=production`, an absolute Admin credential path, a
  production purchase identity key, and a Publisher credential for billing.
- No authenticated operator session was available to verify Firebase IAM,
  deployed Firestore rules, required indexes, or Render secret values.

**Result:** Firebase rules, IAM permissions, indexes, Admin credential
validity, Publisher credential validity, Fast Pencil/Vault live behavior,
deletion worker startup and retry-worker live behavior are **unverified**.
No secrets were exposed or changed.

### Exact event if activated today

The current date is Friday 25 December 2026. The server’s reconciler selects
the next Saturday and automatically prepares it when the Championship worker
wakes. If enabled today, it would select and prepare:

| Event | Time |
|---|---|
| Event | `2026-12-26` |
| Registration opened | Monday `2026-12-21 08:00 IST` |
| Competition | Saturday `2026-12-26 08:00–22:00 IST` |
| Validation begins | Saturday `2026-12-26 22:00 IST` |
| Scheduled publication/settlement | Monday `2026-12-28 08:00 IST` |

Therefore enabling today would automatically create/activate the December 26
event; it is not a harmless future-only toggle. This requires explicit schedule
approval and a verified backend deployment before activation.

### Required activation sequence after approval

1. Confirm the clean reviewed backend SHA, Render service, branch and rollback
   target.
2. Verify production Firebase rules are the reviewed release, all required
   Firestore indexes are ready, and Admin IAM includes Auth get/delete and
   Firestore read/list/query/transaction/create/update/delete permissions.
3. Verify the existing purchase identity and Play Publisher credentials by
   startup validation without logging their contents. Confirm Fast Pencil and
   Challenge Vault endpoints remain protected and operational.
4. Verify the account-closure fence, cleanup worker, retry schedule, status
   authorization, retention policy and rules before enabling deletion.
5. Set `SATURDAY_CHAMPIONSHIP_ENABLED=true`; after deletion prerequisites pass,
   set `ACCOUNT_DELETION_ENABLED=true`. Preserve all existing secrets.
6. Deploy the clean reviewed SHA through the existing Render service.
7. Require startup log:
   `project=sudoku-5469d purchaseKey=true publisher=true deletion=true
   saturday=true`.
8. Verify `/health` and `/ready`, then verify `/v1/weeks/current` returns the
   prepared `2026-12-26` event rather than 404.
9. Use a dedicated disposable Google identity for authenticated deletion
   lifecycle testing only. Do not use a real user or purchase account.
10. Verify billing/entitlement probes and deletion cleanup before building the
    release APK.

### Rollback

- Before any deletion closure starts, stop new registration if necessary and
  roll back Render to the recorded known-good deployment/SHA; recheck startup,
  health/readiness and unauthorized purchase probes.
- Do not roll back to an unfenced backend or an unreviewed ruleset.
- If account-deletion jobs or valid closure tokens exist, do **not** disable
  `ACCOUNT_DELETION_ENABLED`; use a compatible known-good deployment or roll
  forward so the retry worker continues until jobs complete.
- Do not void or delete competition data as a rollback shortcut. Any
  unpublished event void requires the documented operator incident workflow.
- After rollback, confirm the exact deployed SHA, flags, ruleset, health,
  readiness and endpoint responses.

**Phase 1 conclusion:** production activation is not approved by this audit.
The operator must provide the deployed SHA, Render/Firebase read-only access
or equivalent evidence, verified IAM/rules/index results, credential startup
evidence and explicit approval of the December 26 schedule before Phase 2.

## Focused production-readiness reconciliation

### Git reconciliation

Read-only inspection found:

- Branch: `update/christmas-branding-rate-review`.
- Local `HEAD`: `fb8030ee40a7130d3dd560dd6019f17aee1f8664`.
- `origin/master`: `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366`.
- Common ancestor: `7fdfae60ae41672e0e60cec8aae3477ed242cfe5`.
- Local-only commits after the common ancestor include the 1.1.0 bundle,
  Board Studio/cosmetics integration and Christmas branding.
- Remote-only commits add the later cosmetic reward/SSV session binding,
  cleanup, signed Console probe and strict AdMob verification changes.
- Neither branch contains the other. The remote production fixes are therefore
  **not incorporated into the local implementation**, and the local
  Championship/audio/deletion work is **not incorporated into origin/master**.

The working tree has 56 modified tracked paths and 16 untracked entries. No
reset, stash, discard, commit, merge or push was performed.

Change categories:

| Category | Representative paths | Assessment |
|---|---|---|
| Championship client/server | `app/src/.../global`, `data/championship`, `domain/championship`, `championship-server/src/main`, `championship/src/main` | Requested lifecycle, registration, validation, publication, security and scheduling implementation; not yet integrated with remote master |
| Championship staging/debug | `app/src/debug/...`, `LocalIntegrationClock.kt`, `tools/local-integration` | Staging-only sandbox and controlled-clock evidence; must not enter release |
| Gameplay audio | `Feedback.kt`, `LineWave.kt`, `correct_number_pop.mp3`, `GameScreen.kt` | Pop replacement and animation-synchronized completion audio |
| Account deletion/retention | `AccountDeletion.kt`, `Reminder*`, `ACCOUNT_DELETION.md`, server deletion files | Deletion flow, cleanup/retry and retention implementation |
| Cosmetics/branding | `BoardStudio`, wallpapers, medal artwork, `SudokuApplication`, branding resources | Existing local release work; overlaps remote cosmetic/SSV changes |
| Release/config/lint | `app/build.gradle`, themes, `AccountScreen`, `ChampionshipVisuals` | Release safeguards and lint fixes |
| Tests/docs/reports | test changes, `CHAMPIONSHIP.md`, reports and API docs | Coverage and audit evidence; reports are untracked deliverables |

Potential conflict hotspots when reconciling with `origin/master` are
`app/build.gradle`, `SudokuApplication.kt`, `GameScreen.kt`,
`SettingsRepository.kt`, `SettingsScreen.kt`, server `Main.kt`, server `Api.kt`,
`AccountDeletion.kt`, `Pencils.kt`, `firestore.rules`, and shared resource
files. The safe strategy is:

1. Create a clean integration branch from the current remote `master`.
2. Review and integrate the remote cosmetic/SSV commits first, preserving their
   UID binding, cleanup and signed-probe protections.
3. Apply Championship, account-deletion, audio and release changes as separate
   reviewed commits, resolving the listed hotspots manually.
4. Run the full app/server tests, release lint, security review and staging
   physical-device acceptance on that clean branch.
5. Deploy only the resulting immutable SHA; never deploy this dirty working
   tree or merge by blindly preferring either side.

This is a recommendation only. No Git operation was performed.

### Render verification

Verified facts:

- The public production URL is
  `https://paper-sudoku-production.onrender.com`.
- Public `/health` and `/ready` probes have returned HTTP 200 in this audit.
- The repository descriptor uses service name `paper-sudoku-championship`,
  Docker runtime, `championship-server/Dockerfile`, root Docker context,
  `/health` health check and `autoDeployTrigger: "off"`.
- The descriptor is explicitly a development-safe template:
  `CHAMPIONSHIP_ENV=development` and
  `SATURDAY_CHAMPIONSHIP_ENABLED=false`.
- The public endpoint does not expose the deployed Git SHA.
- No Render API/dashboard credential is available in this environment.

Not verified:

- Current Render deployed SHA.
- Connected repository/branch and the actual dashboard auto-deploy setting.
- Effective dashboard build/start commands.
- Effective values/presence of `CHAMPIONSHIP_ENV`,
  `SATURDAY_CHAMPIONSHIP_ENABLED`, `ACCOUNT_DELETION_ENABLED`,
  `FIREBASE_PROJECT_ID`, `PRODUCTION_PROJECT_ID`,
  `MEMBERSHIP_BINDING_KEY`, `GOOGLE_APPLICATION_CREDENTIALS`,
  `PURCHASE_IDENTITY_KEY`, `PLAY_PUBLISHER_CREDENTIALS`,
  `PLAY_RTDN_HMAC_SECRET`, `COSMETIC_ENTITLEMENTS_ENABLED`,
  `COSMETIC_SSV_VERIFICATION_ENABLED` and
  `COSMETIC_REWARDED_AD_UNIT_ID`.
- Effective production Firebase association and deployed startup log.

Manual Render dashboard checks required:

1. Open the existing `paper-sudoku-championship` production service, not a new
   Blueprint.
2. Record the deployed commit SHA, repository URL, branch, deploy source and
   latest successful deploy.
3. Confirm auto-deploy remains off until the reviewed SHA is approved.
4. Record the exact Docker context, Dockerfile path and start command.
5. Confirm `CHAMPIONSHIP_ENV=production`,
   `FIREBASE_PROJECT_ID=sudoku-5469d`,
   `PRODUCTION_PROJECT_ID=sudoku-5469d`, port/bind settings and participant
   limit.
6. Confirm secret-file mounts exist for the Firebase Admin credential and Play
   Publisher credential. Verify only presence/path and startup validation; do
   not display values.
7. Confirm `PURCHASE_IDENTITY_KEY` is present, dedicated and different from
   `MEMBERSHIP_BINDING_KEY`.
8. Record, without exposing values, the four feature states:
   Saturday Championship, account deletion, cosmetic entitlement grants and
   cosmetic SSV verification.
9. Inspect startup logs for:
   `project=sudoku-5469d purchaseKey=true publisher=true deletion=<state>
   saturday=<state>`.
10. Capture the deployed SHA and configuration evidence before any activation
    change.

### Production Firebase verification

The server source requires:

- Runtime Admin credentials whose project matches
  `FIREBASE_PROJECT_ID`.
- In production, `FIREBASE_PROJECT_ID == PRODUCTION_PROJECT_ID`, neither a demo
  project, and no local launcher or controlled clock.
- Admin Auth `verifyIdToken`, `getUser`/`deleteUser`, and Firestore
  read/list/query/transaction/create/update/delete permissions needed by
  Championship, purchase recovery, publication and account cleanup.
- The reviewed Firestore rules with server-only Championship/private ledger
  paths, Google-provider and account-closure guards, owner-scoped gameplay
  writes, and purchase-field protections.
- All required Firestore indexes in `READY` state for the deployed query set.
- A production-only Play Publisher credential and purchase identity key.

Verified facts:

- The app Firebase file identifies project `sudoku-5469d` and package
  `com.paper.sudoku`.
- Local `firestore.rules` is explicitly labelled an audited proposal and
  states it has not been deployed by the implementation that produced it.
- No production Admin JSON or Publisher credential file is present locally.
- No authenticated `gcloud`/Firebase operator session was available; read-only
  IAM, rules-release and index queries returned no usable result.

Accordingly, deployed rules, indexes, IAM, Admin credentials and Publisher
credentials are **not verified**. Staging credentials were not copied or used
for production.

Manual Firebase Console/CLI checks required:

1. Confirm project ID `sudoku-5469d` and default Firestore database.
2. Record the active Firestore rules release and compare it byte-for-byte with
   the reviewed rules commit. Check that Championship/private settlement paths
   remain server-only and account-closure guards apply to all owner/public
   writes.
3. List every composite and single-field index used by the deployed server and
   confirm `READY`; do not create or alter indexes during this preflight.
4. Inspect the Render runtime service account IAM and confirm the narrowly
   required Auth and Firestore permissions; do not grant Owner/Editor merely to
   pass the check.
5. Verify the Admin credential project/client identity and Publisher credential
   presence by a non-destructive startup/credential check, never by printing
   JSON, tokens or private key material.
6. Confirm Fast Pencil redemption/recovery, Challenge Vault recovery and
   cosmetic SSV configuration remain on their existing protected paths.
7. Confirm account deletion uses the closure fence, authenticated recent
   Google token, status authorization, resumable cleanup and retry worker.

### Recommendation for the first Championship date

**Recommendation: use `2027-01-02`, not `2026-12-26`.**

The reconciler does not require clock manipulation or fake data. Its logic
chooses the current Saturday only while `now < candidate.opens`; otherwise it
selects the following Saturday. Therefore:

- Activating before `2026-12-26 08:00 IST` would prepare/activate the already
  imminent `2026-12-26` event.
- Waiting until after the December 26 competition opening (preferably after
  its scheduled close at `2026-12-26 22:00 IST`) causes the existing canonical
  reconciler to select `2027-01-02`.
- The January 2 event would have registration opening
  `2026-12-28 08:00 IST`, competition
  `2027-01-02 08:00–22:00 IST`, validation at close and scheduled publication
  `2027-01-04 08:00 IST`.

This recommendation requires no historical-record modification, production
clock manipulation, fake event creation or scheduling code change. It preserves
future weekly preparation because the same `nextOrSame(SATURDAY)` logic
continues to select the next canonical Saturday after each event.

Activation should remain disabled until the operator confirms the intended
date and verifies that no existing December 26 event was prepared by another
instance.

### Remaining blockers and safe next steps

1. Obtain the exact deployed Render SHA and reconcile it to a clean reviewed
   branch.
2. Reconcile remote `master` cosmetic/SSV commits with local Championship,
   deletion and audio changes; resolve hotspot conflicts manually.
3. Obtain read-only Render/Firebase evidence for effective flags, IAM, rules,
   indexes and credential presence.
4. Approve the January 2 first-event recommendation.
5. Deploy the reviewed immutable SHA with flags still off, verify startup,
   billing, deletion prerequisites, health and readiness.
6. Enable Championship only after the event-date decision and all gates pass.
7. Enable account deletion only after rules/IAM/worker verification and a
   dedicated disposable-account plan.
8. Build the production APK only after backend activation and authenticated
   smoke checks pass.

No deployment, activation, Firebase write, IAM/rules/index change, Git
operation, APK/AAB build or production account operation was performed during
this investigation.
