# Phase 5 Production Readiness Verification

**Assessment date:** 2026-12-25

Historical snapshot. Phase 5.1 supersedes the integration, Firebase, release
and timing conclusions: master was already an ancestor, the Firebase client
file is ignored, and missing Monday does not skip a Saturday automatically.
**Scope:** read-only production assessment. No deployment, Git integration,
Firebase write, rules deployment, index change, IAM change, APK/AAB build or
Championship activation was performed.

## Executive result

**NO-GO for Phase 6.** Production health is reachable, but the deployed
revision and effective Render/Firebase configuration cannot be independently
verified from this environment. The tracked deployment manifest is also not a
production-ready declaration: it sets `CHAMPIONSHIP_ENV=development` and omits
several required production variables.

## 1. Git and source readiness

| Check | Result | Evidence / action |
|---|---|---|
| Current branch | PASS | `release/championship-integration` |
| Local revision | PASS | `000a8b750c31c95afb84a0f08cfb2f4798e6effa` |
| Working tree | FAIL | 23 tracked files modified and 13 untracked implementation/report/schema/source files. Do not deploy this dirty tree. |
| Remote master | PASS | `origin/master` and `origin/HEAD` at `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366` |
| Integration state | UNVERIFIED | `master` is not merged into the current branch. Local work is based on the prior integration line; reconcile with current master before release. |
| Credentials in tracked files | PASS | No tracked Admin JSON, service-account key, keystore, PEM/key or local-properties file found. Production `app/google-services.json` contains project metadata, not a private key. |
| Generated artifacts tracked | PASS | Build outputs and Gradle caches are untracked/ignored, not in the Git tree. They must not enter the release commit. |
| Debug/staging isolation | UNVERIFIED | Source has explicit guards, but the final integrated diff and release artifact still require review. |

### Source integration plan

1. Freeze the approved Phase 4.1–4.3 and deletion changes; do not add
   gameplay, Future Sight or monetization work.
2. Create a clean review worktree from the current integration branch.
3. Reconcile `origin/master` into that worktree using a reviewed merge or
   rebase; resolve the known cosmetic/SSV and app integration overlaps manually.
4. Review the complete diff, including all currently untracked source,
   migrations, tests and reports. Remove generated outputs and private files.
5. Confirm production Gradle properties explicitly provide the approved HTTPS
   Championship and Pencil origins, production Firebase file, signing
   properties and production AdMob identifiers.
6. Commit the reviewed source, run the already-approved focused checks only,
   record the immutable commit SHA, and use that SHA for Phase 6.

No merge, push or commit was performed during Phase 5.

## 2. Render production verification

### Direct checks

| Check | Result | Evidence |
|---|---|---|
| Production `/health` | PASS | `https://paper-sudoku-production.onrender.com/health` returned HTTP 200, `{"alive":true,"api":1}`. |
| Production `/ready` | PASS | Returned HTTP 200, `{"ready":true,"api":1}`. |
| UptimeRobot-compatible endpoint | PASS | `/health` is unauthenticated, uses GET and returns HTTP 200 with a small JSON body. |
| Deployed Git revision | UNVERIFIED | No revision endpoint/header was exposed. |
| Connected repository/branch | UNVERIFIED | Requires Render dashboard/API access. |
| Effective build/start configuration | UNVERIFIED | Requires Render deployment details; source Dockerfile is only intended configuration. |
| JVM memory/free instance | UNVERIFIED | Dockerfile specifies `-Xms32m -Xmx210m`, SerialGC, two active processors and 64 MiB direct memory, but the deployed container was not inspected. Render free plan is declared in `render.yaml`, not proven effective. |
| Effective environment variables | UNVERIFIED | Dashboard access is required; `/health` and `/ready` do not expose configuration. |

### Manifest discrepancy

`render.yaml` currently declares:

```text
CHAMPIONSHIP_ENV=development
SATURDAY_CHAMPIONSHIP_ENABLED=false
CHAMPIONSHIP_PARTICIPANT_LIMIT=50
```

It does not declare `ACCOUNT_DELETION_ENABLED`, `PURCHASE_IDENTITY_KEY`,
`PLAY_PUBLISHER_CREDENTIALS`, RTDN configuration, or cosmetic/SSV variables.
They may exist as dashboard-only secrets, but their presence and values cannot
be inferred. Production must be manually verified as:

