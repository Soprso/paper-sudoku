# Phase 3D — staging only

**Development backend pins:** `paper-sudoku-staging` and
`championship-staging@paper-sudoku-staging.iam.gserviceaccount.com`.
The production exclusion pin must be `sudoku-5469d`. The launcher and real
rehearsal check the project and credential metadata before Firebase initialization.
These checks do not verify cloud IAM, deployed rules, region or live indexes. Local
`firebase.json` points at `firestore.rules` and loopback port 18787, not a cloud
project. Never substitute the existing Android JSON, production tokens or live data.

## Owner setup, in order

1. Confirm whether a separate disposable project exists. Otherwise the owner
   must explicitly approve and create one: Firebase Console → Add project →
   choose a unique staging ID, disable Analytics, leave billing unlinked (Spark).
   Record the project ID, project number and region separately. Stop at any
   billing prompt. Verify the project selector before **every** Console action.
2. Firestore Database → Create database → Standard, Native mode, `(default)`,
   choose a nearby permanent region, locked/production rules. Retain automatic
   single-field indexes, including `pending`, `place`, `schema`. No extra
   database, TTL or scheduled services. **No rules deployment in this pass.**
   For later Android testing the owner must separately approve publishing the
   reviewed `firestore.rules` to staging only and compare the deployed text to
   the tested file. Locked rules alone will prevent Global opt-in.
3. Authentication → Get started → Sign-in method → Google → Enable, set support
   email and save. Leave anonymous, password, custom providers and multi-tenancy
   off. Use the staging OAuth consent screen and list only approved disposable
   Google testers if in testing mode. Do not reuse production OAuth clients.
   Android uses Credential Manager → Web OAuth audience → Firebase Auth Google
   credential → Firebase **ID** token. Admin verifies project audience, issuer,
   signature, expiry, revocation and `firebase.sign_in_provider == google.com`.
   UID comes from the verified token. Global membership is separately checked
   by UID and bound to the member ID and Firestore creation generation.
4. Project settings → Add Android app `com.paper.sudoku.staging`. Register
   both fingerprints of this workstation's debug signing key:

   ```
   SHA-1    0E:AE:50:2F:AD:FE:25:51:09:52:36:47:27:CA:68:7D:CD:82:78:3D
   SHA-256  B7:36:8A:57:0F:78:0C:C9:E9:4F:B3:55:02:8D:6E:94:C9:F7:12:B1:B5:97:CE:0D:F3:17:A7:0A:FE:13:30:2D
   ```

   Check `./gradlew :app:signingReport` if the signer changes. Download fresh
   `google-services.json` after Google sign-in is configured. Check the project,
   Android package/SHA-1 and Web OAuth client. Keep it in the private directory
   below, **not** `app/`. The existing app ID is `com.paper.sudoku`; the default
   debug and release builds remain disabled. No release signing key is required.
5. In **staging** Google Cloud Console → IAM & Admin → Roles → Create role.
   Start with `datastore.databases.get` (transactions), `datastore.entities.get`,
   `datastore.entities.list`, `datastore.entities.create`, `datastore.entities.update`
   and `firebaseauth.users.get` (revocation). Service Accounts → Create
   `championship-staging`; bind only that custom role in staging. Check effective
   IAM including inherited grants and absence of production access. No Owner,
   Editor, Auth Admin, user management, delete, export, index or billing rights.
   IAM is database-wide; rules do not constrain Admin. Confirm grants with the
   rehearsal and investigate specific denials before changing any permissions.
6. The executable currently takes a service-account key. If permitted by policy,
   use that dedicated account → Keys → Add key → JSON. Never use a default
   Firebase Admin key. Move directly outside the checkout; restrict files to
   the runtime user. Do not send keys, tokens, screenshots or environment dumps.
   If key creation is prohibited, stop for a separate keyless implementation.

   ```sh
   umask 077
   stage="$HOME/.config/paper-sudoku/staging"
   install -d -m 700 "$stage"
   # Place google-services.json and firebase-admin.json here; chmod 600 both.
   # Once only; never replace the binding secret for existing records:
   (set -C; openssl rand -base64 32 > "$stage/binding.key")
   ```

## Offline checks

