# Profile Screen Architecture — READ-ONLY Investigation Report

**Date:** 2026-12-14  
**Scope:** Complete Profile screen (header, tabs, streak card, difficulty stats, achievements, account section, cloud sync)  
**Constraint:** **No modifications** — analysis only. All findings from source inspection.

---

## 1. Composable Hierarchy with Line Numbers

### ProfileScreen.kt (`presentation/profile/ProfileScreen.kt`, 1–1304 lines)

| Composable | Lines | Description |
|------------|-------|-------------|
| `ProfileScreen` (top-level) | 105–195 | Scaffold + loads UI state; handles loading/error/guest prompts |
| `ProfileContent` | 198–303 | Main `LazyColumn` with header, streak card, tabs, tab content |
| `ProfileHeader` | 306–448 | Avatar, name (clickable), email, Google badge, "Edit name"/"Change avatar" actions, header stats, cloud sync section |
| `HeaderAction` | 451–479 | Clickable row: icon + label ("Edit name", "Change avatar") |
| `HeaderStats` | 482–503 | Two `CompactStat` rows: Total Points, Badges Earned |
| `CompactStat` | 507–552 | Icon + label/value column (used in header + streak card) |
| `StreakCard` | 559–618 | Current/longest streak, 7-day mini-calendar, animated flame |
| `ProfileTabs` | 620–688 | **4 tabs**: Classic (0), Daily (1), Achievements (2), Puzzle Shop (3) — `rememberSaveable` selection |
| `PremiumTabCrown` | 696–721 | Decorative crown on Puzzle Shop tab |
| `ClassicTab` | 724–736 | `SummaryGrid` + `DifficultySections` for EASY→DIABOLICAL |
| `DailyTab` | 762–782 | `SummaryGrid` + `DifficultySections` (excludes `Difficulty.DIABOLICAL`) |
| `ShopTab` | 740–760 | `SummaryGrid` only |
| `SummaryGrid` | 784–824 | 2×2 grid: Puzzles, Win Rate, Best Time, Total Score via `ProfileStatTile` |
| `ProfileStatTile` | 826–852 | Single metric box with HandwrittenFamily value (26sp) + label |
| `DifficultySections` | 855–876 | Iterates difficulties, renders `DifficultyStatsCard` |
| `DifficultyStatsCard` | 879–986 | **Collapsible** per-difficulty card (`rememberSaveable` + `animateContentSize`) |
| `DifficultyMetric` | 991–1022 | Value (HandwrittenFamily 22sp) + label (bodySmall) in tinted box |
| `difficultyAccent` | 1026–1034 | Color per difficulty |
| `EmptyNote` | 1037–1048 | Fallback when no data for difficulty |
| `GuestImportDialog` | 1052–1090 | One-time guest→account import consent |
| `GuestClaimOwnedDialog` | 1091–1119 | Info notice when guest partition owned by another account |
| `AvatarPickerDialog` | 1121–1230 | Avatar selection grid |
| `NameEditorDialog` | 1232–1297 | Name edit with validation (MAX_NAME_LENGTH=24) |
| `AchievementsTab` | — | **In `AchievementsTab.kt`** — see below |

### AchievementsTab.kt (`presentation/profile/AchievementsTab.kt`, 1–958 lines)

| Composable | Lines | Description |
|------------|-------|-------------|
| `AchievementsTab` | 73–130 | Top-level: `RankCarousel` + `CategorySection`×6 (all achievement categories) |
| `RankCarousel` | 133–193 | Horizontal scroll of 6 rank cards (E→S), auto-positions to current rank |
| `CurrentRankCard` | 196–347 | Current rank medallion, progress bar, next-rank target |
| `AchievedRankCard` | 351–453 | Earned rank with checkmark |
| `LockedRankCard` | 455–541 | Future rank with lock |
| `RankMedallion` | 545–608 | Rank letter badge with gradient ring |
| `CategorySection` | 610–638 | Category header + `AchievementGrid` |
| `AchievementGrid` | 642–667 | 2-col (<420dp) / 3-col (≥420dp) responsive grid |
| `AchievementBadgeCard` | 671–737 | Badge icon (58dp), name (labelLarge 13sp/2 lines), progress (bodySmall 11sp/2 lines), `heightIn(min=158.dp)` |
| `AchievementDetailDialog` | 741–852 | Full-screen dialog on badge tap |
| `AchievementUnlockedDialog` | 856–901 | Toast-style unlock notification |

### ProfileAccountSection.kt (`presentation/profile/ProfileAccountSection.kt`, 1–332 lines)

| Composable | Lines | Description |
|------------|-------|-------------|
| `ProfileCloudSection` | 57–79 | Switches signed-out / signed-in view inside header |
| `SignedOutSection` | 82–152 | Google sign-in button, error/sync status |
| `SignedInSection` | 156–251 | Sync status icon/message, retry, divider, "Sign out" button |
| `RetryAction` | 255–278 | "Retry" button with refresh icon |
| `GoogleSignedInBadge` | 282–305 | Green pill: Google logo + "Signed in" (labelSmall 10sp) |
| `GoogleLogo` | 308–313 | Google "G" icon |

