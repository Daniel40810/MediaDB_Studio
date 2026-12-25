<p align="center">
  <img src="docs/bilder/banner.png" width="100%" alt="MediaDB_Studio: Bilder, Ton, Filme und Dokumente in Oracle – als BLOB in der Datenbank, als BFILE auf der Platte oder als URL im Netz">
</p>

<p align="center">
  <img alt="Studio 0.14.9" src="https://img.shields.io/badge/Studio-0.14.9-DDB45C?style=for-the-badge">
  <img alt="Schema 0.6.2" src="https://img.shields.io/badge/Schema-0.6.2-C23B3F?style=for-the-badge">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-DE9150?style=for-the-badge&logo=openjdk&logoColor=white">
  <img alt="Oracle Database 21c" src="https://img.shields.io/badge/Oracle%20Database-21c-8B0024?style=for-the-badge">
  <img alt="Oracle Text" src="https://img.shields.io/badge/Oracle%20Text-Volltext-12B48C?style=for-the-badge">
  <img alt="Wiedergabe über VLC" src="https://img.shields.io/badge/VLC-Wiedergabe-F0722E?style=for-the-badge&logo=vlcmediaplayer&logoColor=white">
  <img alt="Swing im F-Style" src="https://img.shields.io/badge/Swing-F--Style-1F8E95?style=for-the-badge">
</p>

<p align="center">
  <a href="#was-drin-ist">Was drin ist</a> ·
  <a href="#ein-medium-drei-orte">Drei Orte</a> ·
  <a href="#rundgang">Rundgang</a> ·
  <a href="#videos">Videos</a> ·
  <a href="#die-textdatei">Textdatei</a> ·
  <a href="#schnellstart">Schnellstart</a> ·
  <a href="#tasten">Tasten</a> ·
  <a href="#bibliotheken">Bibliotheken</a> ·
  <a href="#aufbau">Aufbau</a> ·
  <a href="#prüfen">Prüfen</a> ·
  <a href="#grenzen">Grenzen</a>
</p>

**MediaDB_Studio** verwaltet Mediendateien in Oracle: Bilder, Ton, Filme und Dokumente, jede mit einer Beschreibung als
Textdatei. Es legt die Tabellen dafür an, pflegt die Datensätze, zeigt und spielt die Medien ab und findet im Volltext
die Stelle, an der ein Wort im Film gesprochen wird. Ein Klick darauf, und der Film läuft ab dort.

<p align="center">
  <img src="docs/bilder/betrachter.png" width="94%" alt="Der Betrachter spielt ein Erklärvideo, rechts stehen die Kapitel als Sprungmarken">
</p>

## Was drin ist

| | Modul | Was es kann |
|:-:|---|---|
| <img src="docs/bilder/glyphen/start.png" width="36"> | **Start** | Kennzahlen und Umgebungscheck: Java, VLC, Schema, Quellen, Oracle Text, ORDX |
| <img src="docs/bilder/glyphen/mediatabellen.png" width="36"> | **Mediatabellen** | eigene Tabellen per Assistent: Name, eigene Spalten, DDL-Vorschau, Anlegen; mit DDL-Protokoll |
| <img src="docs/bilder/glyphen/bibliothek.png" width="36"> | **Bibliothek** | Medien anlegen, ändern, löschen; mehrere Fassungen je Medium; Editor für die Textdatei |
| <img src="docs/bilder/glyphen/betrachter.png" width="36"> | **Betrachter** | Bild, PDF, Text, CSV, HTML und XML; Film und Ton über VLC, mit Kapiteln, Untertiteln und Standbild |
| <img src="docs/bilder/glyphen/suche.png" width="36"> | **Suche** | Volltext über alle Mediatabellen, Filter nach Art, Dauer, Bildgröße und Format, Sprung an die Stelle im Film |
| <img src="docs/bilder/glyphen/abgleich.png" width="36"> | **Abgleich** | Ordner gegen Datenbank: neu, geändert, fehlt; Fassungen zwischen Platte und Datenbank umlagern |
| <img src="docs/bilder/glyphen/dashboard.png" width="36"> | **Dashboard** | Bestand, Speicher, Läufe und Zustand; der ganze Stand als Markdown-Bericht |
| <img src="docs/bilder/glyphen/protokoll.png" width="36"> | **Protokoll** | jede Anweisung an Oracle mit Zeit, Dauer und Bindewerten, als SQL-Skript speicherbar |

