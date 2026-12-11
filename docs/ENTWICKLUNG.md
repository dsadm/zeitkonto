# Zeitkonto – Entwicklung

> *Wer hat an der Uhr gedreht? Ist es wirklich schon so spät?*
> — dsadm

Technik, Projektaufbau, Build und Tests. Überblick: [README](../README.md),
Fachliches: [FUNKTIONEN.md](FUNKTIONEN.md).

## Technik

- Kotlin, Jetpack Compose, Material 3 mit fester Palette „Hellblau“ (hell/dunkel), Navigation Compose
- MVVM mit Repository-Pattern, Hilt, Coroutines/Flow
- Room (Buchungen, Abwesenheiten, Konfiguration) mit exportierten Schemas und versionierten
  Migrationen – niemals destruktiver Fallback
- DataStore für einfache technische Einstellungen
- `java.time` für alle Zeitberechnungen
- Gradle Kotlin DSL mit Version Catalog (`gradle/libs.versions.toml`)
- minSdk 26, compileSdk 37.2, targetSdk 37
- Zielgeräte sind Telefone (Entscheidung, Issue #32): kein NavigationRail und keine adaptive
  Breite für Tablets. Die Ausrichtung ist bewusst nicht festgelegt – Android 16 ignoriert das
  auf großen Bildschirmen ohnehin –, Querformat und große Schrift auf Telefonen müssen
  funktionieren.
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

## Build

Voraussetzungen: JDK 17 oder neuer (getestet mit JDK 21), Android SDK mit Platform 37.2.
Den SDK-Pfad in `local.properties` eintragen (`sdk.dir=…`) oder `ANDROID_HOME` setzen.

```bash
./gradlew :domain:test            # Domain-Unit-Tests (JUnit 6)
./gradlew :app:testDebugUnitTest  # Room-, Repository-, Migrations-, ViewModel- und Compose-Tests (Robolectric)
./gradlew test                    # alle Unit-Tests
./gradlew assembleDebug           # Debug-APK: app/build/outputs/apk/debug/
```

Gerätetests (PDF-Erzeugung, Android Keystore) laufen auf einem Gerät oder Emulator gegen die
Debug-App (`de.dsadm.zeitkonto.debug`). Die echte App und ihre Daten bleiben unangetastet.
`connectedAndroidTest` nicht verwenden, es deinstalliert die Debug-App danach:

```bash
./gradlew installDebug assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class de.dsadm.zeitkonto.GeraeteTest \
    de.dsadm.zeitkonto.debug.test/androidx.test.runner.AndroidJUnitRunner
adb uninstall de.dsadm.zeitkonto.debug.test
```

Unter Windows: `gradlew.bat` statt `./gradlew`.

## Bauen und installieren

- `./gradlew :app:installDebug` – Debug-Version zum Entwickeln (langsamer, debuggable). Sie hat die
  App-ID `de.dsadm.zeitkonto.debug` und heißt „Zeitkonto Debug“, läuft also neben der echten App
  mit eigenen Daten.
- `./gradlew :app:installLokal` – für den Alltag auf dem eigenen Gerät: optimiert wie release (R8,
  nicht debuggable, Baseline Profiles der Bibliotheken über `profileinstaller`) und mit dem
  Release-Schlüssel signiert. Danach kompiliert `aotKompilieren` die App vollständig vorab. Eine
  aus Play oder den GitHub-Releases installierte App lässt sich so nicht aktualisieren: Sie trägt
  Googles App-Signaturschlüssel (Play App Signing). Dort nur über Play oder Obtainium aktualisieren,
  zum Ausprobieren `installDebug` nutzen. Ohne
  Release-Schlüssel (`ZEITKONTO_*` in `~/.gradle/gradle.properties`) wird mit dem Debug-Schlüssel
  signiert. Eine so installierte App lässt sich dann nicht mit einem signierten Build aktualisieren.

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
- **DataStore:** Uhrzeit und Schalter der Erinnerungen, Android Auto Backup an/aus, App-Sperre. Ob die App eingerichtet ist, ergibt sich aus der Einstellungen-Zeile in Room.

## Datenbank-Migrationen

1. Entität ändern und `ZeitkontoDatabase.VERSION` erhöhen.
2. Eine `Migration(n, n+1)` zu `ZeitkontoDatabase.MIGRATIONS` hinzufügen.
3. Bauen: Das neue Schema landet in `app/schemas/` und wird mit eingecheckt.
4. `MigrationTest` prüft automatisch alle Pfade von jeder alten Version zur aktuellen.

## Stand

| Phase | Inhalt | Status |
|---|---|---|
| 1 | Projekt-Setup, Datenmodell, Domain-Schicht + Tests, Room, Repositories | ✅ |
| 2 | Screens Heute, Zeitkonto, Urlaub | ✅ |
| 3 | Kalender mit Bearbeitung, Einstellungen, Einrichtungsassistent, Erinnerung „Ausstempeln vergessen?“ | ✅ |
| 4 | Sicherung/Wiederherstellung (SAF, WebDAV, WorkManager, Verschlüsselung), Export | ✅ |
| 5 | Homescreen-Widget (Glance), Quick-Settings-Kachel | ✅ |
| 6 | optional: Geofencing-Hinweis „Kommen stempeln?“ | später |

## Screenshots für die README

Die Bilder in `docs/screenshots/` erzeugt `ReadmeBilder` (Robolectric) aus erfundenen Beispieldaten,
nicht aus echten Daten vom Gerät:

```bash
ZK_VORSCHAU=$(pwd)/docs/screenshots ./gradlew :app:testDebugUnitTest --tests '*ReadmeBilder*'
```

Ohne `ZK_VORSCHAU` werden diese Tests übersprungen.