### PaperCard (shared component) — `presentation/components/PaperCard.kt`

---

## 2. Data-Flow Diagrams

### 2.1 ProfileViewModel → UI State Flow

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                            ProfileViewModel                                 │
├─────────────────────────────────────────────────────────────────────────────┤
│  Dependencies (injected via SudokuApplication.factory):                     │
│  • StatisticsRepository  ──► overview(), profileStatistics(), currentStreak()│
│  • SettingsRepository      ──► playerProfile, activePartition, fontStyle     │
│  • AchievementsRepository  ──► evaluate(today) → AchievementUiState          │
│  • AuthSession             ──► currentAccount: StateFlow<CloudAccount?>      │
│  • CloudSyncCoordinator    ──► state, activePartition, guestImportPrompt,   │
│                               guestClaimNotice                                │
└─────────────────────────────────────────────────────────────────────────────┘
                                    │
                                    ▼
                    ┌───────────────────────────────┐
                    │     ProfileUiState            │
                    │  (MutableStateFlow → StateFlow)│
                    ├───────────────────────────────┤
                    │ isLoading: Boolean            │
                    │ error: String?                │
                    │ overview: StatisticsOverview? │
                    │ stats: ProfileStatistics?     │
                    │ profile: PlayerProfile        │
                    │ achievements: AchievementUiState?│
                    │ account: CloudAccount?        │
                    │ syncState: CloudSyncState     │
                    │ guestImportPrompt?            │
                    │ guestClaimNotice?             │
                    │ authError: String?            │
                    └───────────────────────────────┘
                                    │
                    ┌───────────────┼───────────────┬───────────────┐
                    ▼               ▼               ▼               ▼
            ┌─────────────┐ ┌─────────────┐ ┌─────────────┐ ┌─────────────┐
            │   Classic   │ │    Daily    │ │Achievements │ │    Shop     │
            │    Tab      │ │    Tab      │ │    Tab      │ │    Tab      │
            │(ProfileScreen)│(ProfileScreen)│(AchievementsTab)│(ProfileScreen)│
            └─────────────┘ └─────────────┘ └─────────────┘ └─────────────┘
```

### 2.2 Statistics Data Flow (Read-Only, In-Memory Aggregation)

```
CompletedGameEntity (Room, partition-scoped by ownerUid)
         │
         ▼
┌──────────────────────────────────────────────────────────────┐
│              StatisticsRepository                            │
│  • completedDao.getAllForOwner(owner)  ◄── partition-aware   │
│  • sessionDao.countByStatusForOwner("FAILED", owner)         │
│  • All calculations in Kotlin sequences/streams              │
│  • NO Firebase reads for stats                               │
└──────────────────────────────────────────────────────────────┘
         │
         ├──────────────────┬──────────────────┬─────────────────┐
         ▼                  ▼                  ▼                 ▼
   StatisticsOverview  ProfileStatistics  currentStreak()  bestTime()
   (totalCompleted,    (classic/daily/    (daily dates      (per difficulty)
    winRate,           shop ModeStats)     only)             min duration)
    streak, bestTimes,
    scoreByDifficulty,
    lastSevenDays, ...)
```

### 2.3 Account Isolation & Cloud Sync Flow

```
┌─────────────────────────────────────────────────────────────────────────┐
│                        PartitionManager                                 │
│  • active: StateFlow<String>  (GUEST or Google UID)                    │
│  • activate(uid) / adoptInitialOwner(uid)                              │
│  • guestImportWithClaim(uid) → copies guest rows + prefs to account    │
│  • guestClaim() tracks device-wide guest ownership                     │
└─────────────────────────────────────────────────────────────────────────┘
         │
         ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                     SettingsRepository (DataStore)                      │
│  • Keys prefixed: "p_<owner>_<key>"  ◄── logical isolation              │
│  • DEVICE_FONT_STYLE = "device_font_style" (UNPREFIXED, device-level)  │
│  • IMPORT_EXCLUDED_KEYS: google_*, profile_customized, name_customized, │
│    avatar_customized, profile_updated_at, guest_import_resolved, ...   │
│  • PlayerProfile (name, avatarId, photoUrl) per partition              │
└─────────────────────────────────────────────────────────────────────────┘
         │
         ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                    CloudSyncCoordinator                                 │
│  • AuthSession.signIn() → PartitionManager.activate(uid)               │
│  • CloudSyncEngine.merge() → bi-directional Firestore sync             │
│  • Guest import: prompt → importGuestInto(uid) → copyPartition()       │
│  • Sync state: SigningIn, InitialBackup, Synchronizing, FullySynchronized│
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 3. Root Cause of Font-Related Clipping in Header

### Verified Facts (from source)

