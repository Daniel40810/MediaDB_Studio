-- ===========================================================================
-- MEDIADB - Stufe C2 / 60: Paket MDB_MEDIEN, einzelne Medien und Fassungen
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
-- kommen Kern, eigene Spalten, BFILE-Fassungen und Hauptfassung aus ihr und
-- lassen sich hier nicht aendern (ORA-20927). Eingelagerte Fassungen und
-- Adressen gehen auch dann; loeschen geht immer.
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
-- ORA-20929 Fassung unbekannt; dazu die Fehler von MDB_DATEI (20901 bis 20906).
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
    e_fehlt     EXCEPTION;
    PRAGMA EXCEPTION_INIT(e_fehlt, -20904);
  BEGIN
    lies_medium(t, p_medium_id, l_kennung, l_textdatei);
    nicht_aus_textdatei(l_kennung, l_textdatei, 'seine Verweise (Kopfzeilen DATEI) kommen');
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
    RETURN fassung_id(n, p_medium_id, l_bez);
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
    RETURN fassung_id(n, p_medium_id, l_bez);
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
      nicht_aus_textdatei(l_kennung, l_textdatei, 'die Fassung "' || l_alt || '" kommt');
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
    nicht_aus_textdatei(l_kennung, l_textdatei, 'seine Hauptfassung (Kopfzeile DATEI) kommt');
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
      nicht_aus_textdatei(l_kennung, l_textdatei, 'die Fassung "' || l_bez || '" kommt');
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

END mdb_medien;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_medien