Use Java 21. Follow `tools/firestore/README.md` for Node dependencies. Start a
fresh loopback emulator with `firebase emulators:start --only firestore --project demo-paper-sudoku`.
In another shell with the documented NODE_PATH:

```sh
node --test tools/firestore/sync.test.cjs
./gradlew -p championship-server test :championship:test installDist rehearseChampionship
```

The default rehearsal uses Java Firestore with an explicit loopback emulator
host and fake identities, Ktor's in-process test engine and recreated applications.
It does not start the production scheduler or require secrets. The separate rules
suite uses unprivileged client contexts at normal paths; `championshipRehearsals`
is entirely denied by the catch-all. The Admin rehearsal cannot prove client rules.

## Live stages — separate owner approval before each

These commands are prepared, **not evidence of live connectivity**. Use the
repository root, Java 21, a trusted private Bash shell and cached dependencies.
Gradle `--offline` restricts dependency resolution only. Each Java task below
contacts real staging services. Never use `run`, the installed launcher, Gradle
debug logging, build scans, shell tracing or HTTP tracing for these checks.
Leave client rules locked. The checks use the same Admin initializer as Ktor,
not ADC, Android resources, an emulator or a running HTTP listener.

### 1. Owner IAM check and read-only Firestore preflight

In Cloud Console select `paper-sudoku-staging` → IAM & Admin → IAM. Check
the **effective** grants for `championship-staging@paper-sudoku-staging.iam.gserviceaccount.com`,
including inherited grants. Review the six permissions above. In Policy
Troubleshooter check `datastore.entities.delete` for that principal on
`//firestore.googleapis.com/projects/paper-sudoku-staging/databases/(default)`.
Require denial; an inconclusive or conditional result is not proof. Stop on excess
access. Do not try a delete. Confirm locked rules in staging Console → Firestore
Database → Rules. Neither deployed rules nor effective denial can be inferred
from successful Admin reads.

After approval, in a fresh private shell:

```bash
set +x
unset APPROVED_REHEARSAL_PROJECT
stage="$HOME/.config/paper-sudoku/staging"
export CHAMPIONSHIP_ENV=development PRODUCTION_PROJECT_ID=sudoku-5469d
export FIREBASE_PROJECT_ID=paper-sudoku-staging
export GOOGLE_APPLICATION_CREDENTIALS="$stage/firebase-admin.json"
export MEMBERSHIP_BINDING_KEY="$(cat "$stage/binding.key")"
./gradlew --offline --no-daemon -p championship-server :stagingPreflight
```

Use the original key (standard Base64, at least 32 decoded bytes). No `PORT`
is needed. Remove all `*_EMULATOR_HOST` settings before use. The three tasks
check the staging pins, exact local admin path, real paths (no symlinks),
directory mode 700, admin file mode 600, matching ownership, credential project,
email and standard Google OAuth token endpoint. No token fixtures are required
for preflight. No production branch is selectable from these live tasks.

Expected milestones, followed by Gradle success:

```text
Staging configuration accepted: paper-sudoku-staging
Firestore (default) document read passed
Firestore (default) query passed
Read-only staging preflight passed
```

The first line alone does not prove authentication. The server reads a fresh
`championshipRehearsals/preflight-<UUID>` document (expected absent) and
queries its `championships` subcollection with `pending == true`, limit 1
(expected empty). This checks credential use and document/query access without
creating a marker, invoking a transaction, constructing Events or running any
job. Reads can consume quota. No write, Auth user lookup or index coverage
beyond this query is implied. Stop here until separately approved.

### 2. Firebase Authentication only

**Approval boundary:** local tooling is not approval to sign in, create Firebase
Auth users, revoke sessions, or execute Stage 2. Use a private workstation and
fresh shells, not the backend shell. Do not enable tracing, browser network
recording, third-party clipboard tools, shell history of secrets or debug logging.
No helper needs Firestore, the championship binding key or a backend service key.

#### Prerequisites (owner review before live use)

1. Staging Console → Project settings → General → Your apps: confirm an existing
   **Web** app, not just the Android registration or a Web OAuth client. Confirm
   its SDK configuration, allowed API key/referrer restrictions, and that its
   key belongs to staging. Authentication → Settings → Authorized domains must
   already include `localhost` and `paper-sudoku-staging.firebaseapp.com`.
   Google provider and OAuth tester access must already be enabled. If missing,
   stop for separate approval. Do not create any registration or change settings.