```text
CHAMPIONSHIP_ENV=production
FIREBASE_PROJECT_ID=sudoku-5469d
PRODUCTION_PROJECT_ID=sudoku-5469d
SATURDAY_CHAMPIONSHIP_ENABLED=false
CHAMPIONSHIP_PARTICIPANT_LIMIT=50
ACCOUNT_DELETION_ENABLED=true
```

Existing purchase verification, cosmetic entitlement and security variables
must remain present and unchanged. Do not copy staging values.

## 3. Production Firebase verification

| Check | Result | Evidence / action |
|---|---|---|
| Project identity | PASS (local source) | `app/google-services.json` identifies `sudoku-5469d`; this does not prove the deployed service uses it. |
| Firebase Auth / Google compatibility | UNVERIFIED | Production Firebase console and deployed Admin configuration were unavailable. |
| Deployed Firestore rules | UNVERIFIED | `firestore.rules` is explicitly labelled an audited proposal and not deployed by the producing implementation. |
| Championship server-only rules | PASS (repository proposal) / UNVERIFIED (deployed) | Repository denies client reads/writes under `championships/**` and user Championship trees. |
| Account-closure protection | PASS (repository proposal) / UNVERIFIED (deployed) | `googlePlayer()` rejects users with `accountClosures/{uid}`; owner writes use that guard. |
| Private puzzle solutions | PASS (repository proposal) / UNVERIFIED (deployed) | Championship private paths are denied to clients. |
| Purchase/cosmetic protection | PASS (repository proposal) / UNVERIFIED (deployed) | Cosmetic entitlements are read-only to the owner and unwritable by clients; purchase-field guards cover owner sync documents. |
| Required indexes | UNVERIFIED | No production Firebase CLI/ADC session was available to list index state. |
| Backend service-account permissions | UNVERIFIED | No production Admin credential or IAM inspection was available. |

### Required Firebase ordering

1. Record the deployed ruleset, active indexes and service-account identity
   read-only.
2. Compare the deployed rules byte-for-byte with the reviewed repository rules
   and resolve any schema/version differences.
3. Confirm required indexes are already `READY`; do not create them during this
   assessment.
4. Confirm narrowly scoped Auth/Firestore permissions for the Render service
   account.
5. Only after a separately approved deployment may rules or indexes be changed.

## 4. Production credentials

| Credential/configuration | Result | Required action |
|---|---|---|
| Firebase Admin credential | UNVERIFIED | Verify presence/path and project identity in Render without printing the file. |
| Google Play Publisher credential | UNVERIFIED | Verify production-only credential presence and project/package scope. |
| Persistent purchase identity key | UNVERIFIED | Verify presence, persistence and separation from `MEMBERSHIP_BINDING_KEY`; do not regenerate. |
| Purchase verification / RTDN configuration | UNVERIFIED | Verify existing Publisher, RTDN HMAC and relay configuration remains unchanged. |
| Cosmetic entitlement/SSV configuration | UNVERIFIED | Verify current production flags, dedicated AdMob unit and SSV secret/configuration. |
| Championship signing/identity secrets | UNVERIFIED | Verify membership binding and any event identity configuration without displaying values. |

No secret value, token or private key was printed or changed.

## 5. Release application configuration

| Check | Result | Evidence / action |
|---|---|---|
| Package `com.paper.sudoku` | PASS (source) | `defaultConfig.applicationId` is `com.paper.sudoku`; staging adds `.staging`. |
| Production Firebase project | PASS (source) | Tracked `google-services.json` identifies `sudoku-5469d`. |
| HTTPS backend origins | UNVERIFIED | Origins are Gradle properties; release defaults are empty. Supply and review approved HTTPS origins explicitly. |
| Account deletion | UNVERIFIED | Backend requires `ACCOUNT_DELETION_ENABLED=true`; release service configuration is not inspectable. |
| Championship production configuration | FAIL for current source defaults | Release `CHAMPIONSHIP_ORIGIN` is empty unless a production Gradle property is supplied. This is safe/inert but not ready for Championship. |
| Upload signing identity | UNVERIFIED | Signing properties are outside the repository at `~/.config/paper-sudoku/production/keystore.properties`; no value was inspected. |
| Version code/name | PASS (current source) / UNVERIFIED for next release | Current source is versionCode `5`, versionName `1.1.0`; product owner must approve the next version before Phase 6. |
| R8/resource shrinking | PASS (source) | Release has `minifyEnabled true`, `shrinkResources true` and optimized ProGuard configuration. |
| Production AdMob IDs | PASS (source) / UNVERIFIED artifact | Release constants use the production rewarded IDs; final artifact must be reviewed without rebuilding here. |
| Future Sight monetization | PASS | No Shop items, prices or billing products were created; monetization remains deferred. |
| Staging/debug exclusions | UNVERIFIED final artifact | Source separates debug/staging files and guards loopback origins, but the clean release artifact still requires a later review build. |

