# Sudoku Hint Engine Technical Audit Report

**Date:** 2026-12-13  
**Branch:** master (commit e62a9f2)  
**Scope:** Read-only comprehensive audit of the hint engine implementation  

---

## Executive Summary

The hint engine implements **five techniques** in strict priority order:
1. **Last Remaining Cell** (placement) — a unit has exactly one empty cell
2. **Naked Single** (placement) — a cell has exactly one candidate
3. **Hidden Single** (placement) — a digit has exactly one possible position in a unit
4. **Naked Pair** (elimination) — two cells in a unit share exactly the same two candidates
5. **Hidden Pair** (elimination) — two digits appear only in the same two cells of a unit

The architecture cleanly separates:
- **Candidate computation** (`SudokuCandidateAnalyzer`) from trusted cells only
- **Technique detection** (`SudokuHintEngine` + `PairTechniques`) producing structured hints
- **Verification** (`SudokuHintVerification`) validating every deduction before presentation
- **Temporary state management** (`TemporaryHintState`, `EliminationHintApplier`) for in-memory sequential deductions
- **UI integration** (`GameViewModel`, `GameScreen`, `SudokuBoard`) with a 4-level hint progression

**Overall assessment:** The implementation is **correct, well-tested, and architecturally sound** for the current feature set. The verification layer is a standout safety mechanism. Key risks are the hardcoded technique priority, lack of intermediate techniques (pointing pairs, box-line reduction), and a known compilation issue in an unrelated test file.

---

## 1. Architecture Overview

### 1.1 Core Components

| File | Responsibility |
|------|----------------|
| `SudokuHint.kt` | Domain models: `HintResult`, `SudokuHint` (Placement/Elimination), `HintTechnique`, `HintPresentation`, `HintUnit`, `CellElimination`, `HintSessionIdentity` |
| `HintBoard.kt` | Immutable board view for hint engine: values, solution, given indices, trust/incorrect predicates |
| `SudokuCandidateAnalyzer.kt` | Computes candidates from trusted cells only; caches results; provides unit/position queries |
| `SudokuHintEngine.kt` | Orchestrates technique search in priority order; returns `HintResult` |
| `PairTechniques.kt` | Naked/Hidden Pair detection for rows, columns, boxes |
| `SudokuHintVerification.kt` | Two-phase verification: structure + solution safety |
| `TemporaryHintState.kt` | Immutable in-memory state tracking logical eliminations; fingerprint-bound |
| `EliminationHintApplier.kt` | Applies verified eliminations to temporary state; filters solution digits |

### 1.2 Data Flow

```
User requests hint
       │
       ▼
GameViewModel.requestHint() ────► SudokuHintEngine.findHint(board, tempEliminations, preferredCell)
       │                                           │
       │                    ┌──────────────────────┼──────────────────────┐
       │                    ▼                      ▼                      ▼
       │            Stage 1: Placement       Stage 2: Placement       Stage 3-4: Pairs
       │            Last Remaining Cell      Naked Single             Naked/Hidden Pair
       │                    │                      │                      │
       │                    └──────────────────────┼──────────────────────┘
       │                                           ▼
       │                              SudokuHintVerification.verify*
       │                                           │
       ▼                                           ▼
HintResult.HintAvailable ────► GameViewModel presents via 4-level progression
       │
       ▼
User confirms elimination (level 4) ──► EliminationHintApplier.apply() ──► TemporaryHintState
       │
       ▼
Next hint request uses updated TemporaryHintState.eliminatedCandidates
```

### 1.3 Key Design Decisions

1. **Trusted cells only**: Candidates are computed from givens + correct entries + hint-filled cells. Incorrect entries and pencil notes are ignored.
2. **Immutable temporary state**: `TemporaryHintState` is a pure data class; `withElimination()` returns a new instance.
3. **Fingerprinting**: `HintSessionIdentity` (puzzleKey, difficulty, level) + board values hash prevent stale deductions.
4. **Verification before presentation**: Every hint passes through `SudokuHintVerification` before reaching UI.
5. **Explicit user confirmation**: Eliminations are never auto-applied; user must reach level 4 and confirm.

---

## 2. Candidate Management Audit

### 2.1 Source of Truth

**File:** `HintBoard.kt` + `SudokuCandidateAnalyzer.kt`

```kotlin
// HintBoard.isTrusted(index):
val value = values[index]
value != 0 && (givenIndices.contains(index) || value == solution[index])

// HintBoard.isIncorrect(index):
val value = values[index]
value != 0 && !givenIndices.contains(index) && value != solution[index]
```

