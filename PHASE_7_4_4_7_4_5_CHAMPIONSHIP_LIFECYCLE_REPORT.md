# Phase 7.4.4 / 7.4.5 Championship Lifecycle Report

## Executive summary

The authorized physical-device run verified competition opening and two
successful participant-facing submissions. The run could not complete the
four-puzzle lifecycle: the local automation was suspended while Medium was
active, the monotonic controlled clock continued advancing, and Medium expired
without a receipt. Hard was never started. The event was not rolled back or
modified.

**Overall lifecycle result: BLOCKED / NOT PASS.**

## Environment

| Item | Value |
|---|---|
| Device | Nothing A015, `001206477007540` |
| Package | `com.paper.sudoku.staging` |
| Firebase project | `paper-sudoku-staging` |
| Account | StageFox |
| Event | `2027-01-02` |
| Capacity | 50 |
| Registration | 1 active seat, 49 remaining |
| Transport | `adb reverse tcp:18080 tcp:18080` |
| Backend | Local Ktor, loopback `127.0.0.1:18080` |

No production project, production package, production data, IAM, rules,
release artifact, or private solution document was accessed.

## Competition opening

| Scenario | Result | Evidence |
|---|---|---|
| Advance to 08:00 IST opening | PASS | Controlled clock entered `PLAYING` |
| Server phase transition | PASS | `/v1/weeks/2027-01-02` returned `PLAYING` |
| Registered player entry | PASS | UI showed `StageFox · REGISTERED` |
| Question paper availability | PASS | Official paper opened on device |
| Opening did not start a round timer | PASS | All four cards initially showed `Ready to start` |
| Global close | VERIFIED | Authoritative close is 22:00 IST |
| Opening countdown | PASS | UI displayed the server-authoritative competition state |

## Puzzle results

| Difficulty | Allowance | Actual elapsed | Base | Time bonus | Expected | Awarded | Status |
|---|---:|---:|---:|---:|---:|---:|---|
| Easy 1 | 10:00 | 7:08 | 15.00 | 4.30 | 19.30 | 19.30 | PASS |
| Easy 2 | 10:00 | 0:39 | 15.00 | 14.00 | 29.00 | 29.00 | PASS |
| Medium | 15:00 | 15:00+ | 30.00 | 0.00 | 0.00 after expiry | 0.00 / no receipt | BLOCKED |
| Hard | 25:00 | NOT STARTED | 40.00 | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED |
| **Total** | **60:00** | — | **100.00** | — | — | **48.30 confirmed** | **INCOMPLETE** |

Expected scores use the authoritative implementation:

`base + round(base × remainingSeconds ÷ allowance)`, rounded half-up in
hundredths of a point. The authoritative Easy 1 receipt contained
`remainingSeconds=172`, `baseCents=1500`, `bonusCents=430`, and
`totalCents=1930`. Easy 2 contained `remainingSeconds=560`,
`baseCents=1500`, `bonusCents=1400`, and `totalCents=2900`.

## Physical-device gameplay verification

### Easy 1 and Easy 2 — PASS

- Clues were extracted only from visible Android accessibility descriptions.
- Each board was solved independently with a local constraint solver.
- Solutions were checked against every visible clue and Sudoku row, column,
  and box constraint.
- Digits were entered through the visible Android grid and keypad.
- Normal permanent-submission confirmation was used.
- The UI showed `Solved` and the question paper showed `2 of 4 submissions
  confirmed`.
- Firestore contained authoritative receipts for both rounds.

Focused controls exercised on Easy 1:

- Number entry: PASS
- Notes toggle: PASS
- Erase: PASS
- Undo: PASS
- Given-cell protection: PASS by visible disabled/given-cell behavior

### Medium — BLOCKED

Medium was started through the actual UI. Firestore shows:

- Start: `1798857747388`
- Deadline: `1798858647388`
- No draft grid
- No submission receipt

The controlled clock later reached `1798867306123`, beyond the deadline.
Therefore the round is authoritatively expired and cannot be completed.

### Hard — NOT TESTED

Hard was not started because the preceding Medium round expired and the
successful four-round qualification path was no longer possible.

## Submission and reliability checks

| Scenario | Result |
|---|---|
| Four authoritative successful receipts | FAIL — only two |
| Question paper 4/4 | FAIL — 2/4 confirmed |
| Duplicate submission protection | NOT TESTED |
| Completed-puzzle replay restriction | NOT TESTED |
| Draft persistence | NOT TESTED for a persisted draft |
| Active-round leave/resume | NOT TESTED |
| Timer continuation outside gameplay | NOT TESTED |
| Application restart recovery during active round | NOT TESTED |
| Completion screen | NOT TESTED |
| Finish Championship | NOT TESTED |
| Results unavailable before publication | NOT TESTED |
| Rewards withheld before publication | NOT TESTED |

## Closure, validation, publication, and settlement

These phases were intentionally **not advanced** after the failed gameplay
attempt:

- Competition closure rejection: NOT TESTED
- Sunday validation: NOT TESTED
- Repeat-safe validation: NOT TESTED
- Monday publication: NOT TESTED
- Leaderboard rank: NOT TESTED
- Championship credits: NOT TESTED
- Championship medal: NOT TESTED
- Reward persistence and idempotence: NOT TESTED

Advancing to publication would test an incomplete entry, not the requested
successful four-puzzle lifecycle, and would not repair the expired round.

## Incident and limitation

The previous automation command exceeded its foreground execution window while
entering Medium. During suspension, the monotonic local clock continued
advancing. A temporary Firestore DNS failure also caused the app to display
“Championship temporarily unavailable” during recovery. The backend remained
loopback-only and the event data was not edited.

The timer cannot be extended or reset without violating the requirement not to
manipulate timestamps or gameplay state. The current event is therefore
preserved as an incomplete physical-device attempt.

## Final status

**PASS:** opening, authentication continuity, visible puzzle extraction,
independent solving, Easy 1 submission, Easy 2 submission, authoritative
receipts, scoring comparison, and focused input controls.

**FAIL/BLOCKED:** complete four-round championship lifecycle.

**NOT TESTED:** all completion, closure, validation, publication, leaderboard,
reward, and settlement scenarios listed above.

Recommended next step: obtain approval for a fresh isolated staging event and
run the remaining lifecycle with foreground-bounded automation and periodic
authoritative checkpoints. Do not reuse this incomplete event for a success
claim.
