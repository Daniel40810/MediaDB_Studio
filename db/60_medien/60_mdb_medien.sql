-- ===========================================================================
-- MEDIADB - Stufe C2 und C3 / 60: Paket MDB_MEDIEN, einzelne Medien und Fassungen
--
-- Was das Studio in der Bibliothek tut, tut es ueber dieses Paket
-- (Entscheidung 2 zu Stufe C):
--
--   Medium     anlegen, aendern, loeschen. Die Werte eigener Spalten werden
--              vorher mit wert() vorgemerkt - als Text, das Paket setzt sie nach
--              der Art der Spalte um (Zahl mit Punkt oder Komma, Datum
--              JJJJ-MM-TT oder TT.MM.JJJJ, Ja/Nein, Auswahl):
--                mdb_medien.wert('REIHE', 'Hafen');
--                id := mdb_medien.anlegen('FOTO', 'IMG_0001', 'Mole im Nebel');
--              Nach anlegen und aendern - auch nach einem Fehler - sind die
--              vorgemerkten Werte verbraucht.
--   Fassungen  als Verweis (BFILE), Adresse (URL) oder eingelagert (BLOB);
--              umbenennen, zur Hauptfassung machen, entfernen. Die erste
--              Fassung eines Mediums wird seine Hauptfassung.
--
-- Die Textdatei gewinnt (Entscheidung 10): Hat ein Medium eine Textdatei,
-- kommen Kern und eigene Spalten aus ihr und lassen sich hier nicht aendern
-- (ORA-20927). Nennt die Textdatei Dateien (Kopfzeilen DATEI...), gilt das
-- auch fuer seine Verweise und seine Hauptfassung. Eingelagerte Fassungen und
-- Adressen gehen immer, loeschen auch.
--
--   Textdatei  (seit C3, Entscheidungen 11 und 12) Der Text wird ueber die
--              Datenbank geschrieben und das Medium daraus neu geladen:
--                text_speichern  ersetzt die Textdatei eines Mediums; sie muss
--                                in einer Quelle zum Schreiben liegen
--                text_kopieren   legt von der Textdatei eine Kopie in einer
--                                Quelle zum Schreiben an und haengt das Medium um
--                text_anlegen    gibt einem Medium ohne Textdatei eine
--                text_vorschlag  der Text, der zu einem Medium ohne Textdatei passt
--              Scheitert das Laden, ist die Datei wieder, wie sie war.
--
-- Geloescht wird nur der Datensatz mit seinen Fassungen und Marken; Dateien
-- in den Ordnern bleiben (Entscheidung 9).
--
-- Kein COMMIT: der Aufrufer fasst zusammen, was zusammengehoert.
--
-- Fehler: ORA-20906 Angabe ungueltig, ORA-20910 Mediatabelle unbekannt,
-- ORA-20912 noch ein Entwurf, ORA-20915 Spalte unbekannt, ORA-20922 Wert passt
-- nicht zur Spalte, ORA-20923 Datei einer Fassung fehlt, ORA-20924 Medium
-- unbekannt, ORA-20925 Bezeichnung oder Adresse ungueltig, ORA-20926 Kennung
-- vergeben, ORA-20927 kommt aus der Textdatei, ORA-20928 Hauptfassung bleibt,
-- ORA-20929 Fassung unbekannt, ORA-20930 der Text gehoert zu einem anderen
-- Medium, ORA-20931 die Datei gibt es am Ziel schon, ORA-20932 keine oder schon
-- eine Textdatei; dazu die Fehler von MDB_DATEI (20901 bis 20906) und des Laders.
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 60 MEDIADB: Paket MDB_MEDIEN ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_medien AUTHID DEFINER AS

  -- Merkt den Wert einer eigenen Spalte fuer das naechste anlegen oder aendern
  -- vor. NULL leert die Spalte (nur bei aendern von Belang).
  PROCEDURE wert(p_spalte VARCHAR2, p_wert VARCHAR2);

  -- Verwirft die vorgemerkten Werte.
  PROCEDURE werte_verwerfen;

  -- Legt ein Medium ohne Textdatei an und nennt seinen Schluessel.
  -- Ohne p_art wird es SONSTIGES.
  FUNCTION anlegen(p_tabelle     VARCHAR2,
                   p_kennung     VARCHAR2,
                   p_titel       VARCHAR2,
                   p_art         VARCHAR2 DEFAULT NULL,
                   p_schlagworte VARCHAR2 DEFAULT NULL,
                   p_sprache     VARCHAR2 DEFAULT NULL,
                   p_dauer_ms    NUMBER   DEFAULT NULL) RETURN NUMBER;

  -- Setzt den Kern eines Mediums neu und dazu die vorgemerkten eigenen Spalten;
  -- eigene Spalten, die nicht vorgemerkt sind, bleiben. Ohne p_art bleibt die Art.
  PROCEDURE aendern(p_tabelle     VARCHAR2,
                    p_medium_id   NUMBER,
                    p_kennung     VARCHAR2,
                    p_titel       VARCHAR2,
                    p_art         VARCHAR2 DEFAULT NULL,
                    p_schlagworte VARCHAR2 DEFAULT NULL,
                    p_sprache     VARCHAR2 DEFAULT NULL,
                    p_dauer_ms    NUMBER   DEFAULT NULL);

  -- Loescht ein Medium mit seinen Fassungen und Marken. Dateien bleiben.
  PROCEDURE loeschen(p_tabelle VARCHAR2, p_medium_id NUMBER);

  -- Neue Fassung als Verweis auf eine Datei einer Quelle (BFILE), mit Groesse
  -- und SHA-256. Nennt den Schluessel der Fassung.
  FUNCTION fassung_verweis(p_tabelle     VARCHAR2,
                           p_medium_id   NUMBER,
                           p_bezeichnung VARCHAR2,
                           p_quelle      VARCHAR2,
                           p_datei       VARCHAR2) RETURN NUMBER;

  -- Neue Fassung als Adresse (http oder https).
  FUNCTION fassung_adresse(p_tabelle     VARCHAR2,
                           p_medium_id   NUMBER,
                           p_bezeichnung VARCHAR2,
                           p_url         VARCHAR2) RETURN NUMBER;

  -- Neue eingelagerte Fassung: der Inhalt wird in die Tabelle uebernommen,
  -- Groesse und SHA-256 rechnet die Datenbank (Entscheidung 8).
  FUNCTION fassung_inhalt(p_tabelle     VARCHAR2,
                          p_medium_id   NUMBER,
                          p_bezeichnung VARCHAR2,
                          p_dateiname   VARCHAR2,
                          p_inhalt      BLOB) RETURN NUMBER;

  -- Aendert die Bezeichnung einer Fassung.
  PROCEDURE fassung_aendern(p_tabelle VARCHAR2, p_fassung_id NUMBER, p_bezeichnung VARCHAR2);

  -- Macht eine Fassung zur Hauptfassung ihres Mediums.
  PROCEDURE fassung_haupt(p_tabelle VARCHAR2, p_fassung_id NUMBER);

  -- Entfernt eine Fassung. Die Hauptfassung nur, wenn sie die einzige ist.
  PROCEDURE fassung_entfernen(p_tabelle VARCHAR2, p_fassung_id NUMBER);

  -- Der Text, der zu einem Medium ohne Textdatei passt: Kopfzeilen aus Kern und
  -- eigenen Spalten, MEDIUM nennt die Kennung. Aendert nichts.
  FUNCTION text_vorschlag(p_tabelle VARCHAR2, p_medium_id NUMBER) RETURN CLOB;

  -- Gibt einem Medium ohne Textdatei eine: schreibt p_text in die Quelle und
  -- laedt das Medium daraus. Nennt den Dateinamen (Vorgabe: aus der Kennung).
  FUNCTION text_anlegen(p_tabelle   VARCHAR2,
                        p_medium_id NUMBER,
                        p_text      CLOB,
                        p_quelle    VARCHAR2 DEFAULT 'MEDIEN',
                        p_datei     VARCHAR2 DEFAULT NULL) RETURN VARCHAR2;

  -- Ersetzt die Textdatei eines Mediums durch p_text und laedt das Medium
  -- daraus neu. Ergebnis des Laders: AKTUALISIERT oder UNVERAENDERT.
  FUNCTION text_speichern(p_tabelle VARCHAR2, p_medium_id NUMBER, p_text CLOB) RETURN VARCHAR2;

  -- Legt von der Textdatei eines Mediums eine Kopie in einer Quelle zum
  -- Schreiben an und haengt das Medium um (Entscheidung 12). Die Kopie nennt
  -- das Medium (MEDIUM) und ihre Dateien mit Quelle (DATEI: QUELLE/datei).
  -- Nennt den Dateinamen (Vorgabe: wie das Original).
  FUNCTION text_kopieren(p_tabelle   VARCHAR2,
                         p_medium_id NUMBER,
                         p_quelle    VARCHAR2 DEFAULT 'MEDIEN',
                         p_datei     VARCHAR2 DEFAULT NULL) RETURN VARCHAR2;