2. Use two separate disposable Google accounts, not aliases of one another or
   of the administrator. Neither tester may have administrative privileges.
   Check the runtime account has `firebaseauth.users.get` for revocation checks;
   never grant it `firebaseauth.users.update`. A separate, already-authorized
   human administrator must be able to read and update staging Auth users.
3. Linux desktop with `/proc` and a local filesystem supporting `O_TMPFILE`
   and hard-link publication, synchronized UTC clock, Python 3.11+ with venv,
   current Google Cloud CLI, Linux GUI with popup support and the trusted,
   root-owned Google Chrome binary `/opt/google/chrome/chrome`. No alternative
   browser, personal profile or default launcher is supported for capture. Only after
   approval, from the repository root in a new Bash shell without exported
   backend credentials, project overrides or emulator settings:

```bash
set +x
umask 077
stage="$HOME/.config/paper-sudoku/staging"
venv="$HOME/.local/share/paper-sudoku/stage2-venv"
python3 -m venv "$venv"
py="$venv/bin/python"
"$py" -m pip install -r tools/staging-auth/requirements.txt
```

4. Use a private editor, not command-line arguments, to prepare two **local**
   files under `$stage` (directory 700, files 600, same owner, no links).
   `web.json` is a JSON object copied from the reviewed staging Web config
   with `projectId`, `authDomain`, `apiKey`, `appId` and `messagingSenderId`
   as strings. Never substitute Android JSON. `testers.json` has exactly three
   keys with the actual verified Google email addresses:

```json
{"A":"disposable-a@example.invalid","B":"disposable-b@example.invalid","owner":"admin@example.invalid"}
```

#### Offline checks (no browser or sign-in)

With the prepared venv and Node 22, from the repository root:

```bash
py="$HOME/.local/share/paper-sudoku/stage2-venv/bin/python"
"$py" -IB -m unittest discover -s tools/staging-auth
node --check tools/staging-auth/capture.js
```

These use synthetic inputs, simulated Chrome processes, temporary filesystem
probes and an in-memory WebCrypto/HTTP exchange. They do not validate a real
desktop, Chrome policy, popup or Google account.

#### Capture and revocation (owner only; separate approvals)

For each approved capture, use the `py` above in a private interactive terminal
with `set +x` and `umask 077`. Do not run the installation steps again.
Use **one command per approval**. There is no account or path argument:

| Capture argument | Tester | New Chrome user-data directory under `~/.config/paper-sudoku/` |
|---|---|---|
| `expired`, `b` | B | `staging-browser/B/run-<random>/` |
| `revoked`, `a` | A | `staging-browser/A/run-<random>/` |

1. Check the requested tester label and type that tester's complete Google
   address privately at the hidden prompt. No paste, screenshots, tracing,
   recordings or sharing. Missing, duplicate or mismatched identities stop
   capture. This checks **operator intent**, not the account Google will select.
2. The launcher creates private, user-owned 0700 directories without symlinks.
   Each attempt starts a fresh Chrome `Tester-A` or `Tester-B` profile with
   explicit `--user-data-dir` and `--profile-directory`, sync and extensions
   disabled. It does not use `BROWSER` or an existing browser session. Only the
   private redirect file path is passed to Chrome for navigation. The Linux
   `SingletonLock` must match the new Chrome PID and hostname within 15 seconds
   before requests are served. A different lock convention, missing binary,
   failed launch or lost profile is a stop, never a reason to use a default browser.
3. Confirm the page says the intended tester label. **Expect no existing Google
   sessions.** Stop if you see a remembered identity, managed profile, unexpected
   browser, installation prompt or request to enable sync. Do not use a password
   manager, save passwords, enable Chrome sign-in or add other identities.
   Enter only the designated disposable account and visually compare the full
   address before continuing. Cancel if uncertain. Never use the administrator.
4. `prompt: select_account` is a chooser, not an allowlist. Firebase's popup
   does not give this page an independently verified Google identity before
   Firebase sign-in. A typo or wrong login **can create a staging Auth user**
   even though signed-token verification will refuse the fixture. Stop and
   notify the owner if that occurs; do not retry or delete accounts. If this
   risk is unacceptable, **do not capture**. A stronger design needs separately
   reviewed Google-only OIDC authentication, verifying the signed Google
   credential (including audience, nonce and verified identity) before passing
   that same credential to Firebase, or a server-side creation restriction.
