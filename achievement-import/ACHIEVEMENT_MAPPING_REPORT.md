# Paper Sudoku · Google Play Games achievement mapping

`com.paper.sudoku` · PGS `849159104757` · Firebase `sudoku-5469d` · pre-import, unpublished

**65 revealed achievements** · 48 standard · 17 incremental · 1140 Play points = 114,000 Google XP · 860 points reserved against the game-wide limit assuming no prior allocations.

This package defines targets. Play IDs and runtime delivery come after draft import. The key column identifies the 57 existing `AchievementCatalog` IDs and eight Play-only mappings (`guide_*`, `daily_*`, `rank_*`). Match the exact import name to the returned ID. Do not put Play-only keys into the Firebase badge allowlist or award in-game rewards. All nine palettes remain; the rose Battle palette marks promotions. The preview's last seven labelled reserve images are excluded from the ZIP.

## First hour and release availability

Home → How to Play (`Routes.PRACTICE`) is available in release and replayable. The first four rows are a single guided path with 11 lessons, retries and no race, purchases, live opponent, perfect solve or date requirement. In `presentation/practice/PracticeScreen.kt`, capture successful `attempt` transitions from incomplete to `next.current == null` for the three specified lessons. Capture the enabled final Finish transition to “You solved it!” for the fourth. Do not trigger from opening, Exit, Previous, wrong inputs or recomposition. Replay can recover missing events; it cannot stack awards. The current `rememberSaveable` cursors are not permanent completion records: persist these four facts per owner at integration, including offline. Never infer past tutorial completion from ordinary games. First Victory and First Mini are additional early routes.

`app/build.gradle` defaults BATTLE_ENABLED to false and only overrides it for staging debug; `SudokuApp.kt` gates both Home and the route. No imported target requires Battle, Championship, paid Vault, ads, public leaderboard membership or backend availability. Rank E is automatic and excluded. D/C/S coincide with score badges; Millionaire covers Grandmaster Paper once. B/A fill the two missing promotions. All score milestones use the same Profile total. Existing Mini display collisions use the Mini suffix; the Hard Mini title drops its comma.

Host JVM check of compiled release generators and raters (seed 14, 100 distinct puzzles per mode): Easy/Medium/Hard/Diabolical counts were 35/35/8/22 Mini and 27/14/10/49 Hex. Both satisfy each difficulty quota. This is a reachability check, not a timed user test or Play Console acceptance.

## Event sources

* After committed completions and existing owner-scoped restore/evaluation, use `AchievementsRepository.evaluate()` → `AchievementUiState.achievements` by definition ID. For the 57 badges use `unlocked` (includes earlier earned timestamps), not just pending notifications. The table describes the underlying `buildSnapshot`/`AchievementEvaluator` conditions. Use positive durations in milliseconds.
* Unprefixed puzzle fields refer to completed 9×9 Classic, Daily or Shop rows. `puzzleKey` prefers Daily date, positive puzzle ID, difficulty+level, then session key. Count distinct keys after filtering. Flawless means zero mistakes; no hints means zero hints and no Future Sight; perfect requires both. Consistent Perfection counts ten distinct qualifying keys, not a streak.
* `StatisticsRepository.completedDailyDates()` uses distinct parseable `isDaily` puzzle dates. Daily totals tolerate gaps; `overview.longestStreak` requires adjacent dates. A reminder or opening the puzzle never counts.
* `mini` and `hex` are separate `BoardStatistics` from committed original numbered games. Use completed, not played. Preserve legacy totals/best where supplied; never invent difficulty or precision for legacy totals. Flawless/noHints use completed records and the same respective exclusions. Mini `perfectRun` is the best consecutive winning sequence with mistakes == 0 and previousMillis == 0; hints are not disqualifying here. Mini streaks use their own distinct local completion days.
* After existing score-changing evaluations, including confirmed credit changes, read `AchievementUiState.rank.score` (displayedLifetime of gameplay plus the existing owner credits). Never add a match score, hold, payout, XP or a second copy of credits. Use ≥ so skipped ranks count. For B/A, prior earned higher score badges also prove crossing; otherwise don't invent lost historical peaks.

## Delivery contract for the later ID integration

All score, streak, speed and one-off conditions are **standard**. A defeat, cancellation fee or statistics reset can lower the displayed score but cannot revoke an earned unlock. Latch each met condition before network work. There is no second score balance. Only cumulative counts use incremental progress.

