"""Lädt ein App Bundle auf den internen Play-Track hoch und veröffentlicht es dort.

Nutzt die Android Publisher API v3 direkt über REST. Das Token wird mit dem Schlüssel des
Service-Accounts selbst signiert (JWT, RS256), dafür reicht das Paket `cryptography`.

Aufruf (aus dem Repo-Wurzelverzeichnis, nach `./gradlew :app:bundleRelease`):

    PLAY_SERVICE_ACCOUNT=/pfad/zum/service-account.json \\
    python -X utf8 docs/play-store/play_upload.py \\
        --version-code 4 --name 0.2.1 \\
        --notes-de "Neu: …" --notes-en "New: …"

Der Schlüssel des Service-Accounts gehört nie ins Repo.
"""
import argparse
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding

PAKET = "de.dsadm.zeitkonto"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PAKET}"
UPLOAD_API = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PAKET}"


def b64(daten: bytes) -> bytes:
    return base64.urlsafe_b64encode(daten).rstrip(b"=")


def zugriffstoken(schluesseldatei: str) -> str:
    sa = json.load(open(schluesseldatei, encoding="utf-8"))
    jetzt = int(time.time())
    kopf = b64(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    inhalt = b64(json.dumps({
        "iss": sa["client_email"],
        "scope": "https://www.googleapis.com/auth/androidpublisher",
        "aud": sa["token_uri"],
        "iat": jetzt,
        "exp": jetzt + 3600,
    }).encode())
    privat = serialization.load_pem_private_key(sa["private_key"].encode(), None)
    signatur = b64(privat.sign(kopf + b"." + inhalt, padding.PKCS1v15(), hashes.SHA256()))
    antwort = urllib.request.urlopen(sa["token_uri"], urllib.parse.urlencode({
        "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
        "assertion": (kopf + b"." + inhalt + b"." + signatur).decode(),
    }).encode())
    return json.load(antwort)["access_token"]


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--aab", default="app/build/outputs/bundle/release/app-release.aab")
    p.add_argument("--version-code", required=True, help="erwarteter versionCode des Bundles")
    p.add_argument("--name", required=True, help="Release-Name in der Console, z. B. 0.2.1")
    p.add_argument("--notes-de", required=True, help="Release-Notes Deutsch (de-DE)")
    p.add_argument("--notes-en", required=True, help="Release-Notes Englisch (en-GB)")
    p.add_argument("--key", default=os.environ.get("PLAY_SERVICE_ACCOUNT"),
                   help="JSON-Schlüssel des Service-Accounts (Standard: $PLAY_SERVICE_ACCOUNT)")
    a = p.parse_args()
    if not a.key:
        sys.exit("Schlüssel fehlt: --key angeben oder PLAY_SERVICE_ACCOUNT setzen")

    token = zugriffstoken(a.key)

    def aufruf(methode, url, body=None, typ="application/json"):
        daten = body if isinstance(body, bytes) or body is None else json.dumps(body).encode()
        anfrage = urllib.request.Request(url, data=daten, method=methode,
                                         headers={"Authorization": f"Bearer {token}", "Content-Type": typ})
        try:
            antwort = urllib.request.urlopen(anfrage, timeout=600).read()
            return json.loads(antwort) if antwort else {}
        except urllib.error.HTTPError as e:
            print("HTTP", e.code, e.read().decode()[:2000])
            raise

    edit = aufruf("POST", f"{API}/edits", {})["id"]
    try:
        vorher = aufruf("GET", f"{API}/edits/{edit}/tracks/internal").get("releases", [])
        print("internal vorher:", json.dumps(vorher, ensure_ascii=False))
        with open(a.aab, "rb") as f:
            hoch = aufruf("POST", f"{UPLOAD_API}/edits/{edit}/bundles?uploadType=media",
                          f.read(), "application/octet-stream")
        print("hochgeladen: versionCode", hoch["versionCode"])
        if str(hoch["versionCode"]) != a.version_code:
            raise RuntimeError(f"Bundle hat versionCode {hoch['versionCode']}, erwartet {a.version_code}")
        aufruf("PUT", f"{API}/edits/{edit}/tracks/internal", {"track": "internal", "releases": [{
            "name": a.name,
            "versionCodes": [a.version_code],
            "status": "completed",
            "releaseNotes": [
                {"language": "de-DE", "text": a.notes_de},
                {"language": "en-GB", "text": a.notes_en},
            ],
        }]})
        aufruf("POST", f"{API}/edits/{edit}:commit")
        print("veröffentlicht")
    except Exception:
        aufruf("DELETE", f"{API}/edits/{edit}")
        print("Änderung verworfen")
        raise

    # Zur Kontrolle frisch nachlesen.
    edit = aufruf("POST", f"{API}/edits", {})["id"]
    nachher = aufruf("GET", f"{API}/edits/{edit}/tracks/internal").get("releases", [])
    print("internal nachher:", json.dumps(nachher, ensure_ascii=False))
    aufruf("DELETE", f"{API}/edits/{edit}")


if __name__ == "__main__":
    main()