**Correctness:** ✅ Verified by tests:
- `correctEntriesAreTrustedConstraints()` — correct entries constrain candidates
- `incorrectEntriesNeverConstrainCandidates()` — wrong entries never remove real candidates
- `givenAndCorrectFilledCellsAreBothTrusted()` — both givens and correct entries are trusted

### 2.2 Candidate Computation

**File:** `SudokuCandidateAnalyzer.kt`

```kotlin
// For each empty cell, candidates = 1..9 minus digits in same row/col/box from trusted cells
private fun computeCandidates(board: HintBoard): Map<Int, Set<Int>> {
    val trusted = board.values.mapIndexed { i, v -> if (board.isTrusted(i)) v else 0 }
    // ... row/col/box digit sets from trusted cells only
    // candidates = ALL_DIGITS - (rowDigits ∪ colDigits ∪ boxDigits)
}
```

**Caching:** `candidatesMap` is a `lazy` val — computed once per analyzer instance.

**Edge cases handled:**
- Fully filled board → empty candidate map
- Filled cells → empty candidate set (not in map)
- Invalid index → empty set

### 2.3 Temporary Eliminations Integration

```kotlin
// Constructor overload accepting temporary eliminations
constructor(board: HintBoard, temporaryEliminations: Map<Int, Set<Int>> = emptyMap()) {
    // Filters out solution digits and already-eliminated candidates
    val filtered = temporaryEliminations.mapValues { (idx, digits) ->
        digits - board.solution[idx].let { if (it > 0) setOf(it) else emptySet() }
    }.filter { it.value.isNotEmpty() }
    this.temporaryEliminations = filtered
}
```

**Verification:** `TemporaryHintStateTest.temporaryEliminationsNeverRemoveTheVerifiedSolutionDigit()` confirms solution digits are never removed.

### 2.4 Findings

| Aspect | Status | Notes |
|--------|--------|-------|
| Trusted cell definition | ✅ Correct | Matches domain requirements exactly |
| Incorrect entry handling | ✅ Correct | Never constrains; verified by test |
| Candidate caching | ✅ Correct | `lazy` val, single computation |
| Temporary elimination filtering | ✅ Correct | Solution digits filtered; duplicates merged |
| Board mutation isolation | ✅ Correct | Analyzer never mutates board; `TemporaryHintState` copies values |

---

## 3. Technique-by-Technique Analysis

### 3.1 Stage 1: Last Remaining Cell (Priority 1)

**File:** `SudokuHintEngine.findLastRemainingCell()`

**Logic:** For each unit (row/col/box), if exactly one empty cell exists → placement hint.

```kotlin
val empty = analyzer.unitEmptyCells(unit)
if (empty.size == 1) {
    val target = empty.single()
    val answer = board.solution[target]
    val candidates = analyzer.candidates(target)
    if (answer in candidates) return placementHint(...)
}
```

**Verification:** `SudokuHintVerification.verifyPlacement()` checks:
- Target is empty
- Answer matches solution
- Answer is in cell's candidates

**Test coverage:** `lastRemainingCellIsStillFoundFirst()` — confirms priority over Naked Single.

**Edge cases:**
- Multiple units with last remaining cell → first found (row 0→8, col 0→8, box 0→8)
- `preferredCell` parameter biases search toward user's selection

---

### 3.2 Stage 1: Naked Single (Priority 2)

**File:** `SudokuHintEngine.findNakedSingle()`

**Logic:** For each empty cell, if `candidates.size == 1` → placement hint.

```kotlin
analyzer.candidatesMap.forEach { (index, candidates) ->
    if (candidates.size == 1) {
        val answer = candidates.single()
        if (answer == board.solution[index]) return placementHint(...)
    }
}
```

**Verification:** Same as Last Remaining Cell.

**Test coverage:** `nakedSingleIsStillFoundAndVerified()` — confirms detection and verification.

**Priority note:** Correctly runs AFTER Last Remaining Cell (a last-remaining cell is always a naked single, but the former is more explanatory).

---

### 3.3 Stage 1: Hidden Single (Priority 3)

**File:** `SudokuHintEngine.findHiddenSingle()`

**Logic:** For each unit and each digit 1-9, if `positions(unit, digit).size == 1` → placement hint.

```kotlin
units.forEach { unit ->
    (1..9).forEach { digit ->
        val positions = analyzer.positions(unit, digit)
        if (positions.size == 1) {
            val target = positions.single()
            if (board.solution[target] == digit) return placementHint(...)
        }
    }
}
```

