"""Offline only: no CLI entry points, browser, HTTP listener, or SDK initialization."""
from contextlib import redirect_stdout, redirect_stderr
from email.message import Message
import io
import json
from pathlib import Path
import tempfile
import time
import unittest
from types import SimpleNamespace
from unittest.mock import patch, Mock

import capture
import local
import revoke_test_account as owner


class LocalTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.stage = Path(folder.name).resolve()
        swap = patch.object(local, "STAGE", self.stage)
        swap.start()
        self.addCleanup(swap.stop)

    def test_exclusive_private_files(self):
        for name in ("a", "b", "expired", "revoked"):
            local.save(name, "synthetic.only.fixture")
            path = self.stage / (name + ".token")
            self.assertEqual(path.stat().st_mode & 0o777, 0o600)
            self.assertRaises(local.Failure, local.save, name, "a.b.c")
            self.assertEqual(local.read(path), "synthetic.only.fixture")
        for name in ("../outside", "/other", "a.token", "token"):
            self.assertRaises(local.Failure, local.save, name, "a.b.c")

    def test_links_and_permissions(self):
        path = self.stage / "a.token"
        path.symlink_to(self.stage / "missing")
        self.assertRaises(local.Failure, local.save, "a", "a.b.c")
        path.unlink()
        local.save("a", "a.b.c")
        alias = self.stage / "alias"
        alias.hardlink_to(path)
        self.assertRaises(local.Failure, local.read, path)
        alias.unlink()
        path.chmod(0o644)
        self.assertRaises(local.Failure, local.read, path)
        self.stage.chmod(0o755)
        self.assertRaises(local.Failure, local.save, "b", "a.b.c")

    def test_interrupted_write_never_publishes_and_racing_create_wins(self):
        with patch("local.os.fsync", side_effect=OSError()):
            self.assertRaises(OSError, local.save, "a", "a.b.c")
        self.assertEqual(list(self.stage.iterdir()), [])
        path = self.stage / "a.token"
        with patch("local.os.fsync", side_effect=lambda fd: path.write_text("existing")):
            self.assertRaises(FileExistsError, local.save, "a", "a.b.c")
        self.assertEqual(path.read_text(), "existing")

    def test_diagnostics_do_not_echo_provider_or_http_data(self):
        out = io.StringIO()
        with redirect_stdout(out), redirect_stderr(out), patch.dict(local.os.environ, {}, clear=True), \
                patch("local.os.umask"), patch("local.logging.disable"):
            capture.Handler.log_message(None, "synthetic private details")
            with self.assertRaises(SystemExit) as exit_error:
                local.run(Mock(side_effect=ValueError("synthetic private details")))
        self.assertNotIn("synthetic private details", out.getvalue() + str(exit_error.exception))

    def test_origin_challenge_and_deadline(self):
        headers = Message()
        headers["Host"] = "localhost:1234"
        headers["Origin"] = "http://localhost:1234"
        headers["Content-Length"] = "12"
        headers["Content-Type"] = "text/plain"
        headers["X-Challenge"] = "synthetic"
        future = time.monotonic() + 10
        self.assertTrue(capture.allowed(headers, 1234, "synthetic", future))
        self.assertFalse(capture.session(headers, 1234, "wrong", future))
        self.assertFalse(capture.allowed(headers, 1234, "wrong", future))
        self.assertFalse(capture.allowed(headers, 1234, "synthetic", 0))
        for field in ("Host", "Origin"):
            orig = headers[field]
            headers.replace_header(field, "https://example.invalid")
            self.assertFalse(capture.allowed(headers, 1234, "synthetic", future))
            headers.replace_header(field, orig)
        headers["Origin"] = headers["Origin"]
        self.assertFalse(capture.allowed(headers, 1234, "synthetic", future))

    def test_config_and_environment(self):
        cfg = dict(projectId=local.PROJECT, authDomain=local.DOMAIN, apiKey="AIza" + "x"*35,
                   messagingSenderId="123", appId="1:123:web:abcd")
        self.assertEqual(capture.web_config(cfg), cfg)
        for field in cfg:
            self.assertRaises(local.Failure, capture.web_config, {**cfg, field: "incorrect"})
        for key in ("MEMBERSHIP_BINDING_KEY", "GOOGLE_APPLICATION_CREDENTIALS", "FIREBASE_AUTH_EMULATOR_HOST"):
            self.assertRaises(local.Failure, local.isolated, {key: "anything"})

    def test_wrong_tester_project_provider_and_expiry(self):
        now = int(time.time())
        claims = dict(aud=local.PROJECT, iss="https://securetoken.google.com/" + local.PROJECT,
                      sub="alice", firebase={"sign_in_provider": "google.com"}, auth_time=now,
                      iat=now, exp=now + 120, email_verified=True, email="a@example.invalid")
        self.assertEqual(local.check_claims(claims, claims["email"]), "alice")
        for field, bad in (("iss", "wrong"), ("aud", "wrong"), ("firebase", {"sign_in_provider": "password"}),
                           ("exp", now-1), ("email", "b@example.invalid"), ("email_verified", False)):
            self.assertRaises(local.Failure, local.check_claims, {**claims, field: bad}, claims["email"])

    def test_owner_policy(self):
        info = dict(type="authorized_user", client_id="fake", client_secret="fake", refresh_token="fake")
        local.require_owner(info)
        for key, bad in (("type", "service_account"), ("quota_project_id", "other"), ("private_key", "fake")):
            self.assertRaises(local.Failure, local.require_owner, {**info, key: bad})
        emails = {k: k.lower() + "@example.invalid" for k in ("A", "B", "owner")}
        local.confirm(local.PROJECT, emails["A"], emails)
        for project, email in (("wrong", emails["A"]), (local.PROJECT, emails["B"]), (local.PROJECT, emails["owner"])):
            self.assertRaises(local.Failure, local.confirm, project, email, emails)
        path = self.stage / "testers.json"
        path.touch(mode=0o600)
        path.write_text(json.dumps({**emails, "A": emails["owner"]}))
        self.assertRaises(local.Failure, local.testers)


