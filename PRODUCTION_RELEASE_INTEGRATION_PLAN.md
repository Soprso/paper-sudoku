# Production Release Integration Plan

**Status:** Preparation only — no Git integration performed
**Target first production Championship:** `2027-01-02`

## Recovery snapshot

A permission-restricted recovery snapshot was created outside the repository:

`/home/soumyadeep/.local/share/paper-sudoku/recovery/20261225T054526Z`

Contents:

- `tracked-working-tree.patch` — binary Git patch from `HEAD` containing all
  modified tracked paths.
- `untracked/` — legitimate untracked source, resources, tools and reports.
- `status.txt` and `metadata.txt`.
- `SHA256SUMS`.

Snapshot verification passed:

- Git patch applies cleanly to an archive of local `HEAD`.
- Reconstructed tracked modified files match the working tree.
- Reconstructed selected untracked files match the working tree.
- SHA-256 manifest verification passed.

The snapshot contains no credentials, tokens, keystores, Firebase Admin JSON,
Google services configuration, build outputs or local clock state. Sensitive
local files were explicitly excluded.

## Working-tree categorization

### Championship implementation

Modified client/domain/server paths include:

- `app/src/main/java/com/paper/sudoku/data/championship/*`
- `app/src/main/java/com/paper/sudoku/domain/championship/*`
- `app/src/main/java/com/paper/sudoku/presentation/global/*`
- `app/src/main/java/com/paper/sudoku/presentation/profile/ChampionshipMedals.kt`
- `championship/src/main/kotlin/com/paper/sudoku/championship/Paper.kt`
- `championship-server/src/main/kotlin/paper/server/{Api,Events,Participation,Publication,Records,Main}.kt`
- `championship-server/src/main/kotlin/paper/server/ChallengeVault.kt`
- Championship API/README documentation.

Untracked Championship source includes medal artwork, notification scheduling,
visuals, local integration clock and `tools/local-integration/`.

### Account deletion compatibility

- `app/src/main/java/com/paper/sudoku/data/auth/AccountDeletion.kt`
- account/profile/settings UI and retention scheduler changes
- `championship-server/src/main/kotlin/paper/server/AccountDeletion.kt`
- deletion tests and `ACCOUNT_DELETION.md`

### Staging infrastructure

- Debug-only Championship panel/sandbox/submission files.
- `LocalIntegrationClock.kt`
- `tools/local-integration/`
- debug manifest and network security resource.

These must remain debug/staging-only. Controlled-clock code must not enter the
release source set or production environment.

### Gameplay audio

- `app/src/main/java/com/paper/sudoku/util/Feedback.kt`
- `app/src/main/java/com/paper/sudoku/presentation/game/GameScreen.kt`
- `app/src/main/java/com/paper/sudoku/presentation/game/LineWave.kt`
- `app/src/main/res/raw/correct_number_pop.mp3`

This replaces the correct-entry sound and synchronizes completion-wave pops.
Manual audible approval is **not recorded**.

### Tests

- App Championship client, font and debug sandbox tests.
- Server account deletion, API, persistence, settings and local-clock tests.
- Existing reports state the full app suite passed 419/419 and server tests
  passed, but those results predate this integration preparation.

### Documentation and reports

- `ACCOUNT_DELETION.md`
- `CHAMPIONSHIP.md`
- `championship-server/API.md`
- `championship-server/README.md`
- Phase reports
- `FINAL_PRODUCTION_RELEASE_APK_REPORT.md`

### Generated artifacts

No build outputs are included in the recovery snapshot. Existing Gradle
outputs, lint reports and APKs are not source recovery inputs.

### Local configuration and sensitive credentials

Local production/staging keystores, binding keys, purchase identity keys,
Firebase Admin credentials, Google service configuration and controlled-clock
state are outside the snapshot and must remain outside Git and portable source
archives.

## Branch divergence

| Reference | SHA |
|---|---|
| Common ancestor | `7fdfae60ae41672e0e60cec8aae3477ed242cfe5` |
| Local `HEAD` | `fb8030ee40a7130d3dd560dd6019f17aee1f8664` |
| `origin/master` | `a0b10fadff10ab6cf3bf9f8c7f6fe0d6a80f2366` |

Neither branch contains the other.

Local-only work includes the 1.1.0 bundle, Board Studio/cosmetics integration,
Christmas branding and the current uncommitted Championship, deletion, audio,
staging and report changes.

Remote-only work includes the later cosmetic entitlement/SSV security series:
UID-bound reward sessions, expired-session cleanup, signed Console probes,
strict AdMob unit matching, sanitized SSV rejection logging and audited
Firestore-rule updates.

The remote security series is not incorporated locally. The local Championship
and audio work is not incorporated into `origin/master`.

## Potential semantic conflicts

Highest-risk overlap files:

- `championship-server/src/main/kotlin/paper/server/Main.kt`
- `championship-server/src/main/kotlin/paper/server/Api.kt`
- `championship-server/src/main/kotlin/paper/server/AccountDeletion.kt`
- `championship-server/src/main/kotlin/paper/server/Pencils.kt`
- `championship-server/src/main/kotlin/paper/server/ChallengeVault.kt`
- `championship-server/src/main/kotlin/paper/server/Database.kt`
- `firestore.rules`
- `app/build.gradle`
- `app/src/main/java/com/paper/sudoku/SudokuApplication.kt`
- `app/src/main/java/com/paper/sudoku/data/preferences/SettingsRepository.kt`
- `app/src/main/java/com/paper/sudoku/presentation/SudokuApp.kt`
- `app/src/main/java/com/paper/sudoku/presentation/game/GameScreen.kt`
- `app/src/main/java/com/paper/sudoku/presentation/components/SudokuBoard.kt`
- `app/src/main/java/com/paper/sudoku/presentation/settings/SettingsScreen.kt`

