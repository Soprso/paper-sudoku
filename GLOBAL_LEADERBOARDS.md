# Global: lifetime leaderboard

## What counts

`StatisticsRepository.overview().totalScore` remains the only source. It sums the owner's
completed-game `score` rows (including Daily and Shop), Mini points including frozen legacy
totals, and 16×16 points. It does not add achievement points, reapply multipliers, or add
`finalScore` to `score`. Classic merges on session key; numbered boards retain a single
original completion per puzzle. Guest imports use the existing partition claim/merge.

After the existing owner-scoped merge, both numbered-mode syncs and achievement evaluation,
`CloudSyncRepository` commits the derived private statistics and root sync stamp together.
An intervening change to the root forces a new merge through the coordinator's transient
retry path. This is optimistic conflict detection, not a distributed lock on all history.
It does not resolve a legacy device restoring stale offline history after a reset.

`LeaderboardRepository.publish` reads the current private membership, statistics and
achievements in a server transaction. Joining requires an explicit alias and a synced
account. Background refresh cannot create membership. Publication **replaces** changed
fields, including legitimate downward corrections, rather than incrementing anything.
Unchanged membership and results require no writes. Optional publication failure does not
invalidate private backup; the next sync or a synced leaderboard Refresh retries. Until
then an older result may be visible. Only server-confirmed withdrawal removes the record.

## Grade and rank

Use `domain/achievements/AchievementModels.kt` → `PlayerRank` unchanged:

| Grade | Minimum lifetime points |
|---|---:|
| E | 0 |
| D | 10,000 |
| C | 50,000 |
| B | 150,000 |
| A | 350,000 |
| S | 1,000,000 |

These match existing Profile progression. A Classic board has up to 1,550 unit and
completion bonus points plus 10 per manual entry before difficulty adjustment. The
first step represents a handful of solves; the last matches the million-point badge.
Grades never depend on other players.

Pages use `score DESC, __name__ DESC`, 25 entries at a time, with `startAfter(score, id)`.
The second key only stabilizes the cursor. Rank is one plus the number of strictly higher
scores (1, 1, 3). The list carries ties between pages. A single profile or personal
summary uses Firestore `count()` on higher scores, not a full download. These are separate
server reads, not a frozen tournament snapshot; concurrent movement can change positions
between pages. Refresh restarts pagination. Counts scan index entries and consume quota.

## Firestore rollout (manual)

Compare the deployed rules with the complete local `firestore.rules` **before** publishing.
The exact Global additions are the database-level helpers `googlePlayer`, `membership`,
`publicEntry`, `validPublication`, the `globalPlayers/{id}` match, and the `global/member`
match inside `users/{uid}`. Preserve the private backup rules, including Mini and 16×16.

* `users/{uid}/global/member`: private `{id, name}`. The random Firestore ID is not a
  UID or UID hash. Google owner only; immutable pairing, one active entry per account.
* `globalPlayers/{id}`: `{name: string, score: int, badges: string[]}`. Only Google
  participants can read. The alias is chosen separately, never copied from sign-in.
  No private profile, photo, login metadata, timestamps, or history are copied.
  The public profile uses an initial and existing local badge art. Rank and grade are
  computed, not writable. Leave and rejoin to change the alias.
* Both creates and both deletes must be atomic. A new binding cannot claim an existing
  record. In the Phase 3B local migration, score must match gameplay snapshot plus the
  Admin-only `championshipSummary/current.total` (zero when absent, combined value
  capped at signed Int maximum); badges must be unique, present
  in private unlocks and in the explicit rules catalogue. Update the allowlist before
  publishing new badge IDs. No historical backfill or automatic enrollment.
* Championship medals are never part of the owner-supplied `badges` list. Only
  the detail view fetches `globalMedals/{id}/events/{Saturday}` for an active
  profile. The Admin publisher must reserve `globalMedals/{id}` permanently so
  a withdrawn ID cannot be reclaimed. The separate private history, publication
  transaction, withdrawal and rejoin requirements are documented in `CHAMPIONSHIP.md`.
* Standard single-field `score` indexes (ascending and descending, implicit matching
  document ID direction) suffice. Check for index exemptions; no composite index required.

Before release, run the isolated rules suite per `tools/firestore/README.md` in an
authorized test environment. Then review and publish via **Firestore Database → Rules**
or, from the repository root:

```sh
firebase deploy --only firestore:rules --project <project-id>
```

The CLI replaces the ruleset. No deployment is performed by the app. Without the new
rules Global requests will fail closed.

**Trust boundary:** the owner can still alter their own private data with a modified
client. Spark rules cannot replay a solve or independently recompute a collection sum.
Membership also cannot prevent participants recording previously visible information.
For verified competition, first approve a trusted completion validator and server-owned
aggregate with client score writes disabled; no such infrastructure is included here.