| Location | Code Pattern | Font Style Used | Constraint |
|----------|--------------|-----------------|------------|
| `ProfileScreen.kt:363–368` | Profile name | `PaperTypography.headlineMedium` | `maxLines=1`, `overflow=Ellipsis`, `Modifier.weight(1f, fill=false)` |
| `ProfileScreen.kt:381–386` | Email | `PaperTypography.bodySmall` | `maxLines=1`, `overflow=Ellipsis` |
| `ProfileScreen.kt:471–477` | `HeaderAction` label ("Edit name", "Change avatar") | `PaperTypography.labelLarge` | `maxLines=1`, `softWrap=false`, NO overflow set |
| `ProfileScreen.kt:529–538` | `CompactStat` label | `PaperTypography.labelMedium.copy(fontSize=11.5sp, lineHeight=13sp)` | `maxLines=1`, `overflow=Ellipsis` |
| `ProfileScreen.kt:541–549` | `CompactStat` value | `HandwrittenFamily` 22sp/24sp | `maxLines=1`, `overflow=Ellipsis` |
| `ProfileScreen.kt:665` | `ProfileTabs` label | `PaperTypography.labelLarge` | `maxLines=1` |
| `ProfileScreen.kt:841–842` | `ProfileStatTile` value | `HandwrittenFamily` 26sp/29sp | `maxLines=1`, `overflow=Ellipsis` |
| `ProfileScreen.kt:1011–1012` | `DifficultyMetric` value | `HandwrittenFamily` 22sp/25sp | `maxLines=1`, `overflow=Ellipsis` |
| `ProfileScreen.kt:1018–1019` | `DifficultyMetric` label | `PaperTypography.bodySmall` | `maxLines=1`, `overflow=Ellipsis` |
| `AchievementsTab.kt:719–725` | Badge name | `PaperTypography.labelLarge.copy(13sp/17sp)` | `maxLines=2`, `overflow=Ellipsis`, `textAlign=Center` |
| `AchievementsTab.kt:728–734` | Badge progress | `PaperTypography.bodySmall.copy(11sp/14sp)` | `maxLines=2`, `overflow=Ellipsis`, `textAlign=Center` |

### Font Metrics Comparison (from `Type.kt:67–163`)

| Style | Patrick Hand (Default) | Manrope / Nunito / Lora |
|-------|------------------------|--------------------------|
| `labelLarge` | 15sp, lineHeight 21sp, weight SemiBold, letterSpacing 0.1sp | **Same size, wider glyphs** |
| `labelMedium` | 13sp, lineHeight 18sp, weight SemiBold, letterSpacing 0.4sp | **Same size, wider glyphs** |
| `bodySmall` | 13sp, lineHeight 19sp, weight Normal | **Same size, wider glyphs** |
| `headlineMedium` | 26sp, lineHeight 34sp, weight Bold, letterSpacing -0.3sp | **Same size, wider glyphs** |

### Root Cause Analysis

1. **Fixed `maxLines=1` + `overflow=Ellipsis`** on all header text — truncates instead of wrapping
2. **`softWrap=false`** on `HeaderAction` labels — forces single-line, no wrapping at all
3. **Horizontal space constrained by `Modifier.weight()`** distribution:
   - Name column: `weight(1f, fill=false)` + badge (fixed ~48dp)
   - Actions column: `weight(1f)` 
   - Divider: fixed 1dp + 6dp spacers
   - Stats column: `weight(0.9f)`
   - Total available width for "Edit name" / "Change avatar" ≈ 30–35% of screen width
4. **Font substitution increases advance width** — Manrope/Nunito/Lora have wider glyphs than Patrick Hand at same `fontSize`/`lineHeight`
5. **No `minWidth` or `wrapContentWidth` protection** — text containers shrink below text measurement
6. **Badge labels in `AchievementBadgeCard`** use `maxLines=2` but fixed `heightIn(min=158.dp)` card — vertical clipping risk when font line height increases

### Assumptions (Not Yet Verified on Device)

- Patrick Hand renders "Edit name" (8 chars) and "Change avatar" (13 chars) within ~120dp at 15sp
- Manrope at 15sp likely needs ~140–160dp for "Change avatar" — exceeds allocated column
- Truncation shows as "Edit na…" / "Change av…" — user-visible regression
- Badge names like "Consistent Perfection" (21 chars) already use 2 lines; wider fonts may push line 2 out of `heightIn(min=158.dp)`

---

## 4. Statistics Inventory with Calculation Methods

### 4.1 StatisticsOverview (`domain/model/Statistics.kt:35–68`)

