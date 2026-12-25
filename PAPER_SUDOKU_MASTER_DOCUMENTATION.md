# Paper Sudoku — Master Technical Handover

> **Purpose.** This is a source-and-history handover for the Paper Sudoku Android
> application and its supporting services. It is documentation only; it does not
> authorize a release, deployment, billing activation, Championship launch, or
> data migration.
>
> **Evidence labels used below**
>
> - **Verified in repository:** directly observed in source, configuration, tests,
>   schemas, or Git history at the inspected revision.
> - **Documented claim:** stated by an existing project document, but not
>   independently confirmed against a live provider in this handover.
> - **Unverified / pending:** requires a device, provider console, deployed
>   service, credentialed check, load test, or owner decision.
> - **Proposal:** intended design or rollout guidance, not evidence of behavior.

## Release-readiness snapshot — 2026-12-22

This snapshot records the production release configuration review and approved
signed-bundle generation. The AAB is an upload-ready artifact only; it has not
been uploaded or published.

| Item | Verified value/status |
|---|---|
| Android package | `com.paper.sudoku` |
| Production Firebase | `sudoku-5469d` from `app/google-services.json` |
| Production backend | `https://paper-sudoku-production.onrender.com` (release property) |
| Account deletion | Enabled in the live production service; authenticated route protected |
| Challenge Vault | Enabled for the production build with `-PchallengeVaultPurchaseEnabled=true` |
| Fast Pencils | Production origin configured; products `fast_pencil_5`, `fast_pencil_10`, `fast_pencil_20` |
| Rewarded AdMob | Production app ID `ca-app-pub-3016810609761058~3418265477`; release rewarded unit configured |
| Saturday Championship | Disabled in Android release and live backend |
| Release signing | Home-only `~/.config/paper-sudoku/production/keystore.properties`, mode 0600; no signing material tracked |
| SDK levels | `minSdk 26`, `targetSdk 36` |
| Play version | `versionCode 5`, `versionName 1.1.0` |

The release build explicitly passes `-PchallengeVaultPurchaseEnabled=true`;
the Gradle default remains deliberately false so an accidental debug or
unreviewed release cannot enable Vault purchases.

### Approved production AAB

Generated with the exact approved command:

```text
./gradlew -PpencilProductionOrigin=https://paper-sudoku-production.onrender.com \
  -PcosmeticRewardAdUnitId=ca-app-pub-3016810609761058/1391049117 \
  -PchallengeVaultPurchaseEnabled=true :app:bundleRelease
```

The resulting signed AAB was verified for package/version, SDK levels, release
BuildConfig, production Firebase and Render configuration, ad units, signing
certificate and absence of tracked credentials or test-only configuration. It
has not been uploaded to Google Play.

### Account deletion operator workflow

The supported destructive workflow is executable by the account holder in the
app: fresh Google reauthentication, authenticated deletion request, backend
status polling, backend-confirmed `DONE`, then local cleanup and guest return.
It does not require app reinstallation. An operator can monitor the backend
closure job and support recovery, but there is intentionally no unauthenticated
operator endpoint and no website for deleting an account without the user's
verified identity. This is a security boundary, not a release defect; any
future external request intake must authenticate the requester and invoke the
same engine.

### Feature-freeze disposition

The working tree contains the previously approved Android, billing, Vault,
account-isolation, deletion, retention and documentation changes. They are
being consolidated in the feature-freeze commit; generated build outputs,
credentials, secret files and temporary diagnostics remain untracked or ignored.

## Approved development update — Christmas branding and support

The development branch `update/christmas-branding-rate-review` contains the
manually approved next-update presentation changes. They do not alter the
submitted production AAB, backend, billing, authentication, account deletion,
engagement logic or Saturday Championship:

- Replaced the Paper Sudoku in-app and launcher artwork with the supplied logo,
  including safe-zone-aware adaptive, monochrome and legacy launcher assets.
- Added the replaceable local Christmas loading background, edge-to-edge
  seasonal presentation and the existing loading overlay remains responsible
  for initialization completion.
- Added the official Google Play **Rate & Review** row with native Play Store
  intent and browser fallback, using a centralized store URL.
- Replaced the notification small icon with a transparent monochrome Sudoku
  grid/pencil silhouette and added the full-color logo as the notification
  large icon for reminder notifications.
- Set the production update to `versionCode 5`, `versionName 1.1.0`.

The approved debug build was manually installed on the connected Nothing
device. These changes are not merged to `master`, deployed, or published.

## Board Studio — development build

Classic (9×9), Mini (6×6) and Hex (16×16) share `BoardStudioHost` at the
gameplay destination. The palette button beside Settings opens a two-column
bottom sheet in portrait or a scrollable dialog in landscape. **Board Skins**
applies available cards immediately; **Restore Classic Paper** resets only the
colors. **Board Shape** previews both free options in the current skin.
Square is the default with 90-degree corners; a saved Rounded choice retains
the original 16 dp radius.
The shared board shadow, clip, surface and border follow the same outline.
Grid geometry, tool buttons and number pad shapes are independent of it.

