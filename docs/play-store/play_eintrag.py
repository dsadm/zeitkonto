"""Store-Eintrag und Tracks in der Play Console mit dem Repo abgleichen.

Unterbefehle:

    status              Tracks zeigen und je Sprache vergleichen, ob Titel, Kurz- und
                        Langbeschreibung (aus EINTRAG.md), Icon, Feature-Grafik und Screenshots
                        in Play dem Stand im Repo entsprechen. Ändert nichts.
    abgleich            Wie status, ersetzt aber in Play alles, was abweicht, und veröffentlicht
                        die Änderung. Was schon passt, bleibt unberührt.
    alpha VERSIONCODE   Das Release mit diesem versionCode vom internen Track (gleicher Name,
                        gleiche Notes) auf den Alpha-Track setzen.

Aufruf aus dem Repo-Wurzelverzeichnis:

    PLAY_SERVICE_ACCOUNT=/pfad/zum/service-account.json \\
    python -X utf8 docs/play-store/play_eintrag.py status

Bilder vergleicht das Skript über die SHA-256 der Dateien: Play speichert hochgeladene Bilder
unverändert und meldet deren Prüfsumme. Schlägt etwas fehl, wird die Änderung verworfen.
"""
import argparse
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from play_upload import API, UPLOAD_API, zugriffstoken  # noqa: E402

ORDNER = Path(__file__).parent
SPRACHEN = {"de-DE": "de", "en-GB": "en"}
SCREENSHOTS = ["heute", "zeitkonto", "kalender", "urlaub", "heute-dunkel"]


def texte_aus_eintrag() -> dict:
    """Titel, Kurz- und Langbeschreibung je Sprache aus EINTRAG.md."""
    md = (ORDNER / "EINTRAG.md").read_text(encoding="utf-8")
    abschnitte = {"de-DE": "## Deutsch (de-DE)", "en-GB": "## English (en-GB)"}
    texte = {}
    for sprache, kopf in abschnitte.items():
        teil = md.split(kopf, 1)[1].split("\n## ", 1)[0]
        titel = re.search(r"^\*\*App[- ][Nn]ame\*\*[^`]*`([^`]+)`", teil, re.M)
        kurz = re.search(r"^\*\*(?:Kurzbeschreibung|Short description)\*\*.*\n`([^`]+)`", teil, re.M)
        lang = re.search(r"^\*\*(?:Vollständige Beschreibung|Full description)\*\*.*\n+```\n(.*?)\n```", teil, re.M | re.S)
        if not (titel and kurz and lang):
            sys.exit(f"EINTRAG.md: Abschnitt {kopf} nicht vollständig lesbar")
        texte[sprache] = {"title": titel[1], "shortDescription": kurz[1], "fullDescription": lang[1]}
    return texte


def bilder_im_repo(ordner: str) -> dict:
    """Bildtyp der API → Dateien in der Reihenfolge, in der Play sie zeigen soll."""
    return {
        "icon": [ORDNER / "icon-512.png"],
        "featureGraphic": [ORDNER / ordner / "feature-1024x500.png"],
        "phoneScreenshots": [ORDNER / ordner / f"{name}.png" for name in SCREENSHOTS],
    }


def sha256(pfad: Path) -> str:
    return hashlib.sha256(pfad.read_bytes()).hexdigest()


class Play:
    def __init__(self, schluessel: str):
        self.token = zugriffstoken(schluessel)
        self.edit = None

    def aufruf(self, methode, url, body=None, typ="application/json"):
        daten = body if isinstance(body, (bytes, type(None))) else json.dumps(body).encode()
        anfrage = urllib.request.Request(url, data=daten, method=methode,
                                         headers={"Authorization": f"Bearer {self.token}", "Content-Type": typ})
        for versuch in range(4):
            try:
                antwort = urllib.request.urlopen(anfrage, timeout=600).read()
                return json.loads(antwort) if antwort else {}
            except urllib.error.HTTPError as e:
                # Lesende Aufrufe bei vorübergehenden Serverfehlern wiederholen.
                if methode == "GET" and e.code >= 500 and versuch < 3:
                    time.sleep(2 ** versuch)
                    continue
                print("HTTP", e.code, methode, url.split("/applications/")[-1], e.read().decode()[:1000])
                raise

    def e(self, pfad: str) -> str:
        return f"{API}/edits/{self.edit}/{pfad}"

    def oeffnen(self):
        self.edit = self.aufruf("POST", f"{API}/edits", {})["id"]

    def verwerfen(self):
        self.aufruf("DELETE", f"{API}/edits/{self.edit}")

    def veroeffentlichen(self):
        self.aufruf("POST", f"{API}/edits/{self.edit}:commit")