## Ein Medium, drei Orte

Ein Medium hat eine Beschreibung und beliebig viele **Fassungen**, etwa den Film mit Stimme, den Film ohne Stimme und ein
Standbild. Jede Fassung liegt dort, wo es für sie passt:

| | Speicherart | Wo die Datei liegt | Gut für |
|:-:|---|---|---|
| 🟢 | **BLOB** · eingelagert | in der Tabelle selbst | Standbilder, Kleines, alles, was mit der Datenbank gesichert werden soll |
| 🔵 | **BFILE** · Verweis | auf der Platte des Datenbankservers | große Filme, die in ihrem Ordner bleiben |
| 🟠 | **URL** · Adresse | im Netz | was anderswo gepflegt wird |

```mermaid
flowchart LR
    T["📄 Textdatei<br/>Titel, Schlagworte,<br/>Kapitel, gesprochener Text"]
    M(["🎬 Medium"])
    A["Fassung<br/>Original"]
    B["Fassung<br/>Ohne Stimme"]
    C["Fassung<br/>Standbild"]
    D["Fassung<br/>Standbild im Netz"]
    P[("BFILE<br/>Ordner")]
    K[("BLOB<br/>Tabelle")]
    U(("URL<br/>Netz"))
    S{{"🔎 Oracle Text"}}
    O{{"🧭 ORDX<br/>Format, Maße, Dauer"}}

    T --> M
    M --> A & B & C & D
    A --> P
    B --> P
    C --> K
    D --> U
    P <-. "umlagern" .-> K
    U -. "hereinholen" .-> K
    T --> S
    A -.-> O

    classDef text fill:#2B3E57,stroke:#DDB45C,color:#F4EBD6
    classDef medium fill:#C23B3F,stroke:#F1D58A,color:#FFFFFF
    classDef fassung fill:#1B3348,stroke:#5A7894,color:#F4EBD6
    classDef bfile fill:#1F5FA8,stroke:#3C92F0,color:#FFFFFF
    classDef blob fill:#0C7D62,stroke:#12B48C,color:#FFFFFF
    classDef url fill:#B4501B,stroke:#F0722E,color:#FFFFFF
    classDef werkzeug fill:#4A3A6B,stroke:#A48BD6,color:#FFFFFF
    class T text
    class M medium
    class A,B,C,D fassung
    class P bfile
    class K blob
    class U url
    class S,O werkzeug
```

Umlagern ändert nur den Ort. Nummer, Marken und Eigenschaften der Fassung bleiben, und die SHA-256 wird vorher
verglichen. Dateien auf der Platte bleiben liegen, überschrieben wird nie.

## Rundgang

