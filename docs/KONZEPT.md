# MediaDB_Studio – Konzept

Stand: 25.12.2026 (Stufen 0, A, B und C abgeschlossen, siehe [pruefung/C3.md](pruefung/C3.md); Stufe D geplant und entschieden; D1 – Betrachter für Bild und Dokument, Studio 0.6.0 – abgeschlossen, siehe [pruefung/D1.md](pruefung/D1.md); D2 – Wiedergabe von Film und Ton über VLC, Studio 0.7.0 – abgeschlossen, siehe [pruefung/D2.md](pruefung/D2.md); D3 – Sprungmarken, Fassungswechsel, Plakat, Standbild, Studio 0.8.0, ohne Schema-Nachtrag – abgeschlossen, siehe [pruefung/D3.md](pruefung/D3.md); damit ist Stufe D abgeschlossen; Stufe E geplant und entschieden; E0 – die Bausteinprüfung an der Datenbank – abgeschlossen, siehe [pruefung/E0.md](pruefung/E0.md); E1 – die Volltextsuche in der Datenbank, Schema 0.5.0, Studio 0.9.0 – abgeschlossen, siehe [pruefung/E1.md](pruefung/E1.md); E2 – das Modul „Suche“, Studio 0.10.0, ohne Schema-Nachtrag – abgeschlossen, siehe [pruefung/E2.md](pruefung/E2.md); E3 – die Eigenschaften der Fassungen über ORDX und die Filter der Suche, Schema 0.5.1, Studio 0.11.0 – abgeschlossen, siehe [pruefung/E3.md](pruefung/E3.md); nachgezogen mit Studio 0.11.1: das Blatt „Fassungen“ in niedrigen Fenstern; damit ist Stufe E abgeschlossen; Stufe F geplant und entschieden; F1 – der Abgleich mit den Ordnern, Schema 0.6.0, Studio 0.12.0 – abgeschlossen, siehe [pruefung/F1.md](pruefung/F1.md); F2 – das Umlagern zwischen den Speicherarten, Schema 0.6.1, Studio 0.13.0 – abgeschlossen, siehe [pruefung/F2.md](pruefung/F2.md); F3 – das Dashboard, Schema 0.6.2, Studio 0.14.0, nachgebessert 0.14.1 und 0.14.2 – abgeschlossen, siehe [pruefung/F3.md](pruefung/F3.md); damit ist Stufe F abgeschlossen und alles gebaut, was dieses Konzept vorsieht)

## Ziel

MediaDB_Studio verwaltet Mediendateien in Oracle: Bilder, Ton, Filme und Dokumente, jeweils mit einer Beschreibung als Textdatei. Ein Medium liegt wahlweise als BLOB in der Datenbank, als BFILE auf der Platte des Servers oder hinter einer URL. Das Studio legt Mediatabellen an, pflegt die Datensätze (anlegen, ändern, löschen), schreibt die Textdatei zum Medium, zeigt und spielt die Medien ab und sucht im Volltext. Eine Swing-Oberfläche im F-Style, im Zuschnitt wie ORD_Studio und CTX Studio.

## Abgrenzung

| Studio | Aufgabe |
|---|---|
| ORD_Studio | Schaufenster und Prüfstand für Oracle Multimedia und ORDX, mit dem festen Küstenarchiv |
| CTX Studio | Werkzeug für Oracle Text: Indizes, Preferences, Abfragen |
| **MediaDB_Studio** | Medienverwaltung für beliebige eigene Tabellen; ORDX und Oracle Text sind hier Hilfsmittel, nicht das Thema |

## Ausgangslage (24.12.2026)

- **MediaDB_Studio** ist ein leeres NetBeans-Gerüst (JDK 21) mit `FStyle.jar`, `Steuerhaus.jar` und `ojdbc11.jar` in `lib/` (seit D1 dazu `ORDX_Engine.jar`). `src/` ist leer, `test/` ist als Testordner eingetragen, eine Hauptklasse fehlt, Git gibt es nicht.
- **Die drei Bibliotheken** sind Byte für Byte dieselben wie in ORD_Studio, CTX_Studio und Oracle_Developer (nur GeoTiffReader hat ein anderes `Steuerhaus.jar`). FStyle bringt `FFileChooser`, `FCodeEditor`, `FTable` und `fdal.text` mit.
- **Probedaten** liegen in vier Projekten unter `docs/videos`: je 10 Folgen in zwei Fassungen (mit und ohne Stimme), dazu je Folge eine Textdatei und je Ordner eine `videos.json`.

| Projekt | Filme | Texte | Größe | Laufzeit |
|---|---|---|---|---|
| ORD_Studio | 20 | 10 | 372 MB | 12:06 |
| CTX_Studio | 20 | 10 | 325 MB | 11:03 |
| GeoTiffReader | 20 | 10 | 336 MB | 10:26 |
| Oracle_Developer | 20 | 10 | 314 MB | 11:54 |
| **zusammen** | **80** | **40** | **1,35 GB** | **45:29** |

- **Die Filme** sind MP4 mit H.264 (High) und AAC (LC, 48 kHz, Stereo), 1920 × 1080, 30 Bilder/s, rund 2,5 Mbit/s. Beide Fassungen einer Folge sind gleich lang.
- **Die Textdateien** sind alle gleich gebaut (siehe „Die Textdatei“), UTF-8 ohne BOM, Zeilenende LF, 2,9 bis 4,1 KB.
- **`videos.json`** nennt je Folge Titel, Staffel, Dauer, Maße, Schlagworte, Kapitel in Millisekunden und zu jeder der drei Dateien Größe und SHA-256. Alle 120 Prüfsummen stimmen mit den Dateien überein. Zusammen sind es 252 Kapitel.
- **Der Filmabspieler von ORD_Studio** spielt nur Motion-JPEG, DIB und raw. Für H.264 braucht MediaDB_Studio einen anderen Weg (Entscheidung 9).
- **Die Datenbank** (PDBORCL, 21.3, AL32UTF8) läuft auf demselben Rechner unter dem Windows-Konto `OracleHomeUser1`. Sie liest nur Ordner, an denen dieses Konto Rechte hat; an den vier Videoordnern hat es seit dem 24.12.2026 Leserecht. Das Schema MEDIADB ist frei. ORDX 1.0.0 und Oracle Text sind da und gültig; Rechte auf ORDX hat bisher nur ORD_DEMO, DBMS_CRYPTO ist nicht freigegeben.
- **Tempo:** Über BFILE kommen 71,6 MB Film in 333 ms ins Studio und in 190 ms in einen BLOB.
- **Wiedergabe:** VLC (64 Bit) ist installiert, FMediaPlayer bringt vlcj 4.7.3 und jna 5.15.0 mit.
- **Neben dem Projekt** liegen laut Ordnerliste `FMediaPlayer`, `FMediaControl`, `FFileChooser`, `Steuerhaus` und `ORD_DEMO`. Sie sind in dieser Sitzung nicht eingebunden; ihren Inhalt kenne ich hier nur aus dem Konzept von ORD_Studio.