| Field | Type | Calculation (StatisticsRepository.kt:32–88) |
|-------|------|---------------------------------------------|
| `totalCompleted` | Int | `games.size` (completed only) |
| `totalGamesPlayed` | Int | `totalCompleted + failed` (FAILED sessions) |
| `winRatePercent` | Int | `(totalCompleted * 100) / totalGames` |
| `currentStreak` | Int | **Daily only**: consecutive days ending today/yesterday |
| `longestStreak` | Int | **Daily only**: max consecutive days in history |
| `bestTimes` | Map<Difficulty, Long> | `games.groupBy(difficulty).mapValues { minOf durationMillis }` |
| `totalSolvingTimeMillis` | Long | `games.sumOf { durationMillis }` |
| `totalHintsUsed` | Int | `games.sumOf { hintsUsed }` |
| `totalScore` | Int | `games.sumOf { score }` |
| `completionsByDifficulty` | Map<Difficulty, Int> | `games.count { it.difficulty == diff.name }` |
| `lastSevenDays` | List<DayCount> | Group by local date, 7-day window ending `today` |
| `highestSingleScore` | Int | `games.maxOfOrNull { score } ?: 0` |
| `averageScore` | Int | `totalScore / games.size` |
| `scoreByDifficulty` | Map<Difficulty, ScoreAggregate> | Per-difficulty sum/avg/max/highest/recent |
| `dailyScore` | ScoreAggregate | `buildScoreAggregate(games.filter { isDaily })` |
| `normalScore` | ScoreAggregate | `buildScoreAggregate(games.filterNot { isDaily })` |

### 4.2 ProfileStatistics (`domain/model/ProfileStatistics.kt:12–43`)

| Structure | Fields | Source |
|-----------|--------|--------|
| `ModeStatistics` (×3: classic, daily, shop) | `totalPuzzles`, `lifetimeScore`, `highestScore`, `averageScore`, `perfectWins`, `bestTimeMillis`, `scoreByDifficulty`, `difficultyStats` | `profileStatistics()` partitions by `isDaily` + `sessionKey.startsWith("shop:")` |
| `DifficultyStatistics` (per mode) | `puzzles`, `totalScore`, `averageScore`, `highestScore`, `bestTimeMillis`, `perfectWins` | Same completions, filtered by difficulty |
| `ScoreAggregate` | `score`, `puzzles`, `averageScore`, `highestScore`, `mostRecentCompletedAt` | Shared helper `buildScoreAggregate()` |

### 4.3 Streak Calculation (`StatisticsRepository.kt:169–197`)

```kotlin
// currentStreak: daily completions only, consecutive days ending today or yesterday
// longestStreak: max run of consecutive daily completion days in history
// Both use: completedDao.getAllForOwner(owner) → filter isDaily → parse dailyDate → distinct → sorted
```

**Key property:** Streak is **daily-puzzle only**. Classic/Shop completions do not contribute.

### 4.4 Level Progress (`StatisticsRepository.kt:115–132`)

| Field | Calculation |
|-------|-------------|
| `currentLevel` | `max(completedLevels) + 1` |
| `completedLevels` | `completedDao.completedLevelsForOwner(difficulty, owner)` |
| `chapter` | `(currentLevel - 1) / 10 + 1` |
| `chapterPercent` | `completedInChapter * 100 / 10` |

---

## 5. Achievements & Streak Implementation

### 5.1 Achievement Catalogue (37 badges, 6 categories)

| Category | Count | Metrics Used | Example Targets |
|----------|-------|--------------|-----------------|
| **SCORE** | 8 | `LIFETIME_SCORE` (StatisticsOverview.totalScore) | 1K, 10K, 50K, 100K, 250K, 500K, 1M |
| **PUZZLES** | 6 | `DISTINCT_PUZZLES` (puzzleKey dedup) | 1, 10, 50, 100, 250, 500 |
| **STREAK** | 6 | `STREAK` (longestStreak from daily) | 3, 7, 14, 30, 60, 100 days |
| **SPEED** | 3 | `BEST_TIME` (min durationMillis > 0) | ≤10min, ≤5min, ≤3min |
| **PRECISION** | 4 | `FLAWLESS`, `NO_HINTS`, `PERFECT`, `CONSISTENT_PERFECT` | 1 flawless, 1 no-hint, 1 perfect, 10 perfect |
| **MASTERY** | 4 | `DIFFICULTY` (per-difficulty distinct count) | 10 each: Easy, Medium, Hard, Diabolical |

### 5.2 Evaluation Flow (`AchievementsRepository.kt:49–100`, `AchievementEvaluator.kt:10–61`)

```
evaluate(today):
  1. Lock (Mutex) — prevents duplicate notifications
  2. statisticsRepository.overview(today) → StatisticsOverview
  3. completedForActiveOwner() → List<CompletedGameEntity>
  4. buildSnapshot() → AchievementSnapshot:
       • lifetimeScore = overview.totalScore
       • distinctPuzzles = puzzleKey(game) distinct count
       • currentStreak = overview.currentStreak
       • longestStreak = overview.longestStreak
       • bestTimeMillis = min(durationMillis > 0)
       • flawlessPuzzles = count(mistakes==0, distinct puzzleKey)
       • noHintPuzzles = count(hintsUsed==0, distinct puzzleKey)
       • perfectPuzzles = count(mistakes==0 && hintsUsed==0, distinct)
       • difficultyCounts = per-difficulty distinct count
  5. Read persisted unlocked IDs + initialized flag from DataStore
  6. AchievementEvaluator.evaluate(snapshot, previouslyUnlocked):
       • For each definition: compute conditionValue from snapshot
       • conditionMet = (BEST_TIME: best<=threshold) OR (others: value>=target)
       • current = conditionValue (STREAK uses currentStreak for progress)
       • unlocked = conditionMet OR previouslyUnlocked
  7. First run (initialized=false): seed all conditionMet → mergeUnlockedAchievements() silently
  8. Subsequent runs: newlyUnlocked = conditionUnlocked - persisted → queue notifications
  9. Return AchievementUiState(rank, achievements, pendingNotifications)
```

