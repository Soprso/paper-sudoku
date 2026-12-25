# Phase 4.2 Authenticated Account Deletion Report

**Current status (2026-12-25): PASS — authenticated fixture-B deletion completed.**
The earlier blocker and failure traces below are retained as historical evidence.

## Integrated correction and identity gate

The reported “We couldn’t confirm the request. Return to Settings…” string
was `DeletionState.FAILED`, not the Google verification catch. For a fresh
submission, that path follows Firebase reauthentication, forced token refresh,
Google provider verification and UID recheck. The old Championship debug build
had `PENCIL_ORIGIN=""`. `AccountDeletion.api` initialized from it at
`checkOwner`, so the origin validator throws `IllegalArgumentException` before
persisting a ticket or making HTTP calls. A regression test reproduced that
rejection. This explains the reported post-verification failure; it is not a
recovered Firebase error code. No independent Firebase failure was established
or declared resolved. The earlier picker availability issue is separate.

Deletion now uses the approved 127.0.0.1:18080 endpoint only for the explicitly
enabled staging debug package with empty Pencil origin. Release still uses
its configured Pencil service. The server uses real UTC for the 0–300 second
Google auth-time check, separate from the competition clock. Authentication,
UID checks, status-only ticket recovery and closure sequencing are retained.
Debug tag `PaperVerification` emits stage, sanitized category/code and HTTP
status only. Errors before submission allow retry with the same confirmation;
a definitive service failure requires fresh consent and verification. Cancel
returns to Settings. Ambiguous requests retain ticket recovery, not a new POST.

21 focused JVM tests passed (2 diagnostics/origin, 2 deletion polling, 12
Championship client, 5 Future Sight). Built one integrated staging debug APK
including the Fast Pencil lock. `adb install -r` succeeded on Nothing A015;
first install time unchanged. APK SHA-256:
`5b3364480d714eecb1f6367b26ca7a21764a97068e0610e3dd291cc7604090b3`.
Staging project and both existing flags confirmed; /ready passed. Restored
ADB reverse tcp:18080. Clock digest unchanged from the baseline below.

Read-only Firebase Admin lookup confirmed B is enabled, verified, Google-linked,
with display name Satoru Gojo. Prior UID fingerprint matched; full UID matched
both StageFox registration documents. No B closure existed. Sealed events
2027-01-02 and 2027-01-09 each reserved 1/50. The January 9 B row is rank 1,
19,767 cents, 82,986 active ms, submitted 1799462093490, reward 10,000.
The January 2 settlement had no matching B row; do not infer a second award.

The installed staging Profile’s authenticated email matched only the private
owner fixture, not A or B. Stopped before opening deletion or changing sign-in.
Operator must select B in staging Profile. Recheck the live identity before any
destructive action. Request, fence, anonymization, ranking/accounting and seats,
personal cleanup, Auth-last, local sign-out and unrelated-account isolation are
all pending live verification. Do not repeat the historical recovery instructions
below against the owner account.

## Final correction build checkpoint

The root-cause correction was implemented in the Settings destination: it now
collects `app.authRepository.currentAccount` directly, rather than relying on a
parent value captured by a restored Navigation entry. Delete/Restore routes
also no longer remember an owner without an account key. This preserves the
same authoritative repository and all UID checks; it does not force visibility.

Focused verification passed:

- app deletion/origin/diagnostic, polling, Championship client and Future Sight
  tests;
- server Persistence, API, Settings and AccountDeletion tests;
- corrected deadline-boundary test.

One staging debug APK was built and installed with `adb install -r`:
`b3f78b9ac1d6ef38f5b8bc704d0209fc3508efb5f48ed16198a728766363b9f8`.
Original install time was preserved. No clock file changed.

After this install and process recreation, the physical device currently
renders Settings as genuinely logged out (“Make it yours”), so the Account
section is correctly hidden by the new authoritative gate. Profile/Settings
consistency cannot yet be accepted because fixture B is not currently restored
in Firebase Auth on the device. No deletion request or reauthentication
diagnostic was generated. Operator must sign in again with fixture B only; do
not select another account. Then verify the Account section appears before
opening deletion.

## Historical evidence

## Executive summary

The connected staging app is authenticated as the designated disposable account.
The Profile screen showed the `StageFox` profile and signed-in Google state, and
the private staging fixture comparison matched tester `B`. The deletion flow
was opened and its confirmation/cancellation behavior was exercised.

Deletion then stopped at the required recent Google reauthentication step:
Android Credential Manager did not offer the designated disposable Google
account. No primary or unrelated account was selected. The deletion request was
not submitted and no account was modified.

The prerequisite dedicated staging `PURCHASE_IDENTITY_KEY` was provisioned
after confirming that staging contains no purchase recovery associations. The
key is private and is not reproduced here. The production purchase-identity
key was not read, used, copied, or exposed.