**Board Wallpapers** defaults to Original Paper (theme image and paper texture).
Original Paper is always free. Snowy Aurora, Ivory & Gold, Sumi-e Sunrise,
Bamboo Mist, Sakura Gate, Violet Nebula and Christmas Glow each require one
earned rewarded ad. A preview opens a confirmation; **Watch Ad & Unlock**
requests display. Guest rewards are local; account rewards require server verification.
Previously selected but unearned wallpapers fall back to Original Paper.
Unlocked wallpapers can be reused offline without further ads. `BoardWallpapers.kt`
uses small WebP previews and decodes only the selected full image off the UI
thread. Gameplay uses the same untinted image in both themes, cropped to fill
the viewport without stretching. Contrast backing is local to labels and
controls. Portrait artwork may lose top and bottom detail in landscape.

`BoardSkinRegistry` provides light and dark variants of Classic Paper, Sakura
Blossom, Ocean Breeze, Emerald Forest, Royal Amethyst, Golden Royal, Cyber
Neon and Arctic Frost. It resolves the current app theme locally, without
changing the global Material theme. To add a style, give `BoardSkinId` a
stable storage key and register a name and both palettes in `BoardSkins.kt`.
Cards are generated from the registry. Derived inks and major grid lines are
contrast-adjusted once; previews draw a static sample without game sessions.
Existing score and completion animations reuse the selected colors.

Classic Paper, Ocean Breeze, Emerald Forest, Golden Royal and Arctic Frost
are free offline. Sakura Blossom, Royal Amethyst and Cyber Neon each require
one earned rewarded ad. Locked previews open a confirmation; only **Watch Ad**
requests display. Verification unlocks and selects the requested skin.
Cancellation or unavailability leaves the prior skin in place. Once unlocked,
a skin can be selected offline without further ads.

`SettingsRepository` partitions selections, cached grants and pending rewards
by Firebase UID or guest in DataStore. Selections stay local. Defaults are
Classic Paper, Square and Original Paper. Guest unlocks stay on this device
and are excluded from guest import. Unscoped `device_board_*` development
values have no proof of ownership and are ignored. After reinstall, signing
in restores verified grants from Firestore. The game ViewModel
freezes the clock through Studio and its ad, respecting any prior pause.
Cosmetics do not change puzzle state, history, score, hints or Fast Pencils.

### Account cosmetic entitlement rollout

1. Android sends a Firebase bearer token and `{"cosmeticId":"cyber_neon"}`
   to `POST /v1/cosmetics/reward-session`. Ktor validates the ID, derives
   the UID from Auth and checks account closure and existing ownership.
   It stores the 256-bit nonce by digest in `cosmeticRewardSessions`,
   bound to the UID, item, ad unit and a 15-minute earning window.
2. Before showing the dedicated ad, Android journals the pending session
   and sets the nonce as `ServerSideVerificationOptions.customData`.
   The SDK reward callback only requests verification. A confirmed pending
   reward stays pending across restarts; tap **Check verification** to retry
   without another ad. A presentation interrupted before confirmation can
   expire after a successful server read. Failed reads preserve local state.
