# Zeitkonto

Android-App zur privaten Aufzeichnung von Arbeitszeit, Überstunden (Zeitkonto mit Abfeiern),
Urlaub und Abwesenheiten.

> **Hinweis:** Zeitkonto ist eine private Aufzeichnung und ersetzt keine offizielle
> Zeiterfassung des Arbeitgebers.

- Alle Daten bleiben lokal auf dem Gerät. Keine Cloud-Dienste, keine Tracker, kein Analytics.
- Sicherung nur an Ziele, die der Nutzer selbst wählt (Ordner über Storage Access Framework, WebDAV).
- Ausgelegt für die Nutzung auf einem Gerät; die Sicherung dient Gerätewechsel und Wiederherstellung.

## Stand

| Phase | Inhalt | Status |
|---|---|---|
| 1 | Projekt-Setup, Datenmodell, Domain-Schicht + Tests, Room, Repositories | ✅ |
| 2 | Screens Heute, Zeitkonto, Urlaub | ✅ |
| 3 | Kalender mit Bearbeitung, Einstellungen, Einrichtungsassistent, Erinnerung „Ausstempeln vergessen?“ | ✅ |
| 4 | Sicherung/Wiederherstellung (SAF, WebDAV, WorkManager, Verschlüsselung), Export | ✅ |
| 5 | Homescreen-Widget (Glance), Quick-Settings-Kachel | ✅ |
| 6 | optional: Geofencing-Hinweis „Kommen stempeln?“ | später |

## Technik

- Kotlin, Jetpack Compose, Material 3 mit fester Palette „Graphit + Orange“ (hell/dunkel), Navigation Compose
- MVVM mit Repository-Pattern, Hilt, Coroutines/Flow
- Room (Buchungen, Abwesenheiten, Konfiguration) mit exportierten Schemas und versionierten
  Migrationen – niemals destruktiver Fallback
- DataStore für einfache technische Einstellungen
- `java.time` für alle Zeitberechnungen
- Gradle Kotlin DSL mit Version Catalog (`gradle/libs.versions.toml`)
- minSdk 26, compileSdk 37.2, targetSdk 37
- Das Domain-Modul wird gegen die JDK-8-API kompiliert (`-Xjdk-release=1.8`). Das entspricht
  `java.time` auf Android 8. Neuere Methoden wie `Duration.toSeconds()` fallen so schon beim
  Kompilieren auf und nicht erst als Absturz auf alten Geräten.

### Module und Pakete

```
domain/   reines Kotlin/JVM-Modul ohne Android-Abhängigkeiten – gesamte Berechnungslogik
  model/       Datenklassen und Enums (Zeitbuchung, Abwesenheit, Arbeitszeitmodell, Einstellungen …)
  feiertage/   Osterformel, Feiertage aller 16 Bundesländer
  rechner/     Soll, Pausen, Tagesbewertung, Saldo, Urlaub, Zeitraumplanung, Stempelstatus
app/      Android-App
  data/db/         Room-Entities, DAOs, Converter, Mapper
  data/repository/ Repository-Interfaces und -Implementierungen
  data/prefs/      DataStore
  di/              Hilt-Module
  ui/              Compose-UI, Theme, ViewModels
    heute/ zeitkonto/ urlaub/   je ViewModel (UiState) + Screen + Route
    kalender/ tag/              Monatsansicht und Tagesbearbeitung
    einrichtung/ einstellungen/ Einrichtungsassistent und Einstellungen
    abwesenheit/               gemeinsamer Dialog „Abwesenheit eintragen“ / „Gleittag planen“
  erinnerung/      WorkManager-Worker, Planer und Benachrichtigung „Ausstempeln vergessen?“
  ui/sperre/       App-Sperre (BiometricPrompt) und Sperrbildschirm
  data/backup/     Backup-Format, Schema-Migration, Verschlüsselung, Ziele (SAF, WebDAV, lokal), Worker
  data/fremdimport/ Import aus WorkingHours (JSON)
  schnellzugriff/  Homescreen-Widget (Glance) und Schnelleinstellungs-Kachel
  export/          CSV- und PDF-Export
    navigation/                Bottom Navigation, Menü, NavHost
    common/                    Formatierung (h:mm, Tage, Datum), Ticker für Live-Anzeigen
```

Die Composables enthalten keine Fachlogik. Sie zeigen den UiState an und melden Aktionen an das
ViewModel. Berechnet wird ausschließlich in der Domain, aufbereitet im ViewModel.

## Screens

- **Heute:**
  - große Ist-Anzeige mit Soll und Fortschrittsbalken, Tagessaldo, voraussichtliche Gehen-Zeit
    (mit noch fälliger Pause)
  - Knöpfe Kommen / Pause / Gehen, Homeoffice-Schalter, Liste der heutigen Buchungen
  - Hinweise bei mehr als 10 h und bei offenen Buchungen vom Vortag