## Phase 4.1 audio approval

The operator approved all eight manual audio checks. The integrated
`correct_number_pop` implementation is frozen for this release.

## Integrated source

- Branch: `release/championship-integration`
- Revision: `000a8b750c31c95afb84a0f08cfb2f4798e6effa`
- Existing staging APK was reused; no rebuild was performed.
- Nothing A015 and the staging package remain installed.

## Environment verification

The staging backend was restarted from the integrated source with:

- Firebase project: `paper-sudoku-staging`
- `CHAMPIONSHIP_ENV=development`
- `SATURDAY_CHAMPIONSHIP_ENABLED=true`
- `ACCOUNT_DELETION_ENABLED=true`
- Dedicated staging purchase identity: present and accepted
- Local loopback bind: `127.0.0.1:18080`
- Existing clock file was preserved.
- ADB reverse mapping remained `tcp:18080`.

Startup: **PASS**. Health and readiness: **PASS**. Both feature flags and the
staging project were verified from the backend process environment. The
controlled-clock SHA remained
`1db1e5d2056286b08178371bee37d7fc02ed334d031e8fb40ce673cb8dbd4094`.
The backend remains running and the ADB reverse mapping is active.

Secret storage:

- Staging directory: mode `0700`.
- New key file: mode `0600`, outside the repository.
- Key was generated with OpenSSL CSPRNG and has 256 bits of decoded entropy.
- It was never printed, logged, committed, or included in a report/archive.

## Disposable account identity

Existing staging lifecycle reports identify the disposable tester as `StageFox`.
The current app showed `StageFox` and signed-in Google, and its displayed
identity matched the private tester fixture `B`. The Firebase UID was handled
only by the app/backend and is redacted from this report. No authentication
token or raw identity value was exposed.

## Pre-deletion Championship and account state

Read-only staging inspection captured the following state before deletion:

- Event: `2027-01-02`
- Event capacity: `50`
- Event roster/reserved seats: `1`
- Registration document count: `1`
- Registration: `withdrawn=false`, participant name `StageFox`
- Attempt document count: `1`
- Submission document count in the event path: `0`
- Event metadata: validated and published; no void marker
- Staging Global UI: `StageFox`, rank `#1`, `14,030` lifetime points
- Global player document count: `1`
- Global medal document count: `1`
- Purchase receipts/settlements/Vault records: none found in the read-only
  collection inspection
- Account-closure documents: `0`

This is a completed/published participant state based on event metadata and
public Global state. No record was changed.

## Deletion workflow

| Scenario | Result |
|---|---|
| Deletion option inspected | PASS |
| Confirmation screen inspected | PASS |
| Cancellation behavior | PASS; returned without changing the signed-in account |
| Authenticated deletion request | NOT TESTED; blocked by reauthentication |
| Google reauthentication | BLOCKED; designated account absent from Credential Manager |
| Closure fence | NOT TESTED live; existing focused tests remain evidence |
| Cleanup completion | NOT TESTED |
| Firebase Auth deletion | NOT TESTED |
| Signed-out application state | NOT TESTED |
| Local account cleanup | NOT TESTED |

No Firestore documents, Firebase Auth users, purchase records, Championship
records or historical events were modified.

## Championship integrity

The account's current lifecycle state was inspected read-only and is a
published participant with one active registration and one attempt. Because
deletion was not submitted, all mutation-dependent Championship
scenarios remain **NOT TESTED**:

- Published participant anonymization.
- Historical ranking/settlement preservation.
- Reserved-seat preservation after deletion.
- Closure-fence rejection after deletion.
- Other-participant data isolation after cleanup.

Existing automated and prior staging lifecycle reports remain separate evidence;
they are not live deletion results.

## Read-only staging record inspection

Authorized read-only Firestore inspection found:

- `pencilSettlements`: 0
- `pencilReceipts`: 0
- `pencilBeneficiaries`: 0
- `challengeVaultReceipts`: 0
- `challengeVaultEntitlements`: 0
- `accountClosures`: 0
- `pencilWallets`: 1 record, with no purchaser field

No purchase recovery association exists that could be invalidated by the newly
generated key. No UID, token, credential, or raw document value was printed or
included in this report. Championship records were inspected read-only and were
unchanged.

## Security and safety result

- Production purchase identity was not reused: **PASS**
- Dedicated staging key storage and startup validation: **PASS**
- No credentials or tokens exposed: **PASS**
- No production account/application touched: **PASS**
- No clock advancement or historical event modification: **PASS**
- No account deletion performed: **PASS**
- Backend with both flags enabled: **PASS**
- Disposable account identity confirmed in current app: **PASS**
- Required Google reauthentication available: **BLOCKED**
- Authenticated deletion lifecycle: **NOT TESTED**

