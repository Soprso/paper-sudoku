# Phase 4.3 — capacity and concurrency

**Pending Phase 4.2. No new concurrency run or load test.**

Source review: `Main.kt` defaults `CHAMPIONSHIP_PARTICIPANT_LIMIT` to 50;
`Events.kt` stores capacity at preparation and derives remaining seats and
sold-out status from the roster. `Records.kt` retains the legacy fallback 100.
`ChampionshipVisuals.kt` displays REGISTRATION FULL; `ChampionshipDestination.kt`
gates new registration. `Api.kt` has per-process limits (429 RATE_LIMIT) and
16 concurrent handlers (503 BUSY on saturation). These are not throughput results.
Both published fixture events currently reserve 1/50. Phase 3 recorded prior
persistence/capacity tests; they do not establish the requested concurrency pass.

After deletion verification, use isolated local transactions/emulator to race
duplicate and distinct entrants through seat 50, check the exact overflow
response and retained registered access, withdrawal/deletion tombstones,
future-only configuration changes, historical capacity, client UI mapping,
rate-limit and overload recovery. No synthetic real accounts or production load.
50 registration slots do not demonstrate 50 concurrent players on Render Free.

## Focused verification run

On 2026-12-25, the isolated server test task passed:

- `paper.server.PersistenceTest` — capacity atomicity, existing participant
  access after sellout, duplicate/terminal receipt behavior, concurrency paths.
- `paper.server.ApiTest` — route protection, disabled feature fail-closed,
  API limits and safe responses.
- `paper.server.SettingsTest` — default capacity 50 and configured bounds.
- `paper.server.AccountDeletionTest` — closure fence, reserved-seat tombstones,
  cleanup isolation and deletion-related lifecycle invariants.

Result: **focused server tests passed**. The broader standalone build also
reported one unrelated existing `com.paper.sudoku.championship.ChampionshipTest`
clock/deadline failure; it was not caused by this focused run and no clock or
production state was changed. No live concurrent registration traffic was sent.

The reported deadline test was investigated and corrected as a test-fixture
error: it used `week.closeIn(America/Los_Angeles)` while the `Paper` under test
had its authoritative default `week.closes` deadline. Production deadline and
arrival validation logic was not changed. The corrected boundary test passes.

The added concurrent registration test creates eight distinct authenticated
members, races them against a capacity of two, verifies exactly two committed
registrations and sold-out state, then verifies duplicate registration returns
`ALREADY_ENTERED` and the winner retains access. Existing tests cover atomic
capacity one, existing access after sellout, duplicate registration,
withdrawal/reserved-seat tombstones, historical event data and rate limiting.

The final focused run also passed after the deadline test correction and the
new concurrent-registration test. No live registration load was generated.