- **Zeitkonto:**
  - Saldo live inklusive heute und Stand Ende gestern, umgerechnet in Gleittage, Obergrenzen-Warnung
  - Wochenübersicht der letzten 12 KW, aufklappbar bis auf Tagesebene
  - „Gleittag planen“
- **Urlaub:**
  - Jahresauswahl; Rest, Anspruch, Übertrag, verfallen, genommen, geplant; Verfallshinweis
  - Liste der Abwesenheitsblöcke mit Löschen
  - Abwesenheit für einen Zeitraum eintragen, mit Vorschau der Arbeitstage und Urlaubstage
- **Kalender:**
  - Monatsansicht Mo–So mit Kennzeichnung von Feiertagen, Abwesenheiten (Kürzel), Homeoffice,
    Tagessaldo und offenen Buchungen; Monatssumme bis heute
  - Tag antippen öffnet die Tagesansicht. Das geht auch aus der Wochenübersicht im Zeitkonto.
- **Tagesansicht:**
  - Buchungen nachträglich anlegen, bearbeiten (auch über Mitternacht) und löschen
  - Abwesenheiten eintragen und löschen, Homeoffice umschalten
- **Einstellungen:**
  - Arbeitszeitmodelle mit „gültig ab“, Pausenautomatik und Pausenregel, Warnschwelle
  - Bundesland und regionale Feiertage, Regel 24./31.12.
  - Stichtag, Startsaldo, Obergrenze
  - Urlaubsanspruch, Eintrittsdatum, Verfallsdatum, Hinweisvorlauf; Jahreswerte (Anspruch und
    Übertrag überschreibbar, bereits genommen)
  - Erinnerung mit Uhrzeit, Abschnitt „Über“
- **Einrichtungsassistent** beim ersten Start:
  - Arbeitstage und Wochenstunden (oder Stunden je Tag), Bundesland, Urlaubsanspruch (anteilig bei
    Eintritt im Jahr), Resturlaub aus dem Vorjahr, bereits genommener Urlaub, Stichtag und Startsaldo
  - Danach jederzeit in den Einstellungen änderbar

## Build

Voraussetzungen: JDK 17 oder neuer (getestet mit JDK 21), Android SDK mit Platform 37.2.
Den SDK-Pfad in `local.properties` eintragen (`sdk.dir=…`) oder `ANDROID_HOME` setzen.

```bash
./gradlew :domain:test            # Domain-Unit-Tests (JUnit 6)
./gradlew :app:testDebugUnitTest  # Room-, Repository-, Migrations-, ViewModel- und Compose-Tests (Robolectric)
./gradlew test                    # alle Unit-Tests
./gradlew assembleDebug           # Debug-APK: app/build/outputs/apk/debug/
```

Gerätetests (PDF-Erzeugung, Android Keystore) laufen auf einem Gerät oder Emulator. Der folgende
Weg lässt die App und ihre Daten unangetastet; `connectedAndroidTest` deinstalliert die App danach:

```bash
./gradlew installDebug assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class de.dsadm.zeitkonto.GeraeteTest \
    de.dsadm.zeitkonto.test/androidx.test.runner.AndroidJUnitRunner
adb uninstall de.dsadm.zeitkonto.test
```

Unter Windows: `gradlew.bat` statt `./gradlew`.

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
- **Tageszuordnung:** Eine Buchung zählt zu dem Tag, an dem sie beginnt. Dauern werden über UTC-Instants
  berechnet, Tage mit Zeitumstellung (23 h / 25 h) sind korrekt.
- **Offene Buchungen** über Mitternacht laufen nicht automatisch weiter und zählen für vergangene
  Tage 0. Sie werden gemeldet:
  - abends zur eingestellten Uhrzeit per Benachrichtigung (Default 20:00, über WorkManager, auch
    nach einem Neustart)
  - beim nächsten App-Start als Dialog „Ausstempeln vergessen?“ mit Korrektur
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
  - Der Übertrag ist manuell überschreibbar.
  - Er wird zuerst verbraucht. Was bis zum Verfallsdatum (Default 31.03.) nicht genommen ist, verfällt.
  - Ab 42 Tagen vor dem Verfall erscheint ein Hinweis.
- **Einstieg:** Bereits genommener Urlaub im laufenden Jahr ist erfassbar. Urlaubstage vor dem
  Stichtag werden nicht zusätzlich gezählt.
- **Rest** = Anspruch + Übertrag − verfallener Übertrag − genommen − geplant.

## Datenmodell

- Alle Entitäten haben eine UUID als Primärschlüssel, dazu `created_at`/`updated_at` als UTC-Instant
  und Soft-Delete über `deleted_at`. Die UI blendet gelöschte Einträge aus.