## Required next step

Make the already-designated disposable Google account available to Android
Credential Manager, then retry the same deletion screen and select only that
account for recent-auth verification. Do not select any listed primary or
unrelated account. After successful reauthentication, repeat the approved
deletion flow and verify the cleanup and Championship invariants. Do not create
synthetic purchases or re-create an account after deletion.

## Credential Manager blocker investigation

Focused read-only review found:

| Check | Result |
|---|---|
| Normal sign-in account filtering | No defect found |
| Deletion reauthentication filtering | No defect found |
| Staging OAuth package/client configuration | PASS |
| Current Firebase identity binding | PASS |
| Device account availability | AccountManager reports the designated Google account present |
| Credential Manager availability | BLOCKED; designated account was not offered |
| Destructive bypass or identity weakening | Not performed |

Implementation details:

- Normal sign-in first requests
  `setFilterByAuthorizedAccounts(true)`, then retries with
  `setFilterByAuthorizedAccounts(false)` on `NoCredentialException`.
- Deletion reauthentication directly requests
  `setFilterByAuthorizedAccounts(false)`. It therefore does not exclude the
  designated account through an authorized-only filter.
- Both paths use the same Web OAuth client resource and
  `GetGoogleIdOption.setServerClientId`.
- The staging Firebase configuration contains the
  `com.paper.sudoku.staging` Android registration and both Android (`type=1`)
  and Web (`type=3`) OAuth clients.
- Reauthentication checks the current Firebase UID before requesting a
  credential, uses Firebase `reauthenticate` with the returned Google token,
  and refreshes/verifies the same UID and Google provider afterward. Firebase
  rejects a token belonging to a different Firebase user; no account-switch
  bypass is present.

The evidence points to a device/provider credential-state issue rather than an
application authorized-account-filter defect: Android AccountManager contains
the designated Google account, but Credential Manager did not present it in the
reauthentication picker. Cached/authorized credential state cannot be repaired
read-only without changing device/account state, so it was not cleared.

Operator-only recovery instructions:

1. On Nothing A015, verify the designated Google account is enabled under
   **Settings → Passwords & accounts → Google** and that Google Play services
   and the system Credential Manager are current.
2. Return to Paper Sudoku and use the normal Profile sign-out/sign-in flow,
   explicitly choosing the designated disposable account. Do not choose any
   primary or unrelated account. This re-establishes the app authorization
   without clearing application data.
3. Reopen Delete Account and retry recent authentication. The picker must show
   the designated account before continuing.
4. If it remains absent, stop and have the operator repair the device's Google
   Credential Manager state; do not remove accounts, clear app data, bypass
   reauthentication, or select another account.

## Latest deletion failure investigation

The later manual retry was investigated read-only.

### Environment and identity

- The installed/foreground application is `com.paper.sudoku.staging`.
- Backend project is `paper-sudoku-staging`.
- `ACCOUNT_DELETION_ENABLED=true` and
  `SATURDAY_CHAMPIONSHIP_ENABLED=true`.
- The current Profile screen shows `Satoru Gojo` and the designated Google
  account's signed-in state.
- Firebase Auth `accounts:lookup` matched the private fixture `B`.
- The returned Firebase UID matched the UID in the existing `2027-01-02`
  Championship registration (reported only as a redacted hash in diagnostics).
- The profile-name difference is therefore a display-name change on the same
  Firebase account, not a different account.
- `Satoru Gojo` is the current Firebase/app display name; `StageFox` is the
  prior public Championship name.

### Failure trace

Available Android logcat entries show:

1. Credential Manager started for `com.paper.sudoku.staging`.
2. Google ID provider filtering accepted the Google ID token option.
3. Google provider returned a valid response.
4. Credential Manager emitted `CREDENTIALS_RECEIVED`.
5. A credential entry was selected and `onFinalResponseReceived` fired.
6. The app then displayed its generic
   “We couldn't verify your Google account” error.

There is no application log of the caught exception. The current
`GoogleAuthRepository.reauthenticate()` performs Firebase
`user.reauthenticate(...)` and then forced token verification, but
`AccountScreen` catches all exceptions and replaces them with the generic
message. Consequently, the exact Firebase exception/code cannot be recovered
from this attempt.

The failure is therefore localized to **after Credential Manager retrieval and
before the backend deletion request**. The likely failure boundary is Firebase
`reauthenticate` or the subsequent forced `ensureAuthenticated(refresh=true)`;
this is not proven to be a specific Firebase code from available logs.

### Backend and data outcome

- No deletion request reached Ktor: the backend log contains startup
  configuration only and no deletion request/closure entry.
- `accountClosures` remains empty.
- The app remains signed in.
- Existing Championship registration, attempt, roster/reserved-seat count,
  public ranking and account data remain intact.