3. Ktor verifies the raw query preceding `&signature=` with SHA-256/ECDSA
   and [Google's rotating public keys](https://www.gstatic.com/admob/reward/verifier-keys.json).
   It checks the unit suffix, reward, signed earning time and nonce. Delivery
   can lag earning by up to 24 hours. One Admin transaction checks closure,
   merges ownership, writes a transaction digest in `cosmeticRewardTransactions`
   and consumes the session. Matching duplicate deliveries succeed without
   another grant. A server-only `rewardBudget` document reuses same-item
   sessions, limits each UID to three active sessions and twelve creations per
   rolling 24 hours, and is updated in the same transaction as creation.
   Expired sessions are cleaned in bounded, traffic-driven batches only after
   the full 24-hour callback grace period; account deletion drains the budget,
   both collections and the user tree.
4. Android reads `users/{uid}/cosmetics/entitlements` directly with Firestore
   `Source.SERVER` on sign-in/start, reconnect and verification. The document
   contains `schemaVersion: 1`, `skins`, `wallpapers` and `updatedAt`.
   Only the open Google owner may get it. Clients cannot list or write grants,
   sessions or receipts. Local display caches are never uploaded as proof.

**Production configuration and rollout:**

1. Test the local Firestore rules in isolation (owner get, deny other UID,
   closed owner, list and all client writes). Publish reviewed rules before
   client rollout. Use the existing Firebase Admin credentials and matching
   Firebase project on Render. Deploy Ktor with the cosmetic flag unset and
   `SATURDAY_CHAMPIONSHIP_ENABLED=false`.
2. Create a dedicated AdMob rewarded unit with amount `1` and item `cosmetic`.
   Configure SSV GET `https://<render-origin>/v1/cosmetics/ssv` with no extra
   query parameters. Preserve raw query encoding and avoid logging callback
   URLs. Custom data comes from the app, not a fixed console value.
3. On staging first, set `COSMETIC_REWARDED_AD_UNIT_ID` to the full dedicated
   unit ID and explicitly enable `COSMETIC_ENTITLEMENTS_ENABLED=true`.
   Use the same full ID for Gradle `cosmeticRewardAdUnitId` and the Render
   HTTPS origin for `pencilProductionOrigin`. Standard debug builds use
   Google's sample unit, deliberately rejected by the server. Live validation
   requires a dedicated-unit build on an AdMob-registered test device.
   Verify signed delivery, offline/relaunch recovery, second-device restore
   and deletion before repeating for production. Disabling the flag removes
    both routes, including in-flight callbacks; existing grants remain readable.

Production configuration currently keeps `COSMETIC_ENTITLEMENTS_ENABLED=false`
until final release approval. `COSMETIC_SSV_VERIFICATION_ENABLED` is used
separately for signed, non-granting AdMob Console probes. The production
dedicated unit is `ca-app-pub-3016810609761058/1391049117`; the release hint
unit remains `ca-app-pub-3016810609761058/5284066826`. Debug uses Google's
sample hint unit and only the explicit Nothing A015 integration property can
select the dedicated cosmetic unit; it requires the Ads SDK to report the
device as a registered test device and blocks the request otherwise.

**Firestore estimate:** a new session uses about 4 transaction reads and
2 writes; a safe reuse or quota rejection uses about 4 reads and no writes.
A first valid SSV uses 5 reads, 2 writes and 1 delete. Each client check adds one
document read plus potentially one rule-dependent closure read. With one
check per unlock, budget up to 10 reads, 3 writes and 1 delete per unlock:

| Unlocks/day | Reads/day | Writes/day | Deletes/day |
|---:|---:|---:|---:|
| 100 | 1,000 | 300 | 100 |
| 1,000 | 10,000 | 3,000 | 1,000 |
| 5,000 | 50,000 | 15,000 | 5,000 |

Add sign-ins, reconnects, up to three automatic follow-up checks per cycle,
manual retries, abandoned sessions, transaction retries, storage and other
app traffic. Multiply by the project's regional rates after shared quotas.
Selecting an already available item uses no Firestore operations.

### Manual integration verification — Nothing A015

The controlled integration APK passed 35 manual checks on the registered
Nothing A015 test device. Verified items included rewarded test-ad skin and
wallpaper unlocks, persistence across restarts, offline reuse, Google-account
and guest isolation, cancellation without grants, uninstall/reinstall cloud
restoration, existing hints, Fast Pencils, Challenge Vault, Classic/Mini/Hex,
portrait/landscape, light/dark themes and disabled Saturday Championship.
The installed build used production Firebase and Render origin, the dedicated
cosmetic unit, Google's test-device mode (`true`), and retained the sample
hint test unit. No production AAB or public Android release was generated.

Read-only production confirmation after testing found two transaction receipts
and one entitlement document containing both skin and wallpaper data. One
pending session was present; no production documents were modified by the
confirmation.

## Table of contents

1. [Executive summary](#1-executive-summary)
2. [Repository identity and evidence](#2-repository-identity-and-evidence)
3. [Product scope and feature matrix](#3-product-scope-and-feature-matrix)
4. [System context](#4-system-context)
5. [Android build and variants](#5-android-build-and-variants)
6. [Android application architecture](#6-android-application-architecture)
7. [Navigation and user journeys](#7-navigation-and-user-journeys)
8. [Classic Sudoku gameplay](#8-classic-sudoku-gameplay)
9. [Mini Sudoku](#9-mini-sudoku)
10. [Hex Sudoku](#10-hex-sudoku)
11. [Puzzle generation and identity](#11-puzzle-generation-and-identity)
12. [Hints, mistakes, scoring, and achievements](#12-hints-mistakes-scoring-and-achievements)
13. [Local persistence](#13-local-persistence)
14. [Account partitions and guest claim](#14-account-partitions-and-guest-claim)
15. [Authentication and profiles](#15-authentication-and-profiles)
16. [Cloud sync and Firestore model](#16-cloud-sync-and-firestore-model)
17. [Firestore security](#17-firestore-security)
18. [Ads and notifications](#18-ads-and-notifications)
19. [Billing and Fast Pencils](#19-billing-and-fast-pencils)
20. [Challenge Vault](#20-challenge-vault)
21. [Account deletion and recovery](#21-account-deletion-and-recovery)
22. [Saturday Championship](#22-saturday-championship)
23. [Championship HTTP service](#23-championship-http-service)
24. [Backend persistence and reconciliation](#24-backend-persistence-and-reconciliation)
25. [Deployment and environments](#25-deployment-and-environments)
26. [Testing and validation](#26-testing-and-validation)
27. [Security, privacy, and data handling](#27-security-privacy-and-data-handling)
28. [Git history, change control, and release procedure](#28-git-history-change-control-and-release-procedure)
29. [Open risks and operational handover](#29-open-risks-and-operational-handover)

## 1. Executive summary

Paper Sudoku is an Android Jetpack Compose application (`com.paper.sudoku`)
with offline-first Sudoku gameplay, Room persistence, Google-backed Firebase
authentication, optional Firestore backup/sync, AdMob rewarded hints, Google
Play Billing for Fast Pencils, a paid Challenge Vault entitlement, and a
separately deployable Ktor/Firestore Championship service.

The repository contains three Gradle modules:

| Module | Role | Release status |
|---|---|---|
| `app` | Android application | Release variant hard-disables Championship |
| `championship` | JVM/domain rules and reducers reused by debug tooling | Not an Android release dependency |
| `championship-server` | Ktor HTTP host and Firestore-backed trusted reducers | Local implementation; production launch requires approvals |

The safest current operating statement is: **ordinary puzzle gameplay is the
primary application; official Saturday competition remains disabled**. The
source build sets `CHAMPIONSHIP_ENABLED=false` for release, and
`render.yaml` sets `SATURDAY_CHAMPIONSHIP_ENABLED=false`.

## 2. Repository identity and evidence

### 2.1 Layout

Important paths:

| Path | Contents |
|---|---|
| `app/src/main/java/com/paper/sudoku` | Android production source |
| `app/src/debug` | Debug-only Championship sandbox |
| `app/src/test` and `app/src/testDebug` | Android unit/presentation tests |
| `championship/src` | Shared domain and Championship rules |
| `championship-server/src` | Ktor host, Firestore adapters, tests |
| `app/schemas` | Room schema history |
| `firestore.rules` | Client Firestore rules, explicitly marked not deployed |
| `tools/firestore` | Emulator rules tests |
| `CHAMPIONSHIP.md` | Competition trust boundary and rollout gates |
| `ACCOUNT_DELETION.md` | Deletion protocol and production-record notes |

### 2.2 Git snapshot

At inspection, `HEAD` was `ce69741` (`Use ascending deletion cursors and
process pending jobs independently of maintenance`) on `master`, tracking
`origin/master`. The working tree contains numerous pre-existing modified and
untracked files. They are treated as user work and are not attributed to this
documentation change. The documentation describes the inspected working tree
where relevant and uses Git history for provenance.

Recent commits include:

| Commit | Subject |
|---|---|
| `ce69741` | Account-deletion cursor and pending-job maintenance |
| `5ef3e0e` | Resumable account-deletion cleanup |
| `8511191` | Gate deletion and bind purchase recovery to Google identity |
| `4a872fe` | Challenge Vault verification and Championship disablement |
| `c14f61e` | Fast Pencil billing and security hardening |
| `3294482` | Weekly Championship backend and Android integration |
| `44eaf24` | Account-isolated local storage and cloud sync |

## 3. Product scope and feature matrix

| Capability | Implementation evidence | Status |
|---|---|---|
| Classic Sudoku | `domain/game`, `presentation/game`, repositories | Implemented |
| Daily/level/shop puzzles | `PuzzleRepository`, Room entities, shop catalog | Implemented |
| Mini Sudoku | `domain/mini`, `MiniRepository`, Mini screens/tests | Implemented |
| Hex Sudoku | `domain/hex`, `HexRepository`, Hex tests | Implemented |
| Logical hints | `domain/hints` detectors and tests | Implemented |
| Local persistence | Room database version 11 and migrations | Implemented |
| Guest/account isolation | `PartitionManager`, owner columns and tests | Implemented |
| Google sign-in | Credential Manager and Firebase Auth | Implemented |
| Firestore backup | `CloudSyncRepository`, codec, rules proposal | Implemented client-side; live rules must be checked |
| Rewarded hints | `RewardedHintAdManager`, `SudokuApplication` AdMob init | Implemented |
| Fast Pencils | Play Billing plus backend ledger/redeem flow | Implemented in source; provider/live verification pending |
| Challenge Vault | `challenge_vault_unlock` and access gate | Implemented/gated; activation requires verification |
| Account deletion | Android request/status/polling and Ktor cleanup worker | Implemented in source; destructive E2E pending |
| Championship | Client, server, journal, reducers, sandbox | Local validation; official play disabled |

## 4. System context

```mermaid
flowchart LR
  A[Android app] --> R[Room and DataStore]
  A -->|Google sign-in| FA[Firebase Auth]
  A -->|optional owner sync| FS[Cloud Firestore]
  A -->|rewarded hint| AD[AdMob]
  A -->|purchase| GP[Google Play Billing]
  A -->|authenticated purchase/deletion API| K[Ktor service]
  K -->|Admin SDK transactions| FS
  K -->|Publisher verification| GP
  D[Debug sandbox] --> C[championship JVM module]
  A -->|release: no official route| C
```

The Android app is the untrusted client. Firestore rules protect ordinary
owner data, while the Championship and purchase/deletion ledgers require a
trusted backend. The backend must never be replaced by client-reported score,
time, UID, purchase token, or rank.

## 5. Android build and variants

Verified from `app/build.gradle`:

| Setting | Value |
|---|---|
| Namespace/application ID | `com.paper.sudoku` |
| Compile/target SDK | 36 |
| Minimum SDK | 26 |
| Java/Kotlin target | Java 17 / JVM 17 |
| `versionCode` / `versionName` | 4 / `1.0.0` |
| UI | Jetpack Compose 1.9.4 and Material 3 |
| Database | Room 2.7.2 |
| Ads | Play services ads 25.5.0 |
| Billing | Billing client 8.3.0 |
| Firebase | BoM 34.19.0, Auth and Firestore |
| Build optimization | Release minification and resource shrinking |

Debug may opt into isolated Championship development only with explicit Gradle
properties and a dedicated staging Firebase configuration. Release writes
`CHAMPIONSHIP_ENABLED=false` in source. Production signing properties are read
from the developer home configuration path, not committed.

`app/google-services.json` and the AdMob application identifier are repository
artifacts; review their exposure and package/environment pairing before any
distribution. No private signing properties belong in Git.

## 6. Android application architecture

`MainActivity` hosts `SudokuApp` through Compose and handles notification route
input. Presentation ViewModels collect repository flows and expose UI state.
The broad dependency direction is:

```mermaid
flowchart TD
  UI[Compose screens] --> VM[ViewModels]
  VM --> REPO[Repositories/coordinators]
  REPO --> DOMAIN[Domain models and engines]
  REPO --> ROOM[Room DAOs]
  REPO --> CLOUD[Firebase/HTTP adapters]
  APP[SudokuApplication] --> ROOM
  APP --> CLOUD
  APP --> ADS[AdMob initialization]
  APP --> WORK[WorkManager retention jobs]
```

The `data` layer owns persistence, synchronization, billing, auth, partitioning,
retention and network clients. `domain` contains deterministic puzzle, hint,
score, mini, hex, achievement and Championship rules. `presentation` contains
navigation, screens, theme and user interaction.

## 7. Navigation and user journeys

`Routes.kt` defines home, game, profile, global/leaderboards, weekly contest,
tournaments, settings, delete-account, restore-vault, how-to-play, practice,
shop and mini destinations. A normal journey is:

1. Start at Home, select a mode or daily/shop puzzle.
2. Load or create an account-partitioned session.
3. Enter numbers, notes, undo/redo, hints, or a Fast Pencil.
4. Persist progress locally and sync owner data when eligible.
5. Complete the puzzle and update statistics/achievements.

Google account controls, cloud sync, deletion, Vault restoration and contest
entry are separate flows. Sign-out clears visible account state and prevents
cross-account screen work; local partitions remain separately owned.

## 8. Classic Sudoku gameplay

Classic boards use 9×9 geometry, generated clues and a unique solution.
`SudokuGameSession`, `BoardSession`, `GameRepository` and `BoardRepository`
coordinate mutable play state, mistakes, hints, timing, notes and completion.
`SudokuValidator` checks rows, columns and boxes; the solver and generator
provide deterministic validation and puzzle construction.

Completed games preserve score breakdown fields such as manual-entry points,
row/column/box bonuses, completion bonus, difficulty multiplier and final score.
Live sessions preserve the initial grid, solution, player grid, notes, hinted
cells, locked cells, timing and status. Cloud rules constrain shapes but do not
make a client-derived score proof of human play.

## 9. Mini Sudoku

Mini Sudoku is a distinct mode under `domain/mini` with its own puzzle model,
difficulty, hints, repository and progression. Mini completion state is
account-partitioned while deterministic puzzle content can be reused. Tests
cover generation, gameplay, hints, navigation, progress and account behavior.
Mini statistics and achievements are integrated into the profile model without
being confused with Classic board state.

## 10. Hex Sudoku

Hex Sudoku uses the 16×16/hexadecimal board model in `domain/hex` and
`HexRepository`. The cloud rules document the encoding as `0`, `1–9`, `A–G`.
Its progress and statistics have separate mode handling and tests for rules and
progress. It is not a Championship paper: the competition service currently
uses the Classic engine and archived engine revision.

## 11. Puzzle generation and identity

`SudokuGenerator`, `SudokuSolver`, `SudokuDifficultyClassifier` and
`PuzzleIdentity` provide generation, uniqueness checking, classification and
stable fingerprints. `PuzzleEntity` stores puzzle, solution, difficulty, level,
seed, classification and creation time. The `(difficulty, level)` index is
unique.

Puzzle content is deliberately unowned and shareable; completion/session rows
carry ownership. This avoids duplicating deterministic puzzles across local
account partitions while keeping “solved” state independent.

The Championship design adds an immutable paper version and private archive.
That archive must retain the engine revision and reconstruct answers using the
same revision. A later classifier must not silently change an archived result.

## 12. Hints, mistakes, scoring, and achievements

The hint engine includes naked/hidden singles, pairs and triples, pointing pair
and triple, box-line reduction, last-remaining-cell and verification support.
The detector registry and dedicated tests are the authority for implemented
techniques. Temporary hint state prevents presentation-only hints from becoming
permanent board mutations.

Rewarded hints are allowance-based and ad-gated. Fast Pencils are distinct from
ad hints and are paid inventory. Achievements evaluate score, solve counts,
streaks, precision, mode progress and mastery. `AchievementsRepository` merges
the local/gameplay baseline with any trusted Championship projection; weekly
competition points must not be added to ordinary gameplay statistics.

## 13. Local persistence

`AppDatabase` is Room version 11. Notable entities include:

| Table/entity | Ownership |
|---|---|
| `puzzles` | Shared deterministic content |
| `daily_puzzles` | Owner-aware completion state |
| `game_sessions` | `ownerUid` plus session key |
| completed games | Owner-scoped completion records |
| `pencil_outbox` | One unsettled operation per account |
| `pencil_purchases` | `(uid, token)` local fulfillment outbox |

Migrations 8→9 add Fast Pencil counters, 9→10 add the operation outbox, and
10→11 add purchase fulfillment storage. Room schemas under `app/schemas` are
the migration review artifacts. Migration tests cover historical upgrades and
partition behavior.

Android backup configuration is security-sensitive because mixed-owner local
state cannot be filtered after restoration. The deletion documentation says not
to restore the old backup policy; verify the current `backup_rules.xml` and
`data_extraction_rules.xml` before release.

## 14. Account partitions and guest claim

`PartitionManager` maps signed-out play to a guest partition and signed-in play
to the active Firebase UID. Entity uniqueness and DAO queries include owner
where state is player-specific. Account switching synchronizes the old owner,
changes the active partition, and restores the new owner's state.

Guest claim is explicit and must not merge one user's state into another user's
partition. Tests cover guest claim, account switching, local isolation, settings
isolation and migration. Shared puzzle rows remain outside the owner partition.

## 15. Authentication and profiles

The app uses Credential Manager with the Google ID helper, then Firebase Auth.
There is no legacy `GoogleSignInClient` dependency in the build. Firestore rules
defensively require the Google provider for owner writes, even if another
provider is enabled in the Firebase project later.

Profiles contain an alias/name, avatar and customization state. Global
membership and public profile publication are separate from private owner
backup. A public alias must not be treated as authorization or as proof of
competition identity; the trusted service binds membership and UID during
registration.

## 16. Cloud sync and Firestore model

`CloudCodec` declares schema version 1. `CloudSyncRepository`,
`CloudSyncCoordinator`, `CloudMerge`, `MiniSync` and
`LeaderboardRepository` implement owner sync and public publication. The
documented private tree is:

```text
users/{uid}
  profile/main
  settings/main
  achievements/main
  meta/statistics
  completedGames/{sha256(sessionKey)}
  sessions/{sha256(sessionKey)}
  miniGames/{...}
  hexGames/{...}
```

Settings use per-field timestamps; merge behavior is tested in
`CloudMergeTest` and related tests. The client rules constrain document shape,
schema version, owner path and forbidden purchase-like field names. Purchase
tokens and authoritative purchase ledgers are intentionally not part of normal
gameplay backup.

The repository references Firebase project `sudoku-5469d` in production
configuration/docs, but source files do not prove the currently deployed
project or ruleset. Compare the live console rules with `firestore.rules`
before relying on this model.

## 17. Firestore security

`firestore.rules` begins with a deny-by-default catch-all. Championship
documents, server ledgers and private projections are server-only. Owner
documents require the matching authenticated UID and Google provider. Global
publication validates membership, score bounds, achievement keys and the
combined gameplay/Championship score.

The file is explicitly labeled **“AUDITED PROPOSAL — NOT DEPLOYED”** and says
it is inert until published. That is a repository fact, not a statement about
the live Firebase console. Rules cannot run scheduled jobs, classify puzzles,
verify Play purchases, arbitrate a complete leaderboard, or pay winners.

Before deployment, review every client grant against account-closure fences,
especially public leaderboard writes; test with the emulator and read back the
released ruleset. Do not infer deployment from the presence of this file.

## 18. Ads and notifications

`SudokuApplication` initializes Mobile Ads. The release rewarded-hint unit is
configured in Gradle and the debug build uses Google's official test unit.
`RewardedHintAdManager` shares the hint unit with local guest cosmetics.
Account cosmetics use a separate manager and unit with server verification.
Fast Pencils are not ad-unlocked.

**Cosmetic rewards (backend, disabled by default).** `COSMETIC_ENTITLEMENTS_ENABLED`
gates session creation and grants. `COSMETIC_SSV_VERIFICATION_ENABLED` separately
allows signed Console probes, which never grant rewards or access Firestore.
The server-only `users/{uid}/cosmetics/rewardBudget` transaction limits each UID
to 3 active sessions and 12 creations per rolling 24 hours. Same-item retries
reuse a 15-minute session without extending it; the final two minutes and
quota violations return HTTP 429. New creations trigger occasional cleanup of
up to 40 sessions past expiry plus the 24-hour SSV delivery window. Cleanup
retains replay receipts. Account deletion removes the budget with the user tree.

The manifest declares `POST_NOTIFICATIONS`, Internet and network-state
permissions. Retention code uses WorkManager, `ReminderScheduler`,
`ReminderWorker`, notification onboarding and engagement policy classes.
Notification routing enters `MainActivity` through a route extra. Android 13+
permission behavior and OEM background scheduling remain device-validation
items.

## 19. Billing and Fast Pencils

Products in `PencilBilling.kt` are:

| Product | Quantity |
|---|---:|
| `fast_pencil_5` | 5 |
| `fast_pencil_10` | 10 |
| `fast_pencil_20` | 20 |

The client uses Play Billing, a local purchase outbox, reservation/finalization
stages and an authenticated backend ledger. The Play account identity is
hashed; opaque Play tokens are not backed up to gameplay cloud. Server-side
settlement is the authority for paid units, debt, refund and replay handling.

Do not call a successful Play purchase equivalent to delivered inventory until
the verified backend transaction completes. Provider account, Publisher API,
RTDN, price/country configuration, refund replay and a real signed build are
unverified here.

## 20. Challenge Vault

`challenge_vault_unlock` is a paid non-consumable entitlement represented by
`ChallengeVaultAccess` and shop presentation code. Gradle has an explicit
`challengeVaultPurchaseEnabled` gate. Backend verification must validate the
Play product, token state, quantity and obfuscated purchaser identity; local
flags, email, screenshots or Play ownership alone cannot authorize rebinding.

The account-deletion documentation describes recovery through a fresh Google
authentication and current Play token, with a provider-subject HMAC bound to a
released receipt. This is a documented protocol; provider-side and live
end-to-end recovery remain approval/testing work.

## 21. Account deletion and recovery

The Android flow is in `data/auth/AccountDeletion.kt`; the backend counterpart
is `championship-server/.../AccountDeletion.kt`. The protocol requires:

1. A recent, revoked-token-checked Firebase ID token.
2. `auth_time` within five minutes.
3. A matching `expectedUid` assertion.
4. A fresh random 256-bit hexadecimal ticket.

The verified token principal is the only deletion target. A backend transaction
freezes writes, reserves paid value, cleans account-associated trees and
projections, removes Firebase Auth, and releases or retains minimized purchase
recovery records according to the protocol. Android finishes local cleanup only
after remote status is `DONE`; failure to read status is not success.

Purchase/settlement records may remain pseudonymous for refund, fraud,
settlement, recovery or legal handling. Retention periods in
`ACCOUNT_DELETION.md` are explicitly proposals, not legal determinations.
Deletion is irreversible, does not delete a Google account or Play transaction,
and cannot wipe an offline device or old OS backup.

## 22. Saturday Championship

The Championship has a trust boundary: Android is a client, the Ktor service is
the authority, and Firestore is the transactional store. The current release
variant excludes official play. The debug sandbox is an in-memory simulation
and has no authority, Firebase account, Room store, scheduler or payment
interface.

The weekly lifecycle is:

```mermaid
stateDiagram-v2
  [*] --> UPCOMING
  UPCOMING --> REGISTRATION: prepared paper
  REGISTRATION --> PLAYING: opening
  PLAYING --> VALIDATION: worldwide close
  VALIDATION --> PUBLISHED: Monday settlement succeeds
  REGISTRATION --> UNAVAILABLE: no paper at opening
  PLAYING --> VOID: authorized incident decision
  VALIDATION --> VOID: failed fairness/integrity review
  PUBLISHED --> [*]
```

Event IDs are Saturday dates in Asia/Kolkata. Registration freezes the
participant's IANA timezone-derived close, membership binding and paper
version. Four rounds have server-authoritative timers. A started timer does not
pause when the app backgrounds. Submissions are idempotent and incorrect,
correct, expired and locked outcomes are terminal.

The project documents 82 local milestone tests and a two-week rehearsal, but
also says official production deployment is deferred. The 100-registration
limit is an operational pilot bound, not a measured capacity guarantee.

## 23. Championship HTTP service

`championship-server/API.md` defines version 1. Protected routes require a
Firebase ID token, not a raw Google ID token. Global membership is required for
registration, play and full results. The service accepts only listed fields and
does not accept client-supplied UID, score, rank or time.

Key route groups:

| Group | Examples |
|---|---|
| Health | `/health`, `/ready` |
| Calendar | `/v1/weeks/current`, `/v1/weeks/{id}` |
| Registration | `register`, `registration`, `withdraw` |
| Play | `me`, `start`, `draft`, `submit`, `receipt` |
| History/results | `/history`, `/results`, `/results/me` |
| Ledger | `/me/credits`, `/me/medals` |

The Android `SubmissionJournal` stores one encrypted AES-256-GCM record per
origin/UID/event/round under `noBackupFilesDir`. It journals the exact grid and
idempotency key before dispatch, checks `/me` and receipt after ambiguity, and
retries only the identical payload while active. It must never replay into a
different account.

## 24. Backend persistence and reconciliation

The Ktor service uses Firestore transactions through `Database.kt`; reads
precede writes and deterministic transaction bodies may be retried. A complete
HTTP request arrival time is captured once before transaction retries. A lost
response is therefore ambiguous, not evidence of rollback.

Private Championship records include the event root, archived paper, bindings,
attempts, drafts, validation, settlement and create-only audit transitions.
Reconciliation prepares future weeks, validates closed evidence, publishes
atomic results, settles credits/medals and retries pending work. It must not
generate a late paper, selectively extend a participant, or use a client clock.

Operational ceilings in the service README include bounded concurrency and
request rates, but they are not a capacity benchmark. Firestore quotas are
shared with the application. Independent monitoring, backups and restore
rehearsal must be established before official play.

## 25. Deployment and environments

Repository deployment descriptors target a Render Docker service with the
repository root as context, `championship-server/Dockerfile`, a free plan,
health check `/health`, auto-deploy off, development environment, and
`SATURDAY_CHAMPIONSHIP_ENABLED=false`. This is configuration, not proof of
current dashboard state.

Documented endpoint names are:

| Environment | URL | Evidence status |
|---|---|---|
| Production | `https://paper-sudoku-production.onrender.com` | Existing project documentation; live state not checked here |
| Staging | `https://paper-sudoku-staging.onrender.com` | Intended isolated environment; live state not checked here |

The server requires a project ID/audience, independently pinned production
project ID, Admin credential file, membership binding key and purchase identity
key where applicable. Development and production must use separate projects,
identities, keys and data. Never put Admin credentials or signing material in
Android or the image.

Render Free is documented as unsuitable for timed competition because sleep
can occur during active rounds. Do not enable official Championship merely
because the container starts or `/health` responds.

## 26. Testing and validation

Test inventory includes Android engine, hints, gameplay, persistence,
partitioning, cloud merge, billing, shop, profile, retention, global,
Championship client and presentation tests; server API, auth, persistence,
settings, pencils, Vault, staging and deletion tests; shared Championship
domain tests; and Firestore emulator rules tests.

Commands documented by the project include:

```sh
./gradlew --offline :championship-server:test :championship:test --console=plain
./gradlew --offline :app:testDebugUnitTest --console=plain
./gradlew --offline -p championship-server test :championship:test installDist --console=plain
firebase emulators:start --only firestore --project demo-paper-sudoku
node --test tools/firestore/sync.test.cjs
./gradlew --offline --no-daemon -p championship-server rehearseChampionship --console=plain
```

The existing Championship documents report 82 passing local milestone tests
(13 domain, 50 server, 14 Android client and 5 rules emulator). Those are
documented results, not a fresh execution in this handover. Docker validation,
physical Android validation, measured RSS, provider behavior and 100-player
capacity are explicitly pending.

## 27. Security, privacy, and data handling

Security boundaries:

- Treat the Android APK, debug sandbox and client statistics as untrusted.
- Keep Firebase Admin, Play Publisher, signing, membership and purchase keys
  outside source control and outside the APK.
- Do not log bearer tokens, request bodies, grids, solutions, purchase tokens,
  deletion tickets, UIDs or secret material.
- Use account ownership checks at paths, database transactions and backend
  identity verification together; no single client field is authorization.
- Keep account deletion fences active while cleanup jobs or valid old tokens
  remain.
- Review pseudonymous identifiers and provider logs as personal-data handling;
  hashes are not automatically anonymous.

A repository secret scan must distinguish public application identifiers and
test IDs from credentials. `google-services.json`, debug artifacts, logs and
local configuration deserve explicit review. No secret is reproduced in this
document.

## 28. Git history, change control, and release procedure

The history shows incremental delivery from core gameplay through partitioned
storage, advanced hints, Mini/branding, Championship, billing/Vault and
deletion hardening. Before a release:

1. Review `git status`, diff, generated artifacts and untracked files.
2. Run unit, emulator, APK and server checks appropriate to the change.
3. Compare Firebase rules and Render configuration with live provider state.
4. Review package, version, signing, Play products, AdMob units and privacy
   disclosures.
5. Build the signed artifact only after approval; record SHA and provenance.
6. Stage with isolated Firebase, credentials, origin and account identities.
7. Exercise failure recovery, deletion, refunds, restore, migration and
   rollback without real user data.
8. Obtain separate approval for rules, backend deployment, billing,
   Championship activation and publication.

This documentation change does not include a commit, push, deployment, AAB
generation, billing activation or Championship activation.

## 29. Open risks and operational handover

| Priority | Risk / gap | Required owner action |
|---|---|---|
| Blocker | Official Championship is disabled and Render Free may sleep | Choose approved always-on hosting and complete staging/fairness review |
| Blocker | Live Firestore rules/configuration are not proven by source | Read back live rules, compare, test closure fences and document release |
| High | Physical Android, signed release and backup/restore behavior unverified | Test supported API levels, process death, reinstall, account switching and OS backup |
| High | Billing, Publisher, refund and RTDN behavior unverified | Use disposable Play tester identities and reconcile server ledgers |
| High | Account deletion destructive E2E not run | Obtain explicit approval and use a disposable identity only |
| High | Provider IAM, secret files, monitoring and independent backups need confirmation | Verify least privilege, rotation, alerts, restore rehearsal and retention |
| Medium | Client-supplied timezone can produce large deadline differences | Resolve fairness policy before official competition |
| Medium | Measured server capacity/RSS and quota budget absent | Load test the bounded pilot and set operational alerts |
| Medium | Existing working-tree changes are not part of this handover | Review, attribute, test and commit them separately |

### Handover checklist

- [ ] Preserve `SATURDAY_CHAMPIONSHIP_ENABLED=false`.
- [ ] Keep release `CHAMPIONSHIP_ENABLED=false` until the complete gate passes.
- [ ] Verify live Firebase project, rules, indexes, IAM and account-closure fences.
- [ ] Verify Render source SHA, environment, secret-file permissions and health.
- [ ] Run the documented offline suites and rules emulator tests.
- [ ] Complete device, signed-build, billing and deletion tests with disposable data.
- [ ] Establish monitoring, alerting, quota budget, backups and restore rehearsal.
- [ ] Review legal privacy/retention decisions; repository proposals are not legal advice.
- [ ] Record an approved release SHA, artifact hashes, configuration snapshot and rollback plan.

### Primary source references

- `app/build.gradle`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/paper/sudoku/SudokuApplication.kt`
- `app/src/main/java/com/paper/sudoku/data/database/AppDatabase.kt`
- `app/src/main/java/com/paper/sudoku/data/partition/PartitionManager.kt`
- `app/src/main/java/com/paper/sudoku/data/cloud/CloudSyncRepository.kt`
- `app/src/main/java/com/paper/sudoku/data/auth/AccountDeletion.kt`
- `app/src/main/java/com/paper/sudoku/data/repository/PencilBilling.kt`
- `firestore.rules`
- `render.yaml`
- `CHAMPIONSHIP.md`
- `championship-server/API.md`
- `championship-server/README.md`
- `ACCOUNT_DELETION.md`
