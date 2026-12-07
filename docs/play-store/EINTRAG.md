# Play-Store-Eintrag

Texte und Antworten für die Play Console. Bilder liegen daneben:

| Datei | Verwendung in der Console |
|---|---|
| `icon-512.png` | App-Symbol (512 × 512) |
| `de/feature-1024x500.png`, `en/…` | Feature-Grafik je Sprache |
| `de/*.png`, `en/*.png` (1233 × 2466) | Screenshots Smartphone je Sprache: heute, zeitkonto, kalender, urlaub, heute-dunkel |

Neu erzeugen (absoluter Pfad nötig, Tests laufen in `app/`; `--rerun`, sonst überspringt Gradle):
`ZK_VORSCHAU=$(pwd -W)/docs/play-store/de ./gradlew :app:testDebugUnitTest --tests '*PlayStoreBilderDe*' --rerun`
(analog `PlayStoreBilderEn` → `en`, `PlayStoreGrafik` → `docs/play-store`).

Abgleich mit Play (`play_eintrag.py`, gleicher Schlüssel wie beim Hochladen):

```bash
export PLAY_SERVICE_ACCOUNT=/pfad/zum/service-account.json
python -X utf8 docs/play-store/play_eintrag.py status    # vergleichen, ändert nichts
python -X utf8 docs/play-store/play_eintrag.py abgleich  # Abweichendes in Play ersetzen
```

Verglichen werden je Sprache App-Name, Kurz- und Langbeschreibung (aus den Abschnitten unten),
Icon, Feature-Grafik und Screenshots. `abgleich` ersetzt nur, was abweicht, und veröffentlicht es.
Danach unter „Veröffentlichungsübersicht“ in der Console zur Prüfung senden, falls Play das verlangt.

Standardsprache des Eintrags: **Deutsch (de-DE)**, Übersetzung: **Englisch (en-GB)**.

## Neue Version auf den internen Track

1. `versionCode` und `versionName` in `app/build.gradle.kts` erhöhen. Ein `versionCode` wird nie
   zweimal vergeben.
2. `./gradlew :app:bundleRelease` – braucht den Release-Schlüssel (`ZEITKONTO_*` in
   `~/.gradle/gradle.properties`), sonst bleibt das Bundle unsigniert.
3. Hochladen und auf dem internen Track veröffentlichen (Python mit `cryptography`, Schlüssel
   eines Service-Accounts mit Zugriff auf die App in der Play Console):

   ```bash
   PLAY_SERVICE_ACCOUNT=/pfad/zum/service-account.json \
   python -X utf8 docs/play-store/play_upload.py --version-code 5 --name 0.2.2 \
       --notes-de "Neu: …" --notes-en "New: …"
   ```

   Das Skript ersetzt das bisherige Release auf dem Track und zeigt den Stand vorher und nachher.
   Schlägt etwas fehl, verwirft es die Änderung, und auf dem Track bleibt alles wie vorher.
4. Versionserhöhung committen und pushen, dann den Tag setzen: `git tag v0.2.7 && git push origin v0.2.7`.
   Der Workflow `.github/workflows/release.yml` holt die von Play signierte Universal-APK
   (`play_apk.py`) und veröffentlicht sie als GitHub Release `Zeitkonto-X.Y.Z.apk`. Er prüft, dass
   Tag und `versionName` übereinstimmen und die APK mit dem Play-Schlüssel signiert ist.

   Warum aus Play: Play signiert die App mit Googles App-Signaturschlüssel. Nur eine so signierte
   APK aktualisiert eine Installation aus dem Play Store – so lassen sich Play und Obtainium
   gemischt verwenden. Der Workflow braucht das Repository-Secret `PLAY_SERVICE_ACCOUNT_JSON`
   (Inhalt der Schlüsseldatei des Service-Accounts).

   Der **automatische Schutz** von Play (App-Integrität) muss aus sein. Sonst baut Play eine
   Lizenzprüfung (PairIP) in die APK ein, die jede nicht aus Play installierte App in den Store
   umleitet. Der Workflow bricht in diesem Fall ab.
