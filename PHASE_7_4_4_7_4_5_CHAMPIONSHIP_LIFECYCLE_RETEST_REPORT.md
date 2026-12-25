# Phase 7.4.4 / 7.4.5 Championship Lifecycle Retest Report

## Executive summary

A fresh isolated staging competition was completed end to end on the physical
Nothing A015. The existing StageFox account registered for event `2027-01-09`,
solved and submitted all four puzzles through the Android UI, passed
authoritative validation, and received published first place results.

**Final verdict: PASS for the staging championship lifecycle.**

The prior `2027-01-02` event, its receipts, and its report were preserved. No
production project or data was accessed.

## Environment

| Item | Result |
|---|---|
| Device | Nothing A015, `001206477007540` — ADB connected |
| Package | `com.paper.sudoku.staging` |
| Firebase project | `paper-sudoku-staging` |
| Account | StageFox |
| Fresh event | `2027-01-09` |
| Capacity | 50 |
| Registration | 1 reserved, 49 remaining |
| Backend | Local Ktor on `127.0.0.1:18080` |
| ADB reverse | `UsbFfs tcp:18080 tcp:18080` |
| APK rebuild | None |
| Production access | None |

The disconnected-phone condition was detected because the reverse mapping had
disappeared after reconnection. Restoring that approved mapping resolved the
app’s offline state; no application defect was found.

## Opening and registration

| Scenario | Result | Evidence |
|---|---|---|
| Fresh event prepared by supported staging reconciler | PASS | `2027-01-09`, version `9e39a06…`, capacity 50 |
| Registration phase | PASS | Clock advanced using `clock.sh` |
| App event visibility | PASS | UI showed `REGISTRATION OPEN` |
| Existing account registration | PASS | UI showed `StageFox · REGISTERED` |
| Seat allocation | PASS | Backend changed `0/50` to `1/50`, remaining 49 |
| Previous event preservation | PASS | `2027-01-02` remained separate with its prior registration/receipts |
| Competition opening | PASS | Backend changed to `PLAYING`; UI showed all four rounds ready |
| Opening timer behavior | PASS | No round timer started before selecting a puzzle |

## Puzzle submissions

All clues were extracted from participant-visible Android accessibility
descriptions. Each grid was solved locally and independently checked against all
original clues, rows, columns, and boxes. Every answer was entered through the
visible Android grid/keypad and submitted using the normal confirmation flow.

| Puzzle | Allowance | Start → submit | Elapsed | Base | Bonus | Expected | Awarded | Receipt |
|---|---:|---|---:|---:|---:|---:|---:|---|
| Easy 1 | 10:00 | `1799461845221 → 1799461867366` | 00:23 | 15.00 | 14.43 | 29.43 | 29.43 | PASS |
| Easy 2 | 10:00 | `1799461923423 → 1799461942027` | 00:19 | 15.00 | 14.53 | 29.53 | 29.53 | PASS |
| Medium | 15:00 | `1799461992014 → 1799462012872` | 00:21 | 30.00 | 29.30 | 59.30 | 59.30 | PASS |
| Hard | 25:00 | `1799462072111 → 1799462093490` | 00:22 | 40.00 | 39.41 | 79.41 | 79.41 | PASS |
| **Total** | **60:00** | — | **01:25 authoritative aggregate** | **100.00** | **97.67** | **197.67** | **197.67** | **PASS** |

The authoritative Firestore attempt document contains exactly four correct
receipts:

- Easy 1: `remainingSeconds=577`, `totalCents=2943`
- Easy 2: `remainingSeconds=581`, `totalCents=2953`
- Medium: `remainingSeconds=879`, `totalCents=5930`
- Hard: `remainingSeconds=1478`, `totalCents=7941`

The scoring formula was independently applied as:

`base + round(base × remainingSeconds ÷ allowance)`, rounded half-up in
hundredths of a point.

## Gameplay reliability