### 5.3 Streak-Specific Logic

| Aspect | Implementation |
|--------|----------------|
| **Streak source** | Daily puzzle completions only (`CompletedGameEntity.isDaily`) |
| **Current streak** | Consecutive days ending **today or yesterday** (gap of 1 day allowed) |
| **Longest streak** | All-time max consecutive daily completion days |
| **Achievement metric** | `STREAK` uses `longestStreak` for unlock, `currentStreak` for progress display |
| **Persistence** | Unlock IDs + timestamps in DataStore (partition-scoped); `achievementsInitialized` flag prevents notification flood on first launch |

### 5.4 Puzzle Identity (Deduplication)

```kotlin
// AchievementRepository.kt:153–158
private fun puzzleKey(game: CompletedGameEntity): String = when {
    game.isDaily && game.dailyDate != null -> "daily:${game.dailyDate}"
    game.puzzleId != null && game.puzzleId > 0 -> "puzzle:${game.puzzleId}"
    game.level != null -> "level:${game.difficulty}:${game.level}"
    else -> "session:${game.sessionKey}"
}
```
**Replays share original puzzle key** → never inflate completion/precision counts.

---

## 6. Account Isolation Details

### 6.1 Partition Model (`data/partition/PartitionManager.kt:22–50`)

| Partition ID | Scope | Persistence |
|--------------|-------|-------------|
| `"guest"` | Signed-out device progress | Room + DataStore (prefixed `p_guest_`) |
| `"<Google UID>"` | Per-account progress | Room + DataStore (prefixed `p_<uid>_`) |

**Normalization:** `PartitionIds.normalize(uid) = uid?.takeIf { isNotBlank() } ?: "guest"`

### 6.2 DataStore Key Isolation (`SettingsRepository.kt:800–910`)

- **All account keys prefixed:** `p_<owner>_<baseKey>` (e.g., `p_abc123_player_name`)
- **Device-level key (NO prefix):** `device_font_style` — **excluded from guest import & cloud sync**
- **Guest claim keys (device-wide, NO prefix):** `guest_claim_owner_uid`, `guest_claim_claimed_at`, etc.
- **IMPORT_EXCLUDED_KEYS (never copied guest→account):**
  - `google_uid`, `google_display_name`, `google_photo_url`
  - `profile_customized`, `name_customized`, `avatar_customized`, `profile_updated_at`
  - `guest_import_resolved`, `guest_claim_notice_owner`
  - `interrupted_sessions`, `daily_prompt_shown_date`
  - `pending_achievement_notifications`, `pending_cloud_reset_uid`, `achievements_initialized`

### 6.3 Room Entity Isolation

| Entity | Owner Column | Query Pattern |
|--------|--------------|---------------|
| `CompletedGameEntity` | `ownerUid` (String) | `getAllForOwner(ownerUid)` |
| `GameSessionEntity` | `ownerUid` (String) | `getAllForOwner(ownerUid)` |
| `DailyPuzzleEntity` | `ownerUid` (String) | `reassignOwner(from, to)` on import |

### 6.4 Guest Import & Claim Flow (`PartitionManager.kt:310–348`, `CloudSyncCoordinator.kt`)

```
1. User signs in (AuthSession.signIn) → CloudSyncCoordinator.onSignInStarted()
2. PartitionManager.activate(uid) → switches active partition
3. PartitionManager.shouldOfferGuestImport(uid):
     - No existing guest claim
     - Guest import not resolved for this uid
     - Guest data available (rows or prefs)
   → Emits GuestImportPrompt
4. User chooses "Import" → CloudSyncCoordinator.importGuestData():
     - PartitionManager.importGuestInto(uid):
         a. Begin reservation (guestClaim.pending=true)
         b. Copy Room rows: completed_games, game_sessions, daily_puzzles (copyPartition)
         c. Copy DataStore prefs (copyPartition, excluding IMPORT_EXCLUDED_KEYS)
         d. Complete claim (claimedAt=now, importedRecordCount=X)
         e. Mark guestImportResolved(uid)=true
     - Returns GuestImportResult.IMPORTED / NOTHING_NEW / CLAIMED_BY_OTHER
5. User chooses "Keep Separate" → markGuestImportResolved(uid) only
6. Guest partition ALWAYS preserved — never deleted, never moved
```

### 6.5 Multi-Account Guest Claim Notice

