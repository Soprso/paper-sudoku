# Mini Sudoku hint design

Classic's `HintTechniqueRegistry` orders last cell, naked/hidden singles, pairs,
pointing, claiming, triples, fish and XY-Wing. The mathematics of singles,
subsets, intersections, fish and bivalue links still holds on six-symbol units.
But `HintBoard`, `HintUnit`, `SudokuCandidateAnalyzer`, `TemporaryHintState`,
detectors and coordinate prose assume 81 cells, 27 units and square boxes.
Do not pass Mini positions to them. Reuse `HintResult`, placement/elimination
evidence, `HintPresentation`, the spotlight, four-step conversation and explicit
apply action. Supply Mini coordinates and actual focus indices, not Classic units.

Mini's ordered deductions:

* Last space: highlight a six-cell unit, list its five digits and ask which is missing.
* Naked single: show the row, column and 2×3 box exclusions and any applied
  eliminations. Only one of 1–6 remains.
* Hidden single: name the unit and digit, then show why all other spaces are blocked.
* Two-row band transfer (Mini-specific): a band has exactly two boxes and
  two rows. If one box needs a digit on one row, the other box must take it on
  the opposite row. Show the source positions and strike the same-row candidates
  in the other box. This is the two-box form of pointing, including horizontal
  triples. A vertical triple cannot exist in a two-row box.
* Vertical pointing: both remaining positions in a box share a column.
  Exclude that digit elsewhere down the column.
* Naked pair: two cells with the same two options reserve them in one unit.
  Show both cells and the exact removals elsewhere.
* Forcing by contradiction: if these steps stall, test a candidate against
  the six-symbol constraints. Eliminate it only if **all** continuations fail.
  Explain the trial and contradiction; never reveal a stored solution digit.
  This covers residual cases without porting claiming, hidden subsets, triples,
  X-Wing, Swordfish or XY-Wing detectors.

First direct attention, then name the pattern, show evidence and finally reveal
the placement or exact removals. Applied eliminations restrict subsequent
deductions, never pencil marks. Reject inconsistent input, stale evidence and
incorrect entries. The saved solution is a verification guard only.
