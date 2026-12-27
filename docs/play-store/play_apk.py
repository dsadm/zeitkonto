"""Lädt die von Google Play signierte Universal-APK zu einem versionCode herunter.

Play signiert die App mit dem App-Signaturschlüssel von Google (Play App Signing). Nur eine so
signierte APK kann eine Installation aus dem Play Store aktualisieren – deshalb stammt die APK der
GitHub-Releases (Bezug per Obtainium) aus Play und wird nicht selbst gebaut.

Aufruf (das Bundle muss vorher mit play_upload.py hochgeladen sein):

    PLAY_SERVICE_ACCOUNT=/pfad/zum/service-account.json \\
    python -X utf8 docs/play-store/play_apk.py --version-code 10 --ziel Zeitkonto-0.2.7.apk

Statt einer Datei nimmt --key auch den JSON-Inhalt selbst (für GitHub Actions: PLAY_SERVICE_ACCOUNT_JSON).
"""
import argparse
import json
import os
import sys
import tempfile
import time
import urllib.error
import urllib.request

from play_upload import API, zugriffstoken


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--version-code", required=True)
    p.add_argument("--ziel", required=True, help="Pfad der APK-Datei")
    p.add_argument("--key", default=os.environ.get("PLAY_SERVICE_ACCOUNT"),
                   help="Datei des Service-Account-Schlüssels (Standard: $PLAY_SERVICE_ACCOUNT)")
    p.add_argument("--warten", type=int, default=0,
                   help="Sekunden, die auf die Universal-APK gewartet wird (Play erzeugt sie nach dem Upload)")
    a = p.parse_args()

    schluessel = a.key
    inhalt = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON")
    if inhalt and not schluessel:
        # In CI liegt der Schlüssel nur als Secret vor: kurz in eine private Temp-Datei schreiben
        fd, schluessel = tempfile.mkstemp(suffix=".json")
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(inhalt)
    if not schluessel:
        sys.exit("Schlüssel fehlt: --key, PLAY_SERVICE_ACCOUNT oder PLAY_SERVICE_ACCOUNT_JSON setzen")
    try:
        token = zugriffstoken(schluessel)
    finally:
        if inhalt and not a.key:
            os.remove(schluessel)

    def holen(url):
        anfrage = urllib.request.Request(url, headers={"Authorization": f"Bearer {token}"})
        try:
            return urllib.request.urlopen(anfrage, timeout=600).read()
        except urllib.error.HTTPError as e:
            print("HTTP", e.code, e.read().decode()[:2000])
            raise

    ende = time.time() + a.warten
    while True:
        try:
            liste = json.loads(holen(f"{API}/generatedApks/{a.version_code}")).get("generatedApks", [])
        except urllib.error.HTTPError as e:
            # Direkt nach dem Hochladen antwortet Play mitunter mit 503, bis die APKs erzeugt sind.
            if e.code != 503 or time.time() >= ende:
                raise
            print("Play noch nicht bereit (503), warte …")
            time.sleep(30)
            continue
        universal = [g for g in liste if g.get("generatedUniversalApk")]
        if universal or time.time() >= ende:
            break
        print("Universal-APK noch nicht erzeugt, warte …")
        time.sleep(30)
    if not universal:
        sys.exit(f"Keine Universal-APK für versionCode {a.version_code} – Bundle hochgeladen?")
    if len(universal) > 1:
        sys.exit(f"Mehrere Signaturschlüssel für versionCode {a.version_code}: "
                 + ", ".join(g.get("certificateSha256Hash", "?") for g in universal))
    apk = universal[0]
    print("Signaturschlüssel (SHA-256):", apk.get("certificateSha256Hash"))
    daten = holen(f"{API}/generatedApks/{a.version_code}/downloads/"
                  f"{apk['generatedUniversalApk']['downloadId']}:download?alt=media")
    with open(a.ziel, "wb") as f:
        f.write(daten)
    print(f"{a.ziel}: {len(daten)} Bytes")


if __name__ == "__main__":
    main()
