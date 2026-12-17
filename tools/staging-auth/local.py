"""Fixed staging policy and local-only fixture I/O. No cloud clients here."""
import json
import logging
import os
from pathlib import Path
import re
import stat
import sys
import time

PROJECT = "paper-sudoku-staging"
DOMAIN = PROJECT + ".firebaseapp.com"
STAGE = Path.home() / ".config/paper-sudoku/staging"
OWNER = STAGE.parent / "staging-owner"
ACCOUNTS = {"expired": "B", "revoked": "A", "a": "A", "b": "B"}


class Failure(Exception):
    """Only constant, non-sensitive diagnostics go here."""


def require(ok, reason):
    if not ok:
        raise Failure(reason)


def isolated(env):
    blocked = {"GOOGLE_APPLICATION_CREDENTIALS", "FIREBASE_CONFIG", "MEMBERSHIP_BINDING_KEY",
               "CHAMPIONSHIP_ENV", "APPROVED_REHEARSAL_PROJECT", "PRODUCTION_PROJECT_ID",
               "FIREBASE_PROJECT_ID", "GOOGLE_CLOUD_PROJECT", "GCLOUD_PROJECT",
               "GOOGLE_CLOUD_QUOTA_PROJECT", "GOOGLE_API_USE_MTLS_ENDPOINT", "SSLKEYLOGFILE"}
    require(not any(k in blocked or k.endswith("_EMULATOR_HOST") for k in env),
            "Use a clean shell without backend, cloud, tracing or emulator overrides.")


def run(action):
    logging.disable(logging.CRITICAL)
    os.umask(0o077)
    try:
        isolated(os.environ)
        action()
    except Failure as error:
        sys.exit(str(error))
    except (Exception, KeyboardInterrupt):
        sys.exit("Stopped. Check private files, dependencies and staging connectivity; do not log provider data.")


def directory(path):
    info = path.lstat()
    require(path.resolve(strict=True) == path and stat.S_ISDIR(info.st_mode)
            and info.st_uid == os.getuid() and stat.S_IMODE(info.st_mode) == 0o700,
            "Expected a private, user-owned directory (700, no links).")


def read(path, limit=16384):
    directory(path.parent)
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as stream:
        info = os.fstat(fd)
        require(stat.S_ISREG(info.st_mode) and info.st_nlink == 1 and info.st_uid == os.getuid()
                and stat.S_IMODE(info.st_mode) == 0o600, "Unsafe file (require 600, single link).")
        data = stream.read(limit + 1)
        require(0 < len(data) <= limit, "Invalid private file size.")
        return data.decode("ascii")


def destination(name):
    require(name in ACCOUNTS, "Unknown fixture.")
    directory(STAGE)
    path = STAGE / (name + ".token")
    require(not os.path.lexists(path), "Fixture exists. Refusing overwrite.")
    return path


def token_format(value):
    require(len(value) <= 8192 and re.fullmatch(r"[\w-]+\.[\w-]+\.[\w-]+", value, re.ASCII),
            "Malformed fixture.")


def save(name, value):
    token_format(value)
    path = destination(name)
    # Linux: an unnamed inode cannot leak a partial fixture on interruption.
    # Link the completed file without replacing any concurrent destination.
    parent = os.open(STAGE, os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        fd = os.open(".", os.O_TMPFILE | os.O_WRONLY, 0o600, dir_fd=parent)
        with os.fdopen(fd, "wb") as stream:
            os.fchmod(fd, 0o600)
            stream.write(value.encode("ascii"))
            stream.flush()
            os.fsync(fd)
            os.link(f"/proc/self/fd/{fd}", path.name, dst_dir_fd=parent, follow_symlinks=True)
    finally:
        os.close(parent)


def testers():
    def unique(pairs):
        require(len(dict(pairs)) == len(pairs), "Ambiguous tester allowlist.")
        return dict(pairs)

    emails = json.loads(read(STAGE / "testers.json"), object_pairs_hook=unique)
    require(set(emails) == {"A", "B", "owner"} and all(
        re.fullmatch(r"[^@\s]+@[^@\s]+", v) for v in emails.values()), "Check tester allowlist.")
    emails = {k: v.lower() for k, v in emails.items()}
    require(len(set(emails.values())) == 3, "Use two distinct testers and a separate owner.")
    return emails


def require_owner(info):
    require(info.get("type") == "authorized_user" and info.get("quota_project_id", PROJECT) == PROJECT
            and info.get("universe_domain", "googleapis.com") == "googleapis.com"
            and all(info.get(field) for field in ("client_id", "client_secret", "refresh_token"))
            and not any(k in info for k in ("private_key", "client_email", "service_account_impersonation_url")),
            "Require isolated owner user credentials, never a service account.")


def confirm(project, email, emails):
    require(project == PROJECT and email.lower() == emails["A"] and email.lower() != emails["owner"],
            "Confirmation mismatch. No revocation submitted.")


def check_claims(claims, expected_email):
    now = time.time()
    require(claims.get("aud") == PROJECT and claims.get("iss") == "https://securetoken.google.com/" + PROJECT
            and claims.get("firebase", {}).get("sign_in_provider") == "google.com"
            and not claims["firebase"].get("tenant") and claims.get("email_verified") is True
            and claims.get("email", "").lower() == expected_email
            and re.fullmatch(r"[A-Za-z0-9_-]{1,128}", claims.get("sub", ""))
            and 0 < claims["auth_time"] <= claims["iat"] <= now < claims["exp"],
            "Expected a current staging Google session for the designated tester.")
    return claims["sub"]