5. The helper closes its own Chrome process and removes its temporary run
   directory and redirect on normal exit. Use the terminal's private-save
   confirmation as authoritative. On cancellation use Ctrl-C in that terminal.
   After an interruption, confirm Chrome has exited before retiring only that
   run's leftover private state. Never reuse a run directory. If the result is
   uncertain, check destination metadata only before requesting a new attempt.

**Handoff.** The redirect targets IPv4 loopback on a random port for five
minutes. The page clears the fragment. `/config` consumes the initial challenge
once and supplies an ephemeral AES-256-GCM key, independent proof and separate
one-use readiness challenge. Before sign-in the page checks the Web key's project
and authorized domains and loads Firebase App/Auth 10.14.1 from gstatic.
These requests, Google login and certificate retrieval need external connectivity.
The SDK uses in-memory persistence; the page signs out of Firebase before sending.

`/ready` consumes its challenge once and must return the original proof.
`/save` requires that proof, exact Host and Origin and a single `text/plain`
body of at most 8192 bytes. The body is ciphertext; `X-Seal` carries the random
96-bit IV and authentication tag. The proof is authenticated as additional
data. A replacement listener after readiness can receive the ciphertext and
proof but lacks the original key. The first authorized submission consumes the
session even if decryption, signed identity checks or publication fail. No
plaintext retry. This does **not** protect against compromised initial page
delivery, local traffic inspection of the key exchange, malicious same-user
processes, browser instrumentation or compromised remote SDK code. Use a
trusted desktop. Never share the URL or record traffic. The Web key is visible
to the browser.

```bash
# B: save a signed, valid token, then let the file expire naturally.
"$py" -B tools/staging-auth/capture.py expired
# Wait at least 70 minutes. Then A: capture a fresh pre-revocation token.
"$py" -B tools/staging-auth/capture.py revoked
```

Do not edit JWTs or change the clock. Each accepted fixture is a single raw
Firebase ID token, never a refresh token, written once to `$stage/<name>.token`
with mode 600. The writer verifies the signature, staging issuer/audience,
freshness, verified email and Google provider. It flushes an unnamed inode
before atomically publishing without replacement. Unsupported filesystems
fail closed. If the browser loses the response, check the file's metadata
before repeating; the save may have finished.

**Owner action, separately approved:** the tester launcher rejects `owner`.
Reserve a separate, administrator-only browser environment outside the tester
roots. `CLOUDSDK_CONFIG` isolates CLI state, **not** browser selection. The
following gcloud login uses its own browser launcher; do not proceed unless
its routing to a dedicated, sync-disabled administrator-only profile has been
independently established. Never let it open a personal or tester profile.
Use a *new* private Cloud CLI directory,
not a pre-existing session. `mkdir` must succeed. Use only the staging
administrator, never tester A/B. The following login creates temporary user
credentials. No new grants or service account impersonation:

```bash
export CLOUDSDK_CONFIG="$HOME/.config/paper-sudoku/staging-owner"
mkdir -m 700 "$CLOUDSDK_CONFIG" || exit 1
gcloud auth application-default login --project=paper-sudoku-staging \
  --disable-quota-project \
  --scopes=openid,https://www.googleapis.com/auth/userinfo.email,https://www.googleapis.com/auth/cloud-platform
chmod 600 "$CLOUDSDK_CONFIG/application_default_credentials.json"
"$py" -B tools/staging-auth/revoke_test_account.py
```

No UID, filename or credentials are accepted as arguments. The helper loads
only that named `authorized_user` file, checks the Google owner identity,
validates `revoked.token` and its A email, prompts for `paper-sudoku-staging`
and the exact disposable A email (hidden), and rechecks the current verified
user record and its previous cutoff before revoking all of A's refresh sessions.
It cannot revoke a single device. Allow several seconds after token issuance.
Admin Java 9.12.0 compares the cutoff to `iat`, which can be later than
`auth_time`. Require a cutoff strictly beyond both its prior value and `iat`
in milliseconds, plus an actual revoked rejection. Expect `Revocation confirmed for disposable
tester A.` If interrupted or unconfirmed after submission, do not retry blindly:
the change may already be effective. A fresh login and Stage 2 can confirm it.
Revoke the isolated CLI session after use (this can invalidate other grants
for that CLI client; use a dedicated administrator session):

