# Zeitkonto – Funktionen und fachliche Regeln

Ausführliche Beschreibung der Screens und der Rechenregeln. Überblick: [README](../README.md),
Technik und Build: [ENTWICKLUNG.md](ENTWICKLUNG.md).

## Screens

- **Heute:**
  - große Ist-Anzeige mit Soll und Fortschrittsbalken, voraussichtliche Gehen-Zeit (mit noch
    fälliger Pause); solange der Tag läuft „Noch offen“, nach dem Gehen der Tagessaldo
  - Knöpfe Kommen / Pause / Gehen, jeder Stempel lässt sich direkt wieder rückgängig machen (einige
    Sekunden lang, höchstens 10 Minuten nach dem Stempeln und nur, solange sich nichts geändert hat,
    etwa durch Stempeln per Widget oder Kachel)
  - Homeoffice als Schalter-Chip, Liste der heutigen Buchungen (Wischen löscht, mit Rückgängig)
  - Hinweise bei mehr als 10 h und bei vergessenen offenen Buchungen
  - Nachtschicht: Eine Schicht vom Vortag bleibt bis zum Gehen auf der Seite (Anwesend seit, Prognose, Pause)
- **Zeitkonto:**
  - Saldo live inklusive heute und Stand Ende gestern, umgerechnet in Gleittage, Obergrenzen-Warnung
  - Wochenübersicht seit dem Stichtag, aufklappbar bis auf Tagesebene (laufende Woche offen)
  - „Gleittag planen“
- **Urlaub:**
  - Jahresauswahl; Resturlaub als Rechnung aus Anspruch, Übertrag, verfallen, genommen und geplant;
    Verfallshinweis
  - Abwesenheiten getrennt nach geplant und vergangen; Antippen öffnet sie zum Ändern, Löschen mit
    Rückfrage
  - Abwesenheit für einen Zeitraum eintragen, mit Vorschau der Arbeitstage und Urlaubstage
- **Kalender:**
  - Monatsansicht Mo–So mit Kennzeichnung von Feiertagen, Abwesenheiten (Kürzel), Homeoffice,
    Tagessaldo und offenen Buchungen; Monatssumme bis heute
  - Tag antippen öffnet die Tagesansicht. Das geht auch aus der Wochenübersicht im Zeitkonto.
- **Tagesansicht:**
  - Buchungen nachträglich anlegen, bearbeiten (auch über Mitternacht) und im Bearbeiten-Dialog
    löschen
  - Abwesenheiten eintragen und löschen, Homeoffice umschalten
- **Einstellungen:**
  - Arbeitszeitmodelle mit „gültig ab“, Pausenautomatik und Pausenregel, Warnschwelle
  - Bundesland und regionale Feiertage, Regel 24./31.12.
  - Stichtag, Startsaldo, Obergrenze
  - Urlaubsanspruch, Eintrittsdatum, Verfallsdatum, Hinweisvorlauf; Jahreswerte (Anspruch und
    Übertrag überschreibbar, bereits genommen)
  - Erinnerungen an/aus, Abschnitt „Über“
- **Einrichtungsassistent** beim ersten Start:
  - Arbeitstage und Wochenstunden (oder Stunden je Tag), Bundesland, Urlaubsanspruch (anteilig bei
    Eintritt im Jahr), Resturlaub aus dem Vorjahr, bereits genommener Urlaub, Stichtag und Startsaldo
  - Danach jederzeit in den Einstellungen änderbar

## Fachliche Regeln

Alle Werte stammen aus den Einstellungen; die genannten Werte sind Defaults.

### Arbeitszeit und Zeitkonto

- **Soll pro Tag** aus dem Arbeitszeitmodell: Stunden je Wochentag (Default 40 h, Mo–Fr à 8 h).
- **Historisiertes Arbeitszeitmodell:** Jedes Modell gilt ab einem Datum bis zum nächsten. Eine
  Änderung verfälscht den Saldo der Vergangenheit nicht.
- **Saldo** = Startsaldo + Σ(Ist − Soll) ab dem Stichtag (Einstieg in die App). Keine Kappung,
  der Saldo läuft über den Jahreswechsel weiter. Eine optionale Obergrenze erzeugt nur eine Warnung.
