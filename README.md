# MediaDB_Studio

MediaDB_Studio verwaltet Mediendateien in Oracle: Bilder, Ton, Filme und Dokumente, jeweils mit einer Beschreibung als Textdatei. Ein Medium liegt wahlweise als BLOB in der Datenbank, als BFILE auf der Platte des Servers oder hinter einer URL. Eine Swing-Oberfläche im F-Style, als NetBeans-Projekt mit Ant.

Plan, Entscheidungen und Stand: [docs/KONZEPT.md](docs/KONZEPT.md). Was jede Stufe liefert und wie sie geprüft ist: [docs/pruefung/](docs/pruefung/).

## Voraussetzungen

| Was | Wofür |
|---|---|
| Java 21 | das Studio und die Prüfklassen |
| NetBeans mit Ant | Bauen, Starten, „Run File“ für die Prüfklassen |
| Oracle 21c, Schema MEDIADB | angelegt mit den Skripten unter `db/` (`einmalig_als_sys.sql`, `install.sql`, `laden.sql`) |
| ORDX in der Datenbank | liest Format, Maße und Dauer eingelagerter und verwiesener Fassungen; fehlt es, liest das Studio selbst |
| VLC, 64 Bit | Wiedergabe von Film und Ton im Betrachter; das Studio nutzt das installierte VLC und bringt keines mit |

## Bibliotheken

Alle Bibliotheken liegen in `lib/` und stehen in `nbproject/project.properties` im Klassenpfad.

| Datei | Im Repo | Wofür |
|---|---|---|
| `FStyle.jar`, `Steuerhaus.jar` | ja | Oberfläche |
| `ojdbc11.jar` | ja | Verbindung zu Oracle |
| `ORDX_Engine.jar` | ja | Leser für Dokumente und PDF im Betrachter; liest die Eigenschaften von Fassungen, die die Datenbank nicht lesen kann (Adressen) |
| `jna-5.15.0.jar`, `jna-platform-5.12.0.jar` | ja | Zugang zu VLC (von vlcj gebraucht) |
| `vlcj-4.7.3.jar`, `vlcj-natives-4.7.0.jar` | **nein** | Wiedergabe über VLC |

### vlcj liegt nicht im Repo

vlcj und vlcj-natives stehen unter der GPL, Version 3 (so steht es in ihrer `pom.xml`). Die beiden Jars werden deshalb nicht mit dem Repo verteilt: `.gitignore` schließt `lib/vlcj-*.jar` aus.

Wer das Projekt klont, legt sie selbst nach `lib/`:

- `vlcj-4.7.3.jar` – Maven Central, `uk.co.caprica:vlcj:4.7.3`
- `vlcj-natives-4.7.0.jar` – Maven Central, `uk.co.caprica:vlcj-natives:4.7.0`

Was ohne die beiden Jars gilt:

- **Bauen geht nicht.** Die Klassen `Vlc` und `VlcAbspieler` im Paket `betrachter.wiedergabe` brauchen vlcj zum Übersetzen.
- **Ein gebautes Studio läuft auch ohne sie.** Fehlen die Jars zur Laufzeit, zeigt der Betrachter für Film und Ton eine Karte mit dem Grund; Bild und Dokument, „Speichern unter …“ und „Extern öffnen“ gehen weiter.
- **Das Ziel `exe` nimmt die Bibliotheken des Klassenpfads mit** – also auch vlcj. Der Ordner `exe/` steht ebenfalls in `.gitignore`.

Der Quelltext des Studios, der vlcj benutzt, liegt im Repo; ausgeschlossen sind nur die beiden Jars.

## Bauen und starten

In NetBeans: „Clean and Build“, dann F6. Das Ziel `exe` in `build.xml` baut `exe/MediaDB_Studio` mit eigener Java-Laufzeit.

## Prüfen

Je Stufe gibt es zwei Arten von Prüfklassen unter `test/`, beide mit „Run File“ (Umschalt+F6):

- `…SmokeTest` – ohne Datenbank, gegen einen Stellvertreter.
- `…Check` – gegen die Datenbank, als MEDIADB. Legt eine eigene Mediatabelle an und entfernt sie wieder.

Die Protokolle und Bilder der Läufe stehen in `docs/pruefung/`.