```bash
gcloud auth application-default revoke --quiet --project=paper-sudoku-staging
unset CLOUDSDK_CONFIG
# Reauthenticate A from scratch after revocation, then B:
"$py" -B tools/staging-auth/capture.py a
"$py" -B tools/staging-auth/capture.py b
```

Check that the temporary owner credential was removed and retire only the
dedicated owner directory. Keep `revoked.token` unexpired. If it expires,
repeat the approved A sequence with fresh fixtures, not a repeated revocation
against the old token. Do not reuse the administrator browser profile for A.

#### Verify only (separate approval)

In a separate private shell from the repository root, with no emulator variables.
Finish within 30 minutes of the earliest A/B or revoked fixture login. This
freshness limit also applies to any later rehearsal using the same verifier:

```bash
(
  set +x
  unset APPROVED_REHEARSAL_PROJECT
  stage="$HOME/.config/paper-sudoku/staging"
  export CHAMPIONSHIP_ENV=development PRODUCTION_PROJECT_ID=sudoku-5469d
  export FIREBASE_PROJECT_ID=paper-sudoku-staging
  export GOOGLE_APPLICATION_CREDENTIALS="$stage/firebase-admin.json"
  export MEMBERSHIP_BINDING_KEY="$(cat "$stage/binding.key")"
  ./gradlew --offline --no-daemon -p championship-server :stagingAuth
)
```

Expected: `Two distinct staging Google identities verified`,
`Confirmed rejection: EXPIRED_ID_TOKEN`, `Confirmed rejection: REVOKED_ID_TOKEN`,
`Staging authentication checks passed`. The real Admin verifier checks signatures,
issuer `https://securetoken.google.com/paper-sudoku-staging`, audience
`paper-sudoku-staging`, validity and revocation. `FirebaseIdentity` requires
`google.com` and derives UID only from that verified token. The revoked fixture
must first pass signature/time and Google provider validation without revocation
checking and match **A**. Both active subjects must match their assigned verified
emails in `testers.json`. The expired fixture must match **B** by UID and email.
Admin Java checks expiration before signature, so the task separately checks
the expired fixture's original RS256 signature against the public Firebase
signing certificates. If a signing key has rotated out, obtain a new B fixture
and let it expire naturally; never bypass the signature check. Wrong error
categories fail. A fixture-label failure
is a stop: check timing, ownership, formatting, links, permissions, account state
and Auth access. This task neither changes accounts nor opens Firestore.
Remove fixtures after review unless an immediate separately approved rehearsal
needs them. Keep the permanent server keys and Android JSON.

```bash
rm -- "$stage/a.token" "$stage/b.token" "$stage/expired.token" "$stage/revoked.token"
```

Stop here until write approval.

### 3. Isolated live write rehearsal

Only after successful checks above and explicit **write approval**, restore the
Stage 1 backend environment in its own shell (Stage 2 uses a subshell). Independently
read the staging project ID from Console. Type `paper-sudoku-staging` at the
prompt; do not derive the answer from `FIREBASE_PROJECT_ID`. Confirmation is
scoped to this invocation:

```bash
(
  read -r -p 'Confirm staging project for isolated writes: ' APPROVED_REHEARSAL_PROJECT || exit 1
  export APPROVED_REHEARSAL_PROJECT
  ./gradlew --offline --no-daemon -p championship-server :rehearseChampionship -Prehearsal=staging
)
```

Missing or mismatched approval stops before Admin initialization. The task
repeats all Auth checks before any Firestore write. Record `Disposable subtree:
championshipRehearsals/test-<UUID>` **before** the create-only marker request.
`Rehearsal marker confirmed` means the marker was read back. Each attempt uses
a new random ID; callers cannot select or resume a path. `RunDatabase` prefixes
all document, transaction and collection paths, including reconciliation and
synthetic Global membership, gameplay, scores, rewards and medals. No normal
calendar or user tree participates. IAM itself does not enforce this path boundary.