- No partial cleanup, Auth deletion, closure fence, or Championship mutation
  occurred.

### Smallest safe correction proposal

Do not add a destructive bypass. Before another APK build, make the following
small, reviewable correction:

1. Add stage-specific, sanitized diagnostics around credential parsing,
   Firebase reauthentication and forced token verification, recording only a
   stable stage and Firebase exception category/code—not tokens, emails or
   credentials.
2. Preserve the existing Firebase UID checks and fail closed on mismatch.
3. Replace the generic error with actionable stage-specific retry text and a
   retry-verification action that keeps the deletion screen/checkbox state,
   rather than forcing the user back Home.
4. Optionally add an explicit Google-account identity comparison only if the
   Credential Manager API exposes a verified identity claim; never trust an
   unverified display name or bypass Firebase reauthentication.

`GetSignInWithGoogleOption` is not yet justified as the correction: the current
`GetGoogleIdOption` already returned a credential, so changing option types
would not address the observed post-retrieval failure. An APK rebuild would be
necessary only after this correction is approved and implemented. No code was
modified and no APK was rebuilt during this investigation.

## Latest operator handoff attempt

Fixture B identity was reverified read-only before any destructive action:

- Firebase UID hash: `3568dde0e158`.
- Display name: Satoru Gojo; Google-linked and enabled.
- Exact UID matched active StageFox registrations for `2027-01-02` and
  `2027-01-09`; both remain `capacity=50`, `reserved=1`, `withdrawn=false`.
- No deletion request, closure document or account mutation was created.

The running APK then showed an inconsistent UI state: Profile displayed Satoru
Gojo, fixture B's email, and “Signed in with Google”, but the Settings
route rendered “Make it yours” and omitted the signed-in Account/Delete Account
section. Deletion was not opened or bypassed. This prevents the required manual
Google reauthentication and is the current Phase 4.2 blocker. No
`PaperVerification` diagnostics were emitted because no verification attempt
started.

The installed APK remains the previously approved integrated build with the
origin correction and diagnostics. Operator action required: restore a
consistent signed-in state in the staging app, then return to Settings and
confirm that the signed-in Account section is visible. Do not select another
Google account. Once visible, the operator must be notified if Credential
Manager opens; only fixture B may be selected. Phase 4.2 lifecycle verification
is otherwise pending, including closure fence, anonymization, reserved-seat
preservation, settlement integrity, cleanup, Auth-last deletion and local
sign-out.

## Credential Manager retry checkpoint

After the final auth-gate correction, debug diagnostics showed
`profileAccountPresent=true` and `settingsOwnerPresent=true`; the physical
Settings Account section exposed Delete Account. Fixture B remained the exact
UID match (`3568dde0e158`). The latest APK was installed with `adb install -r`
(SHA-256 `04286be1f4b2d07cb41ba4534a6e5c3348fb1a20f6edec053bc843f9403f8bc1`).

Tapping Delete Account opened Credential Manager successfully, but the picker
listed only unrelated Google accounts and did not list fixture B. The picker
was cancelled without selecting another account. This proves the app reached
the Google reauthentication stage; Firebase reauthentication, forced refresh,
backend deletion, closure processing, Auth deletion and local sign-out remain
NOT TESTED. No PaperVerification failure code was produced because no
credential was selected.

## Completed authenticated deletion

The expanded Credential Manager path was used and only
fixture B / Satoru Gojo was selected. No password, biometric or
security challenge appeared.

- `PaperVerification`: identity, Google picker, Google token, Firebase
  reauthentication, forced token, client, delete request, status and cleanup
  all completed `OK`.
- The first POST attempt reported `OFFLINE` without an HTTP response.
  After restoring the service and ADB reverse, status returned `UNKNOWN_TICKET` (404);
  no duplicate destructive request was sent.
- A fresh consent and verification submitted one accepted deletion request.
  Closure processing reached `DONE`; `cleanup=ACCOUNT`, `pending=false`, and a
  completion proof exists.
- Firebase Auth lookup for fixture B returned no user after completion.
- `2027-01-02` and `2027-01-09` registration, attempt and draft subcollections
  contain zero documents. Both event roots remain present with capacity `50`
  and roster count `1`. The actual roster values were not captured.
- Only fixture B was selected. Home returned after `CLEANUP OK`; unrelated
  profiles were not independently compared before/after.

### Evidence boundary (Phase 5.1)

The lifecycle PASS is not a live settlement comparison. January 2 had no B
award row to compare. January 9 had a recorded pre-deletion row, but no
post-deletion row or public ranking capture here. Removal of name/binding,
the precise tombstone, unchanged position, score, timing and reward, and
absence of redistribution are therefore unverified live. Separate automated
coverage is described in the Phase 5.1 report. Do not recreate the fixture.
