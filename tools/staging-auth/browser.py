"""Linux Chrome only. A new user-data root per attempt, never a profile picker."""
from contextlib import contextmanager
import getpass
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import time
import warnings

import local
from local import require

CHROME = Path("/opt/google/chrome/chrome")


def confirm_tester(fixture, account, identities):
    require(account in ("A", "B") and local.ACCOUNTS.get(fixture) == account,
            "Unexpected tester profile.")
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        typed = getpass.getpass(f"Type disposable tester {account}'s Google email (hidden): ")
    require(typed and typed.lower() == identities[account] and
            list(identities.values()).count(typed.lower()) == 1, "Tester confirmation failed.")


def profile_root(account):
    require(account in ("A", "B"), "Tester profiles only.")
    root = local.STAGE.parent / "staging-browser"
    for path in (root, root / account):
        path.mkdir(mode=0o700, exist_ok=True)
        local.directory(path)
    return root / account


def check_browser(process, data, account):
    require(process.poll() is None, "Isolated Chrome exited.")
    local.directory(data)
    local.directory(data / ("Tester-" + account))
    lock = data / "SingletonLock"
    require(lock.is_symlink() and os.readlink(lock) == f"{socket.gethostname()}-{process.pid}",
            "Cannot confirm isolated Chrome process.")


@contextmanager
def launch(fixture, account, start):
    require(local.ACCOUNTS.get(fixture) == account and account in ("A", "B"),
            "Unexpected tester profile.")
    require(CHROME.is_file() and CHROME.resolve() == CHROME and CHROME.stat().st_uid == 0
            and not CHROME.stat().st_mode & 0o022 and os.access(CHROME, os.X_OK),
            "Expected trusted system Chrome installation.")
    root = profile_root(account)
    data = Path(tempfile.mkdtemp(prefix="run-", dir=root))
    require(data.parent == root and data.name.startswith("run-"), "Unexpected profile location.")
    process = None
    try:
        local.directory(data)
        profile = "Tester-" + account
        (data / profile).mkdir(mode=0o700)
        # Do not inherit browser flags, profile overrides, tracing or cloud settings.
        env = {k: os.environ[k] for k in (
            "HOME", "LANG", "DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY", "XDG_RUNTIME_DIR",
            "DBUS_SESSION_BUS_ADDRESS", "XDG_SESSION_TYPE") if k in os.environ}
        env["PATH"] = "/usr/bin:/bin"
        # Keep even Chrome's implicit configuration/cache paths off the user's
        # regular profile. A different user-data root will also fail the lock check.
        env["XDG_CONFIG_HOME"] = str(data / "config")
        env["XDG_CACHE_HOME"] = str(data / "cache")
        process = subprocess.Popen([
            str(CHROME), f"--user-data-dir={data}", f"--profile-directory={profile}",
            "--disable-sync", "--disable-extensions", "--disable-background-mode",
            "--no-first-run", "--no-default-browser-check", "--new-window", start.as_uri()
        ], env=env, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        until = time.monotonic() + 15
        while not (data / "SingletonLock").is_symlink():
            require(process.poll() is None and time.monotonic() < until, "Chrome startup failed.")
            time.sleep(0.05)
        check_browser(process, data, account)
        yield lambda: check_browser(process, data, account)
    finally:
        if process is not None and process.poll() is None:
            process.terminate()
            # Never remove a profile while the browser might still be using it.
            process.wait(timeout=10)
        shutil.rmtree(data)
