<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/wortmarke-dunkel.svg">
    <img src="docs/wortmarke.svg" height="72" alt="Zeitkonto">
  </picture>
</h1>

<p align="center">
  Arbeitszeit, Überstunden und Urlaub privat auf dem Android-Gerät festhalten.<br>
  Ohne Cloud, ohne Tracker, ohne Konto.
</p>

<p align="center">
  <img alt="Android 8+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white">
  <a href="LICENSE"><img alt="Lizenz: MIT" src="https://img.shields.io/badge/Lizenz-MIT-F28A3C"></a>
</p>

---

Zeitkonto ist eine Stempeluhr für die Hosentasche. Man stempelt Kommen, Pause und Gehen. Die App
rechnet daraus Ist- und Sollzeit, das Gleitzeitkonto und den Resturlaub, nach deutschen Regeln
(ArbZG-Pausen, Feiertage aller Bundesländer, BUrlG).

> **Hinweis:** Zeitkonto ist eine private Aufzeichnung und ersetzt keine offizielle Zeiterfassung
> des Arbeitgebers.

<p align="center">
  <img src="docs/screenshots/heute.png" width="200" alt="Heute: Arbeitszeit, Soll und Stempelknöpfe">
  <img src="docs/screenshots/zeitkonto.png" width="200" alt="Zeitkonto: Saldo und Wochenübersicht">
  <img src="docs/screenshots/kalender.png" width="200" alt="Kalender: Monatsansicht mit Abwesenheiten">
  <img src="docs/screenshots/urlaub.png" width="200" alt="Urlaub: Resturlaub und Abwesenheiten">
</p>
<p align="center">
  <sub>Heute · Zeitkonto · Kalender · Urlaub. Alle Werte sind Beispieldaten.</sub>
</p>

<details>
<summary>Dunkles Design</summary>
<p align="center">
  <img src="docs/screenshots/heute-dunkel.png" width="200" alt="Heute im dunklen Design">
</p>
</details>

## Funktionen

- **Stempeln:** Kommen, Pause und Gehen in der App, über das Homescreen-Widget oder die
  Schnelleinstellungs-Kachel. Die App zeigt live, wann das Tagessoll erreicht ist.
- **Zeitkonto:** Saldo inklusive heute, umgerechnet in Gleittage, Wochenübersicht bis auf
  Tagesebene, Saldo nach geplanten Gleittagen und eine optionale Obergrenze.
- **Pausen nach ArbZG:** Fehlende Pausen werden gleitend abgezogen (30 min ab 6 h, 45 min ab 9 h).
  Eine Warnung erscheint ab 10 h.
- **Urlaub und Abwesenheiten:** Urlaub (auch halbe Tage), Gleittag, Krank, Kind krank,
  Sonderurlaub, Dienstreise und Schulung. Anteiliger Anspruch im Eintrittsjahr, Übertrag mit
  Verfallsdatum und Hinweis vor dem Verfall.
- **Feiertage** für alle 16 Bundesländer, mit regionalen Sonderfällen. 24. und 31.12. als halber
  Tag, ganzer Tag oder frei.
- **Kalender:** Monatsansicht mit Feiertagen, Abwesenheiten und Homeoffice. Jeder Tag lässt sich
  nachträglich bearbeiten, auch über Mitternacht.
- **Historisierte Arbeitszeitmodelle:** Wechselt man z. B. von 40 h auf 30 h, verändert das die
  Vergangenheit nicht.
- **Erinnerung „Ausstempeln vergessen?“** mit vorgeschlagener Korrektur.
- **Export und Berichte:** Arbeitszeiten als CSV (direkt in Excel/LibreOffice lesbar),
  Homeoffice-Tage, eine Steuerübersicht der Büro-, Homeoffice- und Dienstreisetage sowie ein
  Monatsabschluss als PDF.
- **Sicherung:** automatisch in einen frei wählbaren Ordner (lokal, Google Drive, Nextcloud …)
  oder per WebDAV, optional mit AES-256 verschlüsselt. Vor jeder Wiederherstellung entsteht eine
  Sicherheitskopie.
- **Import** vorhandener Daten aus der App WorkingHours (JSON).

## Datenschutz

- Alle Daten bleiben auf dem Gerät. Es gibt keine Analyse, keine Werbung und keine Konten.
- Die App baut nur eine einzige Verbindung auf: zum WebDAV-Ziel, das man selbst einträgt, und nur
  über https.
- Eine optionale App-Sperre verlangt Fingerabdruck, Gesicht oder die Geräte-PIN.
- Zugangsdaten und Sicherungsschlüssel liegen verschlüsselt im Android Keystore.

## Installation

Fertige APKs liegen unter [Releases](https://github.com/dsadm/zeitkonto/releases). Mit
[Obtainium](https://github.com/ImranR98/Obtainium) lässt sich die App direkt aus diesem Repository
beziehen und aktuell halten (Quelle: `https://github.com/dsadm/zeitkonto`). Die APKs sind dieselben
wie im Play Store und aktualisieren auch eine von dort installierte App.

Aus dem Quellcode bauen:

Voraussetzungen: JDK 17 oder neuer und das Android SDK mit Platform 37.2. Den SDK-Pfad in
`local.properties` (`sdk.dir=…`) eintragen oder `ANDROID_HOME` setzen.

```bash
git clone https://github.com/dsadm/zeitkonto.git
cd zeitkonto
./gradlew :app:installLokal    # optimierte Version auf ein angeschlossenes Gerät installieren
./gradlew test                 # alle Unit-Tests
```

Unter Windows `gradlew.bat` statt `./gradlew` verwenden. `installLokal` ist wie ein Release-Build
optimiert. Ohne eigenen Release-Schlüssel wird er mit dem lokalen Debug-Schlüssel signiert.
`installDebug` installiert eine getrennte App „Zeitkonto Debug“ mit eigenen Daten.

## Technik

Kotlin · Jetpack Compose · Material 3 · MVVM · Hilt · Coroutines/Flow · Room · DataStore ·
WorkManager · Glance · OkHttp

Die gesamte Berechnungslogik liegt im reinen Kotlin-Modul [`domain/`](domain/), ohne
Android-Abhängigkeiten und mit eigenen Unit-Tests. [`app/`](app/) enthält die Oberfläche, die
Datenbank, die Sicherung und das Widget. minSdk 26, targetSdk 37.

## Dokumentation

- [docs/FUNKTIONEN.md](docs/FUNKTIONEN.md): alle Screens und fachlichen Regeln im Detail (Saldo,
  Pausen, Feiertage, Abwesenheiten, Urlaub, Sicherung, Export)
- [docs/ENTWICKLUNG.md](docs/ENTWICKLUNG.md): Projektaufbau, Build, Tests, Gerätetests,
  Datenmodell und Datenbank-Migrationen

## Stand

Die Phasen 1–5 sind fertig: Grundfunktionen, Kalender, Sicherung, Export, Widget und Kachel.
Geplant ist optional noch ein Hinweis „Kommen stempeln?“ beim Erreichen des Arbeitsorts
(Geofencing).

## Lizenz

[MIT](LICENSE)