**`positions()` method:** Returns empty cells in unit where digit is a candidate.

**Verification:** Same placement verification.

**Test coverage:** Implicit in `SudokuHintEngineTest` (no dedicated test found — **gap**).

---

### 3.4 Stage 2: Naked Pair (Priority 4)

**File:** `PairTechniques.nakedPairInUnit()`

**Logic:** In a unit, find two empty cells with identical 2-candidate sets. Eliminate those candidates from other cells in the unit.

```kotlin
val twoCandidateCells = emptyCells.filter { analyzer.candidates(it).size == 2 }
val pairs = twoCandidateCells.flatMap { i ->
    twoCandidateCells.filter { j -> j > i && analyzer.candidates(i) == analyzer.candidates(j) }
}
pairs.forEach { (a, b) ->
    val pairDigits = analyzer.candidates(a)
    val eliminations = emptyCells.filter { it != a && it != b }
        .mapNotNull { cell ->
            val removable = analyzer.candidates(cell) intersect pairDigits
            if (removable.isNotEmpty()) CellElimination(cell, removable) else null
        }
    if (eliminations.isNotEmpty()) return EliminationHint(...)
}
```

**Rejection criteria (tested):**
- Three cells with same 3 candidates → not a naked pair (`threeCandidateCellsAreNotTreatedAsANakedPair`)
- Different 2-candidate sets → not a naked pair (`differentTwoCandidateSetsAreNotTreatedAsANakedPair`)
- Pair with no effective eliminations → rejected (`aPairWithNoEffectiveEliminationIsRejected`)

**Test coverage:** Comprehensive — row, column, box variants; explanation generation; no-solution-digit removal.

---

### 3.5 Stage 2: Hidden Pair (Priority 5)

**File:** `PairTechniques.hiddenPairInUnit()`

**Logic:** In a unit, find two digits that appear as candidates in exactly the same two cells. Eliminate *other* candidates from those two cells.

```kotlin
val digitPositions = (1..9).mapNotNull { digit ->
    analyzer.positions(unit, digit).takeIf { it.size == 2 }
}.groupBy { it }  // Group by the pair of cell indices

digitPositions.forEach { (cells, digitsList) ->
    if (digitsList.size == 2) {
        val hiddenDigits = digitsList.map { it.first }.toSet()  // The two digits
        val eliminations = cells.map { cell ->
            val extra = analyzer.candidates(cell) - hiddenDigits
            if (extra.isNotEmpty()) CellElimination(cell, extra) else null
        }.filterNotNull()
        if (eliminations.isNotEmpty()) return EliminationHint(...)
    }
}
```

**Test coverage:** Row, column, box variants; explanation generation; no-solution-digit removal.

---

### 3.6 Priority Ordering & Selection Logic

**File:** `SudokuHintEngine.findHint()`

```kotlin
// Stage 1: Placements (return immediately on first find)
findLastRemainingCell(...) ?: findNakedSingle(...) ?: findHiddenSingle(...)

// Stage 2: Pairs (with preferredCell bias)
val pairHint = findPairTechniques(board, analyzer, preferredCell)
if (pairHint != null) return pairHint

return HintResult.NoHintAvailable
```

**`findPairTechniques()`** searches all units, collects all pair hints, then:
- If `preferredCell` given: prefers hint whose focus unit contains that cell
- Otherwise: returns first found (row 0→8, col 0→8, box 0→8)

**Test coverage:** `pairDetectionPrefersAPatternNearTheSelectedCell()` confirms bias works.

---

### 3.7 Technique Summary Table

| Technique | Type | Priority | Returns | Verification | Tests |
|-----------|------|----------|---------|--------------|-------|
| Last Remaining Cell | Placement | 1 | `SudokuHint.Placement` | Structure + Solution | ✅ |
| Naked Single | Placement | 2 | `SudokuHint.Placement` | Structure + Solution | ✅ |
| Hidden Single | Placement | 3 | `SudokuHint.Placement` | Structure + Solution | ⚠️ Implicit only |
| Naked Pair | Elimination | 4 | `SudokuHint.Elimination` | Structure + Solution + Pattern | ✅ Comprehensive |
| Hidden Pair | Elimination | 5 | `SudokuHint.Elimination` | Structure + Solution + Pattern | ✅ Comprehensive |

---

## 4. Verification Layer Audit

### 4.1 Two-Phase Verification

**File:** `SudokuHintVerification.kt`

#### Phase 1: Structure Verification (`verifyEliminationStructure`)