1. In owner-partitioned local storage atomically retain `desired = max(previousDesired, min(target, observed))` per key (standard target 1; an earned local badge implies full target). Use `AchievementProgress.bestValue` for cumulative badge counts and distinct date count for daily_30. Never sum restored devices, replay deltas or count notifications. After reset the high-water mark stands until surpassed.
2. Bind delivery to the verified active owner and Play player pair. Firebase UID and Play player ID are different identifiers. Do not drain guest data into the next account, switch ownership on sign-in or infer identity from email. Respect existing explicit guest claim rules. Recheck binding before send and acknowledgement; cancel stale work and clear the deleted owner's queue on deletion.
3. Coalesce locally, serialize per binding/key and send only when desired exceeds acknowledged. Use `unlockImmediate` for standard and absolute `setStepsImmediate(id, desired)` for incremental. Never `increment`, never unlock an incremental directly. On SDK success acknowledge max(oldAck, sentValue), not a newer unsent value. “Already unlocked” is success. Leave failed/offline work pending; retry on ordinary sign-in/reconnect/evaluation. Replaying the same absolute step cannot add progress. No new Firestore reads/writes, timers or services.
4. Check cases: 9990 → 10015 → 9990 → 10015 retains Getting Serious once; 7 → 7 → 4 → 9 of ten sends only 7 and 9 after successes; a late acknowledgement for 7 leaves 9 pending. Tutorial events remain local until delivery; no PGS call from a composable render.

## Import mapping

|Order|Play name|Key / PNG stem|Type or absolute steps|Play points|Trigger|
|---:|---|---|---|---:|---|
|1|Box Clever|`guide_box`|Standard|5|Lesson 4: place 8 to complete the box|
|2|Second Thoughts|`guide_fix`|Standard|5|Lesson 6: try the repeat then correct it|
|3|In the Margins|`guide_notes`|Standard|5|Lesson 7: Notes → mark 3 → mark 5|
|4|Ready to Solve|`guide_finish`|Standard|10|Lesson 11 complete → Finish → index == lessons.size|
|5|First Victory|`puzzles_1`|Standard|5|distinctPuzzles ≥ 1|
|6|First Mini|`mini_solves_1`|Standard|5|mini.completed ≥ 1|
|7|A Date with Sudoku|`daily_first`|Standard|5|completedDailyDates().size ≥ 1|
|8|First Steps|`score_1000`|Standard|20|rank.score ≥ 1000|
|9|Calendar Collector|`daily_30`|30|20|completedDailyDates().size ≥ 30|
|10|Getting Serious|`score_10000`|Standard|20|rank.score ≥ 10000|
|11|Rising Solver|`score_50000`|Standard|20|rank.score ≥ 50000|
|12|Score Hunter|`score_100000`|Standard|30|rank.score ≥ 100000|
|13|Expert on Paper|`rank_b`|Standard|30|rank.score ≥ 150000 or earned score_250000 or higher|
|14|High Achiever|`score_250000`|Standard|30|rank.score ≥ 250000|
|15|Master on Paper|`rank_a`|Standard|40|rank.score ≥ 350000 or earned score_500000 or higher|
|16|Halfway to Legend|`score_500000`|Standard|40|rank.score ≥ 500000|
|17|Millionaire|`score_1000000`|Standard|50|rank.score ≥ 1000000|
|18|Getting Started|`puzzles_10`|10|10|distinctPuzzles ≥ 10|
|19|Dedicated Solver|`puzzles_50`|50|10|distinctPuzzles ≥ 50|
|20|Sudoku Enthusiast|`puzzles_100`|100|20|distinctPuzzles ≥ 100|
|21|Puzzle Veteran|`puzzles_250`|250|20|distinctPuzzles ≥ 250|
|22|Sudoku Legend|`puzzles_500`|500|30|distinctPuzzles ≥ 500|
|23|Three-Day Spark|`streak_3`|Standard|10|longestStreak ≥ 3|
|24|Week Warrior|`streak_7`|Standard|10|longestStreak ≥ 7|
|25|Two-Week Habit|`streak_14`|Standard|15|longestStreak ≥ 14|
|26|Monthly Dedication|`streak_30`|Standard|15|longestStreak ≥ 30|
|27|Unstoppable|`streak_60`|Standard|25|longestStreak ≥ 60|
|28|Century Streak|`streak_100`|Standard|40|longestStreak ≥ 100|
|29|Quick Thinker|`speed_10`|Standard|10|0 < bestTimeMillis ≤ 600000|
|30|Speed Solver|`speed_5`|Standard|15|0 < bestTimeMillis ≤ 300000|
|31|Lightning Mind|`speed_3`|Standard|25|0 < bestTimeMillis ≤ 180000|
|32|Flawless Start|`precision_flawless`|Standard|10|flawlessPuzzles ≥ 1|
|33|No Looking Back|`precision_no_hints`|Standard|10|noHintPuzzles ≥ 1|
|34|Perfect Solver|`precision_perfect`|Standard|15|perfectPuzzles ≥ 1|
|35|Consistent Perfection|`precision_consistent`|10|25|perfectPuzzles ≥ 10|
|36|Easy Explorer|`mastery_easy`|10|15|difficultyCounts[EASY] ≥ 10|
|37|Medium Master|`mastery_medium`|10|15|difficultyCounts[MEDIUM] ≥ 10|
|38|Hard Challenger|`mastery_hard`|10|15|difficultyCounts[HARD] ≥ 10|
|39|Diabolical Conqueror|`mastery_diabolical`|10|15|difficultyCounts[DIABOLICAL] ≥ 10|
|40|Getting Started — Mini|`mini_solves_5`|Standard|10|mini.completed ≥ 5|
|41|Mini Enthusiast|`mini_solves_10`|10|15|mini.completed ≥ 10|
|42|Mini Master|`mini_solves_25`|25|20|mini.completed ≥ 25|
|43|Mini Legend|`mini_solves_50`|50|30|mini.completed ≥ 50|
|44|Mini Champion|`mini_solves_100`|100|40|mini.completed ≥ 100|
|45|Easy Does It|`mini_easy`|Standard|15|mini.completedByDifficulty[EASY] ≥ 5|
|46|Stepping Up|`mini_medium`|Standard|15|mini.completedByDifficulty[MEDIUM] ≥ 5|
|47|Think Small Think Hard|`mini_hard`|Standard|15|mini.completedByDifficulty[HARD] ≥ 5|
|48|Diabolical Mind|`mini_diabolical`|Standard|15|mini.completedByDifficulty[DIABOLICAL] ≥ 5|
|49|Flawless Mini|`mini_flawless`|Standard|10|mini.flawless ≥ 1|
|50|No Hints Needed|`mini_no_hints`|Standard|10|mini.noHints ≥ 1|
|51|Speed Solver — Mini|`mini_speed`|Standard|15|0 < mini.best ≤ 60000|
|52|Perfect Streak — Mini|`mini_perfect_run`|Standard|20|mini.perfectRun ≥ 3|
|53|Mini Momentum|`mini_days_3`|Standard|10|mini.longestStreak ≥ 3|
|54|Mini Dedication|`mini_days_7`|Standard|10|mini.longestStreak ≥ 7|
|55|Mini Consistency|`mini_days_14`|Standard|15|mini.longestStreak ≥ 14|
|56|Beyond Nine|`hex_solves_1`|Standard|5|hex.completed ≥ 1|
|57|Wide Horizons|`hex_solves_5`|Standard|10|hex.completed ≥ 5|
|58|Grid Architect|`hex_solves_25`|25|20|hex.completed ≥ 25|
|59|Master of Sixteen|`hex_solves_100`|100|35|hex.completed ≥ 100|
|60|Easy × 16|`hex_easy`|Standard|15|hex.completedByDifficulty[EASY] ≥ 3|
|61|Medium × 16|`hex_medium`|Standard|15|hex.completedByDifficulty[MEDIUM] ≥ 3|
|62|Hard × 16|`hex_hard`|Standard|15|hex.completedByDifficulty[HARD] ≥ 3|
|63|Diabolical × 16|`hex_diabolical`|Standard|15|hex.completedByDifficulty[DIABOLICAL] ≥ 3|
|64|Clean Grid|`hex_flawless`|Standard|15|hex.flawless ≥ 1|
|65|Solo Sixteen|`hex_no_hints`|Standard|15|hex.noHints ≥ 1|

