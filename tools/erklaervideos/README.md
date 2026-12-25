# Erklärvideos zu MediaDB_Studio

Baut die Videos in `docs/videos/`. Nichts davon gehört zum Programm; `build.xml` und das Studio kennen den Ordner nicht.

| Schritt | Datei | Ergebnis |
|---|---|---|
| 0 Mitschneiden | `mitschnitt.cmd` (Windows, Doppelklick) | `daten/mitschnitt.jsonl` |
| 1 Sprechen | `stimme.py e01` liest `e01_text.json` | `e01/ton/*.wav` (liegen bei) |
| 2 Filmen | `drehen.sh E01` startet `java/com/dan/mediadbstudio/film/FilmE01.java` | `e01/platten/*.jpg`, `e01/aufnahme.json` |
| 3 Drehbuch | `e01.py` | wann welches Bild, Zeiger, Zoom, Untertitel; dazu der Text der Beschreibung |
| 4 Schneiden | `bauen.py e01 e01_mediadb_rundgang` | beide MP4, mit und ohne Stimme |
| 5 Beschreiben | `beschreibung.py e01 NAME ../../docs/videos` | `NAME.txt`, Eintrag in `videos.json` |

| Folge | Name | Dauer |
|---|---|---|
| E01 Rundgang | `e01_mediadb_rundgang` | 1:07 |
| E02 Filme ansehen | `e02_mediadb_filme_ansehen` | 1:02 |
| E03 Suchen | `e03_mediadb_suchen` | 1:02 |
| E04 Mediatabelle anlegen | `e04_mediadb_mediatabelle_anlegen` | 1:03 |
| E05 Medien anlegen | `e05_mediadb_medien_anlegen` | 1:14 |
| E06 Die Textdatei | `e06_mediadb_textdatei` | 1:04 |
| E07 Bilder und Dokumente | `e07_mediadb_bilder_dokumente` | 1:03 |
| E08 Abgleich | `e08_mediadb_abgleich` | 1:01 |
| E09 Umlagern | `e09_mediadb_umlagern` | 1:05 |
| E10 Dashboard | `e10_mediadb_dashboard` | 1:01 |

`stand.py e01 12.5` malt ein einzelnes Bild. Einen Abschnitt neu: `bauen.py e01 NAME 4`. Was die Drehbücher teilen, steht in `helfer.py`.

**Der Mitschnitt** ersetzt beim Filmen die Datenbank. `Mitschnitt.java` startet das Studio unverändert und hängt sich zwischen
Programm und JDBC-Treiber (`Aufnahme.java`): Jede Frage und jede Antwort steht danach als eine Zeile JSON in `daten/mitschnitt.jsonl`.
- **Verbindung:** Er nimmt das vorhandene Profil für MEDIADB. Ein gemerktes Passwort liest er wie das Studio selbst; er zeichnet es
  nicht auf und speichert keines.
- **Nur lesen:** Was nicht `SELECT`, `WITH` oder eine lesende Funktion des Dashboards ist, weist er ab, bevor es die Datenbank erreicht.
  Zwei Aufrufe beantwortet er selbst mit „nichts zu tun“: die Zuordnung der Quellen, die der Abgleich beim Öffnen prüft, und deren `COMMIT`.
- **Eigene Einstellungen:** Das Studio läuft mit einem leeren Datenordner unter `%TEMP%`, der beim Beenden verschwindet. Fenster,
  Thema und Tagesprotokolle bleiben, wie sie sind.
- **Inhalt:** Filme und Bilder stehen nicht in der Datei, nur, dass danach gefragt wurde.
- **Namen:** Der Windows-Benutzer heißt in der Datei `Daniel`, der Rechner `RECHNER`.

Beim Filmen antwortet `Abspieler.java` aus dieser Datei. Fehlt dort eine Antwort, meldet der Dreh „NICHT IM MITSCHNITT“.

**Filme im Film:** Die Bilder eines Films holt `Inhalte.java` aus den Projekten nebenan (`docs/videos`) und die Standbilder aus
`medien/standbilder`. Statt VLC spielt `Bildabspieler.java`: Er liest den Film aus demselben Strom, zerlegt ihn mit `ffmpeg` und zeigt
Bild für Bild im Takt der Aufnahme. Einen eigenen Ton hat er dabei nicht. Java und VLC im Umgebungscheck sind die aus dem Mitschnitt.

**Schreiben im Film:** Der Mitschnitt liest nur. Wo ein Film etwas anlegt, spielen vier Klassen die Datenbank nach:
`Katalogspiel.java` die Mediatabellen, `Medienspiel.java` die Medien, Fassungen und Textdateien, `Abgleichspiel.java` den Abgleich mit den
Ordnern, `Umlagerspiel.java` das Einlagern und Auslagern. Diese Ordner liegen beim Dreh unter dem Heimordner des Films. Die Klassen nehmen entgegen, was das Studio schickt, und
antworten danach mit dem neuen Stand. Größe, SHA-256 und Eigenschaften der Dateien sind echt. In der Datenbank entsteht dabei nichts; die
Beschreibung des Films sagt es unter `NACHWEISE`.

**Die Regie** (`Regie.java`) startet das Studio mit leeren Einstellungen und bedient es mit Maus und Tastatur. Einige Stellen erreicht
sie über Zugänge der Prüfklassen unter `test/`.

**Umgebung:** `einrichten.sh` holt alles Nötige unter Ubuntu: JDK 21, Xvfb (`-screen 0 3072x1728x24`, Oberfläche mit
`uiScale=2`), ffmpeg, fluidsynth, die Schriften Inter und Selawik, die Python-Bibliotheken und im Ordner `FILM_MODELLE` die Stimme
und die Spracherkennung. Das Studio malt mit Segoe UI; unter Ubuntu vertritt sie die maßgleiche Selawik unter diesem Namen.
Liegen die vier Projekte nicht neben diesem, nennt `FILM_NACHBARN` ihren gemeinsamen Ordner. Name der App, Musik und Klasse stehen in `reihe.json`.

**Rechte**
- **Musik:** Walzer für Violine und Klavier in d-Moll, für diese Videos komponiert; Noten in `walzer.noten`, Klang MuseScore_General (MIT)
- **Bilder im Bild:** Erklärvideos von CTX Studio, GeoTIFF Studio, Oracle_Developer und ORD_Studio
- **Die drei Bilder in E05 bis E09** (`bilder/`): für diese Videos gemalt mit `bilder.py`
- **Heft, Liste und Rundweg in E07** (`dokumente/`): für diese Videos geschrieben, erzeugt mit `dokumente.py` (ReportLab); Schrift im Heft: Selawik (OFL)
- **Stimme:** Thorsten (CC0)