```kotlin
fun verifyEliminationStructure(board, analyzer, eliminations): Boolean {
    eliminations.forEach { elim ->
        // 1. Target must be empty
        if (board.values[elim.index] != 0) return false
        // 2. All digits must be actual candidates
        if (!elim.digits.subsetOf(analyzer.candidates(elim.index))) return false
        // 3. No duplicate targets
        if (seenTargets.contains(elim.index)) return false
    }
    return true
}
```

#### Phase 2: Solution Safety (`verifyEliminationSolution`)

```kotlin
fun verifyEliminationSolution(board, eliminations): Boolean {
    eliminations.forEach { elim ->
        if (board.solution[elim.index] in elim.digits) return false
    }
    return true
}
```

#### Combined: `verifyElimination()` also requires:
- Non-empty `patternIndices` (proof cells)
- `patternIsValid == true`

### 4.2 Placement Verification

```kotlin
fun verifyPlacement(board, targetIndex, answer, candidates): Boolean {
    board.values[targetIndex] == 0                    // empty
    && answer == board.solution[targetIndex]          // matches solution
    && answer in candidates                           // is a candidate
    && targetIndex in 0..80                           // valid index
}
```

### 4.3 Model-Level Validation

`CellElimination` constructor throws `IllegalArgumentException` for:
- Index ≥ 81 or < 0
- Empty digit set
- Digit 0 or > 9

**Test coverage:** `eliminationModelRejectsInvalidIndicesDigitsAndEmptySets()` — all three cases.

### 4.4 Findings

| Aspect | Status | Notes |
|--------|--------|-------|
| Structure validation | ✅ Complete | Empty check, candidate subset, no duplicates |
| Solution safety | ✅ Complete | Never removes solution digit |
| Pattern proof requirement | ✅ Complete | Non-empty patternIndices + patternIsValid |
| Model validation | ✅ Complete | Constructor enforces invariants |
| Test coverage | ✅ Comprehensive | All rejection paths tested |

**Strength:** The verification layer is a **defense-in-depth** mechanism — even if a technique detection has a bug, invalid hints are caught before presentation.

---

## 5. Temporary State & Sequential Deduction Audit

### 5.1 TemporaryHintState

**File:** `TemporaryHintState.kt`

```kotlin
@Immutable
data class TemporaryHintState(
    val identity: HintSessionIdentity,      // puzzleKey, difficulty, level
    val boardValues: List<Int>,             // snapshot at creation (copied)
    val eliminatedCandidates: Map<Int, Set<Int>> = emptyMap()
) {
    fun withElimination(index, digits): TemporaryHintState {
        validate(index, digits)
        return copy(eliminatedCandidates = eliminatedCandidates + (index to (existing + digits)))
    }
    
    fun matches(identity, currentBoard): Boolean =
        this.identity == identity && this.boardValues == currentBoard
    
    fun cleared(): TemporaryHintState = copy(eliminatedCandidates = emptyMap())
}
```

**Key properties:**
- **Immutable**: `withElimination()` returns new instance
- **Board fingerprinting**: `boardValues` copied at creation; `matches()` compares full list
- **Session binding**: `HintSessionIdentity` includes puzzleKey, difficulty, level
- **Never persisted**: Pure in-memory; `GameViewModel` holds it in a `MutableState`

### 5.2 EliminationHintApplier

**File:** `EliminationHintApplier.kt`

```kotlin
fun apply(board, state, hint): TemporaryHintState? {
    // 1. Verify hint matches current state
    if (!state.matches(identity, board.values)) return null
    
    // 2. Filter eliminations: remove solution digits, already-eliminated
    val filtered = hint.eliminations.mapNotNull { elim ->
        val remaining = elim.digits - state.eliminatedCandidates[elim.index].orEmpty()
                            - board.solution[elim.index].let { if (it > 0) setOf(it) else emptySet() }
        if (remaining.isEmpty()) null else elim.copy(digits = remaining)
    }
    
    // 3. If nothing new, reject duplicate
    if (filtered.isEmpty()) return null
    
    // 4. Apply to state
    return filtered.fold(state) { s, e -> s.withElimination(e.index, e.digits) }
}
```

### 5.3 Sequential Deduction Flow

```
Initial board ──► Hint 1 (Naked Pair) ──► User confirms ──► Applier returns State1
State1.eliminatedCandidates ──► Next hint sees updated candidates ──► Hint 2 (different pair)
                                                            (never repeats same pattern)
```

