"""Owner-only, single-target staging revocation. Never load ADC or a service key."""
import getpass
import json
import os
import sys
import time
import warnings

import local
from local import require


def revoke_one(auth, app, raw, emails):
    def target():
        claims = auth.verify_id_token(raw, app=app, check_revoked=True)
        uid = local.check_claims(claims, emails["A"])
        user = auth.get_user(uid, app=app)
        require(user.uid == uid and user.email_verified and not user.disabled
                and (user.email or "").lower() == emails["A"], "Current tester A record mismatch.")
        return uid, claims["iat"], user.tokens_valid_after_timestamp

    uid, issued, before = target()
    # Java Admin 9.12.0 compares iat (seconds), not auth_time, to the cutoff.
    require(time.time() > issued + 2, "Wait until after the token issuance second.")
    print("This revokes ALL refresh sessions for disposable tester A only.")
    project = input("Type the exact staging project ID: ")
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        email = getpass.getpass("Type tester A's exact disposable Google email (hidden): ")
    local.confirm(project, email, emails)
    require(target() == (uid, issued, before), "Tester state changed during confirmation.")
    print("Submitting one revocation. If interrupted, check account state before retrying.")
    auth.revoke_refresh_tokens(uid, app=app)
    after = auth.get_user(uid, app=app).tokens_valid_after_timestamp
    require(after > max(before, issued * 1000), "Revocation cutoff not confirmed. Do not repeat blindly.")
    try:
        auth.verify_id_token(raw, app=app, check_revoked=True)
    except auth.RevokedIdTokenError:
        print("Revocation confirmed for disposable tester A.")
    else:
        raise local.Failure("Revocation submitted but not yet confirmed. Do not repeat blindly.")


def main():
    require(len(sys.argv) == 1 and sys.stdin.isatty() and sys.stderr.isatty(),
            "Use a private interactive terminal with no arguments.")
    require(os.environ.get("CLOUDSDK_CONFIG") == str(local.OWNER), "Expected isolated owner environment.")
    owner_info = json.loads(local.read(local.OWNER / "application_default_credentials.json"))
    local.require_owner(owner_info)
    emails = local.testers()
    raw = local.read(local.STAGE / "revoked.token", 8193).removesuffix("\n")
    local.token_format(raw)

    from firebase_admin import auth, credentials, initialize_app, delete_app
    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2.credentials import Credentials

    # Only use a fresh owner refresh grant. Do not accept injected access
    # tokens or use a separate credential instance for the Admin request.
    grant = Credentials(token=None, refresh_token=owner_info["refresh_token"],
                        token_uri="https://oauth2.googleapis.com/token",
                        client_id=owner_info["client_id"], client_secret=owner_info["client_secret"])

    class Owner(credentials.Base):
        def get_credential(self):
            return grant

    credential = Owner()
    with AuthorizedSession(credential.get_credential()) as session:
        response = session.get("https://www.googleapis.com/oauth2/v2/userinfo",
                               allow_redirects=False, timeout=15)
        require(response.status_code == 200, "Cannot establish owner identity.")
        profile = response.json()
        require(profile.get("verified_email") is True and profile.get("email", "").lower() == emails["owner"],
                "Owner identity mismatch.")

    app = initialize_app(credential, {"projectId": local.PROJECT, "httpTimeout": 15})
    try:
        revoke_one(auth, app, raw, emails)
    finally:
        delete_app(app)


if __name__ == "__main__":
    local.run(main)
