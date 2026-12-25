# Championship HTTP contract — v1

HTTPS only at the public edge. Routes below are relative to `/v1`. Responses
are JSON objects with `api: 1`; successful API calls also return `serverNow`
(UTC Unix milliseconds sampled at response). **All instants are UTC Unix
milliseconds.** `remainingSeconds` and `seconds` are whole seconds. Puzzle points
are integer hundredths; lifetime points are whole integers. Do not cache private
responses. The examples omit some envelope fields. No API grants administrator access.

Send `Authorization: Bearer <Firebase ID token>` on all routes except the two
event previews and health checks. Use the active Firebase user's token, not a
Google account ID token. A verified Google-backed Firebase account is required.
Current Global membership is required to register, play and see full result pages.
Registration binds the alias, public identity and membership creation instant.
`{id}` is an ISO Saturday date, `{slot}` is `EASY_1`, `EASY_2`, `MEDIUM` or `HARD`.
Event responses also include `registrationOpens`, `closes`, `capacity`,
`reservedSeats`, `remainingSeats` and `soldOut`. These are server-authoritative
UTC instants and seat counts; they contain no participant identities. Capacity
and schedule timestamps are frozen when an event is prepared.
Use `Content-Type: application/json` for every POST/PUT, including `{}`.
Only the listed request fields are allowed. No UID, score, rank or time parameters.

