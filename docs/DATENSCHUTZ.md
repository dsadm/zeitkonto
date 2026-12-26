# Datenschutzerklärung / Privacy Policy – Zeitkonto

Stand / Last updated: 26.12.2026 · [Deutsch](#deutsch) · [English](#english)

---

## Deutsch

Zeitkonto ist eine Android-App zur privaten Erfassung von Arbeitszeit, Zeitkonto und Urlaub.
Diese Erklärung beschreibt, welche Daten die App verarbeitet.

### Kurzfassung

- Die App erhebt **keine** personenbezogenen Daten für den Entwickler und gibt keine Daten an
  Dritte weiter.
- Es gibt kein Konto, keine Werbung, keine Analyse- oder Tracking-Dienste und keine eigenen Server.
- Alle Eingaben bleiben auf deinem Gerät, solange du sie nicht selbst sicherst oder exportierst.

### Welche Daten die App speichert

Auf deinem Gerät, in der App-eigenen Datenbank:

- Stempelzeiten (Kommen, Pause, Gehen), Homeoffice-Kennzeichen und Notizen
- Abwesenheiten wie Urlaub, Krankheit, Gleittage, Dienstreisen und Schulungen
- Einstellungen wie Arbeitszeitmodell, Bundesland, Urlaubsanspruch und Startsaldo

Angaben zu Krankheitstagen sind nur Kalendereinträge ohne Diagnose. Sie werden ebenfalls nur lokal
gespeichert.

### Wann Daten das Gerät verlassen

Nur durch Funktionen, die du selbst auslöst oder einrichtest:

- **Sicherung in einen Ordner:** Du wählst den Ordner. Liegt er bei einem Cloud-Anbieter (z. B.
  Google Drive, Nextcloud, OneDrive), gelten dessen Datenschutzbestimmungen.
- **Sicherung per WebDAV:** Die App überträgt die Sicherung ausschließlich verschlüsselt (https)
  an den Server, den du einträgst. Zugangsdaten werden mit dem Android Keystore verschlüsselt auf
  dem Gerät gespeichert. Optional werden Sicherungen zusätzlich mit einem Passwort verschlüsselt
  (AES-256-GCM).
- **Android-Gerätesicherung:** Standardmäßig nimmt die App ihre Datenbank in die Sicherung von
  Android auf. Ob und wohin Android sichert (z. B. in dein Google-Konto), legst du in den
  Android-Einstellungen fest. In der App lässt sich das unter „Sicherung und Wiederherstellung“
  abschalten. Ab Android 9 enthält die Cloud-Sicherung die Daten nur, wenn die Gerätesicherung
  Ende-zu-Ende-verschlüsselt ist (also eine Displaysperre eingerichtet ist); die Übertragung von
  Gerät zu Gerät ist davon nicht betroffen.
- **Export:** CSV- und PDF-Dateien werden nur dort gespeichert, wo du sie ablegst.

Die Internet-Berechtigung nutzt die App ausschließlich für die WebDAV-Sicherung.

### Berechtigungen

- **Benachrichtigungen:** für die Erinnerungen „Ausstempeln vergessen?“ und „Heute noch keine
  Zeit erfasst“.
- **Internet / Netzwerkstatus:** nur für die WebDAV-Sicherung.
- **Geräte in der Nähe / lokales Netzwerk (ab Android 17):** nur wenn dein WebDAV-Ziel im Heimnetz liegt
  (z. B. ein NAS). Die App fragt erst danach, wenn die Verbindung dorthin daran scheitert, und
  verbindet sich nur mit der von dir eingetragenen Adresse.
- **Biometrie (optional):** Die App-Sperre nutzt die Entsperrfunktion von Android. Fingerabdruck-
  oder Gesichtsdaten erhält die App nicht.

### Löschen

Alle Daten werden gelöscht, wenn du die App deinstallierst oder in den Android-Einstellungen die
App-Daten löschst. Sicherungen in Ordnern oder auf WebDAV-Servern verwaltest du selbst.

### Kinder

Die App richtet sich an Erwachsene und erhebt keine Daten von Kindern.

### Kontakt

Fragen zum Datenschutz: [github.com/dsadm/zeitkonto/issues](https://github.com/dsadm/zeitkonto/issues)
oder über die im Google Play Store angegebene Kontaktadresse des Entwicklers.

### Änderungen

Ändert sich diese Erklärung, wird die neue Fassung an dieser Stelle veröffentlicht.

---

## English

Zeitkonto is an Android app for privately recording working time, a flexitime balance and vacation.
This policy describes which data the app processes.

### Summary

- The app does **not** collect any personal data for the developer and does not share data with
  third parties.
- There is no account, no advertising, no analytics or tracking services and no server of our own.
- Everything you enter stays on your device unless you back it up or export it yourself.

### Data stored by the app

On your device, in the app's own database:

- Clock times (clock in, break, clock out), home office flags and notes
- Absences such as vacation, sickness, flex days, business trips and training
- Settings such as work schedule, federal state, vacation entitlement and opening balance

Sick days are plain calendar entries without any diagnosis. They are also stored locally only.

### When data leaves the device

Only through features you trigger or set up yourself:

- **Backup to a folder:** You choose the folder. If it belongs to a cloud provider (e.g. Google
  Drive, Nextcloud, OneDrive), that provider's privacy policy applies.
- **Backup via WebDAV:** The app transfers backups only over an encrypted connection (https) to
  the server you enter. Credentials are stored on the device, encrypted with the Android
  Keystore. Optionally, backups are additionally encrypted with a password (AES-256-GCM).
- **Android device backup:** By default the app includes its database in Android's backup.
  Whether and where Android backs up (e.g. to your Google account) is controlled in the Android
  settings. You can turn this off in the app under “Backup and restore”. From Android 9 on, the
  cloud backup only includes the data if the device backup is end-to-end encrypted (i.e. a screen
  lock is set); device-to-device transfer is unaffected.
- **Export:** CSV and PDF files are saved only where you put them.

The app uses the internet permission solely for WebDAV backups.

### Permissions

- **Notifications:** for the reminders “Forgot to clock out?” and “No time recorded today”.
- **Internet / network state:** only for WebDAV backups.
- **Nearby devices / local network (Android 17 and later):** only if your WebDAV target is on your
  home network (e.g. a NAS). The app asks only when the connection fails for that reason, and it
  connects only to the address you entered.
- **Biometrics (optional):** The app lock uses Android's unlock function. The app never receives
  fingerprint or face data.

### Deletion

All data is deleted when you uninstall the app or clear its data in the Android settings. You
manage backups in folders or on WebDAV servers yourself.

### Children

The app is intended for adults and does not collect data from children.

### Contact

Privacy questions: [github.com/dsadm/zeitkonto/issues](https://github.com/dsadm/zeitkonto/issues)
or via the developer contact address listed in the Google Play Store.

### Changes

If this policy changes, the new version will be published here.