- **Umrechnung in Gleittage:** Saldo ÷ durchschnittliches Tagessoll (Wochenstunden ÷ Arbeitstage).
- **Saldo und Resturlaub werden nie gespeichert**, sondern immer aus den Buchungen berechnet.
- **Pausen nach ArbZG (gleitender Abzug, abschaltbar):**
  - Bei mehr als 6 h Arbeitszeit mindestens 30 min Pause, bei mehr als 9 h mindestens 45 min.
  - Fehlende Pause wird automatisch abgezogen. Gestempelte Pausen werden auf diese Mindestwerte aufgefüllt.
  - Der Abzug ist gleitend: Die Pause wird nur so weit aufgefüllt, dass die Nettoarbeitszeit nicht
    unter die Schwelle fällt.
  - Die Schwellen beziehen sich auf die Nettoarbeitszeit.
  - **Unterbrechungen** zwischen zwei Arbeitsblöcken (ausgestempelt, später wieder eingestempelt)
    zählen als Pause. Beispiel: 07:00–11:00 und 11:45–16:00 ergeben 8:15 h ohne weiteren Abzug.
  - Beispiele ohne gestempelte Pause:

    | Anwesenheit | angerechnete Arbeitszeit |
    |---|---|
    | 6:00 | 6:00 |
    | 6:10 | 6:00 |
    | 6:40 | 6:10 |
    | 9:20 | 8:50 |
    | 9:40 | 9:00 |
    | 10:00 | 9:15 |
- **Warnung** bei mehr als 10 h Arbeitszeit am Tag.
- **Tageszuordnung:** Eine Buchung zählt zu dem Tag, an dem sie beginnt. Ausnahme Nachtschicht: Eine
  Pause nach Mitternacht, die in einer Arbeitsbuchung des Vortags liegt, zählt zur Schicht – gestempelt
  während der laufenden Schicht ebenso wie nachgetragen (im Editor: „Beginn am Folgetag“). Dauern
  werden über UTC-Instants berechnet, Tage mit Zeitumstellung (23 h / 25 h) sind korrekt.
- **Stempeln über Mitternacht:** Eine offene Arbeitsbuchung läuft weiter, bis man geht – höchstens
  bis zur **Grenze** (Höchstarbeitszeit plus 2 h, Default 12 h nach dem Kommen). Bis dahin wird ihr Tag
  live gerechnet, der Saldo springt um Mitternacht nicht.
- **Vergessene Buchungen:** Ist die Grenze überschritten, gilt die Buchung als „Ausstempeln
  vergessen?“ und zählt an vergangenen Tagen bis zur Korrektur 0. Sie wird gemeldet:
  - per Benachrichtigung zum Zeitpunkt der Grenze und danach alle 24 h, solange sie offen bleibt
    (über WorkManager, auch nach einem Neustart)
  - beim nächsten App-Start als Dialog „Ausstempeln vergessen?“ mit Korrektur
  - auf der Heute-Seite als Hinweis; Kommen fragt dann zuerst, wann man gegangen ist, und stempelt
    nach dem Bestätigen in einem Schritt. Pause und Gehen betreffen eine vergessene Buchung nie.
- **Vorgeschlagenes Ende** einer vergessenen Buchung: der Zeitpunkt, an dem das Tagessoll inklusive
  Pausenregel erreicht war. Es ist frei änderbar, darf aber nicht in der Zukunft liegen. Eine
  ebenfalls offen gebliebene Pause erhält die Mindestpause der Pausenregel.
- **Homeoffice-Kennzeichen** pro Tag.

### Feiertage und Sondertage

- Die Feiertage werden für das eingestellte Bundesland berechnet und nicht gespeichert. Ein Feiertag
  hat Soll = 0. Default ist Baden-Württemberg.
- Ostersonntag wird mit der Gauß'schen Osterformel berechnet (ergänzte Form nach Lichtenberg).
- Alle 16 Bundesländer sind abgedeckt, auch diese Sonderfälle:
  - Buß- und Bettag (SN)
  - Reformationstag: BB, MV, SN, ST, TH; seit 2018 auch HB, HH, NI, SH; 2017 einmalig bundesweit
  - Frauentag: BE seit 2019, MV seit 2023
  - Weltkindertag (TH seit 2019)
  - Oster- und Pfingstsonntag (BB)
  - Tag der Befreiung (BE, nur 2020 und 2025)
- Regionale Feiertage sind abschaltbar:
  - Mariä Himmelfahrt in Bayern (Default an)
  - Augsburger Friedensfest (Default aus)
  - Fronleichnam in Teilen Sachsens und Thüringens (Default aus)