### Vorlagen

| Projekt | Was das Studio davon nimmt |
|---|---|
| ORD_Studio | Fensterhülle (FFrame, Steuerhaus), Modulleiste und Dock, Profile mit Passwort-Tresor, Protokoll, Betrachter für Bild, Ton und Dokument, Dateiwahl über FFileChooser, Prüfklassen `…SmokeTest` und `…Check` |
| CTX Studio | Umgang mit Oracle Text: Index anlegen und pflegen, Query-Labor |
| Oracle_Developer | Editor und Ergebnisraster (Pakete `editor`, `grid`) für die DDL-Vorschau |
| FMediaPlayer | Wiedergabe über vlcj/VLC, Transportleiste, Suchleiste |

Wie bei ORD_Studio werden Klassen kopiert und angepasst; ein gemeinsames JAR gibt es nicht. Eine Ausnahme seit D1: Die Leser für Dokumente und der PDF-Maler aus ORD_Studio brauchen die ORDX-Engine, und die liegt als `ORDX_Engine.jar` in `lib/` – dieselbe Datei wie in ORD_Studio.

## Entscheidungen (24.12.2026)

Alle zwölf wie empfohlen („1–12 A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Schema | eigenes Schema MEDIADB mit eigenem Tablespace |
| 2 | Speicherarten | BLOB, BFILE und URL, je Fassung wählbar |
| 3 | Mediatabellen | ein Assistent erzeugt sie nach festem Kern plus frei ergänzbaren Spalten und trägt sie in einen Katalog ein; die DDL steht vor dem Ausführen zur Ansicht da; Schlüssel über Sequence und Trigger |
| 4 | Datenmodell | ein Medium hat mehrere Fassungen und eine Beschreibung |
| 5 | Textdatei-Format | wie die vorhandenen `eNN_….txt`: Kopfzeilen und Abschnitte; im Studio als Formular plus Freitext |
| 6 | Textdatei schreiben | über die Datenbank (UTL_FILE in das Verzeichnisobjekt) |
| 7 | Volltext | der Text wird als CLOB geladen, das BFILE bleibt der Verweis auf die Quelle; der Oracle-Text-Index liegt auf dem CLOB |
| 8 | Verzeichnisobjekte | ein Installationsskript legt sie einmalig als DBA an; das Studio nutzt nur vorhandene |
| 9 | Wiedergabe von MP4 | vlcj/VLC wie im FMediaPlayer |
| 10 | ORDSYS | Eigenschaften über ORDX, wenn ORDX da ist und MEDIADB es nutzen darf; sonst liest das Studio sie selbst |
| 11 | Löschen | entfernt nur den Datensatz; Dateien bleiben liegen |
| 12 | Probedaten | die 40 Folgen als BFILE, einige kleine Medien als BLOB, eine URL als Probe |

## Begriffe

| Begriff | Bedeutung |
|---|---|
| Medium | das, was der Anwender meint: „Folge E03“, „Foto vom Leuchtturm“. Trägt Titel, Art, Schlagworte und die Beschreibung |
| Fassung | eine Datei zu einem Medium, etwa „mit Stimme“ und „ohne Stimme“. Jede Fassung hat ihre Speicherart, Größe und Prüfsumme |
| Speicherart | BLOB (Inhalt in der Datenbank), BFILE (Verzeichnisobjekt und Dateiname), URL (Adresse; das Studio holt den Inhalt selbst) |
| Beschreibung | die Textdatei zum Medium: als BFILE verwiesen, als CLOB geladen, im Volltext durchsuchbar |
| Quelle | ein Verzeichnisobjekt der Datenbank, in dem Medien und Textdateien liegen |
| Mediatabelle | eine vom Assistenten angelegte Tabelle mit dem festen Kern und eigenen Spalten |
| Katalog | das Verzeichnis der Mediatabellen und Quellen im Schema MEDIADB; daraus weiß das Studio, was es anzeigen und ändern kann |

## Die Textdatei

So sind alle 40 vorhandenen Beschreibungen gebaut; das Studio liest und schreibt dieses Format.

**Kopfzeilen** (`NAME: Wert`, eine je Zeile, bis zur ersten Leerzeile):
`KENNUNG`, `TITEL`, `REIHE`, `STAFFEL`, `DATEI`, `DATEI_OHNE_STIMME`, `DAUER`, `DAUER_S`, `FORMAT`, `SPRACHE`, `STAND`, `ERSTELLT`, `SCHLAGWORTE` (durch Komma getrennt).

**Abschnitte** (`== NAME ==`, danach freier Text bis zum nächsten Abschnitt):
`KURZBESCHREIBUNG`, `KAPITEL`, `SCHRITTE`, `TASTEN`, `GESPROCHENER TEXT`, `SIEHE AUCH`, `NACHWEISE`.

`KAPITEL` und `GESPROCHENER TEXT` beginnen jede Zeile mit einer Zeitmarke (`0:42`). Daraus werden die Sprungmarken im Abspieler: Ein Treffer der Volltextsuche im gesprochenen Text führt auf die Sekunde genau in den Film.

Für andere Medien als Erklärvideos gilt dasselbe Gerüst mit weniger Zeilen: Welche Kopfzeilen und Abschnitte Pflicht sind, legt der Plan zu Stufe A fest.

## Festlegungen

Diese folgen ORD_Studio; ändere sie, wenn du es anders willst.

- Paket `com.dan.mediadbstudio`, Teilpakete je Modul, Namen deutsch.
- Java 21 im Studio (FStyle.jar und Steuerhaus.jar sind Java-21-Klassen).
- Lokale Ablage `~/.mediadbstudio/`.
- Das Studio meldet sich als MEDIADB an. Was ein Verzeichnisobjekt anlegt oder Rechte vergibt, steht im Installationsskript und läuft einmalig als DBA.
- Jede Stufe beginnt mit einem Plan samt Empfehlungen und endet mit Prüfklassen und einem Bericht in `docs/pruefung/`.

## Stufenplan

| Stufe | Inhalt |
|---|---|
| 0 | Konzept und Inventar: Dateien, Rechte, Verzeichnisobjekte, Lesezugriff des Datenbankdienstes, ORDX, Oracle Text, VLC |
| A | Schema MEDIADB: Katalog, Tabellen-Generator, Laden in den drei Speicherarten, Probedaten |
| B | Studio-Grundgerüst: Hülle, Verbindung, Tabellen-Assistent |
| C | Bibliothek: Datensätze anlegen, ändern, löschen; Textdatei-Editor |
| D | Betrachter und Wiedergabe mit Kapitelmarken |
| E | Volltextsuche (Oracle Text) und Eigenschaften (ORDX) |
| F | Abgleich mit den Ordnern, Umlagern zwischen den Speicherarten, Dashboard |

## Entscheidungen zu Stufe A (24.12.2026)

Alle elf wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | drei Teilstufen mit je einem Check: A1 Schema, Katalog, Quellen · A2 Tabellen-Generator · A3 Lader und Probedaten |
| 2 | Ablage der Skripte | im Projekt unter `db/` |
| 3 | Tablespace | eigener `MEDIADB_DATA`, klein beginnend, wächst selbst |
| 4 | Installieren | SQL-Skripte, als SYSTEM gestartet; ein vorhandenes MEDIADB wird gelöscht und neu angelegt |
| 5 | SHA-256 in der Datenbank | über DBMS_CRYPTO; das Recht vergibt ein einmaliger kleiner Schritt als SYS |
| 6 | Quellen | jede Quelle ist „nur lesen“ oder „schreiben“; die vier Videoordner nur lesen, dazu der eigene Ordner `MediaDB_Studio\medien` mit Änderungsrecht |
| 7 | Aufbau einer Mediatabelle | drei Tabellen je Mediatabelle: Medien, Fassungen, Marken (Kapitel und gesprochener Text mit Zeit) |
| 8 | Eigene Spalten | der Generator kennt feste Arten: Text, Zahl, Datum, Ja/Nein, Auswahl |
| 9 | Quelle der Beschreibung | nur die Textdatei; `videos.json` dient der Prüfklasse als Sollwert |
| 10 | Probedaten | Tabelle ERKLAERVIDEO: 40 Medien, 80 Fassungen als BFILE; als BLOB 40 Standbilder aus den Filmen; die URL-Probe wird in A3 festgelegt |
| 11 | Git | eigenes Repo, von dir angelegt; Push nach jeder Teilstufe |

Festlegungen dazu:

- Pakete und Katalogtabellen beginnen mit `MDB_`, die Verzeichnisobjekte mit `MEDIADB_`.
- Schlüssel aus Sequenz und Trigger.
- MEDIADB bekommt CTXAPP und auf ORDX dieselben Rechte wie ORD_DEMO.
- Eigene Fehler liegen im Bereich ORA-20900 bis ORA-20949 (ORDX nutzt 207xx, das Küstenarchiv 208xx).
- Der Katalog prüft jede Quelle mit einem echten Dateizugriff (`mdb_quellen.zustand`) und nennt fehlende Windows-Rechte im Klartext.
- Die Skripte sind gebaut wie die von ORD_DEMO: nummerierte Unterskripte, Start aus dem Projektordner, reines ASCII, Protokoll nach `docs/pruefung/`.

## Entscheidungen zu A2 (24.12.2026)

Alle sieben wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Ablauf | erst Entwurf im Katalog (Name, Titel, eigene Spalten), dann zeigt `ddl` die Anweisungen und `anlegen` führt sie aus |
| 2 | BFILE-Verweis | Quelle und Dateiname als Spalten (wie ORDSource); den echten BFILE-Wert liefern die Sichten `X_V` und `X_FASSUNG_V` |
| 3 | Eigene Spalten später | hinzufügen jederzeit, entfernen nur, solange die Spalte leer ist |
| 4 | Medium löschen | Fassungen und Marken gehen mit (Fremdschlüssel mit CASCADE) |
| 5 | Mediatabelle entfernen | nur wenn leer, sonst mit ausdrücklichem „mit Daten“ |
| 6 | Protokoll | jede ausgeführte DDL-Anweisung steht in `MDB_PROTOKOLL` |
| 7 | Prüfung | `A2Check` legt eine Probetabelle `A2CHECK` wirklich an, prüft sie und entfernt sie wieder |

Aufbau der erzeugten Tabellen und die Festlegungen dazu stehen in [pruefung/A2.md](pruefung/A2.md).

## Entscheidungen zu A3 (24.12.2026)

Alle neun wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Woher die Dateinamen | der Aufrufer nennt sie; die Liste der 40 Textdateien steht im Ladeskript. Einen Ordner auflisten kommt erst in Stufe F |
| 2 | Kennung | Quelle und `KENNUNG`, z. B. `VIDEOS_CTX/E01`; ohne `KENNUNG` der Dateiname |
| 3 | Fassungen | `DATEI` ist die Hauptfassung „Original“, `DATEI_OHNE_STIMME` die Fassung „Ohne Stimme“ |
| 4 | Erneutes Laden | unveränderte Textdatei wird übersprungen, eine geänderte aktualisiert das Medium und ersetzt die Marken; gelöscht wird nichts |
| 5 | Fehler in einer Datei | überspringen, protokollieren, weitermachen |
| 6 | Ladeprotokoll | `MDB_LADELAUF` und `MDB_LADEZEILE` |
| 7 | BLOB-Probe | je Folge ein Standbild als dritte Fassung, aus der Quelle `STANDBILDER` (`medien\standbilder`) |
| 8 | URL-Probe | an einer Folge eine vierte Fassung, die auf das Standbild im GitHub-Repo zeigt |
| 9 | Laden der Probedaten | eigenes Skript `db/laden.sql`, als MEDIADB, wiederholbar |

Der Lader, die Probedaten und die Festlegungen dazu stehen in [pruefung/A3.md](pruefung/A3.md).

## Entscheidungen zu Stufe B (24.12.2026)

Alle dreizehn wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | zwei Teilstufen mit je eigener Prüfung: B1 Hülle, Verbindung, Startseite · B2 Mediatabellen mit Assistent |
| 2 | Herkunft der Hülle | Kopie aus ORD_Studio, umbenannt nach `com.dan.mediadbstudio`; ORD_Studio bleibt unberührt |
| 3 | Aufbau | Modulleiste links und Dock wie in ORD_Studio; spätere Module stehen als „geplant“ in der Leiste |
| 4 | Anmeldung | nur als MEDIADB; Profil mit Adresse und Benutzer, vorbelegt mit PDBORCL |
| 5 | Passwort | Windows-Tresor (DPAPI) mit „Passwort merken“ |
| 6 | Thema | Nautik als Vorgabe, Labor umschaltbar |
| 7 | Symbol und `.exe` | eigenes gemaltes Programmsymbol und das Ant-Ziel `exe` schon in B1 |
| 8 | Startseite | Umgebungscheck und Kennzahlen |
| 9 | Modul Mediatabellen | links die Liste mit Zustand und Zahl der Medien, rechts Spalten, DDL und DDL-Protokoll |
| 10 | Assistent | `FWizard` aus FStyle mit vier Schritten, nach einer Probe vorab; trägt er nicht, ein eigener Schrittdialog |
| 11 | Entwurf | steht ab Schritt 1 im Katalog und lässt sich später fortsetzen |
| 12 | Ändern und Entfernen | schon in B2: Spalte hinzufügen, leere Spalte entfernen, Mediatabelle entfernen (mit Medien nur nach Eintippen des Namens) |
| 13 | Schema-Nachtrag | 0.3.1 als Skript, das nur `MDB_TABELLEN` ersetzt (Titel ändern, im Entwurf Spalten ändern und umsortieren); die Probedaten bleiben |

Festlegungen: Hauptklasse `com.dan.mediadbstudio.app.MediaDbStudio`, Java 21; Ablage `~/.mediadbstudio`; das Studio startet maximiert und auch ohne Datenbank; die Sitzung hat einen eigenen Faden, Autocommit aus, Schluss mit ROLLBACK, jede Anweisung steht im Protokoll; das Studio ändert die Datenbank nur über die Pakete; Tasten wie in ORD_Studio; Studio 0.1.0 mit B1, 0.2.0 mit B2; je Teilstufe ein `SmokeTest` (Bildschirm, ohne Datenbank) und ein `Check` gegen PDBORCL. Was B1 daraus gemacht hat, steht in [pruefung/B1.md](pruefung/B1.md).

## Entscheidungen zu Stufe C (24.12.2026)

Alle zwölf wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | drei Teilstufen mit je eigener Prüfung: C1 Bibliothek lesen (Liste, Detailblatt) · C2 Medien und Fassungen anlegen, ändern, löschen · C3 Editor für die Textdatei |
| 2 | Wo die Regeln liegen | neues Paket `MDB_MEDIEN` in der Datenbank; das Studio ruft nur auf, wie bei den Mediatabellen |
| 3 | Aufbau des Moduls | oben die Wahl der Mediatabelle, links die Liste der Medien, rechts das Detailblatt mit den Blättern Kern, Fassungen, Marken, Text |
| 4 | Große Mediatabellen | seitenweise lesen (200 je Seite), Suchfeld über Kennung, Titel und Schlagworte in der Datenbank |
| 5 | Eigene Spalten eingeben | das Formular entsteht aus dem Katalog: je Art das passende Feld, geprüft vor dem Speichern |
| 6 | Medium anlegen | ein Dialog mit drei Wegen: Datei vom Rechner einlagern (BLOB), Datei in einer Quelle verweisen (BFILE), Adresse (URL) |
| 7 | Datei für BFILE wählen | Dateidialog im Ordner der Quelle, weil Studio und Datenbank auf demselben Rechner laufen; ist der Ordner nicht erreichbar, den Namen eintippen |
| 8 | Einlagern großer Dateien | Rückfrage ab 100 MB, Fortschritt und Abbrechen; Größe und SHA-256 rechnet die Datenbank |
| 9 | Löschen | nur der Datensatz mit seinen Fassungen und Marken, Dateien bleiben; die Rückfrage nennt, was mitgeht und dass eingelagerte Inhalte endgültig weg sind |
| 10 | Medium mit Textdatei ändern | die Datei gewinnt: Felder, die aus Kopfzeilen kommen, sind im Formular gesperrt und werden im Editor geändert |
| 11 | Editor für die Textdatei | zwei Ansichten: Formular (Kopfzeilen, Kapitel als Tabelle, Abschnitte) und Rohtext; Speichern schreibt die Datei über die Datenbank und lädt das Medium daraus neu |
| 12 | Textdateien in Nur-Lesen-Quellen | nur ansehen; „Kopie nach MEDIEN“ legt eine bearbeitbare Kopie an und hängt das Medium um |

Festlegungen: Schema 0.4.0 als Nachtrag mit C2 (`db/nachtrag_0.4.0.sql`, als MEDIADB; `MDB_MEDIEN` und das Schreiben der Textdatei über `UTL_FILE`), die Probedaten bleiben; C1 liest nur und braucht keinen Nachtrag. Kennung als Vorschlag aus dem Dateinamen, änderbar, eindeutig je Mediatabelle. Fassungen in C2: hinzufügen in allen drei Speicherarten, Hauptfassung setzen, Bezeichnung ändern, entfernen; Umlagern bleibt in F. Marken sind in C nur zu sehen und ändern sich im Editor. Ein Medium ohne Textdatei ist erlaubt. Sperre wie bei den Mediatabellen. Vorschau und Wiedergabe bleiben in D. Studio 0.3.0 mit C1, 0.4.0 mit C2, 0.5.0 mit C3. Je Teilstufe ein `SmokeTest` und ein `Check`, der eine eigene Mediatabelle anlegt und wieder entfernt; an `ERKLAERVIDEO` ändert keine Prüfklasse etwas. Was C1 daraus gemacht hat, steht in [pruefung/C1.md](pruefung/C1.md). Was C2 dazu festlegt – vor allem, was bei einem Medium mit Textdatei gesperrt ist –, steht in [pruefung/C2.md](pruefung/C2.md). C3 schreibt die Textdatei über `MDB_MEDIEN` (Nachtrag 0.4.1) und lädt das Medium daraus neu; dafür kennt der Lader die Kopfzeilen `MEDIUM` und `ART` und Dateien in einer anderen Quelle (`DATEI: QUELLE/datei`), und ein umgehängtes Medium lässt er in Ruhe. Verweise und Hauptfassung sind seitdem nur gesperrt, wenn die Textdatei Dateien nennt. Einzelheiten in [pruefung/C3.md](pruefung/C3.md).

## Entscheidungen zu Stufe D (25.12.2026)

Alle dreizehn wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | drei Teilstufen mit je eigener Prüfung: D1 Modul, Inhalt holen, Bild und Dokument · D2 Film und Ton über VLC · D3 Sprungmarken, Fassungswechsel, Untertitel, Standbild |
| 2 | Ort | eigenes Modul „Betrachter“ (Alt+4) mit einem Reiter je Medium; die Bibliothek öffnet es mit „Ansehen“, Enter oder Doppelklick |
| 3 | Vorschau in der Bibliothek | kleines Bild im Blatt „Kern“, wenn das Medium ein Bild ist oder eine Bild-Fassung hat |
| 4 | Videobild | leichtgewichtig: VLC liefert die Bilder, das Studio malt sie; vorab eine Probe an 1080p – trägt sie nicht, die schwergewichtige Fläche wie im FMediaPlayer |
| 5 | Weg des Inhalts bei Film und Ton | direkt aus der Datenbank: VLC liest stückweise aus BLOB oder BFILE, über eine zweite Verbindung, die nur liest; Adressen spielt VLC selbst |
| 6 | Bild | `BildAnsicht` aus ORD_Studio als Kopie: einpassen, 1:1, zoomen, verschieben – ohne Histogramm, Kanäle, Pixelwert |
| 7 | Dokument | Text, CSV, XML, HTML und PDF mit den Ansichten aus ORD_Studio, samt Suche; alles andere bekommt eine Karte mit „Extern öffnen“ |
| 8 | Herausgeben | „Speichern unter …“ für jede Fassung, mit Vergleich der SHA-256 |
| 9 | Bedienleiste | `FSeekBar`, `FTransportBar`, `FIconButton` aus FMediaPlayer als Kopie, an Nautik und Labor angepasst |
| 10 | Sprungmarken | Listen „Kapitel“ und „Gesprochener Text“, die laufende Marke hervorgehoben; Kapitelstriche auf der Suchleiste, Untertitelzeile zuschaltbar |
| 11 | Fassungswechsel | Auswahl in der Leiste; der Wechsel behält Zeit und Zustand; die Bild-Fassung dient als Plakat vor dem Start |
| 12 | Standbild | das laufende Bild als PNG speichern oder als neue Fassung einlagern |
| 13 | VLC und Prüfung | die sechs Jars aus FMediaPlayer nach `lib/`; VLC selbst kommt vom Rechner und steht im Umgebungscheck; der Abspieler liegt hinter einer Schnittstelle – SmokeTest mit Probe-Abspieler, die Checks spielen wirklich, stumm |

Festlegungen: Ton läuft über VLC mit derselben Leiste, ohne Wellenform. Ohne VLC gehen Bild und Dokument; Film und Ton bieten „Extern öffnen“. Adressen nur mit `http` und `https`, mit Zeitgrenze; Bild und Dokument holt das Studio selbst. Der Betrachter liest nur – die einzige Ausnahme wird das Einlagern eines Standbilds (D3). ORD_Studio und FMediaPlayer bleiben unberührt. Studio 0.6.0 mit D1, 0.7.0 mit D2, 0.8.0 mit D3. Je Teilstufe ein `SmokeTest` und ein `Check` mit eigener Mediatabelle; an `ERKLAERVIDEO` ändert keine Prüfklasse etwas.

Was FMediaPlayer mitbringt (gelesen am 25.12.2026): vlcj 4.7.3, vlcj-natives 4.7.0, jna 5.15.0, jna-platform 5.12.0, slf4j-api 1.7.36 und slf4j-nop-stub, zusammen 3,9 MB, Java 21. Sein Videobild ist eine schwergewichtige AWT-Fläche (`EmbeddedMediaPlayerComponent`); vlcj 4.7.3 kann die Bilder auch an das Programm liefern und Medien aus einer eigenen, springbaren Quelle lesen – darauf bauen die Entscheidungen 4 und 5.

Was D1 daraus gemacht hat – der Betrachter für Bild und Dokument, „Speichern unter …“, „Extern öffnen“, das Vorschaubild, und warum `ORDX_Engine.jar` dazugekommen ist –, steht in [pruefung/D1.md](pruefung/D1.md).

Was D2 daraus gemacht hat, steht in [pruefung/D2.md](pruefung/D2.md). Drei Dinge weichen vom Plan ab oder kamen dazu:

- **Vier Jars statt sechs** (zu Entscheidung 13): vlcj 4.7.3 braucht die beiden slf4j-Jars nicht.
- **vlcj bleibt außerhalb des Repos** (Festlegung vom 25.12.2026): `.gitignore` schließt `lib/vlcj-*.jar` aus, die `README.md` nennt die Bezugsquelle. Ein Klon baut ohne die beiden Jars nicht; ein gebautes Studio läuft ohne sie und zeigt für Film und Ton die Karte.
- **Der Zerleger `avformat`** (zu Entscheidung 5): Ströme aus der Datenbank öffnet das Studio mit `:demux=avformat,any`, weil VLCs eigene Zerleger an einem solchen Strom bei manchen Dateien keine brauchbare Zeit melden (MP4 mit nur einer Spur, AVI, MPEG-TS, OGG).

Die Probe zu Entscheidung 4 trägt: 30,0 von 30 Bildern je Sekunde bei 1920 × 1080 am Rechner des Studios (`D2Check`, 25.12.2026). Es bleibt bei der leichtgewichtigen Fläche.

Was D3 daraus gemacht hat, steht in [pruefung/D3.md](pruefung/D3.md). Festgelegt dabei: Die „Auswahl in der Leiste“ aus Entscheidung 11 ist die Wahl der Fassung oben im Reiter; eine Untertitelzeile steht bis zur nächsten, höchstens zehn Sekunden; das Plakat ist die Fassung, die auch die Bibliothek als Vorschaubild nimmt; ein eingelagertes Standbild heißt „Standbild“ und die Stelle. Beim Wechsel aus der Pause startet der Abspieler stumm, bis das Bild der Stelle da ist, und hält dann an.

## Entscheidungen zu Stufe E (25.12.2026)

Alle fünfzehn wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Ablauf | erst E0, eine Bausteinprüfung an der Datenbank (nur die Prüfklasse `E0Check`), dann E1 bis E3 |
| 2 | Was durchsucht wird | je Medium ein Suchdokument aus Kennung, Titel, Schlagworten, den textartigen eigenen Spalten und allen Abschnitten der Textdatei; jeder Teil ist ein eigener Bereich |
| 3 | Wie das Suchdokument entsteht | eine Prozedur baut es beim Indizieren (`USER_DATASTORE`); ein Trigger meldet Änderungen an Titel, Schlagworten und eigenen Spalten |
| 4 | Stelle im Film | ein zweiter Index auf dem Text der Marken; ein Treffer dort hat seine Sekunde |
| 5 | Sprache | eine auf Deutsch eingestellte Zerlegung für alle Mediatabellen: Groß und klein egal, Umlaut gleich ae, Wortstamm, zusammengesetzte Wörter |
| 6 | Nachführen | beim Commit (`SYNC (ON COMMIT)`); Fehler zeigt das Studio aus der Fehlersicht von Oracle Text |
| 7 | Wer den Index anlegt | der Generator, für jede Mediatabelle; dafür gibt SYSTEM `EXECUTE` auf `CTXSYS.CTX_DDL` direkt an MEDIADB – der Nachtrag hat einen SYSTEM-Teil |
| 8 | Suchzeile | eine Zeile ohne Syntax, das Studio baut die Stufenfolge (Wortfolge, alle Worte, Wortstamm, ähnlich); Anführungszeichen, Minus, Pillen für den Bereich; dazu der Schalter „Oracle-Text-Ausdruck“ |
| 9 | Umfang | alle Mediatabellen in einer Liste nach Bewertung, mit einer Pille je Tabelle |
| 10 | Treffer | Vorschaubild, Titel, Bewertung, Textausschnitt mit hervorgehobenen Worten; darunter die passenden Marken mit Zeit – ein Klick öffnet den Betrachter an dieser Sekunde; „In der Bibliothek zeigen“ |
| 11 | Indexpflege | eine Standanzeige im Modul Suche (Dokumente, ausstehend, Fehler) mit „Abgleichen“, „Optimieren“, „Neu aufbauen“; alles Tiefere bleibt in CTX Studio |
| 12 | Eigenschaften ablegen | je Fassung die ganze Antwort von ORDX als JSON, dazu wann und von wem gelesen; die Sicht `x_fassung_v` zeigt die wichtigen Werte als Spalten |
| 13 | Wann gelesen wird | selbsttätig in der Datenbank beim Anlegen oder Ändern einer Fassung (BLOB, BFILE), wenn ORDX erreichbar ist; bei Adressen und ohne ORDX liest das Studio mit derselben Engine; „Nachlesen“ für den Bestand |
| 14 | Wo die Eigenschaften wirken | Anzeige je Fassung in Bibliothek und Betrachter; in der Suche Filter nach Art, Dauer, Bildgröße und Format, mit oder ohne Suchwort |
| 15 | `ORDX_FORMATE` | verzichtet – die Sicht wird nicht gebraucht |

Teilstufen: **E0** Bausteinprüfung (Schema 0.4.1, Studio 0.8.0) · **E1** Paket `MDB_SUCHE`, Indizes, Generator, Nachtrag, Dienst im Studio (Schema 0.5.0, Studio 0.9.0) · **E2** Modul Suche (Alt+5) und der Sprung in den Betrachter (Studio 0.10.0) · **E3** Eigenschaften über ORDX und die Filter (Schema 0.5.1, Studio 0.11.0).

Festlegungen: Die Filterzeile der Bibliothek bleibt, wie sie ist. Die Suche liest nur. Der Betrachter bekommt „Öffnen an einer Stelle“. Wird eine Mediatabelle gelöscht, verschwinden Index, Einstellungen und Prozedur mit; „Nichts geblieben“ prüft das. Prüfklassen arbeiten an eigenen Tabellen; `ERKLAERVIDEO` bekommt Index und neue Spalten nur durch den Nachtrag, Inhalt und letzte Änderung bleiben. Eigenschaften überschreiben nichts Eingegebenes, und ein Lesefehler verhindert nie das Speichern.

Was E0 an der Datenbank ausprobiert hat und was dabei herauskam, steht in [pruefung/E0.md](pruefung/E0.md). Die Entscheidungen 3 und 7 haben sich bestätigt. Entscheidung 5 gilt mit einer Abweichung: Oracle Text zerlegt zusammengesetzte Wörter hier mit keiner Einstellung; stattdessen sucht das Studio in einer letzten Stufe nach Wortteilen.

Was E1 daraus gemacht hat, steht in [pruefung/E1.md](pruefung/E1.md). Festgelegt dabei: Der Index der Medien hängt an der Spalte `KENNUNG` (nur als Anker, nie leer, keine neue Spalte); die Einstellungen der Suche sind für alle Mediatabellen dieselben (`MDB_DOKUMENT`, `MDB_BEREICHE`, `MDB_LEXER`, `MDB_WORTLISTE`, keine Stoppwörter); der Trigger feuert bei jeder Änderung der Zeile; die Kopfzeilen der Textdatei bilden den Bereich `KOPF`; die Stufenfolge ist Wortfolge, alle Worte, Wortstamm, ähnlich, Wortteil. Fehler der Suche meldet das Schema als ORA-20933.

Was E2 daraus gemacht hat, steht in [pruefung/E2.md](pruefung/E2.md). Festgelegt dabei: Das Modul fragt beim Verbinden nichts und liest Katalog und Stand erst, wenn es gezeigt wird; gesucht wird immer in allen Mediatabellen mit bereitem Index, die Pille einer Mediatabelle filtert nur; ein Wechsel des Bereichs sucht neu; Stellen gibt es ohne Bereich und bei „Kapitel“ und „Gesprochener Text“; ein Klick auf eine Stelle öffnet und spielt ab dort, ein offener Reiter springt; die Pflege gilt für die gewählte Mediatabelle. Entschieden am 25.12.2026: Das Suchdokument bleibt, wie es ist. Der Textausschnitt eines Treffers ist dadurch manchmal unruhig (Kennung, Titel, Dateinamen aus den Kopfzeilen); der Vorschlag, den Bereich `KOPF` auf die Zeilen mit Text zu beschränken, ist verworfen.

Was E3 daraus gemacht hat, steht in [pruefung/E3.md](pruefung/E3.md). Festgelegt dabei: Die Eigenschaften stehen als JSON an der Fassung (`EIGENSCHAFTEN`, `EIG_GELESEN_AM`, `EIG_GELESEN_VON`); die Datenbank liest BLOB und BFILE über ORDX, dynamisch gerufen, das Studio liest Adressen und alles, wenn ORDX fehlt; gelesen heißt Status OK oder WARNUNG; Eigenschaften schreiben ändert weder `geaendert_am` der Fassung noch das Medium; der Filter „Art“ ist die Art des Mediums, Dauer, Bildgröße und Format müssen an einer gelesenen Fassung zusammen stimmen; ein Filter allein zeigt die Medien ohne Suchwort. Neu: ORA-20934, `mdb_tabellen.nachruesten`. Nachgezogen mit Studio 0.11.1: Das Blatt „Fassungen“ der Bibliothek ist ein Stapel in einer Rollfläche wie das Blatt „Kern“ – Schalter, Tabelle und Felder untereinander, und wenn die Höhe nicht reicht, rollt das Blatt als Ganzes; die Schalterzeilen im Kopf des Mediums brechen um. Die Bilder der Prüfklassen entstehen auch in der Größe eines Laptop-Bildschirms (1426 × 640), nicht nur in 1600 × 900.

## Entscheidungen zu Stufe F (25.12.2026)

Alle 22 wie empfohlen („Alle A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Teilstufen | F1 Abgleich, F2 Umlagern, F3 Dashboard; keine Bausteinprüfung vorab – binär schreiben, Dateigröße lesen und Datei entfernen nutzt das Schema schon |
| 2 | Wer den Ordner auflistet | das Studio, mit dem Pfad aus dem Katalog; vorher prüft es an Probedateien, dass es denselben Ordner sieht wie die Datenbank |
| 3 | Was geprüft wird | zweierlei: die Verweise ganz in der Datenbank (Datei da, Größe gleich) und der Ordner im Studio (Dateien, die keiner kennt) |
| 4 | Woran „geändert“ erkannt wird | Mediendateien an der Größe, SHA-256 nur auf Wunsch („Gründlich“); Textdateien immer mit SHA-256 |
| 5 | Quelle und Mediatabelle | die Zuordnung steht im Katalog; der Nachtrag füllt sie aus dem Bestand |
| 6 | Neue Textdateien | über den vorhandenen Lader mit Ladeprotokoll, nach Vorschau mit Wahl je Datei |
| 7 | Neue Mediendateien ohne Textdatei | je Datei ein Medium als Verweis (Kennung Quelle/Dateiname, Titel aus dem Namen, Art aus der Endung), nach Vorschau mit Wahl je Datei |
| 8 | Geänderte Dateien | auf Knopfdruck: Textdatei neu laden; bei Mediendateien Größe, SHA-256 und Eigenschaften neu lesen |
| 9 | Fehlende Dateien | nur melden, mit Sprung in die Bibliothek; der Abgleich löscht nichts |
| 10 | Unterordner | bleibt flach: ein Ordner ist eine Quelle; Unterordner nennt der Abgleich als Hinweis |
| 11 | Adressen | auf Wunsch prüft das Studio, ob jede Adresse antwortet und die Größe stimmt |
| 12 | Ergebnis merken | je Abgleich eine Zeile mit den Zahlen, für das Dashboard |
| 13 | Richtungen des Umlagerns | Verweis → eingelagert, eingelagert → Verweis (in eine Schreib-Quelle), Adresse → eingelagert oder Verweis; nach „Adresse“ nicht |
| 14 | Was sich beim Umlagern ändert | dieselbe Fassung wechselt die Speicherart; Nummer, Marken und Eigenschaften bleiben. SHA-256 muss vorher und nachher gleich sein, sonst bleibt alles beim Alten |
| 15 | Was mit dem Alten geschieht | Dateien bleiben immer liegen; der eingelagerte Inhalt wird erst geleert, wenn die geschriebene Datei gelesen und verglichen ist |
| 16 | Dateiname beim Auslagern | der Dateiname der Fassung; liegt dort schon eine Datei mit gleichem Inhalt, wird nur verwiesen, bei anderem Inhalt abgebrochen. Überschrieben wird nie |
| 17 | Einzeln oder gesammelt | beides: einzeln im Blatt „Fassungen“, gesammelt im Modul Abgleich als Lauf mit Fortschritt und Protokoll, je Fassung eine eigene Transaktion |
| 18 | Aufbau des Dashboards | nach dem Dashboard von ORD_Studio, als Kopie: Reiter Übersicht, Bestand, Speicher, Läufe, Zustand; gelesen wird beim Öffnen und mit F5; ein Klick führt in Bibliothek, Suche oder Abgleich |
| 19 | Woher die Zahlen kommen | ein Paket in der Datenbank rechnet über alle Mediatabellen des Katalogs; das Studio zeigt nur |
| 20 | Verlauf | kein Schnappschuss: Zuwachs aus „angelegt am“, Läufe aus den Protokollen |
| 21 | Bericht | „Stand des Bestands“ als Markdown, wie in ORD_Studio |
| 22 | Startseite | bleibt, wie sie ist |

Teilstufen: **F1** Abgleich (Schema 0.6.0, Studio 0.12.0) · **F2** Umlagern (Schema 0.6.1, Studio 0.13.0) · **F3** Dashboard (Schema 0.6.2, Studio 0.14.0).

Festlegungen: Die Regeln stehen in Paketen der Datenbank, das Studio ruft nur auf. Jede Teilstufe bringt ihren Nachtrag als Skript; die Probedaten bleiben. Die Prüfklassen arbeiten mit eigenen Tabellen und eigenen Dateien in `MEDIEN`; `ERKLAERVIDEO` ändert nur der Nachtrag. Die Prüfbilder entstehen auch in 1426 × 640. ORD_Studio bleibt unberührt.

Was F1 daraus gemacht hat, steht in [pruefung/F1.md](pruefung/F1.md). Festgelegt dabei: Neben den Zahlen jedes Laufs stehen die Befunde des letzten Laufs je Mediatabelle und Quelle in der Datenbank; eine Quelle, die Medien der Tabelle benutzen, gehört immer dazu; Neues und Geändertes ist vorgewählt; Befunde sind Unverändert, Geändert, Fehlt, Neu, Zur Textdatei, Eingelagert und Hinweis; mit der Mediatabelle gehen Zuordnung und Abgleiche.

Was F2 daraus gemacht hat, steht in [pruefung/F2.md](pruefung/F2.md). Festgelegt dabei: Jedes Umlagern hinterlässt eine Zeile in `MDB_UMLAGERUNG` – auch ein gescheitertes, dann in eigener Transaktion mit dem Grund. Eine Datei, die ein Aufruf selbst geschrieben hat und die dann nicht stimmt oder nicht gebraucht wird, nimmt er zurück; sonst entfernt das Umlagern keine Datei. Auch ein Verweis, den die Textdatei des Mediums nennt, lässt sich einlagern: Der Lader lässt eine Fassung, die nicht mehr BFILE ist, wie sie ist (so steht es seit A3 in `MDB_LADEN`). Ausgelagert wird unter dem Dateinamen der Fassung; einzeln, in der Bibliothek, lässt sich ein anderer nennen – der Ausweg, wenn dort schon eine andere Datei so heißt. Den Inhalt einer Adresse holt das Studio und reicht ihn der Datenbank. Das Modul „Abgleich“ hat zwei Blätter, „Abgleich“ und „Umlagern“. In der Bibliothek steht „Eigenschaften nachlesen …“ (bisher „Alle nachlesen …“ im Blatt „Fassungen“) jetzt im Kopf, weil es der ganzen Mediatabelle gilt; an seiner Stelle steht „Umlagern …“. Aus dem ersten Lauf an der Datenbank (Stand `F2-2`): Ein Paket, das im Fehlerzweig noch etwas aufruft, hält vorher Nummer und Meldung fest und reicht eigene Fehler mit beidem ausdrücklich neu weiter – ein bloßes `RAISE` verliert in 21c die Nummer, sobald dazwischen ein Unterprogramm einen anderen Fehler abgefangen hat.

Was F3 daraus gemacht hat, steht in [pruefung/F3.md](pruefung/F3.md). Festgelegt dabei: Das Paket `MDB_DASHBOARD` liest nur; je Frage gibt es eine Funktion mit einem Zeiger als Ergebnis, und das Studio ruft jede für sich – scheitert eine, gelten die übrigen. „Offen“ ist nachzählbar: In jedem der sieben Bereiche des Zustands stehen so viele Zeilen, wie zum Ganzen fehlen. Der belegte Platz kommt aus den Segmenten des Schemas und geht ohne Rest auf. Ein Abgleich, dem Dateien fehlen, ist kein Lauf mit Fehlern. F5 liest das Dashboard neu, wenn es vorn ist, sonst wie bisher die Startseite. Die Werte in `Version.java` sind keine Festwerte für den Übersetzer mehr. Ein neues Schema-Objekt prüft der Nachtrag, indem er es einmal benutzt.

## Offene Punkte

1. **Ordner auflisten (Stufe F):** Die Datenbank kann einen Ordner nicht auflisten. Der Lader bekommt die Dateinamen genannt (Entscheidung 1 zu A3); für den Abgleich mit den Ordnern nennt sie das Studio, das auf demselben Rechner läuft. Erledigt mit Entscheidung 2 zu Stufe F.
2. **Unterordner einer Quelle:** `MDB_DATEI` nimmt vorerst nur Dateinamen ohne Ordneranteil. Entschieden mit Nummer 10 zu Stufe F: Es bleibt dabei – ein Ordner ist eine Quelle.
3. **Git:** Repo [Daniel40810/MediaDB_Studio](https://github.com/Daniel40810/MediaDB_Studio), öffentlich, Zweig `main`. Die URL-Probe aus A3 zeigt auf `medien/standbilder` in diesem Repo.
4. **FMediaPlayer** war für D2 nur lesend eingebunden: Von dort kommen vier Jars und, als Kopie, die Bedienleiste. Für D3 wird er nicht mehr gebraucht.
5. **`ORDX_FORMATE`:** Dieses eine Recht kann SYSTEM nicht weitergeben (ORA-01720); MEDIADB hat 11 von 12 ORDX-Rechten. Erledigt mit Entscheidung 15 zu Stufe E: Die Sicht wird nicht gebraucht.
6. **Lizenz von vlcj:** vlcj steht unter der GPL, Version 3. Festgelegt am 25.12.2026: Die beiden Jars von vlcj liegen nicht im Repo (`.gitignore`), die `README.md` weist darauf hin. Offen bleibt die `.exe`: Das Ziel `exe` packt vlcj ein, wenn es in `lib/` liegt – wer sie weitergibt, gibt vlcj mit weiter. Soll das Studio je anders als unter der GPL weitergegeben werden, braucht es eine kommerzielle Lizenz von Caprica Software oder einen anderen Weg der Wiedergabe.