The current generated build artifacts were not treated as release evidence and
were not modified or rebuilt.

## 6. Championship schedule

The source scheduler uses Asia/Kolkata Saturday calculation and prepares the
next event before opening. The requested event is:

```text
Registration: 2026-12-28 08:00 IST
Competition:  2027-01-02 08:00–22:00 IST
Validation:   2027-01-03
Publication:  2027-01-04 08:00 IST
Capacity:     50
Entry fee:    Free
```

| Check | Result | Evidence / action |
|---|---|---|
| Schedule derivation | PASS (source) | `ChampionshipWeek`/`Events.reconcile()` use Asia/Kolkata and the weekly Saturday schedule. |
| Event reconciliation | UNVERIFIED production | Requires deployed logs and a read-only production status/config check. |
| Activation timing | FAIL for current known configuration | Current manifest has Championship disabled and no verified production activation. |
| Schedule feasibility | UNVERIFIED / high risk | At the assessment date, the first opening is imminent. If production is not safely configured and enabled before 2026-12-28 08:00 IST, the scheduler will move to the next weekly event, 2027-01-09. |
| Capacity and fee | PASS (source) / UNVERIFIED production | Default participant limit is 50 and no paid Championship entry path is configured in the reviewed source. |

Do not create or activate a production event. Recommendation: use the next
weekly event, **2027-01-09**, if all production gates are not verified and the
deployment is not safely live before the December 28 registration opening.

## Consolidated manual checklist

1. In Render, record the deployed SHA, repository, branch, Docker context,
   Dockerfile, start command, plan, JVM flags and effective environment.
2. Confirm production values: `CHAMPIONSHIP_ENV=production`,
   `FIREBASE_PROJECT_ID=PRODUCTION_PROJECT_ID=sudoku-5469d`,
   `SATURDAY_CHAMPIONSHIP_ENABLED=false`, capacity `50`, and
   `ACCOUNT_DELETION_ENABLED=true`.
3. Confirm the persistent purchase identity, Play Publisher, Firebase Admin,
   RTDN, cosmetic and SSV credentials/configuration are present and unchanged.
4. In Firebase, record project, active ruleset, indexes (`READY`), service
   account IAM and Auth/Google provider configuration. Compare rules to the
   reviewed repository proposal.
5. Reconcile `origin/master` with the frozen integration changes in a clean
   worktree, review all conflicts, and record the final immutable commit SHA.
6. Approve the next app version, signing identity, production origins and
   AdMob identifiers; later inspect the release artifact for staging/debug
   exclusions.
7. Decide whether December 28 is still safe. If not, target January 9 and keep
   Championship disabled until the approved deployment sequence completes.

## Recommended Phase 6 deployment sequence

1. Pin and review the clean source SHA; preserve the prior Render SHA and
   Firebase ruleset/index records for rollback.
2. Deploy backend with Championship disabled and account deletion enabled.
3. Verify startup logs, `/health`, `/ready`, Firebase identity, deletion
   worker, purchase verification and cosmetic/SSV configuration.
4. Release the production application only after package, Firebase project,
   origins, signing, shrinking, AdMob IDs and debug/staging exclusion checks
   pass.
5. Recheck backend/client compatibility and monitor without activating an
   event.
6. Separately authorize and enable Championship, then verify the prepared
   event/status and reconciliation timing. Do not use clock changes or direct
   data edits.
7. Roll back to the recorded known-good SHA if startup, security, billing or
   deletion checks fail; never rewrite Championship records to undo a release.