The Ktor in-process test engine checks health/readiness, membership denial,
unique registration, frozen cutoff, ownership, timer/draft restoration and
conflicts, four rounds, discarded response and same-key receipt recovery,
concurrent submissions, incorrect and expired attempts, withdrawal, Sunday
validation, Monday publication, tie order, replayed settlement, cumulative
credits, separate baseline, repeat medals and paginated history. Only its
test clock advances: 2099-01-03 and 2099-01-10 plus 2099-01-17 lookahead.
Require `Two-week isolated rehearsal passed` **and** exit 0. Application
recreation is not a process restart, Android session or TLS test.

### 4. Failure handling, recovery and cleanup

- Any nonzero exit, missing final success line or `job_failed` is a stop.
  Errors use a phase and exception class rather than raw SDK messages. Check
  local pins/permissions first, then clock, connectivity, IAM propagation,
  Auth fixtures and Spark quotas. Check `datastore.databases.get` for transactions,
  get/list for reads and create/update for commits. Retain single-field indexing
  on `pending`, `place`, `schema` and document ID ordering. Confirm any real
  missing-index requirement before separately approving index changes. Do not
  widen roles, unlock rules, enable billing or retry ambiguous writes blindly.
- A failure after printing a path can leave committed data even on timeout.
  Stop the process, retain the path and inspect the marker in staging. Never
  resume partial events, manually pay credits or run normal reconciliation.
  A separately approved retry creates a new UUID.
- No cleanup or delete API exists in this tool. With separate cleanup approval,
  the owner selects `paper-sudoku-staging` → Firestore Database → `(default)`
  → Data → `championshipRehearsals` → the **exact** logged `test-<UUID>`
  document. Require `schema: 1`, `purpose: phase3d`, and matching run evidence.
  If absent or ambiguous, stop and investigate. Use the document's own delete
  action only if the confirmation names that document and its descendants.
  Never select the collection, use wildcards, or delete arbitrary orphan paths.
  Verify that document and its descendants are gone. A plain SDK document delete
  leaves subcollections. Never give the backend delete permission.
- Remove only temporary token fixtures after testing, retain the stable binding
  key and private credential, then close the private shell.

## Independent HTTPS and Android acceptance

The normal launcher **writes calendar records on startup**. Do not start it
against production or use it for accelerated tests. Before an Android session,
approve a separate staging-only HTTPS origin with trusted certificate and a
private reverse proxy to an isolated host running
`championship-server/build/install/championship-server/bin/championship-server`
with the above staging environment. Block direct access to port 8080; no header,
body or query logging. Check `/health` and `/ready`, then restart the process
and verify a committed receipt and historical results. A process restart, TLS,
real UID isolation, staging rules and IAM are separate gates from Ktor app recreation.

In a **different shell without server secrets**, build only:

```sh
./gradlew :app:assembleDebug -PchampionshipDevelopmentEnabled=true \
  -PchampionshipStagingProject='<staging-id>' \
  -PchampionshipDevelopmentOrigin='https://<dedicated-staging-host>'
```

Owner only: use disposable accounts and staging Global opt-in. Verify token
refresh after 401, registration and frozen deadline, draft restore/conflict,
lost response, encrypted pending record across process death, switch A→B→A,
receipt recovery or identical-key retry. Verify non-membership denial, no other
account's records, and withdrawal. At normal publication check gameplay-only
sync before/after reset, owner summary, Profile, Player Grade, milestones,
Global score, private/public medal history, and no duplicate credits after retry.
The accelerated subtree is deliberately invisible to Android; it does not
replace this acceptance test. Do not attach production sessions to staging.

## Phase 3E prerequisites

Record the real rehearsal, rules comparison, IAM review, owner Android acceptance,
quota/index checks and recovery results. Resolve any failures. Verify Docker
build/context exclusions, non-root secret mount, shutdown, cold start and RSS
under 512 MB. Review backup/restore, incident/void policy and monitoring.
Obtain separate approval for commit/push and Render staging deployment. Review
`render.yaml`: Free, auto-deploy off, `/health`, development environment, staging
project, independent production pin, runtime-only HMAC and `/etc/secrets/firebase-admin.json`.
Plan TLS, `/ready`, auth, sleep and restart smoke tests. Production and official
participation require independent future approvals.