| Scenario | Result | Evidence |
|---|---|---|
| Number entry | PASS | All four boards completed through keypad input |
| Notes | PASS | Notes toggle exercised on Easy 1 |
| Erase | PASS | Erase exercised on Easy 1 |
| Undo | PASS | Undo exercised on Easy 1 |
| Given-cell protection | PASS | Original clue cells remained protected |
| Draft corruption | PASS | No invalid draft or clue mutation observed |
| Normal submission confirmation | PASS | Four permanent confirmations completed |
| Progression | PASS | UI advanced `1/4 → 2/4 → 3/4 → 4/4` |
| Completion screen | PASS | “Championship completed” rendered |
| Finish Championship | PASS | Finish action completed without an extra submission |
| Duplicate seat consumption | PASS | Seat remained `1/50` |
| Duplicate receipt creation | PASS | One receipt per round in Firestore |
| Completed-puzzle replay | PASS | Completed rounds exposed receipt state, not Start question |

Screenshots and captured UI artifacts:

- `/tmp/opencode/retest-e1-start.xml`
- `/tmp/opencode/retest-e1-filled.png`
- `/tmp/opencode/retest-e2-filled.png`
- `/tmp/opencode/retest-m-filled.png`
- `/tmp/opencode/retest-h-filled.png`
- `/tmp/opencode/retest-completion.png`
- `/tmp/opencode/retest-results-restart.png`

## Closure and validation

| Scenario | Result | Evidence |
|---|---|---|
| Competition closure at 22:00 IST | PASS | Clock advanced to scheduled validation instant |
| New rounds after closure | PASS | App showed `RESULTS UNDER VALIDATION`; no Start question actions |
| Receipt preservation | PASS | All four receipts remained intact |
| Validation | PASS | Event `validated=true`; one eligible row |
| Validation repeat safety | PASS | One validation document/audit record; no duplicate result |
| Premature results denial | PASS | Results were withheld during validation |

Validation record:

- Eligible entries: 1
- StageFox score: `19767` cents
- Aggregate solve time: `82986` ms
- Position: `1`
- Reward: `10000`

## Publication and leaderboard

| Scenario | Result | Evidence |
|---|---|---|
| Scheduled publication | PASS | Event became `PUBLISHED` at `1799634610212` |
| Official leaderboard | PASS | StageFox, rank `#1`, `197.67` points |
| Event association | PASS | `2027-01-09` |
| Completion status | PASS | One qualifying entry |
| Aggregate solve time | PASS | `82,986 ms` authoritative |
| First-place medal | PASS | Grand Champion medal displayed |
| Championship credits | PASS | `10,000` credits displayed and ledgered |

The physical app displayed:

- `Official results`
- `#1 · 197.67 championship points`
- `StageFox`
- `+10000 credits`
- `Grand Champion medal`
- `2027-01-09 · 1 qualifying entries`

## Settlement integrity and persistence

Read-only Firestore verification found:

- Exactly one `private/validation` document.
- Exactly one `private/settlement` document.
- Exactly one `audit/validated` record.
- Exactly one `audit/published` record.
- One credits ledger entry at `users/{uid}/championship/credits/events/2027-01-09`.
- Credits total: `10000`.
- One medal at `users/{uid}/championshipMedals/2027-01-09`, place 1.
- One championship summary total of `10000`.

The app was force-stopped and restarted after publication. Official history was
reopened and the `2027-01-09` result was loaded again, showing the same rank,
score, credits, and medal.

Repeated result/history reads did not create additional credits, medals,
settlement markers, or receipts. Settlement processing is guarded by the
existing sealed marker and was not manually invoked.

## Limitations

- A second submission request was not artificially forced after completion
  because the application correctly removed the replay action. Duplicate
  prevention was verified through the locked UI state, one receipt per round,
  and stable settlement/ledger documents.
- No production deployment or release build was tested.
- No load or concurrency testing was performed.

## Final production-readiness verdict

**PASS for the requested staging Phase 7.4.4 / 7.4.5 physical-device
integration lifecycle.**

The fresh event completed registration, all four gameplay submissions,
authoritative scoring, validation, publication, leaderboard display, medal
settlement, credit settlement, and restart persistence without modifying
production or bypassing the application.