Required semantic review:

1. Preserve remote UID binding, SSV verification, signed Console probes,
   expiration cleanup and abuse/rate-limit protections.
2. Preserve purchase identity isolation for Fast Pencils and Challenge Vault.
3. Preserve account-closure fences, recent-auth requirements, resumable cleanup,
   retry behavior and retention rules.
4. Preserve Championship server-authoritative validation, publication,
   settlement and idempotency.
5. Keep production HTTPS enforcement and production/staging Firebase isolation.
6. Keep loopback HTTP and controlled clocks restricted to debug/local
   integration.
7. Keep `CHAMPIONSHIP_ENABLED=false` in production by default until explicit
   activation.

## Recommended integration sequence

No commands in this section were executed.

1. Obtain or create a clean integration worktree from `origin/master`; do not
   integrate in the dirty working tree.
2. Preserve the recovery snapshot and verify its checksum before use.
3. Integrate/review the remote cosmetic/SSV security commits first.
4. Apply the Championship server/domain/client changes as a distinct reviewed
   change set.
5. Apply account-deletion compatibility changes and reconcile shared server
   files manually.
6. Apply audio changes and verify debug-only staging files remain excluded from
   release source sets.
7. Reconcile `firestore.rules` against the deployed production rules; do not
   deploy rules during this preparation phase.
8. Run focused server/client tests, security tests and release lint on the
   clean integration branch.
9. Re-run staging physical-device Championship acceptance and manually approve
   audio before production packaging.
10. Review the final diff for secrets, loopback origins, clock code, debug
    panels, mock transports and staging package suffixes.
11. Produce a clean immutable reviewed SHA for deployment; keep production
    Championship disabled until the January 2 activation window.

Suggested preparation commands, for approval only:

```sh
git fetch origin
git worktree add ../paper-sudoku-release-integration origin/master
cd ../paper-sudoku-release-integration
git log --oneline --graph --decorate --all
git diff --stat 7fdfae6..origin/master
```

The actual branch integration, commit, merge, rebase and push require separate
approval and were not performed.

## Existing validation evidence

| Area | Evidence | Status |
|---|---|---|
| Four-puzzle physical-device Championship lifecycle | Staging report: all four UI submissions and correct receipts | PASS in staging |
| Validation/publication | Staging report: published leaderboard and official results | PASS in staging |
| Credits and medal settlement | Staging report: 10,000 credits and Grand Champion medal | PASS in staging |
| Settlement idempotency | Staging report: stable markers/ledger/medal after restart and repeated reads | PASS in staging |
| Pop sound replacement | Asset imported and APK previously installed | Implemented |
| Synchronized completion audio | Code synchronized to animation callbacks | Manual approval missing |
| Account deletion | Unit coverage and unauthenticated production 401 probe | Authenticated disposable lifecycle missing |
| Capacity/concurrent registration | No load or concurrency testing in lifecycle report | NOT TESTED |

The staging lifecycle does not prove production backend readiness. No
production account was deleted, no production Championship was activated and
no production purchase was exercised.

## Security-sensitive review checklist

Before integration approval, explicitly review:

- Firebase Auth token verification and Google-provider enforcement.
- Account-closure fence checks in every affected write path.
- Admin Auth deletion and Firestore cleanup permissions.
- Purchase identity key separation from membership binding.
- Play Publisher credential path and token/reversal handling.
- AdMob SSV signature, timestamp/replay, unit and UID binding.
- Fast Pencil idempotency, entitlement ownership and refund/reversal handling.
- Challenge Vault restore/recovery ownership binding.
- Championship request binding, deadline enforcement, receipt idempotency and
  publication settlement seals.
- Firestore rules and index compatibility.
- Logs contain no tokens, Authorization headers, grids, private keys or
  personally identifying deletion data.

## Rollback strategy

### Before production activation

- Keep the reviewed production service at its known-good SHA and flags off.
- Do not deploy from the dirty working tree.
- If an integration candidate fails review, discard only that disposable
  integration worktree after preserving any requested evidence; do not alter
  the recovery snapshot or source branch.

### During deployment

- Record the prior Render deployment SHA, ruleset ID and environment flags.
- Deploy the reviewed immutable SHA with Championship disabled first.
- Verify startup, health, readiness, billing and deletion prerequisites.
- Roll back to the recorded prior SHA if startup or security checks fail.

### After activation

- Prefer rolling forward or using a compatible known-good SHA.
- Do not disable the deletion worker while closure jobs or valid closure tokens
  are outstanding.
- Do not delete or rewrite Championship records to undo a deployment.
- Any unpublished-event void must use the documented operator incident
  workflow, never a clock rollback or direct data edit.

## Current blockers

1. Actual branch integration has not been performed or reviewed.
2. Remote cosmetic/SSV changes need semantic reconciliation with local work.
3. Production deployed SHA, Render effective configuration, Firebase IAM,
   rules, indexes and credential validity need operator evidence.
4. Production Championship must remain disabled by default.
5. Audio manual approval is still missing.
6. Authenticated disposable-account deletion testing is still missing.
7. Capacity and concurrent registration protections remain untested.

No Git integration, commit, merge, rebase, reset, stash, push, deployment,
Firebase write, IAM/rules/index change or APK/AAB build was performed.