- **24.12. und 31.12.:** wahlweise halber Tag (Default, Soll = halbes Tagessoll), ganzer Arbeitstag
  oder frei. Fällt der Tag auf ein Wochenende oder einen freien Wochentag, ist das Soll 0.

### Abwesenheiten

| Typ | Wirkung | Urlaubsverbrauch |
|---|---|---|
| URLAUB | Tag gilt als erfüllt (Ist = Soll), ganz oder halb | ja (1 bzw. 0,5) |
| GLEITTAG | Soll bleibt, keine Gutschrift → reduziert den Saldo | nein |
| KRANK | Tag gilt als erfüllt | nein |
| KIND_KRANK, SONDERURLAUB | Tag gilt als erfüllt | nein |
| DIENSTREISE, SCHULUNG | zählt als Arbeitszeit; Stunden erfassbar, sonst Tagessoll | nein |

- **Vorrang**, wenn mehrere Abwesenheiten auf einem Tag liegen:
  KRANK > KIND_KRANK > SONDERURLAUB > URLAUB > GLEITTAG > DIENSTREISE > SCHULUNG.
  Gewertet wird nur die Abwesenheit mit dem höchsten Rang. Krank an einem Urlaubstag verbraucht
  deshalb keinen Urlaub (§ 9 BUrlG).
  Ist die Abwesenheit mit Vorrang nur halb, deckt die nächste die andere Hälfte ab: halb krank und
  halb Urlaub ergibt Saldo 0 und 0,5 Urlaubstage, ebenso halb krank an einem ganzen Urlaubstag.
  Am halben Sondertag (24.12./31.12.) bleibt es bei der einen Abwesenheit mit Vorrang.
  Heute-Ansicht, Kalender (z. B. „K½U½“), Export und Monatsabschluss nennen dann beide Hälften; eine
  halbe Dienstreise oder Schulung in der zweiten Hälfte zählt in Steuerübersicht, Homeoffice-Regel und
  Höchstarbeitszeit-Warnung mit.
- **Gestempelte Arbeit an einem erfüllten Abwesenheitstag** zählt zusätzlich, und die App zeigt
  einen Hinweis.
- **Halber Sondertag (24./31.12.):** Er ist die kleinste Urlaubseinheit. Ganzer wie halber Urlaub
  zählen dort 0,5 Urlaubstage.
- **Zeiträume:** Beim Eintragen werden Wochenenden, freie Wochentage und Feiertage ausgelassen.
  Alle Tage eines Zeitraums teilen eine `blockId`.

### Urlaub

- Der **Anspruch** (Default 30) zählt in Arbeitstagen des Nutzers, nicht in Kalendertagen.
- **Eintritt mitten im Jahr:** 1/12 des Anspruchs je vollem Beschäftigungsmonat. Bruchteile ab
  0,5 werden auf volle Tage aufgerundet (§ 5 Abs. 2 BUrlG). Der Wert ist manuell überschreibbar.
- **Übertrag:**
  - Der Resturlaub geht ins Folgejahr. Ein negativer Rest wird ebenfalls übertragen.
  - Der Übertrag ist manuell überschreibbar, auch mit negativem Wert (z. B. „-2“ für im Vorjahr
    überzogene Tage).
  - Er wird zuerst verbraucht. Was bis zum Verfallsdatum (Default 31.03.) nicht genommen ist, verfällt.
  - Ab 42 Tagen vor dem Verfall erscheint ein Hinweis.
- **Einstieg:** Bereits genommener Urlaub im laufenden Jahr ist erfassbar. Urlaubstage vor dem
  Stichtag werden nicht zusätzlich gezählt.
- **Rest** = Anspruch + Übertrag − verfallener Übertrag − genommen − geplant.

## Sicherung und Wiederherstellung

- **Backup-Datei:** JSON mit `schemaVersion`, `appVersion`, `erstelltAm` (UTC), `geraetId` und
  `geraetName`.
  - Die Geräte-ID ist eine zufällige, app-eigene UUID, keine Hardware-Kennung.
  - Enthalten sind alle Daten einschließlich gelöschter Datensätze, die fachlichen Einstellungen und
    die Erinnerungseinstellungen.
  - Gerätespezifische Werte wie Sicherungsziel und Zugangsdaten sind bewusst nicht enthalten.
  - Dateiname: `zeitkonto-YYYYMMDD-HHMMSS-<Gerät>.json`