<table>
<tr>
<td width="50%" valign="top"><img src="docs/bilder/bibliothek.png" alt="Bibliothek mit Liste und Detailblatt"><br><sub><b>Bibliothek</b> – links die Medien einer Tabelle, rechts Vorschau, Kern, Fassungen, Marken und Text</sub></td>
<td width="50%" valign="top"><img src="docs/bilder/suche.png" alt="Suche nach dem Wort Hafen"><br><sub><b>Suche</b> – Treffer mit markiertem Ausschnitt; die Zeiten führen in den Film</sub></td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/bilder/abgleich.png" alt="Abgleich der Ordner mit der Mediatabelle"><br><sub><b>Abgleich</b> – was im Ordner liegt und was die Datenbank kennt; gelöscht wird dabei nichts</sub></td>
<td width="50%" valign="top"><img src="docs/bilder/umlagern.png" alt="Umlagern der Fassungen"><br><sub><b>Umlagern</b> – Fassungen einlagern oder als Datei auslagern, mit Protokoll</sub></td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/bilder/speicher.png" alt="Dashboard, Reiter Speicher"><br><sub><b>Dashboard · Speicher</b> – Platz in der Datenbank und in den Ordnern, die größten Fassungen</sub></td>
<td width="50%" valign="top"><img src="docs/bilder/zustand.png" alt="Dashboard, Reiter Zustand"><br><sub><b>Dashboard · Zustand</b> – sieben Bereiche; was offen ist, führt mit einem Klick dorthin</sub></td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/bilder/mediatabellen.png" alt="Mediatabellen mit eigenen Spalten"><br><sub><b>Mediatabellen</b> – ein fester Kern und die Spalten, die du dazu brauchst</sub></td>
<td width="50%" valign="top"><img src="docs/bilder/themen.png" alt="Das Dashboard in den Themen Nautik und Labor"><br><sub><b>Zwei Themen</b> – links Nautik, rechts Labor; <kbd>Strg</kbd>+<kbd>T</kbd> wechselt</sub></td>
</tr>
</table>

> [!NOTE]
> Die Bilder zeigen die Probedaten: 40 Erklärvideos aus vier Projekten, 121 Fassungen, 691 Sprungmarken, 1,26 GB.
> Gemalt sind sie in der Prüfumgebung ohne Datenbank, mit den Texten, Bildern und Dateigrößen dieser Videos.

## Videos

Zehn kurze Erklärvideos in drei Staffeln, zusammen 10:42 Minuten: deutsche Stimme, Untertitel im Bild, leise Musik.
Gefilmt ist das echte Studio. Was nachgespielt ist, steht in der Textdatei unter „Nachweise“.

<p align="center">
  <img src="docs/bilder/videos.png" width="100%" alt="Drei Bilder aus den Videos: ein Film im Betrachter, ein Foto vom Leuchtturm und der Reiter Speicher im Dashboard">
</p>

