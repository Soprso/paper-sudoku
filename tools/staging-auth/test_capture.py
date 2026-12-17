"""Offline only: mock process launch, in-memory HTTP handlers and WebCrypto."""
from email.message import Message
import io
import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import time
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

import browser
import capture
import local


class Profiles(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.base = Path(tmp.name).resolve()
        self.start = self.base / "start.html"
        self.identities = {k: k.lower() + "@example.invalid" for k in ("A", "B", "owner")}
        self.enterContext(patch.object(local, "STAGE", self.base / "staging"))
        # Substitute a trusted system binary. Never execute it or launch Chrome.
        self.enterContext(patch.object(browser, "CHROME", Path("/usr/bin/true").resolve()))
        self.spawn = self.enterContext(patch("browser.subprocess.Popen"))
        self.child = Mock(pid=4321)
        self.child.poll.return_value = None
        self.spawn.return_value = self.child

    def test_fresh_explicit_profiles_and_cleanup(self):
        paths = set()
        for fixture, role in (("a", "A"), ("revoked", "A"), ("b", "B"), ("expired", "B")):
            def start(argv, **kwargs):
                data = Path(argv[1].removeprefix("--user-data-dir="))
                self.assertEqual(data.parent, self.base / "staging-browser" / role)
                self.assertNotIn(data, paths)
                paths.add(data)
                self.assertIn("--profile-directory=Tester-" + role, argv)
                self.assertIn("--disable-extensions", argv)
                self.assertIn("--disable-sync", argv)
                self.assertEqual(argv[-1], self.start.as_uri())
                self.assertNotIn("BROWSER", kwargs["env"])
                (data / "SingletonLock").symlink_to(f"{socket.gethostname()}-4321")
                return self.child

            self.spawn.side_effect = start
            with patch.dict(os.environ, BROWSER="personal"), browser.launch(fixture, role, self.start) as check:
                check()
                self.child.poll.return_value = 1
                self.assertRaises(local.Failure, check)
                self.child.poll.return_value = None
            self.assertFalse(any(p.exists() for p in paths))

    def test_wrong_role_unsafe_directory_and_symlink(self):
        for role in ("B", "owner", "Default", "../A"):
            with self.assertRaises(local.Failure), browser.launch("a", role, self.start):
                self.fail()
        root = browser.profile_root("A")
        root.chmod(0o755)
        with self.assertRaises(local.Failure), browser.launch("a", "A", self.start):
            self.fail()
        root.rmdir()
        root.symlink_to(self.base)
        with self.assertRaises(local.Failure), browser.launch("a", "A", self.start):
            self.fail()
        self.spawn.assert_not_called()

    def test_no_fallback_or_reuse_on_launch_failure(self):
        self.child.poll.return_value = 0  # delegated to another process
        with self.assertRaises(local.Failure), browser.launch("a", "A", self.start):
            self.fail()
        self.spawn.side_effect = OSError()
        with self.assertRaises(OSError), browser.launch("a", "A", self.start):
            self.fail()
        self.assertEqual(self.spawn.call_count, 2)
        self.assertFalse(list(browser.profile_root("A").iterdir()))

    def test_unrelated_chrome_process_cannot_satisfy_startup_check(self):
        def wrong_process(argv, **kwargs):
            data = Path(argv[1].removeprefix("--user-data-dir="))
            (data / "SingletonLock").symlink_to(f"{socket.gethostname()}-9999")
            return self.child

        self.spawn.side_effect = wrong_process
        with self.assertRaises(local.Failure), browser.launch("a", "A", self.start):
            self.fail()
        self.child.terminate.assert_called_once()
        self.spawn.assert_called_once()

    def test_missing_wrong_or_ambiguous_confirmation(self):
        for typed in ("", self.identities["owner"], self.identities["B"]):
            with patch("getpass.getpass", return_value=typed):
                self.assertRaises(local.Failure, browser.confirm_tester, "a", "A", self.identities)
        with patch("getpass.getpass", return_value=self.identities["A"]):
            browser.confirm_tester("revoked", "A", self.identities)
            self.assertRaises(local.Failure, browser.confirm_tester, "a", "A",
                              {**self.identities, "B": self.identities["A"]})
        for text in ('{"A":"a@example.invalid"}', '{"A":"other@example.invalid",' + json.dumps(self.identities)[1:]):
            with patch("local.read", return_value=text):
                self.assertRaises(local.Failure, local.testers)
        self.spawn.assert_not_called()


class Handoff(unittest.TestCase):
    def setUp(self):
        self.server = SimpleNamespace(server_port=1234, deadline=time.monotonic() + 300,
                                      fixture="a", email="synthetic", config={}, verify=Mock(), check_browser=Mock())
        capture.handoff(self.server)
        self.save = self.enterContext(patch("local.save"))

    def request(self, path, challenge, body=b"", seal=""):
        handler = object.__new__(capture.Handler)
        handler.server = self.server
        handler.path = path
        handler.headers = Message()
        handler.headers["Host"] = "localhost:1234"
        handler.headers["X-Challenge"] = challenge
        handler.reply = Mock()
        if path == "/save":
            handler.headers["Content-Type"] = "text/plain"
            handler.headers["Origin"] = "http://localhost:1234"
            handler.headers["Content-Length"] = str(len(body))
            handler.headers["X-Seal"] = seal
            handler.rfile = io.BytesIO(body)
            handler.do_POST()
        else:
            handler.do_GET()
        return handler.reply.call_args.args

    def exchange(self):
        s = self.server
        config = self.request("/config", s.challenge)
        self.assertEqual(config[0], 200)
        self.assertEqual(self.request("/config", s.challenge), (403,))
        self.assertEqual(self.request("/ready", s.challenge), (403,))
        self.assertEqual(self.request("/save", s.proof), (403,))
        self.assertEqual(json.loads(self.request("/ready", s.ready)[1]), s.proof)
        self.assertEqual(self.request("/ready", s.ready), (403,))
        # Run the real JS submission with no DOM, SDK imports, network or browser.
        script = """
        const vm = require('node:vm'), fs = require('node:fs'), assert = require('node:assert/strict')
        const [,proof,ready,secret] = JSON.parse(fs.readFileSync(0, 'utf8'))
        const context = {location:{hash:''}, history:{replaceState(){}}, document:{querySelector:()=>({})},
          TextEncoder, crypto:require('node:crypto').webcrypto, performance, btoa}
        vm.runInNewContext(fs.readFileSync(process.argv[1], 'utf8'), context)
        async function run() {
          const key = await context.crypto.subtle.importKey('raw', Buffer.from(secret,'base64'),
            'AES-GCM', false, ['encrypt'])
          const send = session => context.submit('offline probe', key, proof, ready, session)
          let attempts = 0
          context.fetch = async (path, opts) => {
            ++attempts
            assert.equal(path,'/save')
            assert.equal(opts.headers['X-Challenge'], proof)
            assert.equal(opts.headers['Content-Type'],'text/plain')
            assert.notEqual(Buffer.from(opts.body).toString(),'offline probe')
            process.stdout.write(JSON.stringify([Array.from(opts.body), opts.headers['X-Seal']]))
            throw Error('listener gone')
          }
          await assert.rejects(send(async () => 'wrong'))
          assert.equal(attempts,0)
          await assert.rejects(send(async (path,cap) => {
            assert.equal(path,'/ready'); assert.equal(cap,ready); return proof
          }), /listener gone/)
          assert.equal(attempts,1)
        }
        run().catch(()=>process.exit(1))
        """
        result = subprocess.run(["node", "-e", script, str(Path(__file__).with_name("capture.js"))],
                                input=config[1], capture_output=True, check=True, timeout=10)
        body, seal = json.loads(result.stdout)
        return bytes(body), seal

    def test_single_use_and_webcrypto_interoperability(self):
        s = self.server
        body, seal = self.exchange()
        self.assertEqual(self.request("/save", s.challenge, body, seal), (403,))
        self.assertEqual(self.request("/save", s.proof, body, seal)[0], 200)
        self.assertEqual(self.request("/save", s.proof, body, seal), (403,))
        s.verify.assert_called_once_with("offline probe", "synthetic")
        self.save.assert_called_once_with("a", "offline probe")

    def test_replacement_listener_cannot_open_submission_even_with_proof(self):
        body, seal = self.exchange()
        s = self.server
        proof = s.proof
        capture.handoff(s)
        s.phase = "save"
        self.assertEqual(self.request("/save", proof, body, seal), (403,))
        s.proof = proof
        self.assertEqual(self.request("/save", proof, body, seal), (400,))
        self.assertEqual(self.request("/save", proof, body, seal), (403,))
        s.verify.assert_not_called()
        self.save.assert_not_called()

    def test_deadline_and_size_fail_closed(self):
        s = self.server
        s.phase = "save"
        s.deadline = 0
        self.assertEqual(self.request("/save", s.proof), (403,))
        s.deadline = time.monotonic() + 1
        self.assertEqual(self.request("/save", s.proof, b"x"*8193), (400,))
        self.assertEqual(s.phase, "done")
        self.save.assert_not_called()