## Battle reserve — do not import in this release

Revisit only when production exposes Battle. `presentation/battle/BattleStore.kt` already updates `computer.rivals[selected.name][outcome.name]` atomically in `completeComputer` after consuming the matching session. Read after commit from the same owner's `battleData`. For online counters use only accepted `cacheOnline` snapshots. Do not use credit revisions as match counts. Cancellations are not matches.

|Reserve name|Condition|
|---|---|
|First Face-Off|computer.played + online.played ≥ 1|
|Battle Winner|computer.WIN + online.WIN ≥ 1|
|Battle Regular / Battle Veteran|absolute combined played ≥ 10 / 50|
|Winning Ways / Battle Champion|max(computer.best, online.best) ≥ 3 / 10; never splice streaks|
|Full Roster|All ten distinct original rivals have a lifetime WIN counter above zero|

Full Roster: freeze the IDs Milo, Nora, Kai, Ivy, Leo, Zara, Theo, Maya, Ren and Nova. Filter those `Rival` values by `computer.against(rival).countOf("WIN") > 0`, then count distinct names. Never scan `recent` (only 30 results), count repeated wins twice, or use an online display name. Free computer wins count. A later loss does not erase a win. Use the absolute count out of ten; preserve the earned state. Legacy unnamed opponents cannot be inferred. Computer records are owner/device-local: truncating history is safe, but partial distinct sets cannot be combined across reinstalls/devices from a Play step count. Do not claim cross-device roster union.

## Import checks

English metadata supplies the default. Confirm English is the game default and **en-GB is enabled as a non-default PGS translation** before upload. If en-GB is the default or unavailable, regenerate for the configured locales. Console locale settings were not accessed.

Local ZIP validation: flat 68 entries; CRC, sizes, UTF-8 headerless 7/4/2-column CSVs, unique names and descriptions, order, steps, points, locale and complete mappings checked. 65 distinct decoded 512×512 RGB PNGs. No publish, production access or emulator. [Import format](https://developer.android.com/games/pgs/integrate-achievements) · [Design and XP](https://developer.android.com/games/pgs/achievements)

ZIP SHA-256: `362c20e466993f76f37b49b19fce8855efa3a7fa7a20709aeba7585d9b6eb03e`