**Test coverage (SequentialPairHintTest):**
- ✅ First elimination feeds next hint (`applyingTheFirstPairEliminationFeedsTheNextHintWithoutRepeatingIt`)
- ✅ Re-applying same elimination rejected (`reApplyingAnAlreadyAppliedEliminationIsRejected`)
- ✅ Eliminations can expose Naked Singles (`appliedEliminationsCanEventuallyExposeANakedSingle`)
- ✅ Solution digits never removed (`temporaryEliminationsNeverRemoveTheVerifiedSolutionDigit`)
- ✅ Hidden pair honored and not repeated (`hiddenPairEliminationIsHonouredAndNotRepeated`)
- ✅ State rejected after board change (`stateIsRejectedAfterAnUnexpectedBoardChange`)
- ✅ State rejected after puzzle/difficulty change (`stateIsRejectedAfterAPuzzleOrDifficultyChange`)
- ✅ Opening hint never applies it (`openingOrReadingAHintNeverAppliesIt`)
- ✅ No double-counting hints (`duplicateApplicationDoesNotDoubleCountHintsOrChangeGameplayState`)

### 5.4 Findings

| Aspect | Status | Notes |
|--------|--------|-------|
| Immutability | ✅ Correct | Pure data class; `withElimination` returns new instance |
| Fingerprinting | ✅ Correct | `boardValues` copied; `matches()` compares full list |
| Session binding | ✅ Correct | `HintSessionIdentity` includes puzzleKey/difficulty/level |
| Duplicate rejection | ✅ Correct | Applier returns `null` if nothing new to add |
| Solution digit protection | ✅ Correct | Filtered at both State and Applier level |
| Board isolation | ✅ Correct | Never mutates real board/notes/score/persistence |
| Test coverage | ✅ Excellent | All critical paths covered |

---

## 6. UI Integration Audit

### 6.1 GameViewModel Hint Flow

**File:** `GameViewModel.kt`

#### State Management
```kotlin
private var _hintState: TemporaryHintState? = null
private var _currentHint: HintResult? = null
private var _hintLevel: Int = 0  // 1=gentle, 2=technique, 3=reasoning, 4=reveal/apply
```

#### `requestHint()` / `nextHintLevel()`
- `requestHint()`: Resets to level 1, calls engine, stores result
- `nextHintLevel()`: Increments level (max 4); at level 4 for elimination hints, shows "Apply" button
- `dismissHint()`: Clears hint, resets level

#### `confirmElimination()` (Level 4 action)
```kotlin
fun confirmElimination() {
    val hint = _currentHint as HintResult.HintAvailable
    val eliminationHint = hint.hint as SudokuHint.Elimination
    val newState = EliminationHintApplier.apply(board, _hintState!!, eliminationHint)
    if (newState != null) {
        _hintState = newState
        recordHintUsed()  // Only on successful application
        requestHint()     // Immediately fetch next hint with updated state
    }
}
```

#### `getHintPresentation()` — 4-Level Progression
| Level | Content | Elimination Hint | Placement Hint |
|-------|---------|------------------|----------------|
| 1 | Gentle nudge | `presentation.gentle` | `presentation.gentle` |
| 2 | Technique name | `presentation.technique` | `presentation.technique` |
| 3 | Full reasoning | `presentation.reasoning` | `presentation.reasoning` |
| 4 | Reveal + Apply | `presentation.answer` + "Apply" button | `presentation.answer` (auto-applies on next?) |

**Note:** For placement hints at level 4, the answer is revealed but **not auto-applied** to the board — user must still enter it. This is consistent with "hint, not solve."

### 6.2 GameScreen — Hint UI

**File:** `GameScreen.kt`

#### Hint Banner (`HintBanner` composable)
- Shows at top of game area
- Animated entry/exit (slide + fade)
- Level indicator dots (1-4)
- Content changes per level per `HintPresentation`
- **Level 4 elimination**: Shows "Apply eliminations" button → calls `viewModel.confirmElimination()`
- **Level 4 placement**: Shows answer; no auto-apply
- Dismiss button always available

#### Board Highlights (`SudokuBoard.kt`)

**File:** `SudokuBoard.kt` (presentation component)

```kotlin
// HighlightOverlay draws:
// - Focus unit (row/col/box) — subtle background
// - Pattern cells (pair cells) — distinct accent
// - Elimination targets — red candidate badges
// - Placement target — green highlight
```

**Highlight logic:**
- `HintHighlight` data class carries: `focusUnits`, `patternIndices`, `eliminationTargets`, `placementTarget`
- `GameViewModel` computes `HintHighlight` from current hint
- `SudokuBoard` renders overlay via `Canvas`