| Staffel | Folge | Video | Was es zeigt | Dauer | Auch als |
|---|:-:|---|---|:-:|---|
| **1**&nbsp;·&nbsp;Einstieg | E01 | [**Rundgang**](docs/videos/e01_mediadb_rundgang.mp4) | verbinden und einmal durch alle sieben Module | 1:07 | [ohne&nbsp;Stimme](docs/videos/e01_mediadb_rundgang_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e01_mediadb_rundgang.txt) |
| | E02 | [**Filme ansehen**](docs/videos/e02_mediadb_filme_ansehen.mp4) | abspielen, zu Kapiteln und Sätzen springen, Fassung, Tempo, Vollbild, Standbild | 1:02 | [ohne&nbsp;Stimme](docs/videos/e02_mediadb_filme_ansehen_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e02_mediadb_filme_ansehen.txt) |
| | E03 | [**Suchen**](docs/videos/e03_mediadb_suchen.mp4) | ein Wort in allen Medien finden und an die Stelle im Film springen; Bereich und Filter | 1:02 | [ohne&nbsp;Stimme](docs/videos/e03_mediadb_suchen_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e03_mediadb_suchen.txt) |
| **2**&nbsp;·&nbsp;Arbeiten | E04 | [**Mediatabelle anlegen**](docs/videos/e04_mediadb_mediatabelle_anlegen.mp4) | eine eigene Mediatabelle mit dem Assistenten: Name, Spalten, Vorschau | 1:03 | [ohne&nbsp;Stimme](docs/videos/e04_mediadb_mediatabelle_anlegen_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e04_mediadb_mediatabelle_anlegen.txt) |
| | E05 | [**Medien anlegen**](docs/videos/e05_mediadb_medien_anlegen.mp4) | einlagern, verweisen, eine Adresse als zweite Fassung; ändern und löschen | 1:14 | [ohne&nbsp;Stimme](docs/videos/e05_mediadb_medien_anlegen_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e05_mediadb_medien_anlegen.txt) |
| | E06 | [**Die Textdatei**](docs/videos/e06_mediadb_textdatei.mp4) | die Beschreibung zum Medium; wie aus ihr Sprungmarken werden | 1:04 | [ohne&nbsp;Stimme](docs/videos/e06_mediadb_textdatei_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e06_mediadb_textdatei.txt) |
| | E07 | [**Bilder und Dokumente**](docs/videos/e07_mediadb_bilder_dokumente.mp4) | Foto, PDF, CSV und XML im Betrachter; aus der Datenbank speichern | 1:03 | [ohne&nbsp;Stimme](docs/videos/e07_mediadb_bilder_dokumente_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e07_mediadb_bilder_dokumente.txt) |
| **3**&nbsp;·&nbsp;Vertiefen | E08 | [**Abgleich**](docs/videos/e08_mediadb_abgleich.mp4) | Ordner gegen Datenbank: neu, geändert, fehlt; laden und auffrischen | 1:01 | [ohne&nbsp;Stimme](docs/videos/e08_mediadb_abgleich_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e08_mediadb_abgleich.txt) |
| | E09 | [**Umlagern**](docs/videos/e09_mediadb_umlagern.mp4) | Fassungen in die Datenbank holen und wieder als Datei ausgeben, mit Protokoll | 1:05 | [ohne&nbsp;Stimme](docs/videos/e09_mediadb_umlagern_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e09_mediadb_umlagern.txt) |
| | E10 | [**Dashboard**](docs/videos/e10_mediadb_dashboard.mp4) | Bestand, Speicher, Läufe, Zustand und der Bericht als Datei | 1:01 | [ohne&nbsp;Stimme](docs/videos/e10_mediadb_dashboard_ohne_stimme.mp4)&nbsp;·&nbsp;[Text](docs/videos/e10_mediadb_dashboard.txt) |

Auf GitHub führt der Link zur Seite der Datei, von dort lässt sich das Video herunterladen. Die Textdateien sind so
aufgebaut, wie das Studio sie liest; Größen und Prüfsummen aller Dateien stehen in [`videos.json`](docs/videos/videos.json).
Wie die Videos entstehen, steht in [`tools/erklaervideos`](tools/erklaervideos/README.md).

## Die Textdatei

Neben jedem Medium kann eine Textdatei liegen. Das Studio liest sie, schreibt sie und macht aus ihr alles Weitere: den
Datensatz, die Sprungmarken und das, was die Volltextsuche findet. Ein Auszug:

```yaml
KENNUNG: E01
TITEL: Rundgang
REIHE: CTX Studio - Erklärvideos
DATEI: e01_ctx_rundgang.mp4
DATEI_OHNE_STIMME: e01_ctx_rundgang_ohne_stimme.mp4
SPRACHE: de
SCHLAGWORTE: Oracle Text, CTXSYS, Verbinden, Profil, Startseite

== KURZBESCHREIBUNG ==
Das Video verbindet CTX Studio mit der Datenbank, erklärt die Startseite …

== KAPITEL ==
0:00  Vorspann
0:08  Verbinden
0:20  Indizieren

== GESPROCHENER TEXT ==
0:31  Im Query-Labor suchst du in deinen Texten.
0:39  Der Thesaurus kennt verwandte Wörter, hier als Netz.
```

