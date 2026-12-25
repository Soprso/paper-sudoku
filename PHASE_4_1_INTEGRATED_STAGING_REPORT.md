# Phase 4.1 Integrated Staging Report

**Status:** APK built, installed, and manually audio-approved.

## Integrated source

- Branch: `release/championship-integration`
- Revision: `000a8b750c31c95afb84a0f08cfb2f4798e6effa`
- Working tree was clean before this report.
- Both the local checkpoint and `origin/master` security history are included
  through merge commit `bb965faa9425c03c24bf24ca262e03279e00417b`.
- Production Championship remains disabled by default unless an explicit
  production origin is supplied.

## Staging backend

- Started from the integrated source; no pre-existing backend was running.
- Project: `paper-sudoku-staging`
- Bind/origin: `http://127.0.0.1:18080`
- Health: **PASS** (`{"alive":true,"api":1}`)
- Readiness: **PASS** (`{"ready":true,"api":1}`)
- Backend remains running for manual testing.
- Existing staging credentials were used by path only and were not printed.
- Existing clock file was preserved without reset or modification:
  `$HOME/.config/paper-sudoku/staging/local-clock-2026-12-26.state`
- Clock-file SHA-256 after startup/build:
  `1db1e5d2056286b08178371bee37d7fc02ed334d031e8fb40ce673cb8dbd4094`

No Championship gameplay was started and no historical staging event was
changed.

## APK build/install

Exactly one staging debug APK was built:

```text
./gradlew :app:assembleDebug --offline --no-daemon --console=plain \
  -PchampionshipDevelopmentEnabled=true \
  -PchampionshipDevelopmentOrigin=http://127.0.0.1:18080 \
  -PchampionshipStagingProject=paper-sudoku-staging
```

- Build result: **PASS**
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- SHA-256:
  `01ff78680fd3c8dc608d337661cbae01dc0cbc2cf6a33dfd4f8445d0f9dd8594`
- Size: `38,442,044` bytes
- Intended package: `com.paper.sudoku.staging`
- ADB device: **NOT AVAILABLE** (`adb devices` listed no devices)
- `adb install -r`: **NOT RUN** because Nothing A015 was not connected
- `adb reverse`: **NOT ESTABLISHED** because no device was connected

No production application was uninstalled or modified.

### A015 installation resumed

The previously built artifact was reused without rebuilding:

- ADB device: **PASS**
  (Nothing A015 / `com.paper.sudoku.staging`)
- Recorded APK SHA-256 match: **PASS**
- Installation: **PASS** using `adb install -r`
- Installed package: `com.paper.sudoku.staging`
- Production package `com.paper.sudoku`: not modified
- Existing application data was preserved; no uninstall or data clear was run
- Reverse mapping: **PASS**
  (`tcp:18080` → device `tcp:18080`)
- Staging activity launch: **PASS**
  (`com.paper.sudoku.staging/com.paper.sudoku.MainActivity` resumed)
- Staging process: running
- Backend health after installation: **PASS**
- Backend readiness after installation: **PASS**

The controlled clock was not advanced and no Championship gameplay or account
deletion was started.

## Audio implementation inspection

- `app/src/main/res/raw/correct_number_pop.mp3` remains included.
- Asset SHA-256:
  `bb343a49535045ee3350f30fe01848ce8f933b1394710a71069c96435116af54`
- `FeedbackController` preloads the asset through `SoundPool`, uses up to four
  streams, respects `soundEnabled`, and plays the pop for accepted correct
  entries.
- `GameScreen` invokes the pop at the wave cell scale-up callback.
- The triggering correct-entry cell is excluded from the completion-wave
  callback to avoid an excessive duplicate.
- Remaining row and column wave cells use their exact scale-up callbacks.
- Box completion uses the same completion-wave callback path and therefore
  follows its spiral animation timing.
- Existing incorrect-entry and other gameplay feedback paths were not changed
  by this audio inspection.

Manual device verification completed by the operator: all eight requested audio
checks passed. The audio implementation is **manually approved and frozen for
this release**.

## Manual testing checklist

After connecting Nothing A015:

1. Confirm the device is the intended A015 and preserve existing app data.
2. Run `adb reverse tcp:18080 tcp:18080`.
3. Install exactly the already-built APK with:
   `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
4. Launch `com.paper.sudoku.staging`; do not uninstall or clear data.
5. Open a normal Sudoku game. Do not start Championship gameplay.
6. With sound enabled, enter a correct number and verify one short pop aligned
   with the cell scale-up.
7. Complete a row, column and box separately; verify each pop follows its
   corresponding animation.
8. Trigger simultaneous/completion events and confirm there is no excessive
   duplicate pop.
9. Disable sound, repeat a correct entry, and confirm no pop plays.
10. Enter an incorrect number and confirm existing incorrect feedback remains
    unchanged.
11. Record subjective loudness, timing and any duplicate/late/missing sounds.
12. Leave the app and staging backend ready; do not delete the disposable
    account in this phase.

## Remaining blockers

- Nothing A015 connection, APK installation and ADB reverse mapping.
- Manual audio approval.
- Authenticated disposable account-deletion lifecycle.
- Championship reliability/capacity testing.
- Production Render and Firebase verification.

No production access, cloud mutation, account deletion, Championship gameplay,
release APK/AAB build or remote push was performed.
