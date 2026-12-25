# Championship integration — production readiness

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