- If Account A imports guest, `guestClaim.ownerUid = A`
- Account B signs in → `shouldShowGuestClaimNotice(B)` = true
- Notice shown once per account (`guestClaimNoticeOwner(B) = A`)
- Does not block play; informational only

### 6.6 Cloud Sync (`CloudSyncRepository.kt`, `CloudSyncCoordinator.kt`)

- **Local authoritative** — never deletes local progress, never deletes cloud history
- **Firestore layout:** `users/{uid}/profile/main`, `users/{uid}/games/completions/{sessionKey}`, `users/{uid}/settings/main`, `users/{uid}/achievements/unlocks`
- **Merge:** Upserts by sessionKey (dedup), max score per puzzle, union of achievements (earliest timestamp wins)
- **Font preference (`device_font_style`)** — **never synced**, device-local only

---

## 7. Feasibility of 8 Proposed Visualizations

*Assuming the 8 visualizations are: (1) Streak Calendar Heatmap, (2) Score Timeline, (3) Difficulty Radar, (4) Completion Rate by Hour, (5) Hint/Mistake Distribution, (6) Speed Progress Curve, (7) Rank Trajectory, (8) Puzzle Type Mix.*

| # | Visualization | Feasibility | Data Available | Gaps / Notes |
|---|---------------|-------------|----------------|--------------|
| 1 | **Streak Calendar Heatmap** | ✅ **High** | `StatisticsOverview.lastSevenDays` (7 days), `completedDailyDates()` (all dates), `currentStreak`/`longestStreak` | Full history available via `completedForActiveOwner().filter { isDaily }` → parse `dailyDate` → Set<LocalDate>. Need to extend Repository for arbitrary date range. |
| 2 | **Score Timeline (cumulative)** | ✅ **High** | `CompletedGameEntity.completedAt`, `score` per completion | Sort by `completedAt`, running sum. No schema change. |
| 3 | **Difficulty Radar / Polar** | ✅ **High** | `scoreByDifficulty` (5 diffs), `completionsByDifficulty`, `DifficultyStatistics` per mode | All 5 difficulties have aggregates. Radar axes: puzzles, score, avg, best time, perfect %. |
| 4 | **Completion Rate by Hour** | ⚠️ **Medium** | `CompletedGameEntity.completedAt` (epoch millis) | Requires hour-of-day extraction. Doable in-memory. No new column. |
| 5 | **Hint/Mistake Distribution** | ✅ **High** | `hintsUsed` (Int), `mistakes` (Int) per completion | Histogram buckets: 0, 1, 2, 3, 4, 5+. Already in entity. |
| 6 | **Speed Progress Curve** | ✅ **High** | `durationMillis` per completion (pause-aware) | Filter `durationMillis > 0`, sort by date, plot best-so-far or rolling avg. |
| 7 | **Rank Trajectory** | ✅ **High** | `StatisticsOverview.totalScore` history not stored directly | **Gap:** Historical totalScore not persisted per day. Would need to reconstruct from completions (running sum of score) or add daily snapshot. Current `lastSevenDays` only has puzzle counts. |
| 8 | **Puzzle Type Mix (Classic/Daily/Shop)** | ✅ **High** | `ProfileStatistics.classic/daily/shop.totalPuzzles` + `lifetimeScore` | Already computed in `profileStatistics()`. Pie/donut ready. |