| Method | Path | Request → response |
|---|---|---|
| GET | `/weeks/current` | Public calendar event (previous week through Monday's release boundary). |
| GET | `/weeks/{id}` | Public status, event ID, schedule, allocations, version when prepared. |
| GET | `/weeks/{id}/eligibility?zone=Asia%2FKolkata` | `eligible`, `closes`, `reason`: AVAILABLE, ALREADY_ENTERED, GLOBAL_REQUIRED, CLOSED or FULL. Advisory; registration rechecks. |
| POST | `/weeks/{id}/register` | `zone` + `version` → frozen registration. |
| GET | `/weeks/{id}/registration` | Own registration including `inactive`. |
| POST | `/weeks/{id}/withdraw` | `{}` → `{"withdrawn":true}`. Irreversible until next event; disallowed after publication. |
| GET | `/weeks/{id}/me` | Registration plus round state, deadlines, active grids, last drafts and terminal receipts. Inactive entries get registration only. |
| POST | `/weeks/{id}/rounds/{slot}/start` | `{}` → `round`, `clues`, `deadline`. Repeats resume the same running timer. |
| PUT | `/weeks/{id}/rounds/{slot}/draft` | `grid`, `notes`, `revision` → new revision; refetch `/me` on conflict. |
| POST | `/weeks/{id}/rounds/{slot}/submit` | `grid` + `Idempotency-Key` header → receipt. |
| GET | `/weeks/{id}/rounds/{slot}/receipt` | Original receipt; no second score. |
| GET | `/history?after=2026-12-26` | `{"events":["2026-12-19"]}` published weeks only, newest first. |
| GET | `/weeks/{id}/results?offset=0` | Published qualifying positions only; 25 rows at a time. |
| GET | `/weeks/{id}/results/me` | Own qualifying position or empty `results`. Personal puzzle scores also available in `/me`. |
| GET | `/me/credits?after=2026-12-26` | `total` lifetime credits and `items` with eventId, publishedAt, position, points. |
| GET | `/me/medals?after=2026-12-26` | `items` with eventId, place and awardedAt. No locked previews. |
| POST | `/account/delete` | Fresh Google-authenticated request with `expectedUid` and a random `ticket`; freezes the account, withdraws unpublished entries and begins retryable cleanup. |
| POST | `/account/status` | Read-only ticket status; `DONE` means Firebase Auth removal and server cleanup completed. |

`after` is optional and exclusive. Pass the last date from the previous page;
history and ledger pages contain at most ten events. For public ranking use the
number of rows already shown as `offset`. Results remain hidden until the sealed
publication exists even if the calendar already advanced. Retain the selected
event ID across Monday; query that ID to check delayed publication.

Account deletion remains available while Championship is enabled. Its closure
fence is read by registration, round, draft, submission and publication
transactions. A pending entry is permanently withdrawn and retains its reserved
seat. If publication commits first, the sealed position and reward remain in the
private settlement, while the public row is replaced by a non-identifying
deleted-participant tombstone. Championship credits and medals are removed with
the account and are never restored by paid-purchase recovery.

Outside the version prefix: `GET /health` returns `{"api":1,"alive":true}` without
external calls. `GET /ready` verifies a Firestore server read (cached for 60 s on
success, 10 s on failure); a missing readiness document is normal. This does not
test end-user auth, write permission, scheduled publication or spare quota.

## Examples

`GET /v1/weeks/2026-12-19` (version abbreviated):

```json
{
  "api":1, "serverNow":1797600000000,
  "eventId":"2026-12-19", "status":"REGISTRATION", "version":"<paper hash>",
  "opens":1797647400000, "resultsAt":1797820200000,
  "rounds":[
    {"round":"EASY_1","seconds":600,"base":15},
    {"round":"EASY_2","seconds":600,"base":15},
    {"round":"MEDIUM","seconds":900,"base":30},
    {"round":"HARD","seconds":1500,"base":40}
  ]
}
```

Statuses: `UPCOMING`, `REGISTRATION`, `PLAYING`, `VALIDATION`, `PUBLISHED`.
Exceptional states: `UNAVAILABLE` (no prepared paper at opening), `VOID`.
Registration remains possible in PLAYING strictly before the local cutoff.

`POST /v1/weeks/2026-12-19/register` after explicit acceptance:

```json
{"zone":"Asia/Kolkata","version":"<paper hash from preview>"}
```

```json
{"zone":"Asia/Kolkata","name":"Paper Fox","registered":1797600000000,
 "closes":1797697800000,"version":"<paper hash>"}
```

`GET /v1/weeks/2026-12-19/me` round excerpt:

```json
{"round":"EASY_1","status":"IN_PROGRESS","deadline":1797648000000,
 "clues":"<81 digits, zero means blank>",
 "draft":{"revision":1,"grid":"<81 digits>","notes":"<729 manual bits>"}}
```

Round states: `NOT_STARTED`, `IN_PROGRESS`, `EXPIRED`, `COMPLETED`, `INCORRECT`.
For `PUT .../draft`, send that draft object with the **last known** revision
(zero initially). Bits are cell-major, row-major, digits 1–9; filled cells have
nine zero bits. Use bounded checkpoints, not per-keystroke writes. Never use
drafts to change clues, resume expired play or pause time.

`POST .../submit` with `Idempotency-Key: <UUID>` (16–128 ASCII letters, digits,
underscore or hyphen; one key per confirmation):

```json
{"grid":"<81 ASCII digits 1–9, no blanks>"}
```

```json
{"round":"EASY_1","correct":true,"submitted":1797647928000,"remainingSeconds":72,
 "baseCents":1500,"bonusCents":180,"totalCents":1680}
```

Both verdicts are HTTP 200 and irreversible. `correct:false` has all three
score fields zero. No submitted grid, solution, wrong positions or answer hints
are returned. A malformed or clue-changing submission is rejected without locking.

`GET .../results`:

```json
{"eventId":"2026-12-19","publishedAt":1797820200000,"count":1,
 "results":[{"position":1,"name":"Paper Fox","mine":true,"totalCents":16000,
 "activeMillis":990000,"reward":10000}]}
```

## Error and recovery contract

Example: `{"api":1,"error":"STALE_DRAFT"}`.

| HTTP | Codes / action |
|---|---|
| 400 | INVALID_BODY, INVALID_ZONE, INVALID_EVENT, INVALID_ROUND, INVALID_OFFSET, INVALID_KEY, INVALID_GRID, INVALID_NOTES |
| 401 | UNAUTHENTICATED, INVALID_IDENTITY — refresh the active Firebase session |
| 403 | GOOGLE_REQUIRED, GLOBAL_REQUIRED, ENTRY_INACTIVE |
| 404 | NOT_FOUND, NOT_PREPARED, NOT_PUBLISHED, NO_RECEIPT — absence is not proof that an in-flight write failed |
| 408 / 413 / 415 | BODY_TIMEOUT / BODY_TOO_LARGE (4096 bytes) / JSON_REQUIRED |
| 409 | ALREADY_ENTERED, STALE_VERSION, CLOSED, FULL, EVENT_VOID, PUBLISHED, STALE_DRAFT, NOT_PLAYING, ATTEMPT_REJECTED (unstarted, expired, locked, changed replay or invalid clues); reread authoritative state |
| 429 / 503 | RATE_LIMIT / BUSY or UNAVAILABLE — back off with jitter; reconcile ambiguous writes |

**Android recovery contract** ([gated implementation](../CHAMPIONSHIP.md)): before sending,
atomically journal the frozen answer, key, active UID, week, version and round
in durable account-isolated storage. Disable edits. On restart, foregrounding or
lost response first fetch `/me` and the receipt. A committed receipt wins; clear
the journal only after persisting that outcome. Otherwise offer retry with the
**identical** key and payload while still active. Never replay into another
account. If expired, recheck for an outstanding commit before showing a final
zero. The backend timestamps complete request arrival, not button press. A new
request after expiry cannot establish timely arrival. A committed same-key retry
is a read even after expiry. Reinstall recovers committed attempts and saved
checkpoints, not an unsent device-only grid. The sandbox is not the HTTP client.