5. Optional dieselbe Version auf den Alpha-Track setzen (übernimmt Name und Notes vom internen
   Track): `python -X utf8 docs/play-store/play_eintrag.py alpha 12`.

---

## Deutsch (de-DE)

**App-Name** (max. 30): `Zeitkonto: Gleitzeit & Urlaub`

**Kurzbeschreibung** (max. 80):
`Stempeluhr, Gleitzeitkonto und Urlaub – privat auf dem Handy, ohne Cloud.`

**Vollständige Beschreibung** (max. 4000):

```
Zeitkonto ist eine Stempeluhr für die Hosentasche. Du stempelst Kommen, Pause und Gehen – die App rechnet daraus Ist- und Sollzeit, dein Gleitzeitkonto und den Resturlaub. Nach deutschen Regeln, ohne Konto, ohne Cloud, ohne Werbung.

STEMPELN
• Kommen, Pause und Gehen in der App, über das Homescreen-Widget oder die Schnelleinstellungs-Kachel
• Live-Anzeige, wann das Tagessoll erreicht ist
• Jeder Stempel lässt sich sofort rückgängig machen oder später korrigieren, auch über Mitternacht
• Erinnerung „Ausstempeln vergessen?“ mit Korrekturvorschlag

ZEITKONTO
• Saldo inklusive heute, umgerechnet in Gleittage
• Wochenübersicht bis auf Tagesebene
• Gleittage planen und den Saldo danach sehen
• Optionale Obergrenze mit Warnung

PAUSEN UND ARBEITSZEIT
• Fehlende Pausen werden nach ArbZG gleitend abgezogen (30 min ab 6 h, 45 min ab 9 h)
• Warnung ab 10 Stunden
• Arbeitszeitmodelle mit Gültigkeitsdatum: Ein Wechsel von 40 auf 30 Stunden verändert die Vergangenheit nicht

URLAUB UND ABWESENHEITEN
• Urlaub (auch halbe Tage), Gleittag, Krank, Kind krank, Sonderurlaub, Dienstreise, Schulung
• Anteiliger Anspruch im Eintrittsjahr, Übertrag mit Verfallsdatum und Hinweis vor dem Verfall
• Feiertage aller 16 Bundesländer mit regionalen Sonderfällen; 24.12. und 31.12. wahlweise als halber Tag

KALENDER, EXPORT UND BERICHTE
• Monatsansicht mit Feiertagen, Abwesenheiten, Homeoffice und Tagessaldo
• Arbeitszeiten als CSV für Excel und LibreOffice
• Homeoffice-Tage und eine Steuerübersicht (Büro-, Homeoffice- und Dienstreisetage)
• Monatsabschluss als PDF

SICHERUNG
• Automatisch in einen Ordner deiner Wahl (lokal, Google Drive, Nextcloud …) oder per WebDAV (nur https)
• Optional mit Passwort verschlüsselt (AES-256)
• Vor jeder Wiederherstellung entsteht eine Sicherheitskopie
• Import aus der App WorkingHours

DATENSCHUTZ
• Alle Daten bleiben auf deinem Gerät
• Keine Werbung, keine Analyse, kein Konto
• Optionale App-Sperre mit Fingerabdruck, Gesicht oder Geräte-PIN
• Quelloffen (MIT-Lizenz): github.com/dsadm/zeitkonto

Die App ist auf Deutsch und Englisch verfügbar.

Hinweis: Zeitkonto ist eine private Aufzeichnung und ersetzt keine offizielle Zeiterfassung des Arbeitgebers.
```

**Versionshinweise 0.2.0** (max. 500):
`Neu: Englische Sprache. Datum, Zahlen und CSV-Export folgen der App-Sprache, ab Android 13 lässt sich die Sprache in den Einstellungen wählen.`

