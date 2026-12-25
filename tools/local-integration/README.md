# Local authenticated integration transport

This is a local-only transport for the connected staging APK. It is not a
deployment recipe and must never be pointed at `sudoku-5469d`.

## Preconditions

Complete the Firebase Console verification in the Phase 7.4.1 request first.
The operator must explicitly type the staging project name in a fresh shell:

```bash
read -r -p 'Confirm staging project for local integration: ' APPROVED_STAGING_PROJECT
test "$APPROVED_STAGING_PROJECT" = paper-sudoku-staging
```

The private files must already exist under
`$HOME/.config/paper-sudoku/staging/` with mode `600`:

- `firebase-admin.json`
- `google-services.json`
- `binding.key`

## Start the local backend

Use a fresh shell, with no emulator-host variables and no shell tracing:

```bash
set +x
unset FIRESTORE_EMULATOR_HOST FIREBASE_AUTH_EMULATOR_HOST
stage="$HOME/.config/paper-sudoku/staging"
test "$APPROVED_STAGING_PROJECT" = paper-sudoku-staging
export CHAMPIONSHIP_ENV=development
export FIREBASE_PROJECT_ID=paper-sudoku-staging
export PRODUCTION_PROJECT_ID=sudoku-5469d
export GOOGLE_APPLICATION_CREDENTIALS="$stage/firebase-admin.json"
export MEMBERSHIP_BINDING_KEY="$(cat "$stage/binding.key")"
export CHAMPIONSHIP_BIND_HOST=127.0.0.1
export PORT=18080
export CHAMPIONSHIP_LOCAL_LAUNCHER=paper-sudoku-local-integration
export CHAMPIONSHIP_CLOCK_FILE="$HOME/.config/paper-sudoku/staging/local-clock.state"
export SATURDAY_CHAMPIONSHIP_ENABLED=true
export CHAMPIONSHIP_PARTICIPANT_LIMIT=50
export ACCOUNT_DELETION_ENABLED=false
./gradlew --offline --no-daemon -p championship-server run --console=plain
```

The server origin is `http://127.0.0.1:18080`. It binds only to host
loopback. Starting the normal application performs staging preparation and can
write staging calendar records; do not start it until the Firebase verification
checkpoint is approved.

Initialize or advance the clock before startup, using an actual Saturday event
date. The command is local-only and rejects backward movement:

```bash
tools/local-integration/clock.sh \
  "$CHAMPIONSHIP_CLOCK_FILE" 2026-12-19 registration
```

Advance through `registration`, `competition`, `validation`, and `publication`
as needed. Each phase maps to the canonical event schedule; it does not bypass
authentication, submission validation, scoring, settlement, or rewards.

Check from the host in a separate shell:

```bash
curl --fail http://127.0.0.1:18080/health
curl --fail http://127.0.0.1:18080/ready
```

## Connect the A015

```bash
adb reverse tcp:18080 tcp:18080
adb reverse --list
```

The staging debug build must use:

```text
http://127.0.0.1:18080
```

The Android cleartext exception is debug-only and limited to `127.0.0.1`.
Production builds reject this origin and have no matching network-security
configuration.

## Stop

Stop the backend with `Ctrl-C`, then remove the reverse mapping:

```bash
adb reverse --remove tcp:18080
adb reverse --list
```

## Clock policy

The local launcher uses the canonical server clock abstraction backed by the
operator-owned state file. State is atomically replaced, survives restarts,
advances with wall time, and has a persisted monotonic floor. There is no
authenticated Android time-control endpoint or clock override.
