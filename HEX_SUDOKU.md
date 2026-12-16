# 16×16 Sudoku

`Routes.HEX_MODE` selects `HexRepository` and `BoardGeometry.HEX`. A board has
256 row-major cells, 48 units and 39 peers per cell. Internally, values are
integers 1 through 16. `BoardGeometry` maps them to `123456789ABCDEFG`; `0`
is an empty cell. Each grid is exactly 256 characters, including in the
board key. Notes and eliminations use the same alphabet.

## Playing

The second Home mode card opens the current board. The arrow opens the full
numbered history, including the next prepared board. Preparing a preview
doesn't count as playing. Tap **Zoom in** for larger cells and 4×4 notes,
drag to navigate, and tap **Fit board** for the full grid. The symbol pad
stays outside the scrollable board.

## Generation and rating

`HexGenerator` permutes symbols, bands, stacks, rows and columns of a valid
base grid and optionally transposes it. It strips clues in batches, retrying
individual removals if the logical solve stalls. `HexRules` independently
checks the solution using minimum-remaining-values search with unit singles,
stopping at a second solution. Exceeding the verification budget rejects
the candidate. Generation and archive validation run off the UI thread.

`HexHints` uses a 16-bit candidate mask per cell. The highest technique
needed on an unselected board determines the stored rating:

| Rating | Deductions |
| --- | --- |
| Easy | Naked singles |
| Medium | Hidden singles |
| Hard | Locked candidates (pointing or claiming), naked pairs |
| Diabolical | Hidden pairs, naked or hidden triples |

The engine doesn't consult the solution to find a step. It checks the
result against the solution before presenting it. Accepted eliminations
are persisted separately from pencil notes.

## Storage and deployment

`hex_sudoku` is a separate Preferences DataStore keyed by the existing
guest/account partition. No Classic Room migration or Mini save conversion
is required. The shared numbered-board repository preserves ordering,
leases, time, progression, original completions and the Mini scoring policy.
Replays are transient and cannot write results. Profile and rank count
only original completed scores. Badges use the `hex_` prefix.

Firestore stores one schema-1 record per board under
`users/{uid}/hexGames/{sha256(clues)}`. The owner-only `hexGames` rule in
`firestore.rules` must be published before rolling out the client. The
remote payload is validated on import; account sync never transfers a local
screen lease. The rules regression fixture is in `tools/firestore/sync.test.cjs`.