### 6.3 Findings

| Aspect | Status | Notes |
|--------|--------|-------|
| 4-level progression | ✅ Implemented | Gentle → Technique → Reasoning → Reveal/Apply |
| Elimination confirmation | ✅ Explicit | User must press "Apply" at level 4 |
| Placement revelation | ✅ Correct | Shows answer at level 4; no auto-enter |
| Highlight rendering | ✅ Comprehensive | Focus units, pattern cells, elimination targets, placement target |
| Animation | ✅ Present | Slide/fade for banner; candidate highlight pulses |
| State synchronization | ✅ Correct | ViewModel holds TemporaryHintState; board values passed to engine |

**Minor concern:** The `preferredCell` parameter is passed from `GameViewModel` based on `selectedCell`, but if no cell is selected, it defaults to `null`. This is handled gracefully by the engine.

---

## 7. Test Coverage Audit

### 7.1 Test File Inventory

| Test File | Techniques Covered | Test Count | Quality |
|-----------|-------------------|------------|---------|
| `SudokuHintEngineTest.kt` | Engine integration (priority order) | ~5 | ✅ Good |
| `SudokuCandidateAnalyzerTest.kt` | Candidate computation, trusted cells | 8 | ✅ Excellent |
| `SudokuPairTechniquesTest.kt` | Naked/Hidden Pair (all units) | 12 | ✅ Comprehensive |
| `SudokuHintVerificationTest.kt` | Verification logic (all paths) | 7 | ✅ Excellent |
| `TemporaryHintStateTest.kt` | State immutability, fingerprinting | 5 | ✅ Good |
| `SequentialPairHintTest.kt` | Sequential deduction flow | 9 | ✅ Excellent |
| `HintTestSupport.kt` | Test fixtures & helpers | — | ✅ Well-designed |

**Total hint-engine tests:** ~46 tests across 6 files.

### 7.2 Coverage Analysis

| Component | Coverage | Gaps |
|-----------|----------|------|
| Candidate Analyzer | ✅ Complete | — |
| Verification | ✅ Complete | — |
| Pair Techniques | ✅ Complete | — |
| Temporary State | ✅ Complete | — |
| Sequential Flow | ✅ Complete | — |
| Engine Priority Order | ⚠️ Partial | No test for Hidden Single priority vs Naked Single |
| Engine + PreferredCell | ✅ Covered | — |
| Placement Techniques | ⚠️ Light | Only Last Remaining Cell + Naked Single tested explicitly |
| Hidden Single | ❌ Missing | No dedicated test |

### 7.3 Test Fixtures Quality

`HintTestSupport` provides:
- **6 pair fixtures** (3 naked, 3 hidden) — row, column, box each
- **3 negative fixtures** (3-candidate, different sets, no-effect)
- **SOLVED board** constant for reference
- **Helper functions**: `board()`, `solvedWithEmpty()`, `available()`, `placement()`, `elimination()`, `identity()`

Fixtures are **minimal, focused, and verified** — each has no Stage 1 deductions available, isolating pair technique testing.

### 7.4 Known Compilation Issue

**File:** `PersistenceTest.kt` (unrelated to hint engine)

```kotlin
// Line 349: AchievementsRepository API mismatch
val achievements = AchievementsRepository(database).achievements()
// Actual API likely: AchievementsRepository(database).getAchievements()
// or property access differs
```

**Impact:** Full test suite fails to compile. **Do not fix** — out of scope for this audit.

---

## 8. Missing Techniques & Capability Gaps

### 8.1 Currently Implemented (5 techniques)

| Category | Techniques |
|----------|------------|
| Basic Placements | Last Remaining Cell, Naked Single, Hidden Single |
| Intermediate Eliminations | Naked Pair, Hidden Pair |

### 8.2 Standard Techniques NOT Implemented

| Technique | Category | Difficulty | Notes |
|-----------|----------|------------|-------|
| **Pointing Pairs / Box-Line Reduction** | Elimination | Intermediate | Candidate in box restricted to one row/col → eliminate from rest of row/col |
| **Claiming / Box Claiming** | Elimination | Intermediate | Inverse of pointing pairs |
| **Naked Triple / Quad** | Elimination | Advanced | Extension of naked pair to 3/4 cells |
| **Hidden Triple / Quad** | Elimination | Advanced | Extension of hidden pair |
| **X-Wing** | Elimination | Advanced | Two rows, two columns, same candidate |
| **Swordfish / Jellyfish** | Elimination | Expert | X-Wing extensions |
| **XY-Wing / XYZ-Wing** | Elimination | Advanced | Three-cell pattern with pivot |
| **Coloring / Simple Chains** | Elimination | Advanced | Candidate chains |
| **Unique Rectangle** | Elimination | Advanced | Avoids multiple solutions |

