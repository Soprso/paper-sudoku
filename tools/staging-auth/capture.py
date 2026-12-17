"""One-shot loopback capture. No Admin credentials, refresh tokens or Firestore."""
import base64
import hmac
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path
import re
import secrets
import sys
import tempfile
import time
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

import browser
import local
from local import require


def web_config(data):
    require(data.get("projectId") == local.PROJECT and data.get("authDomain") == local.DOMAIN
            and re.fullmatch(r"AIza[\w-]{35}", data.get("apiKey", ""), re.ASCII)
            and re.fullmatch(r"1:\d+:web:[a-f0-9]+", data.get("appId", ""))
            and data["appId"].split(":")[1] == data.get("messagingSenderId"), "Invalid staging Web configuration.")
    return {k: data[k] for k in ("projectId", "authDomain", "apiKey", "appId", "messagingSenderId")}


def verifier():
    # Fail before opening a login window if the local verifier is unavailable.
    from google.auth.transport.requests import Request
    from google.oauth2.id_token import verify_firebase_token

    def verify(value, email):
        local.token_format(value)
        claims = verify_firebase_token(value, Request(), audience=local.PROJECT)
        local.check_claims(claims, email)
        require(time.time() - claims["auth_time"] < 300, "Sign in freshly.")
    return verify


def session(headers, port, challenge, deadline):
    host = f"localhost:{port}"
    return (time.monotonic() < deadline and headers.get_all("Host") == [host]
            and len(headers.get_all("X-Challenge", [])) == 1
            and hmac.compare_digest(headers["X-Challenge"], challenge))


def allowed(headers, port, challenge, deadline):
    return (session(headers, port, challenge, deadline)
            and headers.get_all("Origin") == [f"http://localhost:{port}"]
            and headers.get_all("Content-Type") == ["text/plain"]
            and "Transfer-Encoding" not in headers and len(headers.get_all("Content-Length", [])) == 1)


def handoff(server):
    # Three different single-use capabilities. Only the first response distributes
    # the encryption key; a replacement listener cannot decrypt the final POST.
    server.challenge = secrets.token_urlsafe(32)
    server.ready = secrets.token_urlsafe(32)
    server.proof = secrets.token_urlsafe(32)
    server.key = AESGCM.generate_key(bit_length=256)
    server.phase = "config"
    server.saved = False


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, body=b"", mime="text/plain"):
        self.send_response(status)
        self.send_header("Cache-Control", "no-store")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Security-Policy",
                         "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; "
                         "script-src 'self' https://www.gstatic.com https://apis.google.com; "
                         f"frame-src https://{local.DOMAIN}; connect-src 'self' "
                         "https://identitytoolkit.googleapis.com https://securetoken.googleapis.com")
        self.send_header("Content-Type", mime)
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.headers.get_all("Host") != [f"localhost:{self.server.server_port}"]:
            return self.reply(403)
        if self.path == "/":
            return self.reply(200, b'<!doctype html><title>Paper Sudoku staging</title>'
                              b'<button disabled>Checking staging configuration</button><p></p>'
                              b'<script type="module" src="/capture.js"></script>', "text/html")
        if self.path == "/capture.js":
            return self.reply(200, Path(__file__).with_name("capture.js").read_bytes(), "text/javascript")
        if self.path in ("/config", "/ready"):
            s = self.server
            first = self.path == "/config"
            if self.path != "/" + s.phase or not session(
                    self.headers, s.server_port, s.challenge if first else s.ready, s.deadline):
                return self.reply(403)
            s.phase = "ready" if first else "save"
            result = ([s.config, s.proof, s.ready, base64.b64encode(s.key).decode(), local.ACCOUNTS[s.fixture]]
                      if first else s.proof)
            return self.reply(200, json.dumps(result).encode(), "application/json")
        self.reply(404)

    def do_POST(self):
        s = self.server
        if (self.path != "/save" or s.phase != "save"
                or not allowed(self.headers, s.server_port, s.proof, s.deadline)):
            return self.reply(403)
        s.phase = "done"  # consume even when verification or writing fails
        try:
            require(re.fullmatch("[1-9][0-9]{0,3}", self.headers["Content-Length"]), "Invalid length.")
            size = int(self.headers["Content-Length"])
            require(0 < size <= 8192, "Invalid body.")
            require(len(self.headers.get_all("X-Seal", [])) == 1, "Missing seal.")
            seal = base64.b64decode(self.headers["X-Seal"], validate=True)
            require(len(seal) == 28, "Invalid seal.")
            raw = self.rfile.read(size)
            require(len(raw) == size and time.monotonic() < s.deadline, "Incomplete session.")
            value = AESGCM(s.key).decrypt(seal[:12], raw + seal[12:], s.proof.encode()).decode("ascii")
            s.verify(value, s.email)
            s.check_browser()
            require(time.monotonic() < s.deadline, "Session expired.")
            local.save(s.fixture, value)
            s.saved = True
        except Exception:
            return self.reply(400)
        self.reply(200, b"Saved")


class Loopback(HTTPServer):
    def get_request(self):
        sock, addr = super().get_request()
        sock.settimeout(5)
        return sock, addr

    def handle_error(self, *args):
        pass  # never emit HTTP bodies, headers or provider exceptions


def main():
    require(len(sys.argv) == 2, "Choose expired, revoked, a or b.")
    name = sys.argv[1]
    local.destination(name)
    account = local.ACCOUNTS[name]
    identities = local.testers()
    require(sys.stdin.isatty() and sys.stderr.isatty(), "Use a private interactive terminal.")
    browser.confirm_tester(name, account, identities)
    with Loopback(("127.0.0.1", 0), Handler) as server:
        server.config = web_config(json.loads(local.read(local.STAGE / "web.json")))
        server.email = identities[account]
        server.verify = verifier()
        server.fixture = name
        handoff(server)
        server.deadline = time.monotonic() + 300
        server.timeout = 1
        print(f"Sign in as disposable staging tester {account} within five minutes.")
        # Browser launchers commonly pass URLs in argv. Give them only a path
        # inside a private directory, never the challenge itself.
        with tempfile.TemporaryDirectory() as private:
            start = Path(private) / "start.html"
            start.write_text('<meta name="referrer" content="no-referrer">'
                             '<meta http-equiv="refresh" content="0;url='
                             f'http://localhost:{server.server_port}/#{server.challenge}">')
            with browser.launch(name, account, start) as server.check_browser:
                while server.phase != "done" and time.monotonic() < server.deadline:
                    server.check_browser()
                    server.handle_request()
        require(server.saved, "Capture failed or timed out. Check staging setup, tester and private files.")
        print(f"{name}.token saved privately.")


if __name__ == "__main__":
    local.run(main)