- **Zeitbuchung:** Beginn und Ende als Instant plus Zeitzone, Typ ARBEIT oder PAUSE, Notiz.
- **Abwesenheit:** Datum, Typ, Umfang (GANZ/HALB), Stunden (nur Dienstreise/Schulung), Notiz, blockId.
- **Tagesinfo:** Datum (eindeutig), Homeoffice.
- **Arbeitszeitmodell:** gültig ab, Minuten je Wochentag. Die Wochenstunden werden daraus abgeleitet.
- **Jahreskonfig:** Jahr (eindeutig), Urlaubsanspruch und Übertrag (je `null` = berechnen),
  bereits genommen.
- **Einstellungen (Room, eine Zeile):** alle fachlichen Werte:
  - Bundesland, regionale Feiertage, Regel 24./31.12.
  - Pausenregel, Höchstarbeitszeit, Obergrenze
  - Startsaldo, Stichtag
  - Urlaubsanspruch, Eintrittsdatum, Verfallsdatum, Hinweisvorlauf
- **DataStore:** Uhrzeit und Schalter der Erinnerung, Android Auto Backup an/aus, Einrichtung abgeschlossen.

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
  - AES-256-GCM, der Schlüssel wird per PBKDF2-HMAC-SHA256 abgeleitet (310.000 Iterationen, eigener Salt).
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

- **Homeoffice-Tage eines Jahres** als CSV oder PDF (A4, mehrseitig), mit Arbeitszeit je Tag und Summe
- **Arbeitszeiten und Abwesenheiten** pro Monat oder Jahr als CSV:
  - je Tag Soll, Ist, Saldo, Beginn, Ende, Pause, Arbeitszeit, Abwesenheit, Umfang, Feiertag,
    Homeoffice und Notiz; dazu eine Summenzeile
  - Zeitraum ab dem Stichtag bis heute
- **CSV-Format:** Semikolon, UTF-8 mit BOM, deutsche Zahlen, also direkt in Excel oder LibreOffice
  zu öffnen
- **Speicherort:** frei wählbar über das System (Storage Access Framework)

## Datenschutz und Sicherheit

- **App-Sperre (optional, Einstellungen → Datenschutz):** Beim Öffnen und nach mehr als 1 Minute im
  Hintergrund wird Fingerabdruck/Gesicht oder die Geräte-PIN verlangt (`BiometricPrompt`). Eingeschaltet
  wird sie erst nach einer erfolgreichen Anmeldung. Solange sie aktiv ist, zeigt die Übersicht der
  letzten Apps keinen Inhalt (Android 13+). Widget und Kachel stempeln weiter; die Kachel verlangt bei
  gesperrtem Gerät ohnehin das Entsperren.
- **Benachrichtigung:** auf dem Sperrbildschirm nur „Zeitkonto – Erinnerung“, ohne Details.
- **Netz:** Klartext-Verkehr ist im Manifest verboten (`usesCleartextTraffic=false`), WebDAV nur über
  https – auch früher gespeicherte http-Adressen werden abgelehnt. Es gibt keine anderen Verbindungen.
- **Dateien:** Import-, Backup-Dateien und WebDAV-Antworten werden höchstens bis 20 MB gelesen.
- **Geheimnisse:** WebDAV-Passwort und Backup-Schlüssel liegen nur Keystore-verschlüsselt auf dem Gerät.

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
  Buchung vom Vortag stempeln Widget und Kachel nicht, sondern öffnen die App.
- **Aktualisierung:** sofort nach jeder Datenänderung (auch in der App, bei Import und
  Wiederherstellung), sonst alle 30 Minuten. Angezeigt werden bevorzugt Werte, die nicht veralten;
  die Arbeitszeit von heute trägt ihren Stand mit.

## Bauen und installieren

- `./gradlew :app:installDebug` – Debug-Version zum Entwickeln (langsamer, debuggable).
- `./gradlew :app:installLokal` – für den Alltag auf dem eigenen Gerät: optimiert wie release (R8,
  nicht debuggable, Baseline Profiles der Bibliotheken über `profileinstaller`), aber mit dem lokalen
  Debug-Schlüssel signiert. Ersetzt die Debug-Installation ohne Datenverlust.

## Datenbank-Migrationen

1. Entität ändern und `ZeitkontoDatabase.VERSION` erhöhen.
2. Eine `Migration(n, n+1)` zu `ZeitkontoDatabase.MIGRATIONS` hinzufügen.
3. Bauen: Das neue Schema landet in `app/schemas/` und wird mit eingecheckt.
4. `MigrationTest` prüft automatisch alle Pfade von jeder alten Version zur aktuellen.