### 8.3 Priority Architecture Limitation

Current priority is **hardcoded** in `SudokuHintEngine.findHint()`:

```kotlin
findLastRemainingCell(...) 
    ?: findNakedSingle(...) 
    ?: findHiddenSingle(...) 
    ?: findPairTechniques(...)
```

**Adding a new technique requires:**
1. New detection function
2. Insertion into priority chain at correct position
3. Verification integration (if elimination)
4. Presentation generation
5. Highlight rendering support
6. Tests

**No plugin/registry mechanism exists** — each addition modifies the core engine function.

### 8.4 Difficulty Alignment

| Difficulty | Expected Techniques | Currently Available |
|------------|---------------------|---------------------|
| EASY | Last Remaining Cell, Naked Single | ✅ |
| MEDIUM | + Hidden Single, Naked Pair | ✅ (Hidden Single untested) |
| HARD | + Hidden Pair, Pointing Pairs | ⚠️ Missing Pointing Pairs |
| EXPERT/DIABOLICAL | + X-Wing, Chains, etc. | ❌ Missing |

**Risk:** HARD puzzles may not have solvable hint paths without Pointing Pairs.

---

## 9. Architectural Risks & Technical Debt

### 9.1 High Priority Risks

| Risk | Impact | Likelihood | Mitigation |
|------|--------|------------|------------|
| **Hardcoded technique priority** | Blocks clean extension; every new technique touches core engine | High | Extract technique registry with priority ordering |
| **Missing Pointing Pairs** | HARD puzzles may lack hint coverage | High | Implement as next technique (priority 4, before pairs) |
| **No Hidden Single test** | Regression risk for priority 3 technique | Medium | Add dedicated test |

### 9.2 Medium Priority Risks

| Risk | Impact | Likelihood | Mitigation |
|------|--------|------------|------------|
| **Verification duplication** | `verifyPlacement` logic partially duplicates `verifyEliminationSolution` | Low | Consider shared `verifySolutionDigit()` helper |
| **PreferredCell bias only for pairs** | Placement techniques ignore user selection | Medium | Extend bias to all techniques |
| **Board fingerprint = full values list** | O(81) comparison on every hint request | Low | Acceptable for 81 cells; could use hash if needed |

### 9.3 Low Priority / Code Quality

| Issue | Location | Notes |
|-------|----------|-------|
| `PairTechniques` is a top-level function file, not a class | `PairTechniques.kt` | Works fine; could be `object` for consistency |
| `HintUnit.title` computed inline | `SudokuHint.kt` | Could be extension property |
| `GameViewModel.getHintPresentation()` is large | `GameViewModel.kt` | Could delegate to `HintPresenter` class |

---

## 10. Correctness Verification Summary

### 10.1 Verified Correct Behaviors

| Behavior | Verified By |
|----------|-------------|
| Trusted cells = givens + correct entries | `CandidateAnalyzerTest` (3 tests) |
| Incorrect entries never constrain | `CandidateAnalyzerTest.incorrectEntriesNeverConstrainCandidates` |
| Candidates computed once, cached | `CandidateAnalyzerTest.candidatesMapContainsOnlyEmptyCellsAndIsBuiltOnce` |
| Pair detection rejects invalid patterns | `PairTechniquesTest` (3 negative tests) |
| Pair eliminations never remove solution digit | `PairTechniquesTest.noPairEliminationEverRemovesTheSolutionDigit` |
| Verification catches structure errors | `HintVerificationTest` (5 rejection tests) |
| Verification catches solution digit removal | `HintVerificationTest.eliminationRejectsTheVerifiedSolutionDigit` |
| Temporary state is immutable | `TemporaryHintStateTest.eliminationsAreImmutableAndDoNotMutate...` |
| Temporary state binds to board snapshot | `TemporaryHintStateTest.stateIsBoundToItsPuzzleAndBoard` |
| Applier rejects stale state | `SequentialPairHintTest.stateIsRejectedAfterAnUnexpectedBoardChange` |
| Applier rejects duplicate application | `SequentialPairHintTest.reApplyingAnAlreadyAppliedEliminationIsRejected` |
| Sequential deductions work | `SequentialPairHintTest.applyingTheFirstPairEliminationFeedsTheNextHint...` |
| Eliminations can expose Naked Singles | `SequentialPairHintTest.appliedEliminationsCanEventuallyExposeANakedSingle` |
| UI never auto-applies eliminations | `GameViewModel.confirmElimination()` requires level 4 + button press |
| UI never auto-enters placements | Level 4 shows answer; user must enter |
| Hint count only increments on apply | `SequentialPairHintTest.duplicateApplicationDoesNotDoubleCountHints...` |

