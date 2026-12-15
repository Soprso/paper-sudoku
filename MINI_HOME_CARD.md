# Mini Sudoku Home card and navigation

- Home keeps the existing Classic grid and Daily Challenge in place.
- Additional modes use the same two equal-width columns and 12dp gutter as
  Classic. Only the left column has a card; the right is an empty layout slot.
- The Mini card uses `PaperCard`, the Classic 22dp corners, 3dp shadow,
  14dp/16dp padding, 48dp illustration, typography, progress bar and board-picker
  button. Text can wrap and the card can grow with font scaling.
- The chevron opens the same dialog-based board-selection pattern as Classic.
  All Mini difficulties share a single numbered list. Rows show the saved
  difficulty, status, filled-cell percentage and saved points.

## Navigation and preserved data

The user approved minimal persistence/navigation support because earlier Mini
saves did not contain board numbers or a selected-board/replay route.

`boardOrder` is additive navigation metadata in the existing document payload.
It is assigned once and preserved on autosave, restart and completion. The
existing cloud codec carries it unchanged; no Firebase rules, schema migration,
game rules, hint engine, difficulty evaluator, score calculation or achievement
logic changes are needed.

The displayed sequence sorts by that immutable ordering key, with the puzzle
identity breaking ties. Old detailed records are initially ordered by their
only available timestamp, not a fabricated generation date. Once devices merge
their histories, they derive the same sequence. A previously unknown earlier
board downloaded from another device can insert into the sequence; numbers are
display positions, while navigation always uses stable puzzle identity.

Legacy aggregate-only completions remain counted and occupy the initial
sequence offset. Their missing original boards cannot be replayed; the picker
explains this rather than inventing records, difficulties or scores.

Opening a saved unfinished board resumes its original snapshot. Selecting the
next prepared board can start it without discarding other unfinished boards.
Selecting a completed board creates a temporary replay snapshot from the same
givens and uses the same saved difficulty. Replay saves are rejected before any
game/result write, so they cannot change completion history, lifetime points,
best times or achievement progress. Replay does not invalidate another live
board's save lease.

The route carries the puzzle key and account owner; a stale route cannot open a
board from a different account.

## NEW announcement

The sage diagonal strip is inside the clipped top-right card boundary, with
white text and a subtle shadow. Playing Mini or expanding its board picker
acknowledges the feature. The lightweight `miniAnnouncementSeen` flag is saved
in the existing owner-local DataStore record and survives app restarts.
It is not a puzzle result and is not uploaded or imported into other accounts.

## Validation

Automated tests cover narrow-card text measurement across fonts and font scales,
history ordering, old-record preservation, continuous numbering, resume,
temporary replay, replay restart, account-safe routes, announcement persistence
and navigation-metadata round trips. No device, gameplay or screenshot validation
is performed by the implementation agent.