class OwnerTests(unittest.TestCase):
    def setUp(self):
        self.emails = {k: k.lower() + "@example.invalid" for k in ("A", "B", "owner")}
        self.now = int(time.time())
        self.claims = dict(aud=local.PROJECT, iss="https://securetoken.google.com/" + local.PROJECT,
                           sub="synthetic-uid", firebase={"sign_in_provider": "google.com"},
                           auth_time=self.now-60, iat=self.now-30, exp=self.now+60,
                           email_verified=True, email=self.emails["A"])
        self.auth = Mock(RevokedIdTokenError=type("SyntheticRevoked", (Exception,), {}))
        self.auth.verify_id_token.side_effect = [self.claims, self.claims, self.auth.RevokedIdTokenError()]
        self.before = self.record((self.now-120)*1000)
        self.after = self.record(self.now*1000)
        self.auth.get_user.side_effect = [self.before, self.before, self.after]

    def record(self, cutoff):
        return SimpleNamespace(uid=self.claims["sub"], email_verified=True, disabled=False,
                               email=self.emails["A"], tokens_valid_after_timestamp=cutoff)

    def simulate(self):
        out = io.StringIO()
        with patch("builtins.input", return_value=local.PROJECT), \
                patch("getpass.getpass", return_value=self.emails["A"]), redirect_stdout(out):
            owner.revoke_one(self.auth, None, "private-fixture", self.emails)
        for private in [*self.emails.values(), self.claims["sub"], "private-fixture"]:
            self.assertNotIn(private, out.getvalue())

    def test_only_verified_target_and_single_call(self):
        self.simulate()
        self.auth.revoke_refresh_tokens.assert_called_once_with("synthetic-uid", app=None)

    def test_wrong_account_or_current_record_cannot_trigger_revocation(self):
        for role in ("B", "owner"):
            self.auth.verify_id_token.side_effect = [{**self.claims, "email": self.emails[role]}]
            self.assertRaises(local.Failure, self.simulate)
        self.auth.verify_id_token.side_effect = [self.claims]
        self.before.email = self.emails["B"]
        self.assertRaises(local.Failure, self.simulate)
        self.auth.revoke_refresh_tokens.assert_not_called()

    def test_changed_cutoff_during_confirmation_aborts(self):
        self.auth.get_user.side_effect = [self.before, self.after]
        self.assertRaises(local.Failure, self.simulate)
        self.auth.revoke_refresh_tokens.assert_not_called()

    def test_cutoff_must_advance_past_issuance_not_just_login(self):
        self.after.tokens_valid_after_timestamp = self.claims["iat"] * 1000
        self.assertRaises(local.Failure, self.simulate)
        self.assertEqual(self.auth.revoke_refresh_tokens.call_count, 1)

    def test_cutoff_alone_is_not_proof_of_rejection(self):
        self.auth.verify_id_token.side_effect = [self.claims] * 3
        self.assertRaises(local.Failure, self.simulate)
        self.assertEqual(self.auth.revoke_refresh_tokens.call_count, 1)


if __name__ == "__main__":
    unittest.main()