- **Ziele:**
  - Ein Ordner über das Storage Access Framework, mit dauerhafter Berechtigung. Er kann lokal liegen
    oder bei einem eingebundenen Speicherdienst wie Google Drive, Synology Drive, Nextcloud oder OneDrive.
  - WebDAV: URL, Benutzer, Passwort. Die Zugangsdaten werden mit dem Android Keystore verschlüsselt.
    Nur `https://`; Weiterleitungen von https auf http werden nicht verfolgt.
- **Verschlüsselung (optional):**
  - AES-256-GCM, der Schlüssel wird per PBKDF2-HMAC-SHA256 abgeleitet (600.000 Iterationen, eigener Salt;
    früher eingerichtete Schlüssel behalten 310.000, bis die Verschlüsselung neu eingerichtet wird).
    Dateien mit mehr als 5 Mio. Iterationen werden als ungültig abgelehnt, damit eine manipulierte Datei
    die App nicht stundenlang rechnen lässt.
  - Zeitpunkt und Gerät stehen lesbar in der Hülle und sind als authentifizierte Daten geschützt.
  - Das Passwort wird nicht gespeichert. Damit automatische Sicherungen verschlüsselt werden können,
    liegt nur der abgeleitete Schlüssel Keystore-geschützt auf dem Gerät.
  - Auf einem anderen Gerät ist für die Wiederherstellung das Passwort nötig.
- **Automatik:**
  - WorkManager sichert täglich und 15 Minuten nach der letzten Änderung, aber nur, wenn sich die
    Daten geändert haben (SHA-256-Prüfsumme).
  - Es werden die neuesten N Versionen dieses Geräts behalten (Default 30). Sicherungen anderer
    Geräte bleiben unberührt.
- **Wiederherstellung:**
  - Liste der Sicherungen vom Ziel und der lokalen Sicherheitskopien, mit Datum und Gerät
  - Vorschau mit Anzahl der Buchungen und Abwesenheiten, Zeitraum und Version
  - Vor dem Überschreiben entsteht immer eine lokale Sicherheitskopie (max. 5) und, falls ein Ziel
    eingerichtet ist, zusätzlich eine Sicherung dort.
- **Ältere Schema-Versionen:** `BackupMigration` hebt Dateien schrittweise auf JSON-Ebene an.
  Dateien einer neueren App-Version werden mit einem Hinweis abgelehnt. Eine eingefrorene Datei im
  Schema 1 liegt als Test-Ressource bei (`app/src/test/resources/backup/`).
  - Neue Schema-Version: `AKTUELL` erhöhen, einen Schritt in `MIGRATIONEN` ergänzen und eine
    Beispieldatei der alten Version als Test-Ressource ablegen.
- **Android Auto Backup:** Datenbank und DataStore sind enthalten. Per Einstellung lässt es sich
  abschalten (eigener `BackupAgent`). Der eigene Sicherungsweg ist der verlässliche.

## Import aus WorkingHours

- Unter *Sicherung → Daten übernehmen* lässt sich der JSON-Export der App WorkingHours einlesen
  (`zeitbuchungen` mit `datum`, `beginn`, `ende`, `typ`, `notiz`).
- Uhrzeiten gelten als Ortszeit der Gerätezeitzone; Ende vor Beginn bedeutet „über Mitternacht“.
- Der Import **ergänzt** nur: Exakt vorhandene Buchungen und Überschneidungen mit vorhandenen
  Buchungen gleichen Typs werden übersprungen. Ein erneuter Import derselben Datei ändert nichts.
- Vorschau mit Anzahl, Zeitraum, übersprungenen und ungültigen Einträgen und einem Hinweis auf
  Buchungen vor dem Stichtag (diese zählen nicht zum Saldo).
- Vorher entsteht wie bei der Wiederherstellung eine Sicherheitskopie.
- Abwesenheiten enthält der WorkingHours-Export nicht; sie werden im Kalender nachgetragen.

## Export

- **Homeoffice-Tage eines Jahres** als CSV oder PDF (A4, mehrseitig), mit Arbeitszeit je Tag, Summe der
  Arbeitszeit und Anzahl der Tage. Homeoffice-Nachweis, Steuerübersicht und Monatsabschluss zählen nach
  derselben Regel: Ein Tag mit Homeoffice-Kennzeichen zählt nur, wenn gearbeitet wurde (oder bei Schulung,
  dann mit der gutgeschriebenen Zeit). Ein Kranktag zählt nicht, ein Dienstreisetag zählt als Dienstreise