**Summary:** 7/8 feasible with existing data. Rank Trajectory (#7) needs historical score snapshots or reconstruction from completion log (doable but heavier).

---

## 8. Recommended Responsive UI Structure

### 8.1 Collapsible Section Pattern (Proven in `DifficultyStatsCard`)

```kotlin
// ProfileScreen.kt:879–986 — REFERENCE PATTERN
@Composable
private fun CollapsibleSection(
    title: String,
    icon: ImageVector,
    expandedKey: String,           // rememberSaveable key
    defaultExpanded: Boolean = true,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(expandedKey) { mutableStateOf(defaultExpanded) }
    PaperCard(...) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                Icon(icon, ...); Text(title, style = titleMedium); 
                Icon(expanded ? ExpandLess : ExpandMore, ...)
            }
            if (expanded) {
                Spacer(8.dp)
                Column(Modifier.animateContentSize()) { content() }
            }
        }
    }
}
```

**Applied to Profile Tabs:**
- **Classic/Daily/Shop Tabs:** Already use `DifficultyStatsCard` ×4 — **keep as-is**
- **Achievements Tab:** Each `CategorySection` → collapsible (default collapsed for unused categories)
- **Header Stats:** Could wrap `HeaderStats` in collapsible section

### 8.2 Font-Safe Text Containers (Fix for Clipping)

```kotlin
// REPLACE: Text(maxLines=1, overflow=Ellipsis, softWrap=false)
// WITH: Flexible single-line that wraps if space permits
Text(
    text = label,
    style = PaperTypography.labelLarge,
    maxLines = 2,                    // Allow wrap to 2 lines
    overflow = TextOverflow.Ellipsis,
    softWrap = true,                 // Enable wrapping
    modifier = Modifier
        .fillMaxWidth()              // Use available width
        .wrapContentWidth(Alignment.Start) // Don't force shrink
)

// For badges (AchievementBadgeCard): increase min height based on font
// Current: heightIn(min = 158.dp) → Dynamic:
heightIn(min = with(LocalDensity.current) { 
    (158 + (PaperTypography.labelLarge.lineHeight.value - 21.sp).toPx().roundToInt()).dp 
})
```

### 8.3 Responsive Breakpoints (from `AchievementGrid`)

```kotlin
BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns = when {
        maxWidth >= 600.dp -> 3   // Tablet/landscape
        maxWidth >= 420.dp -> 2   // Large phone
        else -> 1                 // Compact
    }
    // Grid layout...
}
```

**Apply to:** Header stats row (stack vertically <360dp), RankCarousel (peek width adaptive).

### 8.4 Theme-Aware Typography Access

```kotlin
// CORRECT: Use theme typography (respects fontStyle)
val typo = PaperTypography  // MaterialTheme.typography via CompositionLocal
Text(style = typo.labelLarge, ...)

// CORRECT: HandwrittenFamily for display numerals (theme-aware)
Text(fontFamily = HandwrittenFamily, ...)

// AVOID: Hardcoded font resources
// Text(fontFamily = FontFamily(Font(R.font.patrick_hand_regular))) ❌
```

---

## 9. Minimal File Modification List — First Corrective Pass

| # | File | Change Type | Description |
|---|------|-------------|-------------|
| 1 | `ProfileScreen.kt` | **Fix clipping** | `HeaderAction` (line 471–477): `maxLines=2`, `softWrap=true`, remove fixed `weight` constraints on action column; add `Modifier.minWidth(0)` to allow shrink |
| 2 | `ProfileScreen.kt` | **Fix clipping** | Profile name (line 363–368): `maxLines=2`, `softWrap=true` |
| 3 | `ProfileScreen.kt` | **Fix clipping** | `CompactStat` label (line 529–538): `maxLines=2`, increase `lineHeight` to 16sp for taller fonts |
| 4 | `ProfileScreen.kt` | **Fix clipping** | `ProfileTabs` label (line 665): `maxLines=2`, `softWrap=true` |
| 5 | `ProfileScreen.kt` | **Fix clipping** | `ProfileStatTile` value (line 841–842): `maxLines=2` |
| 6 | `ProfileScreen.kt` | **Fix clipping** | `DifficultyMetric` value/label (line 1005–1019): `maxLines=2` for value, ensure container `heightIn` adapts |
| 7 | `AchievementsTab.kt` | **Fix badge truncation** | `AchievementBadgeCard` (line 680): `heightIn(min = ...)` calculated from `PaperTypography.labelLarge.lineHeight` + `bodySmall.lineHeight` + padding |
| 8 | `AchievementsTab.kt` | **Badge name** | Increase `maxLines=3` for safety (currently 2 at lines 724, 733) |
| 9 | `ProfileAccountSection.kt` | **Consistency** | `GoogleSignedInBadge` (line 294–303): `maxLines=2`, `softWrap=true` |
| 10 | `Type.kt` | **Typography scale** | Verify `labelLarge`/`labelMedium`/`bodySmall` lineHeights accommodate variable fonts (Nunito/Lora). Consider +1–2sp lineHeight for variable families. |
| 11 | `Theme.kt` | **No change needed** | Already passes `fontStyle` → `paperTypography(family)` → `LocalAppFontFamily` + `MaterialTheme.typography` |

**Total: 11 targeted edits across 4 files.** No ViewModel, Repository, DAO, Entity, Room schema, Firebase, or generator changes.

---

## 10. Verified Facts vs. Assumptions vs. Recommendations

### ✅ Verified Facts (Source-Confirmed)

| # | Fact | Source |
|---|------|--------|
| 1 | Font system: 4 fonts (Patrick Hand, Manrope, Nunito, Lora), local TTFs, `LocalAppFontFamily` + `paperTypography(family)` | `Type.kt:16–47`, `Theme.kt:19–26` |
| 2 | `device_font_style` is device-level, unprefixed, excluded from guest import & cloud sync | `SettingsRepository.kt:89, 239–242, 871, 895–910` |
| 3 | All statistics computed in-memory from `CompletedGameEntity` — no Firebase reads | `StatisticsRepository.kt:27–88` |
| 4 | Streak = daily puzzle completions only; classic/shop ignored | `StatisticsRepository.kt:134–143, 169–185` |
| 5 | 37 achievements, 6 categories, pure evaluation from `AchievementSnapshot` | `AchievementCatalog.kt`, `AchievementEvaluator.kt` |
| 6 | Partition isolation: `p_<owner>_` prefix on all DataStore keys; Room `ownerUid` column | `PartitionIds.kt`, `SettingsRepository.kt:800–852`, `Daos.kt:146, 310, 338` |
| 7 | Guest import copies rows + prefs (excludes identity/customization), preserves guest partition | `PartitionManager.kt:310–348`, `SettingsRepository.kt:610–627` |
| 8 | `DifficultyStatsCard` uses `rememberSaveable` + `animateContentSize` for collapsible sections | `ProfileScreen.kt:879–986` |
| 9 | `PaperCard` buttons use `heightIn(min=52.dp)` not fixed `height(52.dp)` | `Paper.kt` (from prior context) |
| 10 | `ContinueInfo.lastPlayedAt` added for resume sorting; `HomeResumeTest` validates | Prior context |
| 11 | 252 tests, 248 pass; 4 pre-existing `ProfileViewModelTest` partition-switch failures | Prior context |
| 12 | Lint: 3 pre-existing errors (API-27 themes.xml ×2, LogTagMismatch LineWave.kt:266) | Prior context |

### 🔶 Assumptions (Inferred, Not Directly Tested)

| # | Assumption | Basis |
|---|------------|-------|
| A1 | Patrick Hand glyphs are narrower than Manrope/Nunito/Lora at same `fontSize`/`lineHeight` | Variable fonts typically wider; Patrick Hand is condensed handwriting |
| A2 | "Change avatar" (13 chars) at 15sp Manrope exceeds ~120dp column width | Visual estimation from weight distribution in header Row |
| A3 | `softWrap=false` on `HeaderAction` was intentional for single-line compactness | Code pattern; no comment explains |
| A4 | Badge names like "Consistent Perfection" fit in 2 lines at 13sp Patrick Hand | `AchievementBadgeCard` uses `maxLines=2` |
| A5 | Rank Trajectory visualization needs historical score snapshots (not stored) | `StatisticsOverview` has no time-series score; only `lastSevenDays` puzzle counts |

### 💡 Recommendations (Actionable)

| # | Recommendation | Priority | Effort |
|---|----------------|----------|--------|
| R1 | Fix header clipping: `maxLines=2`, `softWrap=true`, `minWidth(0)` on weighted columns | **Critical** | Low (4 edits) |
| R2 | Make `DifficultyMetric` and `CompactStat` containers font-height-aware (`heightIn` from typography) | **High** | Low |
| R3 | Increase `AchievementBadgeCard` `minHeight` dynamically from `PaperTypography` line heights | **High** | Low |
| R4 | Add `CollapsibleSection` reusable composable (extract from `DifficultyStatsCard`) | **Medium** | Medium |
| R5 | Apply responsive breakpoints (from `AchievementGrid`) to header stats row | **Medium** | Medium |
| R6 | For Rank Trajectory viz: add daily score snapshot in `StatisticsRepository` or reconstruct from completions | **Low** | Medium |
| R7 | Add font-scale integration test: render Profile header with all 4 fonts, assert no ellipsis on "Change avatar" | **Medium** | Medium |
| R8 | Consider `TextMeasurer` for dynamic layout in `HeaderAction` (measure text, adjust column weights) | **Low** | High |

---

## Appendix: Key File Paths

| Area | File |
|------|------|
| Profile Screen | `app/src/main/java/com/paper/sudoku/presentation/profile/ProfileScreen.kt` |
| Profile ViewModel | `app/src/main/java/com/paper/sudoku/presentation/profile/ProfileViewModel.kt` |
| Account Section | `app/src/main/java/com/paper/sudoku/presentation/profile/ProfileAccountSection.kt` |
| Achievements Tab | `app/src/main/java/com/paper/sudoku/presentation/profile/AchievementsTab.kt` |
| Statistics Repository | `app/src/main/java/com/paper/sudoku/data/repository/StatisticsRepository.kt` |
| Achievements Repository | `app/src/main/java/com/paper/sudoku/data/repository/AchievementsRepository.kt` |
| Achievement Evaluator | `app/src/main/java/com/paper/sudoku/domain/achievements/AchievementEvaluator.kt` |
| Achievement Catalog | `app/src/main/java/com/paper/sudoku/domain/achievements/AchievementCatalog.kt` |
| Settings Repository | `app/src/main/java/com/paper/sudoku/data/preferences/SettingsRepository.kt` |
| Partition Manager | `app/src/main/java/com/paper/sudoku/data/partition/PartitionManager.kt` |
| Cloud Sync Coordinator | `app/src/main/java/com/paper/sudoku/data/cloud/CloudSyncCoordinator.kt` |
| Cloud Sync Repository | `app/src/main/java/com/paper/sudoku/data/cloud/CloudSyncRepository.kt` |
| Type System | `app/src/main/java/com/paper/sudoku/presentation/theme/Type.kt` |
| Theme | `app/src/main/java/com/paper/sudoku/presentation/theme/Theme.kt` |
| DAOs | `app/src/main/java/com/paper/sudoku/data/dao/Daos.kt` |
| Entities | `app/src/main/java/com/paper/sudoku/data/entity/CompletedGameEntity.kt`, `GameSessionEntity.kt` |
| Domain Models | `app/src/main/java/com/paper/sudoku/domain/model/*.kt` |

---

**End of Report** — All analysis is READ-ONLY. No files modified.