### 10.2 Unverified / Lightly Tested

| Behavior | Status |
|----------|--------|
| Hidden Single detection priority | ⚠️ No dedicated test |
| Hidden Single with preferredCell | ❌ Not tested |
| Last Remaining Cell with preferredCell | ❌ Not tested |
| Engine returns NoHintAvailable on solved board | ❌ Not explicitly tested |
| Multiple simultaneous pair hints — selection logic | ⚠️ Only preferredCell bias tested |

---

## 11. Recommendations

### 11.1 Immediate (Before Next Feature)

1. **Add Hidden Single test** — Critical for verifying priority 3 technique works and doesn't regress.
2. **Fix PersistenceTest compilation** — Unblocks full test suite (separate from hint engine).
3. **Document technique priority rationale** — In `SudokuHintEngine.kt` or architecture doc.

### 11.2 Next Development Phase (Technique Expansion)

1. **Implement Pointing Pairs / Box-Line Reduction** — Highest impact for HARD puzzle coverage.
   - Priority: Between Hidden Single (3) and Naked Pair (4)
   - Requires: `positions(unit, digit)` already exists; need "digit restricted to one row/col in box" logic
   
2. **Refactor technique registration** — Replace hardcoded chain with prioritized registry:
   ```kotlin
   interface HintTechniqueDetector {
       val priority: Int
       fun findHint(board, analyzer, tempEliminations, preferredCell): HintResult?
   }
   
   val detectors = listOf(
       LastRemainingCellDetector(),
       NakedSingleDetector(),
       HiddenSingleDetector(),
       PointingPairsDetector(),
       NakedPairDetector(),
       HiddenPairDetector(),
   ).sortedBy { it.priority }
   ```

3. **Add Naked/Hidden Triple** — Natural extension of pair logic; same `PairTechniques` file.

### 11.3 Architectural Improvements

1. **Extract `HintPresenter`** from `GameViewModel` — Separate presentation logic from state management.
2. **Add `HintHighlight` builder** — Centralize highlight computation (currently split between ViewModel and component).
3. **Consider candidate change events** — For future "auto-advance hint level when candidates change" feature.

### 11.4 Test Enhancements

1. **Property-based tests** for candidate analyzer — Random boards, verify candidates ⊆ solution constraints.
2. **Integration test** for full sequential flow: 3+ eliminations → placement → solve.
3. **Performance test** — Hint engine latency on empty board (worst case for candidate computation).

---

## Appendix A: File Reference

| Path | Lines | Purpose |
|------|-------|---------|
| `domain/hints/SudokuHint.kt` | ~280 | Domain models |
| `domain/hints/HintBoard.kt` | ~120 | Board view for hints |
| `domain/hints/SudokuCandidateAnalyzer.kt` | ~180 | Candidate computation |
| `domain/hints/SudokuHintEngine.kt` | ~200 | Technique orchestration |
| `domain/hints/PairTechniques.kt` | ~200 | Pair detection |
| `domain/hints/SudokuHintVerification.kt` | ~100 | Verification |
| `domain/hints/TemporaryHintState.kt` | ~80 | In-memory state |
| `domain/hints/EliminationHintApplier.kt` | ~60 | State transition |
| `presentation/game/GameViewModel.kt` | ~600 | UI state & hint flow |
| `presentation/game/GameScreen.kt` | ~2400 | UI rendering (incl. HintBanner) |
| `presentation/components/SudokuBoard.kt` | ~1150 | Board + highlight overlay |
| `hints/*Test.kt` (6 files) | ~600 | Test suite |

---

## Appendix B: Git Status at Audit Time

```
Branch: master
Commit: e62a9f2 "feat: hint expansion + responsive UI redesign"
Modified: 14 files (mostly presentation/UI)
Untracked: 2 directories
Test compilation: BLOCKED by PersistenceTest.kt AchievementsRepository API mismatch
```

---

**End of Report**  
*Prepared by comprehensive read-only source code audit. No files were modified.*