- **Arbeitszeiten und Abwesenheiten** pro Monat oder Jahr als CSV:
  - je Tag Soll, Ist, Saldo, Beginn, Ende, Pause, Arbeitszeit, Abwesenheit, Umfang, Feiertag,
    Homeoffice und Notiz; dazu eine Summenzeile
  - Zeitraum ab dem Stichtag bis heute
- **CSV-Format:** UTF-8 mit BOM; Trenn- und Dezimalzeichen folgen der App-Sprache wie bei Excel:
  auf Deutsch Semikolon und „7,50“, auf Englisch Komma und „7.50“. So lässt sich die Datei direkt in
  Excel oder LibreOffice öffnen
- **Speicherort:** frei wählbar über das System (Storage Access Framework)

### Berichte

- **Steuerübersicht** pro Jahr: Jeder Arbeitstag bis heute bekommt genau einen Ort
  (Dienstreise > Homeoffice > Büro; Schulung ohne Ort wird getrennt gezählt). Export als CSV oder
  PDF, mit Liste der Dienstreisen. Hilft bei Entfernungspauschale und Homeoffice-Pauschale.
- **Monatsabschluss:** Saldo-Vortrag, Soll, Ist, Saldo am Monatsende und Abwesenheiten, in der App
  und als einseitiges PDF mit Unterschriftszeilen.

## Widget und Schnelleinstellungs-Kachel

- **Widget (Glance):**
  - Zeigt den Status („Anwesend seit 07:30“, „Pause seit …“, „Nicht anwesend“), die Arbeitszeit
    von heute mit Soll und Stand, die Uhrzeit, zu der das Soll erreicht ist, und den Saldo bis gestern.
  - Knöpfe Kommen/Gehen und Pause; Tippen auf das Widget öffnet die App.
  - Klein (ab 2×1): nur Status und Kommen/Gehen.
- **Kachel „Arbeitszeit“:**
  - Tippen stempelt Kommen bzw. Gehen (eine laufende Pause wird mit beendet); bei gesperrtem
    Gerät wird zuerst entsperrt. Langes Drücken öffnet die App.
  - Aktiv, solange man anwesend ist; der Untertitel zeigt „Seit 07:30“ bzw. „Pause seit …“.
- **Keine Abkürzung an den Regeln vorbei:** Vor der Einrichtung und bei einer vergessenen offenen
  Buchung stempeln Widget und Kachel nicht, sondern öffnen die App (dort fragt Kommen nach dem Ende).
- **Aktualisierung:** sofort nach jeder Datenänderung (auch in der App, bei Import und
  Wiederherstellung), sonst alle 30 Minuten. Angezeigt werden bevorzugt Werte, die nicht veralten;
  die Arbeitszeit von heute trägt ihren Stand mit.

## Datenschutz und Sicherheit

- **App-Sperre (optional, Einstellungen → Datenschutz):** Beim Öffnen und nach mehr als 1 Minute im
  Hintergrund wird Fingerabdruck/Gesicht oder die Geräte-PIN verlangt (`BiometricPrompt`). Eingeschaltet
  wird sie erst nach einer erfolgreichen Anmeldung. Solange sie aktiv ist, zeigt die Übersicht der
  letzten Apps keinen Inhalt (Android 13+). Widget und Kachel stempeln weiter; die Kachel verlangt bei
  gesperrtem Gerät ohnehin das Entsperren. Hat das Gerät keine Displaysperre (mehr), etwa nach einem
  Gerätewechsel, erklärt der Sperrbildschirm das und bietet „Displaysperre einrichten“ oder „App-Sperre
  ausschalten“ an, statt die App dauerhaft zu verschließen.
- **Benachrichtigung:** auf dem Sperrbildschirm nur „Zeitkonto – Erinnerung“, ohne Details.
- **Netz:** Klartext-Verkehr ist im Manifest verboten (`usesCleartextTraffic=false`), WebDAV nur über
  https – auch früher gespeicherte http-Adressen werden abgelehnt. Es gibt keine anderen Verbindungen.
- **Dateien:** Import-, Backup-Dateien und WebDAV-Antworten werden höchstens bis 20 MB gelesen.
- **Geheimnisse:** WebDAV-Passwort und Backup-Schlüssel liegen nur Keystore-verschlüsselt auf dem Gerät.