Aus `KAPITEL` und `GESPROCHENER TEXT` werden Sprungmarken und Untertitel. Welche Kopfzeilen und Abschnitte es gibt, steht
in [docs/KONZEPT.md](docs/KONZEPT.md#die-textdatei).

## Schnellstart

### 1 · Voraussetzungen

| Was | Wofür |
|---|---|
| **Java 21** | das Studio und die Prüfklassen |
| **NetBeans mit Ant** | Bauen, Starten, „Run File“ für die Prüfklassen |
| **Oracle 21c** mit Oracle Text | das Schema `MEDIADB` |
| **ORDX** in der Datenbank | liest Format, Maße und Dauer der Fassungen; fehlt es, liest das Studio selbst |
| **VLC**, 64 Bit | Wiedergabe von Film und Ton; das Studio nutzt das installierte VLC und bringt keines mit |

### 2 · Datenbank

Aus dem Projektordner, denn die Skripte rufen sich gegenseitig auf:

```sql
-- einmal als SYS: ein Recht für die SHA-256
sqlplus sys@pdborcl as sysdba
@db/einmalig_als_sys.sql

-- als SYSTEM: Tablespace, Benutzer, Verzeichnisobjekte, Pakete
sqlplus system@pdborcl
@db/install.sql

-- als MEDIADB: die Probedaten, 40 Erklärvideos aus vier Nachbarprojekten
sqlplus mediadb@pdborcl
@db/laden.sql
```

Die Filme der Probedaten liegen nicht in diesem Repo, sondern in `docs/videos` der Projekte ORD_Studio, CTX_Studio,
GeoTiffReader und Oracle_Developer. `install.sql` fragt nach dem Ordner, in dem diese Projekte nebeneinander liegen.

> [!WARNING]
> `install.sql` legt das Schema neu an. Ein vorhandener Benutzer `MEDIADB` wird mit allen Mediatabellen und eingelagerten
> Medien gelöscht. Das Skript fragt vorher nach. Dateien auf der Platte bleiben unberührt.

> [!TIP]
> Ein vorhandenes Schema ab 0.3.0 bringt `@db/nachtrag_0.6.2.sql` als MEDIADB auf den heutigen Stand, ohne etwas zu
> verlieren. Kommt es von vor 0.5.0, läuft vorher einmal `@db/nachtrag_0.5.0_system.sql` als SYSTEM.

### 3 · Bauen und starten

1. Die beiden Jars von vlcj nach `lib/` legen, siehe [Bibliotheken](#vlcj-liegt-nicht-im-repo). Ohne sie lässt sich das
   Projekt nicht übersetzen.
2. In NetBeans „Clean and Build“, dann <kbd>F6</kbd>. Hauptklasse: `com.dan.mediadbstudio.app.MediaDbStudio`.
3. „Verbinden …“: Ein Profil für MEDIADB an `localhost:1521/PDBORCL` ist vorbereitet.

Als Programm: im Fenster „Files“ Rechtsklick auf `build.xml` → *Run Target* → *Other Targets* → **`exe`**. Es entsteht
`exe/MediaDB_Studio` mit `MediaDB_Studio.exe` und eigener Java-Laufzeit. Der ganze Ordner gehört zusammen.

Einstellungen, Profile und Tagesprotokolle liegen in `~/.mediadbstudio`. Ein Passwort merkt sich das Studio nur auf
Wunsch und verschlüsselt mit Windows-DPAPI.

## Tasten

<table>
<tr><th align="left">Im Studio</th><th align="left">In der Wiedergabe</th></tr>
<tr>
<td valign="top">

| Taste | Wirkung |
|---|---|
| <kbd>Alt</kbd>+<kbd>1</kbd> … <kbd>7</kbd> | die sieben Module |
| <kbd>Alt</kbd>+<kbd>0</kbd> | Protokoll |
| <kbd>Strg</kbd>+<kbd>K</kbd> | Befehlspalette |
| <kbd>Strg</kbd>+<kbd>T</kbd> | Thema wechseln |
| <kbd>F5</kbd> | aktualisieren |
| <kbd>Strg</kbd>+<kbd>Umschalt</kbd>+<kbd>C</kbd> | verbinden |
| <kbd>Strg</kbd>+<kbd>Umschalt</kbd>+<kbd>E</kbd> | Protokoll als SQL-Skript |

</td>
<td valign="top">

| Taste | Wirkung |
|---|---|
| <kbd>Leertaste</kbd> | spielen, anhalten |
| <kbd>←</kbd> <kbd>→</kbd> | 5 Sekunden zurück, vor |
| <kbd>Bild↑</kbd> <kbd>Bild↓</kbd> | Kapitel zurück, vor |
| <kbd>L</kbd> | Sprungmarken ein, aus |
| <kbd>U</kbd> | Untertitel ein, aus |
| <kbd>Umschalt</kbd>+<kbd>S</kbd> | Standbild |
| <kbd>F11</kbd> | Vollbild |

</td>
</tr>
</table>

## Bibliotheken

Alle Bibliotheken liegen in `lib/` und stehen in `nbproject/project.properties` im Klassenpfad.

| Datei | Im Repo | Wofür |
|---|:-:|---|
| `FStyle.jar`, `Steuerhaus.jar` | ✅ | Oberfläche ([FStyle](https://github.com/Daniel40810/FStyle), [Steuerhaus](https://github.com/Daniel40810/Steuerhaus)) |
| `ojdbc11.jar` | ✅ | Verbindung zu Oracle |
| `ORDX_Engine.jar` | ✅ | Leser für Dokumente und PDF im Betrachter; liest die Eigenschaften von Fassungen, die die Datenbank nicht lesen kann (Adressen) |
| `jna-5.15.0.jar`, `jna-platform-5.12.0.jar` | ✅ | Zugang zu VLC (von vlcj gebraucht) |
| `vlcj-4.7.3.jar`, `vlcj-natives-4.7.0.jar` | ❌ | Wiedergabe über VLC |

### vlcj liegt nicht im Repo

vlcj und vlcj-natives stehen unter der GPL, Version 3 (so steht es in ihrer `pom.xml`). Die beiden Jars werden deshalb
nicht mit dem Repo verteilt: `.gitignore` schließt `lib/vlcj-*.jar` aus. Wer das Projekt klont, legt sie selbst nach `lib/`:

- `vlcj-4.7.3.jar` – Maven Central, `uk.co.caprica:vlcj:4.7.3`
- `vlcj-natives-4.7.0.jar` – Maven Central, `uk.co.caprica:vlcj-natives:4.7.0`

> [!IMPORTANT]
> - **Ohne die beiden Jars geht das Bauen nicht.** Die Klassen `Vlc` und `VlcAbspieler` im Paket `betrachter.wiedergabe`
>   brauchen vlcj zum Übersetzen.
> - **Ein gebautes Studio läuft auch ohne sie.** Der Betrachter zeigt für Film und Ton dann eine Karte mit dem Grund; Bild
>   und Dokument, „Speichern unter …“ und „Extern öffnen“ gehen weiter.
> - **Das Ziel `exe` nimmt vlcj mit**, wenn es in `lib/` liegt. Wer die `.exe` weitergibt, gibt vlcj mit weiter. Der Ordner
>   `exe/` steht ebenfalls in `.gitignore`.

Der Quelltext des Studios, der vlcj benutzt, liegt im Repo; ausgeschlossen sind nur die beiden Jars.

## Aufbau

Die Regeln stehen in der Datenbank, das Studio ruft sie auf. Zu jeder Mediatabelle gehören drei Tabellen (`X`,
`X_FASSUNG`, `X_MARKE`), ihre Sichten und zwei Text-Indizes; der Generator legt alles in einem Zug an.

| Ordner in `db/` | PL/SQL-Pakete | Aufgabe |
|---|---|---|
| `20_katalog` | `MDB_INFO`, `MDB_FEHLER`, `MDB_QUELLEN`, `MDB_DATEI` | Versionen, Fehlernummern, Quellen, Dateien lesen und schreiben |
| `30_generator` | `MDB_TABELLEN`, `MDB_SUCHE`, `MDB_EIGENSCHAFTEN` | Mediatabellen, Text-Indizes, Eigenschaften über ORDX |
| `40_lader` | `MDB_TEXT`, `MDB_LADEN` | Textdateien zerlegen und laden |
| `60_medien` | `MDB_MEDIEN` | Medien und Fassungen anlegen, ändern, löschen |
| `70_abgleich` | `MDB_ABGLEICH` | Ordner gegen Mediatabelle |
| `80_umlagern` | `MDB_UMLAGERN` | zwischen BFILE, BLOB und URL |
| `85_dashboard` | `MDB_DASHBOARD` | die Zahlen des Dashboards; liest nur |

Im Studio hat jedes Modul sein eigenes Paket unter `src/com/dan/mediadbstudio/`: `start`, `tabellen`, `bibliothek`,
`betrachter`, `suche`, `abgleich`, `dashboard`. Dazu kommen `verbindung` (Sitzung, Profile), `protokoll`, `dock` und
`oberflaeche`.

<details>
<summary><b>Die Stufen</b> – was wann dazukam, mit Bericht zu jeder Teilstufe</summary>
<br>

| Stufe | Inhalt | Berichte |
|:-:|---|---|
| **0** | Inventar: Dateien, Rechte, ORDX, Oracle Text, VLC | [0](docs/pruefung/0.md) |
| **A** | Schema, Tabellen-Generator, Lader und Probedaten | [A1](docs/pruefung/A1.md) · [A2](docs/pruefung/A2.md) · [A3](docs/pruefung/A3.md) |
| **B** | Hülle, Verbindung, Startseite, Mediatabellen | [B1](docs/pruefung/B1.md) · [B2](docs/pruefung/B2.md) |
| **C** | Bibliothek und Editor für die Textdatei | [C1](docs/pruefung/C1.md) · [C2](docs/pruefung/C2.md) · [C3](docs/pruefung/C3.md) |
| **D** | Betrachter, Film und Ton, Sprungmarken | [D1](docs/pruefung/D1.md) · [D2](docs/pruefung/D2.md) · [D3](docs/pruefung/D3.md) |
| **E** | Volltextsuche und Eigenschaften | [E0](docs/pruefung/E0.md) · [E1](docs/pruefung/E1.md) · [E2](docs/pruefung/E2.md) · [E3](docs/pruefung/E3.md) |
| **F** | Abgleich, Umlagern, Dashboard | [F1](docs/pruefung/F1.md) · [F2](docs/pruefung/F2.md) · [F3](docs/pruefung/F3.md) |

Alle Stufen sind abgeschlossen. Plan und Entscheidungen: [docs/KONZEPT.md](docs/KONZEPT.md).

</details>

## Prüfen

Zu jeder Stufe gibt es zwei Arten von Prüfklassen unter `test/`, beide mit „Run File“ (<kbd>Umschalt</kbd>+<kbd>F6</kbd>):

| Klasse | Braucht | Prüft |
|---|---|---|
| `…SmokeTest` | nichts | Dienste und Oberfläche gegen einen Stellvertreter der Datenbank |
| `…Check` | die Datenbank, als MEDIADB | dasselbe an Oracle; Mediatabellen, die ein Check anlegt, entfernt er wieder |

Protokolle, Bilder und Berichte der Läufe: [docs/pruefung/](docs/pruefung/).

## Grenzen

- **Ein Ordner ist eine Quelle.** Unterordner sieht der Abgleich nicht; er meldet sie als Hinweis.
- **Neue Dateien** findet der Abgleich nur, wenn das Studio den Ordner der Datenbank selbst sieht, also in der Regel auf
  demselben Rechner. Sonst prüft er nur die Verweise.
- **Bild und Dokument** holt der Betrachter bis 64 MB. Größeres lässt sich speichern oder extern öffnen.
- **Löschen** entfernt nur den Datensatz. Dateien auf der Platte räumst du selbst auf.
- **Windows:** Entwickelt und geprüft ist das Studio unter Windows, mit Oracle 21.3 auf demselben Rechner.