END mdb_medien;
/
SHOW ERRORS PACKAGE mediadb.mdb_medien

CREATE OR REPLACE PACKAGE BODY mdb_medien AS

  TYPE t_werte IS TABLE OF VARCHAR2(4000) INDEX BY VARCHAR2(100);

  -- die vorgemerkten Werte eigener Spalten, nach dem Namen der Spalte
  g_werte t_werte;

  -- ------------------------------------------------------------------ Hilfen

  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(TRIM(REPLACE(REPLACE(p_text, CHR(13), ''), CHR(10), ' ')), 1, 2000);
  END einzeilig;

  -- Die angelegte Mediatabelle. ORA-20910 unbekannt, ORA-20912 noch ein Entwurf.
  FUNCTION tabelle(p_name VARCHAR2) RETURN mdb_mediatabelle%ROWTYPE IS
    t mdb_mediatabelle%ROWTYPE;
  BEGIN
    BEGIN
      SELECT *
        INTO t
        FROM mdb_mediatabelle
       WHERE name = UPPER(TRIM(p_name));
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_tabelle_unbekannt,
          'Die Mediatabelle ' || NVL(SUBSTR(UPPER(TRIM(p_name)), 1, 60), '(leer)') || ' steht nicht im Katalog.');
    END;
    IF t.zustand <> 'ANGELEGT' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || t.name || ' ist noch ein Entwurf - erst mdb_tabellen.anlegen.');
    END IF;
    RETURN t;
  END tabelle;

  -- Eine Zahl mit Punkt oder Komma, unabhaengig von der Sprache der Sitzung. ORA-20922.
  FUNCTION zahl(p_spalte VARCHAR2, p_wert VARCHAR2) RETURN NUMBER IS
    l_wert VARCHAR2(100) := SUBSTR(REPLACE(TRIM(p_wert), ',', '.'), 1, 100);
  BEGIN
    IF l_wert IS NULL THEN
      RETURN NULL;
    END IF;
    IF TRANSLATE(l_wert, '#0123456789.-', '#') IS NOT NULL THEN
      RAISE VALUE_ERROR;
    END IF;
    RETURN TO_NUMBER(l_wert, '99999999999999999990D9999999999', 'NLS_NUMERIC_CHARACTERS=''. ''');
  EXCEPTION
    WHEN OTHERS THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
        'Spalte ' || p_spalte || ': "' || SUBSTR(p_wert, 1, 60) || '" ist keine Zahl.');
  END zahl;

  -- Ein Datum JJJJ-MM-TT oder TT.MM.JJJJ. ORA-20922.
  FUNCTION datum(p_spalte VARCHAR2, p_wert VARCHAR2) RETURN DATE IS
    l_wert VARCHAR2(100) := SUBSTR(TRIM(p_wert), 1, 100);
  BEGIN
    IF l_wert IS NULL THEN
      RETURN NULL;
    END IF;
    BEGIN
      RETURN TO_DATE(l_wert, 'FXYYYY-MM-DD');
    EXCEPTION
      WHEN OTHERS THEN
        NULL;
    END;
    BEGIN
      RETURN TO_DATE(l_wert, 'FXFMDD.MM.YYYY');
    EXCEPTION
      WHEN OTHERS THEN
        NULL;
    END;
    RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
      'Spalte ' || p_spalte || ': "' || SUBSTR(p_wert, 1, 60) || '" ist kein Datum (JJJJ-MM-TT oder TT.MM.JJJJ).');
  END datum;

  -- J oder N aus J, JA, N, NEIN (auch YES, NO, 1, 0). ORA-20922.
  FUNCTION janein(p_spalte VARCHAR2, p_wert VARCHAR2) RETURN VARCHAR2 IS
    l_wert VARCHAR2(100) := SUBSTR(UPPER(TRIM(p_wert)), 1, 100);
  BEGIN
    IF l_wert IS NULL THEN
      RETURN NULL;
    ELSIF l_wert IN ('J', 'JA', 'Y', 'YES', '1') THEN
      RETURN 'J';
    ELSIF l_wert IN ('N', 'NEIN', 'NO', '0') THEN
      RETURN 'N';
    END IF;
    RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
      'Spalte ' || p_spalte || ': "' || SUBSTR(p_wert, 1, 60) || '" ist weder Ja noch Nein.');
  END janein;

  -- Der vorgemerkte Wert einer Spalte, NULL, wenn keiner vorgemerkt ist
  FUNCTION gemerkt(p_spalte VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF g_werte.EXISTS(p_spalte) THEN
      RETURN g_werte(p_spalte);
    END IF;
    RETURN NULL;
  END gemerkt;

  -- Prueft den festen Kern. ORA-20906.
  PROCEDURE pruefe_kern(p_kennung VARCHAR2, p_titel VARCHAR2, p_art VARCHAR2, p_sprache VARCHAR2,
                        p_dauer_ms NUMBER) IS
  BEGIN
    IF TRIM(p_kennung) IS NULL OR LENGTH(TRIM(p_kennung)) > 60 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig, 'Die Kennung eines Mediums hat 1 bis 60 Zeichen.');
    END IF;
    IF TRIM(p_titel) IS NULL OR LENGTH(TRIM(p_titel)) > 400 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig, 'Der Titel eines Mediums hat 1 bis 400 Zeichen.');
    END IF;
    IF p_art IS NOT NULL AND p_art NOT IN ('BILD', 'TON', 'FILM', 'DOKUMENT', 'SONSTIGES') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Art ist BILD, TON, FILM, DOKUMENT oder SONSTIGES, nicht "' || SUBSTR(p_art, 1, 30) || '".');
    END IF;
    IF LENGTH(TRIM(p_sprache)) > 10 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig, 'Die Sprache hat hoechstens 10 Zeichen, z. B. de.');
    END IF;
    IF p_dauer_ms < 0 OR p_dauer_ms <> TRUNC(p_dauer_ms) OR p_dauer_ms > 999999999999 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Dauer ist eine ganze Zahl von Millisekunden, nicht ' || TO_CHAR(p_dauer_ms) || '.');
    END IF;
  END pruefe_kern;

  -- Jeder vorgemerkte Wert muss zu einer angelegten eigenen Spalte gehoeren. ORA-20915.
  PROCEDURE pruefe_gemerkte(p_tabelle mdb_mediatabelle%ROWTYPE) IS
    l_name VARCHAR2(100) := g_werte.FIRST;
    n      PLS_INTEGER;
  BEGIN
    WHILE l_name IS NOT NULL LOOP
      SELECT COUNT(*)
        INTO n
        FROM mdb_spalte
       WHERE tabelle_id = p_tabelle.tabelle_id
         AND zustand = 'ANGELEGT'
         AND name = l_name;
      IF n = 0 THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_unbekannt,
          'Die Mediatabelle ' || p_tabelle.name || ' hat keine eigene Spalte ' || SUBSTR(l_name, 1, 40) || '.');
      END IF;
      l_name := g_werte.NEXT(l_name);
    END LOOP;
  END pruefe_gemerkte;

  -- Bindet den Wert einer eigenen Spalte nach ihrer Art. ORA-20922.
  PROCEDURE binde(p_cursor  INTEGER,
                  p_binder  VARCHAR2,
                  p_name    VARCHAR2,
                  p_titel   VARCHAR2,
                  p_art     VARCHAR2,
                  p_laenge  NUMBER,
                  p_pflicht VARCHAR2,
                  p_auswahl VARCHAR2,
                  p_wert    VARCHAR2) IS
    l_text  VARCHAR2(4000) := p_wert;
    l_zahl  NUMBER;
    l_datum DATE;
  BEGIN
    IF l_text IS NULL AND p_pflicht = 'J' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
        'Spalte ' || p_name || ' (' || p_titel || ') ist Pflicht und braucht einen Wert.');
    END IF;
    IF p_art = 'ZAHL' THEN
      l_zahl := zahl(p_name, l_text);
      DBMS_SQL.BIND_VARIABLE(p_cursor, p_binder, l_zahl);
    ELSIF p_art = 'DATUM' THEN
      l_datum := datum(p_name, l_text);
      DBMS_SQL.BIND_VARIABLE(p_cursor, p_binder, l_datum);
    ELSIF p_art = 'JANEIN' THEN
      l_text := janein(p_name, l_text);
      DBMS_SQL.BIND_VARIABLE(p_cursor, p_binder, l_text);
    ELSE
      IF p_art = 'TEXT' AND LENGTH(l_text) > NVL(p_laenge, 200) THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
          'Spalte ' || p_name || ' (' || p_titel || ') fasst hoechstens ' || NVL(p_laenge, 200) ||
          ' Zeichen, der Wert hat ' || LENGTH(l_text) || '.');
      END IF;
      IF p_art = 'AUSWAHL' AND l_text IS NOT NULL
         AND INSTR('|' || p_auswahl || '|', '|' || l_text || '|') = 0 THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
          'Spalte ' || p_name || ' (' || p_titel || '): "' || SUBSTR(l_text, 1, 60) ||
          '" ist keiner der Werte ' || REPLACE(p_auswahl, '|', ' | ') || '.');
      END IF;
      DBMS_SQL.BIND_VARIABLE(p_cursor, p_binder, l_text);
    END IF;
  END binde;

  -- Kennung und Textdatei eines Mediums. ORA-20924, wenn es das Medium nicht gibt.
  PROCEDURE lies_medium(p_tabelle    IN  mdb_mediatabelle%ROWTYPE,
                        p_medium_id  IN  NUMBER,
                        p_kennung    OUT VARCHAR2,
                        p_text_datei OUT VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE 'SELECT kennung, text_datei FROM ' || LOWER(p_tabelle.name) || ' WHERE medium_id = :1'
      INTO p_kennung, p_text_datei USING p_medium_id;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
        'Die Mediatabelle ' || p_tabelle.name || ' hat kein Medium mit der Nummer ' ||
        NVL(TO_CHAR(p_medium_id), '(leer)') || '.');
  END lies_medium;

  -- Wirft ORA-20927, wenn das Medium eine Textdatei hat.
  PROCEDURE nicht_aus_textdatei(p_kennung VARCHAR2, p_text_datei VARCHAR2, p_was VARCHAR2) IS
  BEGIN
    IF p_text_datei IS NOT NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_aus_textdatei,
        'Das Medium ' || p_kennung || ' hat die Textdatei ' || p_text_datei || ' - ' || p_was ||
        ' aus ihr. Geaendert wird in der Textdatei.');
    END IF;
  END nicht_aus_textdatei;

  -- Wirft ORA-20927, wenn das Medium eine Textdatei hat, die Dateien nennt
  -- (Kopfzeilen DATEI...): Dann kommen Verweise und Hauptfassung aus ihr.
  PROCEDURE nicht_aus_dateizeilen(p_tabelle    mdb_mediatabelle%ROWTYPE,
                                  p_medium_id  NUMBER,
                                  p_kennung    VARCHAR2,
                                  p_text_datei VARCHAR2,
                                  p_was        VARCHAR2) IS
    l_text CLOB;
    n      PLS_INTEGER;
  BEGIN
    IF p_text_datei IS NULL THEN
      RETURN;
    END IF;
    EXECUTE IMMEDIATE 'SELECT text FROM ' || LOWER(p_tabelle.name) || ' WHERE medium_id = :1'
      INTO l_text USING p_medium_id;
    IF l_text IS NULL THEN
      RETURN;
    END IF;
    SELECT COUNT(*)
      INTO n
      FROM TABLE(mdb_text.koepfe(l_text))
     WHERE (name = 'DATEI' OR SUBSTR(name, 1, 6) = 'DATEI_')
       AND wert IS NOT NULL;
    IF n > 0 THEN
      nicht_aus_textdatei(p_kennung, p_text_datei, p_was);
    END IF;
  END nicht_aus_dateizeilen;

  -- Geprueft und getrimmt. ORA-20925.
  FUNCTION bezeichnung(p_bezeichnung VARCHAR2) RETURN VARCHAR2 IS
    l_bez VARCHAR2(4000) := TRIM(p_bezeichnung);
  BEGIN
    IF l_bez IS NULL OR LENGTH(l_bez) > 100 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_ungueltig,
        'Die Bezeichnung einer Fassung hat 1 bis 100 Zeichen.');
    END IF;
    RETURN l_bez;
  END bezeichnung;

  -- Was eine neue Fassung wissen muss: Die Bezeichnung ist frei (ORA-20925),
  -- die naechste Position, und ob sie die erste und damit die Hauptfassung ist.
  PROCEDURE neue_fassung(p_fassungstabelle IN  VARCHAR2,
                         p_medium_id       IN  NUMBER,
                         p_kennung         IN  VARCHAR2,
                         p_bezeichnung     IN  VARCHAR2,
                         p_position        OUT NUMBER,
                         p_haupt           OUT VARCHAR2) IS
    l_gleiche NUMBER;
    l_alle    NUMBER;
  BEGIN
    EXECUTE IMMEDIATE 'SELECT COUNT(CASE WHEN bezeichnung = :1 THEN 1 END), COUNT(*), NVL(MAX(position), 0) + 1' ||
                      ' FROM ' || p_fassungstabelle || ' WHERE medium_id = :2'
      INTO l_gleiche, l_alle, p_position USING p_bezeichnung, p_medium_id;
    IF l_gleiche > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_ungueltig,
        'Das Medium ' || p_kennung || ' hat schon eine Fassung "' || p_bezeichnung || '".');
    END IF;
    p_haupt := CASE WHEN l_alle = 0 THEN 'J' ELSE 'N' END;
  END neue_fassung;

  -- Der Schluessel der Fassung eines Mediums mit dieser Bezeichnung
  FUNCTION fassung_id(p_fassungstabelle VARCHAR2, p_medium_id NUMBER, p_bezeichnung VARCHAR2) RETURN NUMBER IS
    l_id NUMBER;
  BEGIN
    EXECUTE IMMEDIATE 'SELECT MAX(fassung_id) FROM ' || p_fassungstabelle ||
                      ' WHERE medium_id = :1 AND bezeichnung = :2'
      INTO l_id USING p_medium_id, p_bezeichnung;
    RETURN l_id;
  END fassung_id;

  -- Medium, Bezeichnung, Speicherart und Hauptfassung einer Fassung. ORA-20929.
  PROCEDURE lies_fassung(p_tabelle     IN  mdb_mediatabelle%ROWTYPE,
                         p_fassung_id  IN  NUMBER,
                         p_medium_id   OUT NUMBER,
                         p_bezeichnung OUT VARCHAR2,
                         p_speicherart OUT VARCHAR2,
                         p_haupt       OUT VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE 'SELECT medium_id, bezeichnung, speicherart, hauptfassung FROM ' || LOWER(p_tabelle.name) ||
                      '_fassung WHERE fassung_id = :1'
      INTO p_medium_id, p_bezeichnung, p_speicherart, p_haupt USING p_fassung_id;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_unbekannt,
        'Die Mediatabelle ' || p_tabelle.name || ' hat keine Fassung mit der Nummer ' ||
        NVL(TO_CHAR(p_fassung_id), '(leer)') || '.');
  END lies_fassung;

  -- ------------------------------------------------------------------ Medium

  PROCEDURE wert(p_spalte VARCHAR2, p_wert VARCHAR2) IS
    l_name VARCHAR2(4000) := UPPER(TRIM(p_spalte));
  BEGIN
    IF l_name IS NULL OR LENGTH(l_name) > 30 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_unbekannt,
        'Der Name einer eigenen Spalte hat 1 bis 30 Zeichen: ' || NVL(SUBSTR(l_name, 1, 40), '(leer)'));
    END IF;
    g_werte(l_name) := TRIM(p_wert);
  END wert;

  PROCEDURE werte_verwerfen IS
  BEGIN
    g_werte.DELETE;
  END werte_verwerfen;

  -- Die Arbeit von anlegen (p_medium_id leer) und aendern.
  FUNCTION schreibe(p_tabelle     VARCHAR2,
                    p_medium_id   NUMBER,
                    p_kennung     VARCHAR2,
                    p_titel       VARCHAR2,
                    p_art         VARCHAR2,
                    p_schlagworte VARCHAR2,
                    p_sprache     VARCHAR2,
                    p_dauer_ms    NUMBER) RETURN NUMBER IS
    t          mdb_mediatabelle%ROWTYPE;
    n          VARCHAR2(30);
    l_kennung  VARCHAR2(4000) := TRIM(p_kennung);
    l_titel    VARCHAR2(4000) := TRIM(p_titel);
    l_art      VARCHAR2(4000) := UPPER(TRIM(p_art));
    l_sprache  VARCHAR2(4000) := TRIM(p_sprache);
    l_worte    VARCHAR2(4000) := TRIM(p_schlagworte);
    l_alt      VARCHAR2(4000);
    l_datei    VARCHAR2(4000);
    l_spalten  VARCHAR2(8000);
    l_binder   VARCHAR2(8000);
    l_setzen   VARCHAR2(8000);
    l_sql      VARCHAR2(32000);
    l_cursor   INTEGER;
    l_zeilen   INTEGER;
    l_id       NUMBER := p_medium_id;
    i          PLS_INTEGER := 0;
  BEGIN
    t := tabelle(p_tabelle);
    n := LOWER(t.name);
    pruefe_kern(l_kennung, l_titel, l_art, l_sprache, p_dauer_ms);
    pruefe_gemerkte(t);
    IF l_id IS NOT NULL THEN
      lies_medium(t, l_id, l_alt, l_datei);
      nicht_aus_textdatei(l_alt, l_datei, 'Kern und eigene Spalten kommen');
    END IF;

    -- eigene Spalten: beim Anlegen alle mit Wert und alle Pflichtspalten, beim Aendern die vorgemerkten
    FOR s IN (SELECT name, titel, art, laenge, pflicht, auswahl
                FROM mdb_spalte
               WHERE tabelle_id = t.tabelle_id
                 AND zustand = 'ANGELEGT'
               ORDER BY position, spalte_id) LOOP
      IF (l_id IS NULL AND (gemerkt(s.name) IS NOT NULL OR s.pflicht = 'J'))
         OR (l_id IS NOT NULL AND g_werte.EXISTS(s.name)) THEN
        i := i + 1;
        l_spalten := l_spalten || ', ' || LOWER(s.name);
        l_binder  := l_binder || ', :e' || i;
        l_setzen  := l_setzen || ', ' || LOWER(s.name) || ' = :e' || i;
      END IF;
    END LOOP;

    IF l_id IS NULL THEN
      l_sql := 'INSERT INTO ' || n || ' (kennung, titel, art, schlagworte, sprache, dauer_ms' || l_spalten || ')' ||
               ' VALUES (:kennung, :titel, NVL(:art, ''SONSTIGES''), :schlagworte, :sprache, :dauer_ms' || l_binder || ')';
    ELSE
      l_sql := 'UPDATE ' || n || ' SET kennung = :kennung, titel = :titel, art = NVL(:art, art),' ||
               ' schlagworte = :schlagworte, sprache = :sprache, dauer_ms = :dauer_ms' || l_setzen ||
               ' WHERE medium_id = :medium_id';
    END IF;

    l_cursor := DBMS_SQL.OPEN_CURSOR;
    DBMS_SQL.PARSE(l_cursor, l_sql, DBMS_SQL.NATIVE);
    DBMS_SQL.BIND_VARIABLE(l_cursor, ':kennung', l_kennung);
    DBMS_SQL.BIND_VARIABLE(l_cursor, ':titel', l_titel);
    DBMS_SQL.BIND_VARIABLE(l_cursor, ':art', l_art);
    DBMS_SQL.BIND_VARIABLE(l_cursor, ':schlagworte', l_worte);
    DBMS_SQL.BIND_VARIABLE(l_cursor, ':sprache', l_sprache);
    DBMS_SQL.BIND_VARIABLE(l_cursor, ':dauer_ms', p_dauer_ms);
    IF l_id IS NOT NULL THEN
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':medium_id', l_id);
    END IF;
    i := 0;
    FOR s IN (SELECT name, titel, art, laenge, pflicht, auswahl
                FROM mdb_spalte
               WHERE tabelle_id = t.tabelle_id
                 AND zustand = 'ANGELEGT'
               ORDER BY position, spalte_id) LOOP
      IF (l_id IS NULL AND (gemerkt(s.name) IS NOT NULL OR s.pflicht = 'J'))
         OR (l_id IS NOT NULL AND g_werte.EXISTS(s.name)) THEN
        i := i + 1;
        binde(l_cursor, ':e' || i, s.name, s.titel, s.art, s.laenge, s.pflicht, s.auswahl, gemerkt(s.name));
      END IF;
    END LOOP;

    BEGIN
      l_zeilen := DBMS_SQL.EXECUTE(l_cursor);
    EXCEPTION
      WHEN DUP_VAL_ON_INDEX THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_kennung_vergeben,
          'Die Mediatabelle ' || t.name || ' hat schon ein Medium mit der Kennung ' || SUBSTR(l_kennung, 1, 80) || '.');
      WHEN OTHERS THEN
        IF SQLCODE IN (-12899, -1400, -1407, -2290) THEN
          RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
            'Ein Wert passt nicht zur Mediatabelle: ' || einzeilig(SQLERRM));
        END IF;
        RAISE;
    END;
    DBMS_SQL.CLOSE_CURSOR(l_cursor);
    g_werte.DELETE;
    IF l_id IS NULL THEN
      EXECUTE IMMEDIATE 'SELECT MAX(medium_id) FROM ' || n || ' WHERE kennung = :1' INTO l_id USING l_kennung;
    END IF;
    RETURN l_id;
  EXCEPTION
    WHEN OTHERS THEN
      IF l_cursor IS NOT NULL AND DBMS_SQL.IS_OPEN(l_cursor) THEN
        DBMS_SQL.CLOSE_CURSOR(l_cursor);
      END IF;
      g_werte.DELETE;
      RAISE;
  END schreibe;

  FUNCTION anlegen(p_tabelle     VARCHAR2,
                   p_kennung     VARCHAR2,
                   p_titel       VARCHAR2,
                   p_art         VARCHAR2 DEFAULT NULL,
                   p_schlagworte VARCHAR2 DEFAULT NULL,
                   p_sprache     VARCHAR2 DEFAULT NULL,
                   p_dauer_ms    NUMBER   DEFAULT NULL) RETURN NUMBER IS
  BEGIN
    RETURN schreibe(p_tabelle, NULL, p_kennung, p_titel, p_art, p_schlagworte, p_sprache, p_dauer_ms);
  END anlegen;

  PROCEDURE aendern(p_tabelle     VARCHAR2,
                    p_medium_id   NUMBER,
                    p_kennung     VARCHAR2,
                    p_titel       VARCHAR2,
                    p_art         VARCHAR2 DEFAULT NULL,
                    p_schlagworte VARCHAR2 DEFAULT NULL,
                    p_sprache     VARCHAR2 DEFAULT NULL,
                    p_dauer_ms    NUMBER   DEFAULT NULL) IS
    l_id NUMBER;
    t    mdb_mediatabelle%ROWTYPE;
  BEGIN
    IF p_medium_id IS NULL THEN
      g_werte.DELETE;
      t := tabelle(p_tabelle);
      RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
        'Die Mediatabelle ' || t.name || ' hat kein Medium mit der Nummer (leer).');
    END IF;
    l_id := schreibe(p_tabelle, p_medium_id, p_kennung, p_titel, p_art, p_schlagworte, p_sprache, p_dauer_ms);
  END aendern;

  PROCEDURE loeschen(p_tabelle VARCHAR2, p_medium_id NUMBER) IS
    t         mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    l_kennung VARCHAR2(4000);
    l_datei   VARCHAR2(4000);
  BEGIN
    lies_medium(t, p_medium_id, l_kennung, l_datei);
    -- Fassungen und Marken gehen mit (ON DELETE CASCADE)
    EXECUTE IMMEDIATE 'DELETE FROM ' || LOWER(t.name) || ' WHERE medium_id = :1' USING p_medium_id;
  END loeschen;

  -- ------------------------------------------------------------------ Fassungen

  FUNCTION fassung_verweis(p_tabelle     VARCHAR2,
                           p_medium_id   NUMBER,
                           p_bezeichnung VARCHAR2,
                           p_quelle      VARCHAR2,
                           p_datei       VARCHAR2) RETURN NUMBER IS
    t           mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n           VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_bez       VARCHAR2(400) := bezeichnung(p_bezeichnung);
    l_datei     VARCHAR2(4000) := TRIM(p_datei);
    l_kennung   VARCHAR2(4000);
    l_textdatei VARCHAR2(4000);
    l_quelle    mdb_quelle.name%TYPE;
    l_quelle_id mdb_quelle.quelle_id%TYPE;
    l_wert      VARCHAR2(4000);
    l_bytes     NUMBER;
    l_sha       VARCHAR2(64);
    l_position  NUMBER;
    l_haupt     VARCHAR2(1);
    l_id        NUMBER;
    e_fehlt     EXCEPTION;
    PRAGMA EXCEPTION_INIT(e_fehlt, -20904);
  BEGIN
    lies_medium(t, p_medium_id, l_kennung, l_textdatei);
    nicht_aus_dateizeilen(t, p_medium_id, l_kennung, l_textdatei, 'seine Verweise (Kopfzeilen DATEI) kommen');
    l_wert   := mdb_quellen.verzeichnis(p_quelle);      -- ORA-20901, wenn die Quelle unbekannt ist
    l_quelle := UPPER(TRIM(p_quelle));
    SELECT quelle_id INTO l_quelle_id FROM mdb_quelle WHERE name = l_quelle;
    neue_fassung(n, p_medium_id, l_kennung, l_bez, l_position, l_haupt);
    BEGIN
      l_bytes := mdb_datei.laenge(l_quelle, l_datei);
    EXCEPTION
      WHEN e_fehlt THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_fehlt,
          'Die Datei ' || SUBSTR(l_datei, 1, 255) || ' gibt es in der Quelle ' || l_quelle || ' nicht.');
    END;
    l_sha := mdb_datei.sha256(l_quelle, l_datei);
    EXECUTE IMMEDIATE
      'INSERT INTO ' || n || ' (medium_id, bezeichnung, hauptfassung, speicherart, quelle_id, datei,' ||
      ' dateiname, mime, bytes, sha256, position)' ||
      ' VALUES (:1, :2, :3, ''BFILE'', :4, :5, :6, :7, :8, :9, :10)'
      USING p_medium_id, l_bez, l_haupt, l_quelle_id, l_datei, l_datei, mdb_laden.mime(l_datei), l_bytes, l_sha,
            l_position;
    l_id := fassung_id(n, p_medium_id, l_bez);
    -- Eigenschaften ueber ORDX (seit E3); ein Lesefehler verhindert die Fassung nicht
    mdb_eigenschaften.inhalt_neu(t.name, l_id);
    RETURN l_id;
  END fassung_verweis;

  FUNCTION fassung_adresse(p_tabelle     VARCHAR2,
                           p_medium_id   NUMBER,
                           p_bezeichnung VARCHAR2,
                           p_url         VARCHAR2) RETURN NUMBER IS
    t           mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n           VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_bez       VARCHAR2(400) := bezeichnung(p_bezeichnung);
    l_url       VARCHAR2(4000) := TRIM(p_url);
    l_name      VARCHAR2(4000);
    l_kennung   VARCHAR2(4000);
    l_textdatei VARCHAR2(4000);
    l_position  NUMBER;
    l_haupt     VARCHAR2(1);
  BEGIN
    lies_medium(t, p_medium_id, l_kennung, l_textdatei);
    IF l_url IS NULL OR LENGTH(l_url) > 2000 OR INSTR(l_url, ' ') > 0
       OR (LOWER(SUBSTR(l_url, 1, 7)) <> 'http://' AND LOWER(SUBSTR(l_url, 1, 8)) <> 'https://') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_ungueltig,
        'Eine Adresse beginnt mit http:// oder https://, hat keine Leerzeichen und hoechstens 2000 Zeichen: ' ||
        NVL(SUBSTR(l_url, 1, 80), '(leer)'));
    END IF;
    l_name := SUBSTR(l_url, INSTR(l_url, '/', -1) + 1);
    IF INSTR(l_name, '?') > 0 THEN
      l_name := SUBSTR(l_name, 1, INSTR(l_name, '?') - 1);
    END IF;
    l_name := SUBSTR(l_name, 1, 255);
    neue_fassung(n, p_medium_id, l_kennung, l_bez, l_position, l_haupt);
    EXECUTE IMMEDIATE
      'INSERT INTO ' || n || ' (medium_id, bezeichnung, hauptfassung, speicherart, url, dateiname, mime, position)' ||
      ' VALUES (:1, :2, :3, ''URL'', :4, :5, :6, :7)'
      USING p_medium_id, l_bez, l_haupt, l_url, l_name, mdb_laden.mime(l_name), l_position;
    RETURN fassung_id(n, p_medium_id, l_bez);
  END fassung_adresse;

  FUNCTION fassung_inhalt(p_tabelle     VARCHAR2,
                          p_medium_id   NUMBER,
                          p_bezeichnung VARCHAR2,
                          p_dateiname   VARCHAR2,
                          p_inhalt      BLOB) RETURN NUMBER IS
    t           mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n           VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_bez       VARCHAR2(400) := bezeichnung(p_bezeichnung);
    l_name      VARCHAR2(4000) := TRIM(p_dateiname);
    l_kennung   VARCHAR2(4000);
    l_textdatei VARCHAR2(4000);
    l_bytes     NUMBER;
    l_sha       VARCHAR2(64);
    l_position  NUMBER;
    l_haupt     VARCHAR2(1);
    l_id        NUMBER;
  BEGIN
    lies_medium(t, p_medium_id, l_kennung, l_textdatei);
    IF l_name IS NULL OR LENGTH(l_name) > 255 OR INSTR(l_name, '/') > 0 OR INSTR(l_name, '\') > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Der Dateiname hat 1 bis 255 Zeichen und keinen Ordneranteil: ' || NVL(SUBSTR(l_name, 1, 80), '(leer)'));
    END IF;
    IF p_inhalt IS NULL OR DBMS_LOB.GETLENGTH(p_inhalt) = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_ungueltig,
        'Die Datei ' || SUBSTR(l_name, 1, 80) || ' ist leer - es gibt nichts einzulagern.');
    END IF;
    neue_fassung(n, p_medium_id, l_kennung, l_bez, l_position, l_haupt);
    l_bytes := DBMS_LOB.GETLENGTH(p_inhalt);
    l_sha   := mdb_datei.sha256(p_inhalt);
    EXECUTE IMMEDIATE
      'INSERT INTO ' || n || ' (medium_id, bezeichnung, hauptfassung, speicherart, inhalt, dateiname, mime, bytes,' ||
      ' sha256, position) VALUES (:1, :2, :3, ''BLOB'', :4, :5, :6, :7, :8, :9)'
      USING p_medium_id, l_bez, l_haupt, p_inhalt, l_name, mdb_laden.mime(l_name), l_bytes, l_sha, l_position;
    l_id := fassung_id(n, p_medium_id, l_bez);
    mdb_eigenschaften.inhalt_neu(t.name, l_id);
    RETURN l_id;
  END fassung_inhalt;

  PROCEDURE fassung_aendern(p_tabelle VARCHAR2, p_fassung_id NUMBER, p_bezeichnung VARCHAR2) IS
    t           mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n           VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_bez       VARCHAR2(400) := bezeichnung(p_bezeichnung);
    l_medium    NUMBER;
    l_alt       VARCHAR2(400);
    l_art       VARCHAR2(5);
    l_haupt     VARCHAR2(1);
    l_kennung   VARCHAR2(4000);
    l_textdatei VARCHAR2(4000);
    l_position  NUMBER;
  BEGIN
    lies_fassung(t, p_fassung_id, l_medium, l_alt, l_art, l_haupt);
    IF l_alt = l_bez THEN
      RETURN;
    END IF;
    lies_medium(t, l_medium, l_kennung, l_textdatei);
    IF l_art = 'BFILE' THEN
      nicht_aus_dateizeilen(t, l_medium, l_kennung, l_textdatei, 'die Fassung "' || l_alt || '" kommt');
    END IF;
    neue_fassung(n, l_medium, l_kennung, l_bez, l_position, l_haupt);
    EXECUTE IMMEDIATE 'UPDATE ' || n || ' SET bezeichnung = :1 WHERE fassung_id = :2' USING l_bez, p_fassung_id;
  END fassung_aendern;

  PROCEDURE fassung_haupt(p_tabelle VARCHAR2, p_fassung_id NUMBER) IS
    t           mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n           VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_medium    NUMBER;
    l_bez       VARCHAR2(400);
    l_art       VARCHAR2(5);
    l_haupt     VARCHAR2(1);
    l_kennung   VARCHAR2(4000);
    l_textdatei VARCHAR2(4000);
  BEGIN
    lies_fassung(t, p_fassung_id, l_medium, l_bez, l_art, l_haupt);
    IF l_haupt = 'J' THEN
      RETURN;
    END IF;
    lies_medium(t, l_medium, l_kennung, l_textdatei);
    nicht_aus_dateizeilen(t, l_medium, l_kennung, l_textdatei, 'seine Hauptfassung (Kopfzeile DATEI) kommt');
    -- erst die alte zuruecknehmen: je Medium ist nur eine Hauptfassung erlaubt
    EXECUTE IMMEDIATE 'UPDATE ' || n || ' SET hauptfassung = ''N'' WHERE medium_id = :1 AND hauptfassung = ''J'''
      USING l_medium;
    EXECUTE IMMEDIATE 'UPDATE ' || n || ' SET hauptfassung = ''J'' WHERE fassung_id = :1' USING p_fassung_id;
  END fassung_haupt;

  PROCEDURE fassung_entfernen(p_tabelle VARCHAR2, p_fassung_id NUMBER) IS
    t           mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n           VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_medium    NUMBER;
    l_bez       VARCHAR2(400);
    l_art       VARCHAR2(5);
    l_haupt     VARCHAR2(1);
    l_kennung   VARCHAR2(4000);
    l_textdatei VARCHAR2(4000);
    l_andere    NUMBER;
  BEGIN
    lies_fassung(t, p_fassung_id, l_medium, l_bez, l_art, l_haupt);
    lies_medium(t, l_medium, l_kennung, l_textdatei);
    IF l_art = 'BFILE' THEN
      nicht_aus_dateizeilen(t, l_medium, l_kennung, l_textdatei, 'die Fassung "' || l_bez || '" kommt');
    END IF;
    IF l_haupt = 'J' THEN
      EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || n || ' WHERE medium_id = :1 AND fassung_id <> :2'
        INTO l_andere USING l_medium, p_fassung_id;
      IF l_andere > 0 THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_hauptfassung_bleibt,
          '"' || l_bez || '" ist die Hauptfassung von ' || l_kennung ||
          ' - erst eine andere Fassung zur Hauptfassung machen.');
      END IF;
    END IF;
    EXECUTE IMMEDIATE 'DELETE FROM ' || n || ' WHERE fassung_id = :1' USING p_fassung_id;
  END fassung_entfernen;

  -- ------------------------------------------------------------------ Textdatei (seit C3)

  -- Name, Verzeichnisobjekt und Art der Quelle. ORA-20901, wenn sie nicht eingetragen ist.
  PROCEDURE lies_quelle(p_quelle IN VARCHAR2, p_name OUT VARCHAR2, p_verzeichnis OUT VARCHAR2, p_art OUT VARCHAR2) IS
  BEGIN
    SELECT name, verzeichnis, art
      INTO p_name, p_verzeichnis, p_art
      FROM mdb_quelle
     WHERE name = UPPER(TRIM(p_quelle));
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_quelle_unbekannt,
        'Die Quelle ' || NVL(SUBSTR(UPPER(TRIM(p_quelle)), 1, 40), '(leer)') || ' ist nicht eingetragen.');
  END lies_quelle;

  -- Schreibt einen Text als UTF-8 in eine Quelle zum Schreiben; eine vorhandene
  -- Datei wird ersetzt. ORA-20905 nur lesen, ORA-20906 Dateiname, ORA-20921 leer.
  PROCEDURE schreibe_datei(p_quelle VARCHAR2, p_datei VARCHAR2, p_text CLOB) IS
    l_name   VARCHAR2(100);
    l_verz   VARCHAR2(200);
    l_art    VARCHAR2(30);
    l_datei  UTL_FILE.FILE_TYPE;
    l_laenge NUMBER := NVL(DBMS_LOB.GETLENGTH(p_text), 0);
    l_ab     NUMBER := 1;
    l_stueck VARCHAR2(32767);
  BEGIN
    lies_quelle(p_quelle, l_name, l_verz, l_art);
    IF l_art <> 'SCHREIBEN' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_nur_lesen,
        'Die Quelle ' || l_name || ' ist nur zum Lesen eingetragen - dort wird nichts geschrieben.');
    END IF;
    IF TRIM(p_datei) IS NULL OR LENGTH(p_datei) > 255 OR INSTR(p_datei, '\') > 0 OR INSTR(p_datei, '/') > 0
       OR INSTR(p_datei, '..') > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Ein Dateiname ohne Ordneranteil wird erwartet, nicht: ' || NVL(SUBSTR(p_datei, 1, 80), '(leer)'));
    END IF;
    IF l_laenge = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig, 'Der Text ist leer - es gibt nichts zu schreiben.');
    END IF;
    BEGIN
      l_datei := UTL_FILE.FOPEN(l_verz, p_datei, 'wb', 32767);
      WHILE l_ab <= l_laenge LOOP
        l_stueck := DBMS_LOB.SUBSTR(p_text, 4000, l_ab);
        UTL_FILE.PUT_RAW(l_datei, UTL_RAW.CAST_TO_RAW(l_stueck), TRUE);
        l_ab := l_ab + 4000;
      END LOOP;
      UTL_FILE.FCLOSE(l_datei);
    EXCEPTION
      WHEN OTHERS THEN
        IF UTL_FILE.IS_OPEN(l_datei) THEN
          UTL_FILE.FCLOSE(l_datei);
        END IF;
        RAISE_APPLICATION_ERROR(mdb_fehler.c_nicht_lesbar,
          'Der Datenbankdienst kann ' || p_datei || ' in der Quelle ' || l_name || ' nicht schreiben - Meldung: ' ||
          einzeilig(SQLERRM));
    END;
  END schreibe_datei;

  -- Entfernt eine Datei aus einer Quelle zum Schreiben. Wirft nicht.
  PROCEDURE loesche_datei(p_quelle VARCHAR2, p_datei VARCHAR2) IS
    l_name VARCHAR2(100);
    l_verz VARCHAR2(200);
    l_art  VARCHAR2(30);
  BEGIN
    lies_quelle(p_quelle, l_name, l_verz, l_art);
    IF l_art = 'SCHREIBEN' THEN
      UTL_FILE.FREMOVE(l_verz, p_datei);
    END IF;
  EXCEPTION
    WHEN OTHERS THEN
      NULL;
  END loesche_datei;

  -- Kennung, Textdatei und Quelle der Textdatei eines Mediums. ORA-20924.
  PROCEDURE lies_textdatei(p_tabelle    IN  mdb_mediatabelle%ROWTYPE,
                           p_medium_id  IN  NUMBER,
                           p_kennung    OUT VARCHAR2,
                           p_text_datei OUT VARCHAR2,
                           p_quelle     OUT VARCHAR2) IS
    l_quelle_id NUMBER;
  BEGIN
    BEGIN
      EXECUTE IMMEDIATE 'SELECT kennung, text_datei, text_quelle_id FROM ' || LOWER(p_tabelle.name) ||
                        ' WHERE medium_id = :1'
        INTO p_kennung, p_text_datei, l_quelle_id USING p_medium_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
          'Die Mediatabelle ' || p_tabelle.name || ' hat kein Medium mit der Nummer ' ||
          NVL(TO_CHAR(p_medium_id), '(leer)') || '.');
    END;
    SELECT MAX(name) INTO p_quelle FROM mdb_quelle WHERE quelle_id = l_quelle_id;
  END lies_textdatei;

  -- Der Text muss nach seinen Kopfzeilen zu diesem Medium gehoeren - so, wie der
  -- Lader die Kennung bildet. ORA-20930.
  PROCEDURE pruefe_zugehoerig(p_text CLOB, p_quelle VARCHAR2, p_datei VARCHAR2, p_kennung VARCHAR2) IS
    l_kennung VARCHAR2(4000);
  BEGIN
    l_kennung := TRIM(mdb_text.kopf(p_text, 'MEDIUM'));
    IF l_kennung IS NULL THEN
      l_kennung := UPPER(TRIM(p_quelle)) || '/' ||
                   NVL(mdb_text.kopf(p_text, 'KENNUNG'),
                       CASE WHEN INSTR(p_datei, '.', -1) > 1
                            THEN SUBSTR(p_datei, 1, INSTR(p_datei, '.', -1) - 1)
                            ELSE p_datei END);
    END IF;
    IF l_kennung <> p_kennung THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_fremd,
        'Der Text gehoert nach seinen Kopfzeilen zum Medium ' || SUBSTR(l_kennung, 1, 80) || ', nicht zu ' ||
        p_kennung || ' - die Kopfzeile MEDIUM: ' || p_kennung || ' stellt das klar.');
    END IF;
  END pruefe_zugehoerig;

  -- Dateiname aus einer Kennung: Kleinbuchstaben, Ziffern, _ und -, dazu .txt
  FUNCTION dateiname_aus(p_kennung VARCHAR2) RETURN VARCHAR2 IS
    l_name VARCHAR2(4000) := LOWER(TRIM(p_kennung));
    l_aus  VARCHAR2(4000);
    l_z    VARCHAR2(4 CHAR);
  BEGIN
    FOR i IN 1 .. LEAST(NVL(LENGTH(l_name), 0), 100) LOOP
      l_z := SUBSTR(l_name, i, 1);
      l_aus := l_aus || CASE WHEN INSTR('abcdefghijklmnopqrstuvwxyz0123456789_-', l_z) > 0 THEN l_z ELSE '_' END;
    END LOOP;
    RETURN NVL(l_aus, 'medium') || '.txt';
  END dateiname_aus;

  FUNCTION text_vorschlag(p_tabelle VARCHAR2, p_medium_id NUMBER) RETURN CLOB IS
    t          mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n          VARCHAR2(30) := LOWER(t.name);
    c_nl       CONSTANT VARCHAR2(2) := CHR(10);
    -- eine Zahl so, wie der Lader sie liest: mit Punkt, ohne Punkt am Ende
    c_zahl     CONSTANT VARCHAR2(200) :=
      q'[RTRIM(TO_CHAR(#, 'FM99999999999999999990D9999999999', 'NLS_NUMERIC_CHARACTERS=''. '''), '.')]';
    l_kennung  VARCHAR2(4000);
    l_titel    VARCHAR2(4000);
    l_art      VARCHAR2(4000);
    l_worte    VARCHAR2(4000);
    l_sprache  VARCHAR2(4000);
    l_dauer    VARCHAR2(4000);
    l_wert     VARCHAR2(4000);
    l_kopf     VARCHAR2(32767);
    l_text     CLOB;
  BEGIN
    BEGIN
      EXECUTE IMMEDIATE 'SELECT kennung, titel, art, schlagworte, sprache, ' || REPLACE(c_zahl, '#', 'dauer_ms / 1000') ||
                        ' FROM ' || n || ' WHERE medium_id = :1'
        INTO l_kennung, l_titel, l_art, l_worte, l_sprache, l_dauer USING p_medium_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
          'Die Mediatabelle ' || t.name || ' hat kein Medium mit der Nummer ' ||
          NVL(TO_CHAR(p_medium_id), '(leer)') || '.');
    END;
    l_kopf := 'MEDIUM: ' || l_kennung || c_nl || 'TITEL: ' || einzeilig(l_titel) || c_nl || 'ART: ' || l_art || c_nl;
    IF l_dauer IS NOT NULL THEN
      l_kopf := l_kopf || 'DAUER_S: ' || l_dauer || c_nl;
    END IF;
    IF l_sprache IS NOT NULL THEN
      l_kopf := l_kopf || 'SPRACHE: ' || l_sprache || c_nl;
    END IF;
    IF l_worte IS NOT NULL THEN
      l_kopf := l_kopf || 'SCHLAGWORTE: ' || einzeilig(l_worte) || c_nl;
    END IF;
    FOR s IN (SELECT name, art
                FROM mdb_spalte
               WHERE tabelle_id = t.tabelle_id
                 AND zustand = 'ANGELEGT'
               ORDER BY position, spalte_id) LOOP
      EXECUTE IMMEDIATE 'SELECT ' ||
                        CASE s.art
                          WHEN 'DATUM' THEN 'TO_CHAR(' || LOWER(s.name) || ', ''YYYY-MM-DD'')'
                          WHEN 'ZAHL'  THEN REPLACE(c_zahl, '#', LOWER(s.name))
                          ELSE 'TO_CHAR(' || LOWER(s.name) || ')'
                        END || ' FROM ' || n || ' WHERE medium_id = :1'
        INTO l_wert USING p_medium_id;
      IF l_wert IS NOT NULL THEN
        l_kopf := l_kopf || s.name || ': ' || einzeilig(l_wert) || c_nl;
      END IF;
    END LOOP;
    l_kopf := l_kopf || c_nl || '== KURZBESCHREIBUNG ==' || c_nl;
    DBMS_LOB.CREATETEMPORARY(l_text, TRUE, DBMS_LOB.SESSION);
    DBMS_LOB.WRITEAPPEND(l_text, LENGTH(l_kopf), l_kopf);
    RETURN l_text;
  END text_vorschlag;

  FUNCTION text_anlegen(p_tabelle   VARCHAR2,
                        p_medium_id NUMBER,
                        p_text      CLOB,
                        p_quelle    VARCHAR2 DEFAULT 'MEDIEN',
                        p_datei     VARCHAR2 DEFAULT NULL) RETURN VARCHAR2 IS
    t          mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    l_kennung  VARCHAR2(4000);
    l_alt      VARCHAR2(4000);
    l_von      VARCHAR2(4000);
    l_ziel     VARCHAR2(4000) := UPPER(TRIM(NVL(p_quelle, 'MEDIEN')));
    l_name     VARCHAR2(4000);
    l_ergebnis VARCHAR2(15);
  BEGIN
    lies_textdatei(t, p_medium_id, l_kennung, l_alt, l_von);
    IF l_alt IS NOT NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_textdatei_falsch,
        'Das Medium ' || l_kennung || ' hat schon die Textdatei ' || l_von || '/' || l_alt || '.');
    END IF;
    IF p_text IS NULL OR DBMS_LOB.GETLENGTH(p_text) = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig, 'Der Text ist leer - es gibt nichts zu schreiben.');
    END IF;
    l_name := NVL(TRIM(p_datei), dateiname_aus(l_kennung));
    pruefe_zugehoerig(p_text, l_ziel, l_name, l_kennung);
    IF mdb_datei.vorhanden(l_ziel, l_name) = 1 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_datei_vorhanden,
        'In der Quelle ' || l_ziel || ' gibt es schon eine Datei ' || SUBSTR(l_name, 1, 255) || '.');
    END IF;
    schreibe_datei(l_ziel, l_name, p_text);
    BEGIN
      l_ergebnis := mdb_laden.medium(t.name, l_ziel, l_name, 'J');
    EXCEPTION
      WHEN OTHERS THEN
        loesche_datei(l_ziel, l_name);
        RAISE;
    END;
    RETURN l_name;
  END text_anlegen;

  FUNCTION text_speichern(p_tabelle VARCHAR2, p_medium_id NUMBER, p_text CLOB) RETURN VARCHAR2 IS
    t          mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    l_kennung  VARCHAR2(4000);
    l_datei    VARCHAR2(4000);
    l_quelle   VARCHAR2(4000);
    l_alt      CLOB;
    l_ergebnis VARCHAR2(15);
  BEGIN
    lies_textdatei(t, p_medium_id, l_kennung, l_datei, l_quelle);
    IF l_datei IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_textdatei_falsch,
        'Das Medium ' || l_kennung || ' hat keine Textdatei - erst mdb_medien.text_anlegen.');
    END IF;
    IF p_text IS NULL OR DBMS_LOB.GETLENGTH(p_text) = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig, 'Der Text ist leer - es gibt nichts zu schreiben.');
    END IF;
    pruefe_zugehoerig(p_text, l_quelle, l_datei, l_kennung);
    -- was bisher in der Datei steht, fuer den Fall, dass das Laden scheitert
    BEGIN
      l_alt := mdb_datei.text(l_quelle, l_datei);
    EXCEPTION
      WHEN OTHERS THEN
        l_alt := NULL;
    END;
    schreibe_datei(l_quelle, l_datei, p_text);
    BEGIN
      l_ergebnis := mdb_laden.medium(t.name, l_quelle, l_datei);
    EXCEPTION
      WHEN OTHERS THEN
        BEGIN
          IF l_alt IS NOT NULL THEN
            schreibe_datei(l_quelle, l_datei, l_alt);
          END IF;
        EXCEPTION
          WHEN OTHERS THEN
            NULL;
        END;
        RAISE;
    END;
    RETURN l_ergebnis;
  END text_speichern;

  -- Der Text fuer die Kopie: MEDIUM nennt das Medium, jede Datei ohne Quelle
  -- bekommt die bisherige davor. Geaendert werden nur Kopfzeilen.
  FUNCTION fuer_die_kopie(p_text CLOB, p_kennung VARCHAR2, p_quelle VARCHAR2) RETURN CLOB IS
    l_laenge  NUMBER := DBMS_LOB.GETLENGTH(p_text);
    l_ende    NUMBER := DBMS_LOB.INSTR(p_text, CHR(10) || '==');
    l_grenze  NUMBER;
    l_kopf    VARCHAR2(32767);
    l_aus     VARCHAR2(32767);
    l_zeile   VARCHAR2(32767);
    l_rumpf   VARCHAR2(32767);
    l_schluss VARCHAR2(10);
    l_name    VARCHAR2(4000);
    l_wert    VARCHAR2(4000);
    l_nl      VARCHAR2(2);
    l_pos     PLS_INTEGER := 1;
    l_bis     PLS_INTEGER;
    l_dp      PLS_INTEGER;
    l_medium  BOOLEAN := FALSE;
    l_neu     CLOB;
  BEGIN
    l_grenze := CASE WHEN l_ende BETWEEN 1 AND 6000 THEN l_ende ELSE LEAST(l_laenge, 6000) END;
    l_kopf   := DBMS_LOB.SUBSTR(p_text, l_grenze, 1);
    IF SUBSTR(l_kopf, 1, 1) = UNISTR('\FEFF') THEN
      l_kopf := SUBSTR(l_kopf, 2);
    END IF;
    l_nl := CASE WHEN INSTR(l_kopf, CHR(13) || CHR(10)) > 0 THEN CHR(13) || CHR(10) ELSE CHR(10) END;
    LOOP
      l_bis   := INSTR(l_kopf, CHR(10), l_pos);
      l_zeile := CASE WHEN l_bis = 0 THEN SUBSTR(l_kopf, l_pos) ELSE SUBSTR(l_kopf, l_pos, l_bis - l_pos + 1) END;
      EXIT WHEN l_zeile IS NULL;
      l_rumpf   := RTRIM(l_zeile, CHR(13) || CHR(10));
      l_schluss := SUBSTR(l_zeile, NVL(LENGTH(l_rumpf), 0) + 1);
      l_dp      := NVL(INSTR(l_rumpf, ':'), 0);
      IF l_dp > 1 THEN
        l_name := UPPER(TRIM(SUBSTR(l_rumpf, 1, l_dp - 1)));
        l_wert := TRIM(SUBSTR(l_rumpf, l_dp + 1));
        IF l_name = 'MEDIUM' THEN
          l_medium := TRUE;
          l_zeile  := 'MEDIUM: ' || p_kennung || l_schluss;
        ELSIF (l_name = 'DATEI' OR SUBSTR(l_name, 1, 6) = 'DATEI_') AND l_wert IS NOT NULL
              AND INSTR(l_wert, '/') = 0 THEN
          l_zeile := SUBSTR(l_rumpf, 1, l_dp) || ' ' || p_quelle || '/' || l_wert || l_schluss;
        END IF;
      END IF;
      l_aus := l_aus || l_zeile;
      EXIT WHEN l_bis = 0;
      l_pos := l_bis + 1;
    END LOOP;
    IF NOT l_medium THEN
      l_aus := 'MEDIUM: ' || p_kennung || l_nl || l_aus;
    END IF;
    DBMS_LOB.CREATETEMPORARY(l_neu, TRUE, DBMS_LOB.SESSION);
    DBMS_LOB.WRITEAPPEND(l_neu, LENGTH(l_aus), l_aus);
    IF l_laenge > l_grenze THEN
      DBMS_LOB.COPY(l_neu, p_text, l_laenge - l_grenze, DBMS_LOB.GETLENGTH(l_neu) + 1, l_grenze + 1);
    END IF;
    RETURN l_neu;
  END fuer_die_kopie;

  FUNCTION text_kopieren(p_tabelle   VARCHAR2,
                         p_medium_id NUMBER,
                         p_quelle    VARCHAR2 DEFAULT 'MEDIEN',
                         p_datei     VARCHAR2 DEFAULT NULL) RETURN VARCHAR2 IS
    t          mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    l_kennung  VARCHAR2(4000);
    l_datei    VARCHAR2(4000);
    l_von      VARCHAR2(4000);
    l_ziel     VARCHAR2(4000) := UPPER(TRIM(NVL(p_quelle, 'MEDIEN')));
    l_name     VARCHAR2(4000);
    l_text     CLOB;
    l_neu      CLOB;
    l_ergebnis VARCHAR2(15);
  BEGIN
    lies_textdatei(t, p_medium_id, l_kennung, l_datei, l_von);
    IF l_datei IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_textdatei_falsch,
        'Das Medium ' || l_kennung || ' hat keine Textdatei - erst mdb_medien.text_anlegen.');
    END IF;
    l_name := NVL(TRIM(p_datei), l_datei);
    IF l_ziel = l_von AND l_name = l_datei THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Kopie braucht eine andere Quelle oder einen anderen Dateinamen als ' || l_von || '/' || l_datei || '.');
    END IF;
    IF mdb_datei.vorhanden(l_ziel, l_name) = 1 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_datei_vorhanden,
        'In der Quelle ' || l_ziel || ' gibt es schon eine Datei ' || SUBSTR(l_name, 1, 255) || '.');
    END IF;
    EXECUTE IMMEDIATE 'SELECT text FROM ' || LOWER(t.name) || ' WHERE medium_id = :1' INTO l_text USING p_medium_id;
    IF l_text IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig, 'Das Medium ' || l_kennung || ' hat keinen Text.');
    END IF;
    l_neu := fuer_die_kopie(l_text, l_kennung, l_von);
    schreibe_datei(l_ziel, l_name, l_neu);
    BEGIN
      l_ergebnis := mdb_laden.medium(t.name, l_ziel, l_name, 'J');
    EXCEPTION
      WHEN OTHERS THEN
        loesche_datei(l_ziel, l_name);
        RAISE;
    END;
    RETURN l_name;
  END text_kopieren;

END mdb_medien;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_medien