---

## English (en-GB)

**App name** (max. 30): `Zeitkonto: Flextime & Vacation`

**Short description** (max. 80):
`Time clock, flexitime balance and vacation – private on your phone, no cloud.`

**Full description** (max. 4000):

```
Zeitkonto is a time clock for your pocket. Clock in, take a break, clock out – the app calculates actual and target hours, your flexitime balance and your remaining vacation. Based on German rules, with no account, no cloud and no ads.

CLOCKING
• Clock in, break and clock out in the app, from the home screen widget or the Quick Settings tile
• See live when you will reach today's target
• Undo any entry right away or correct it later, even past midnight
• "Forgot to clock out?" reminder with a suggested correction

TIME ACCOUNT
• Balance including today, converted into flex days
• Weekly overview down to single days
• Plan flex days and see your balance afterwards
• Optional limit with a warning

BREAKS AND WORKING TIME
• Missing breaks are deducted according to the German Working Hours Act (30 min after 6 h, 45 min after 9 h)
• Warning after 10 hours
• Work schedules with a start date: switching from 40 to 30 hours does not change the past

VACATION AND ABSENCES
• Vacation (including half days), flex day, sick, child sick, special leave, business trip, training
• Pro-rata entitlement in the year you join, carry-over with expiry date and a reminder before it expires
• Public holidays for all 16 German federal states including regional ones; Dec 24 and Dec 31 optionally as half days

CALENDAR, EXPORT AND REPORTS
• Monthly view with public holidays, absences, home office and daily balance
• Working times as CSV for Excel and LibreOffice
• Home office days and a tax overview (office, home office and business trip days)
• Monthly statement as PDF

BACKUP
• Automatically to a folder of your choice (local, Google Drive, Nextcloud …) or via WebDAV (https only)
• Optionally encrypted with a password (AES-256)
• A safety copy is created before every restore
• Import from the WorkingHours app

PRIVACY
• All data stays on your device
• No ads, no analytics, no account
• Optional app lock with fingerprint, face or device PIN
• Open source (MIT license): github.com/dsadm/zeitkonto

Available in English and German.

Note: Zeitkonto is a private record and does not replace your employer's official time recording.
```

**Release notes 0.2.0** (max. 500):
`New: English language. Dates, numbers and CSV export follow the app language; from Android 13 you can choose the language in the settings.`

---

## Antworten für „App-Inhalte“

- **Datenschutzerklärung:** `https://github.com/dsadm/zeitkonto/blob/main/docs/DATENSCHUTZ.md`
- **App-Zugriff:** Alle Funktionen ohne Anmeldung nutzbar.
- **Werbung:** Enthält keine Werbung.
- **Einstufung (IARC-Fragebogen):** Kategorie „Dienstprogramm, Produktivität, Kommunikation oder
  Sonstiges“; alle Fragen mit Nein → voraussichtlich USK 0 / PEGI 3 / Everyone.
- **Zielgruppe:** 18 und älter. Keine Ausrichtung auf Kinder.
- **Datensicherheit:**
  - Erhebt oder teilt die App Nutzerdaten? → **Nein** (alles bleibt auf dem Gerät; Sicherungen
    gehen nur an Ziele, die der Nutzer selbst wählt – das gilt laut Google nicht als Erhebung).
  - Verschlüsselung bei der Übertragung: ja (WebDAV nur https).
  - Löschung: Nutzer kann alle Daten löschen (App-Daten löschen / deinstallieren).
- **Behörden-App / Finanzfunktionen / Gesundheit:** Nein.
- **Kategorie:** Produktivität (Apps). **Tags:** Zeiterfassung, Produktivität.
- **Kontaktdaten:** E-Mail-Adresse für den Store-Eintrag trägst du selbst ein (sie ist öffentlich
  sichtbar); Website optional `https://github.com/dsadm/zeitkonto`.