def tracks_zeigen(play: Play):
    for t in play.aufruf("GET", play.e("tracks")).get("tracks", []):
        releases = [f"{r.get('name')} ({', '.join(r.get('versionCodes', []))}, {r.get('status')})"
                    for r in t.get("releases", [])]
        print(f"  {t['track']:<11} {'; '.join(releases) or '–'}")


def abgleichen(play: Play, aendern: bool) -> int:
    """Vergleicht je Sprache; ersetzt bei aendern=True alles Abweichende. Gibt die Zahl der Abweichungen zurück."""
    texte = texte_aus_eintrag()
    abweichungen = 0
    for sprache, ordner in SPRACHEN.items():
        print(sprache)
        listing = play.aufruf("GET", play.e(f"listings/{sprache}"))
        soll = texte[sprache]
        falsch = [k for k, v in soll.items() if listing.get(k) != v]
        for k in soll:
            print(f"  {k:<17} {'weicht ab' if k in falsch else 'ok'}")
        if falsch:
            abweichungen += 1
            if aendern:
                play.aufruf("PATCH", play.e(f"listings/{sprache}"), {k: soll[k] for k in falsch})
                print("    → ersetzt")

        for typ, dateien in bilder_im_repo(ordner).items():
            ist = [b.get("sha256") for b in play.aufruf("GET", play.e(f"listings/{sprache}/{typ}")).get("images", [])]
            passt = ist == [sha256(d) for d in dateien]
            print(f"  {typ:<17} {'ok' if passt else f'weicht ab ({len(ist)} in Play, {len(dateien)} im Repo)'}")
            if passt:
                continue
            abweichungen += 1
            if aendern:
                play.aufruf("DELETE", play.e(f"listings/{sprache}/{typ}"))
                for d in dateien:
                    play.aufruf("POST", f"{UPLOAD_API}/edits/{play.edit}/listings/{sprache}/{typ}?uploadType=media",
                                d.read_bytes(), "image/png")
                print(f"    → {len(dateien)} hochgeladen")
    return abweichungen


def alpha(play: Play, version_code: str):
    intern = [r for r in play.aufruf("GET", play.e("tracks/internal")).get("releases", [])
              if r.get("versionCodes") == [version_code]]
    if not intern:
        raise SystemExit(f"versionCode {version_code} ist nicht auf dem internen Track")
    r = intern[0]
    play.aufruf("PUT", play.e("tracks/alpha"), {"track": "alpha", "releases": [{
        "name": r["name"], "versionCodes": r["versionCodes"], "status": "completed",
        "releaseNotes": r.get("releaseNotes", [])}]})
    print(f"alpha → {r['name']} ({version_code})")


def main():
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("befehl", choices=["status", "abgleich", "alpha"])
    p.add_argument("version_code", nargs="?", help="nur für alpha")
    p.add_argument("--key", default=os.environ.get("PLAY_SERVICE_ACCOUNT"),
                   help="JSON-Schlüssel des Service-Accounts (Standard: $PLAY_SERVICE_ACCOUNT)")
    a = p.parse_args()
    if not a.key:
        sys.exit("Schlüssel fehlt: --key angeben oder PLAY_SERVICE_ACCOUNT setzen")
    if (a.befehl == "alpha") != bool(a.version_code):
        sys.exit("versionCode nur und immer bei alpha angeben")

    play = Play(a.key)
    play.oeffnen()
    try:
        if a.befehl == "alpha":
            alpha(play, a.version_code)
            play.veroeffentlichen()
            print("veröffentlicht")
        elif a.befehl == "abgleich" and abgleichen(play, aendern=True):
            play.veroeffentlichen()
            print("veröffentlicht")
        else:
            if a.befehl == "status":
                abgleichen(play, aendern=False)
            else:
                print("alles aktuell, nichts geändert")
            play.verwerfen()
    except BaseException:
        try:
            play.verwerfen()
            print("Änderung verworfen")
        except Exception:
            pass
        raise

    # Zur Kontrolle frisch nachlesen.
    play.oeffnen()
    print("Tracks:")
    tracks_zeigen(play)
    play.verwerfen()


if __name__ == "__main__":
    main()
