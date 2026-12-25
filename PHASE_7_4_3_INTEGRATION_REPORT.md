# Phase 7.4.3 Authenticated Integration Report

## Executive summary

The staging APK authenticated, enrolled the disposable account in Global, and
successfully registered for the fresh `2027-01-02` championship event. The
registration remains active. The controlled clock was not advanced into
competition and no puzzle was started.

## Infrastructure

| Scenario | Result | Evidence |
|---|---|---|
| Firebase project isolation | PASS | Backend used `paper-sudoku-staging`; production remained pinned to `sudoku-5469d` |
| Backend health/readiness | PASS | `/health` and `/ready` passed |
| Local bind | PASS | `127.0.0.1:18080` |
| Controlled clock | PASS | Persisted registration-phase state for `2027-01-02` |
| ADB reverse | PASS | `UsbFfs tcp:18080 tcp:18080` |
| APK installation | PASS | Replacement staging APK installed with `adb install -r` |
| Production isolation | PASS | Production package/data were untouched |

## Authentication

| Scenario | Result | Notes |
|---|---|---|
| Google sign-in | PASS | Existing disposable staging session remained signed in |
| Backend authenticated communication | PASS | Championship eligibility and registration requests completed |
| Production authentication/data access | PASS | No production configuration was used |
| Token/credential exposure | PASS | No tokens or credentials were logged or reported |

## Global membership

| Scenario | Result | Notes |
|---|---|---|
| Enrollment | PASS | UI showed `StageFox`, rank `#1`, and `0 points` |
| Rules enforcement | PASS | Previously completed isolated Firestore suite: 6/6 |
| Membership persistence | PASS | Existing membership remained available after app restart |

## Championship registration

Before registration:

- Event: `2027-01-02`
- Status: `REGISTRATION`
- Capacity: `50`
- Reserved: `0`
- Remaining: `50`
- Sold out: `false`

After registration:

- UI: `PARTICIPANT · StageFox · REGISTERED`
- Capacity: `50`
- Reserved: `1`
- Remaining: `49`
- Sold out: `false`

| Scenario | Result | Evidence |
|---|---|---|
| Registration dates and authoritative server time | PASS | UI and backend showed 28 Dec registration and 2 Jan competition windows |
| Registration through actual app flow | PASS | `Reserve your seat` completed successfully |
| Firestore consistency | PASS | Exactly one non-withdrawn registration document exists at the expected event path |
| Duplicate seat consumption | PASS | Refresh/reload left the backend at one registration and 49 remaining |
| Registered state after restart | PASS | App restart preserved the registered participant state |
| Refresh idempotence | PASS | Refreshing timers/results did not create another registration |
| Competition unavailable before opening | PASS | Round controls displayed `Ready to start` but were disabled |
| Puzzle started | NOT TESTED | Intentionally not started |

The application correctly removed the reservation action after registration, so
no second reservation request was artificially forced through an unavailable
UI action. The backend registration count remained exactly one.

## Client fix

Modified:

- `app/src/main/java/com/paper/sudoku/data/championship/ChampionshipApiClient.kt`
- `app/src/test/java/com/paper/sudoku/championship/ChampionshipClientTest.kt`

Root cause: runtime client validation required HTTPS even for the approved local
debug transport, while Gradle and Android network security already allowed only
the loopback staging origin.

Safeguards:

- HTTP is accepted only for exact `http://127.0.0.1:18080`.
- Acceptance additionally requires debug mode, package
  `com.paper.sudoku.staging`, and championship functionality enabled.
- Non-loopback HTTP and other ports remain rejected.
- Release builds remain HTTPS-only.
- Redirect following remains disabled.
- Firebase token handling was unchanged.

Focused origin tests passed for approved HTTP, HTTPS, production HTTP rejection,
non-loopback HTTP rejection and wrong-port rejection.

## UI and reliability

- Championship screen opened without crashing after the fix.
- Registration confirmation and seat indicators rendered correctly.
- Schedule/countdown rendered the expected server-authoritative windows.
- No new crash was observed after reinstall.
- No puzzle gameplay was started.

## Remaining limitations

- A direct duplicate-registration HTTP request was not forced after the UI
  correctly removed the reservation action; refresh/idempotence and the final
  single-document Firestore state were verified instead.
- Competition gameplay, scoring, validation and publication remain untested by
  design.

## Final status

**PASS for Phase 7.4.3 registration integration.**

The app is left registered for `2027-01-02`, the backend remains running, and
the controlled clock remains at registration. Recommended next phase: obtain
approval before advancing the clock to competition.
