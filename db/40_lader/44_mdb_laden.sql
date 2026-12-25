-- ===========================================================================
-- MEDIADB - Stufe A3 / 44: Paket MDB_LADEN, der Lader
--
-- Laedt ein Medium aus seiner Textdatei in eine Mediatabelle:
--
--   Kopfzeilen  TITEL, SCHLAGWORTE, SPRACHE und DAUER_S (sonst DAUER) fuellen
--               den festen Kern. Jede weitere Kopfzeile, deren Name eine
--               eigene Spalte der Mediatabelle ist, fuellt diese Spalte.
--   Kennung     Quelle/KENNUNG, z. B. VIDEOS_CTX/E01; ohne die Kopfzeile
--               KENNUNG der Dateiname ohne Endung (Entscheidung 2 zu A3).
--               Seit C3: Die Kopfzeile MEDIUM nennt die ganze Kennung und geht
--               vor - so gehoert eine Textdatei zu ihrem Medium, auch wenn sie
--               in einer anderen Quelle liegt als beim ersten Laden.
--   Fassungen   Jede Kopfzeile, die mit DATEI beginnt, wird eine Fassung als
--               BFILE in derselben Quelle, mit Groesse und SHA-256. DATEI ist
--               die Hauptfassung "Original", DATEI_OHNE_STIMME heisst
--               "Ohne Stimme" (Entscheidung 3).
--               Eine Fassung, die inzwischen nicht mehr BFILE ist (eingelagert
--               oder auf eine URL umgestellt), laesst der Lader, wie sie ist.
--   Marken      aus den Abschnitten KAPITEL und GESPROCHENER TEXT.
--               Seit C3: Ein Wert QUELLE/datei zeigt in eine andere Quelle
--               als die der Textdatei.
--   Art, MIME   aus der Endung der Hauptdatei; seit C3 geht die Kopfzeile ART vor.
--
-- Umgehaengt (seit C3): Hat das Medium inzwischen eine andere Textdatei - etwa
-- eine Kopie in MEDIEN -, laesst der Lader es unberuehrt (UNVERAENDERT mit
-- Hinweis). Nur mdb_laden.medium(..., p_umhaengen => 'J') haengt es um.
--
-- Erneutes Laden (Entscheidung 4): Hat die Textdatei dieselbe SHA-256 wie beim
-- letzten Mal, bleibt das Medium unberuehrt (UNVERAENDERT). Sonst wird es
-- aktualisiert und seine Marken werden ersetzt. Geloescht wird nichts.
--
-- Zwei Wege:
--   l := mdb_laden.medium('ERKLAERVIDEO', 'VIDEOS_CTX', 'e01_ctx_rundgang.txt');
--       wirft bei jedem Fehler; aendert dann nichts; kein COMMIT.
--   lauf := mdb_laden.lauf_beginnen('ERKLAERVIDEO');
--   mdb_laden.lade(lauf, 'VIDEOS_CTX', 'e01_ctx_rundgang.txt');   -- je Datei
--   mdb_laden.lauf_beenden(lauf);
--       ein Fehler in einer Datei steht als FEHLER in MDB_LADEZEILE, der Lauf
--       geht weiter (Entscheidung 5); COMMIT nach jeder Datei.
--
-- Dazu zwei Bausteine fuer weitere Fassungen (kein COMMIT):
--   mdb_laden.einlagern   holt eine Datei ueber BFILE und speichert sie als BLOB
--   mdb_laden.verweisen   traegt eine Fassung als URL ein (http oder https)
--
-- Fehler: ORA-20910 Mediatabelle unbekannt, ORA-20912 noch ein Entwurf,
-- ORA-20920 Lauf unbekannt oder beendet, ORA-20921 Textdatei leer oder ohne
-- Kopfzeilen, ORA-20922 Wert passt nicht zur Spalte, ORA-20923 Datei einer
-- Fassung fehlt, ORA-20924 Medium unbekannt, ORA-20925 Bezeichnung oder
-- Adresse ungueltig; dazu die Fehler von MDB_DATEI (20901 bis 20906).
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 44 MEDIADB: Paket MDB_LADEN ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_laden AUTHID DEFINER AS

  c_geladen      CONSTANT VARCHAR2(15) := 'GELADEN';
  c_aktualisiert CONSTANT VARCHAR2(15) := 'AKTUALISIERT';
  c_unveraendert CONSTANT VARCHAR2(15) := 'UNVERAENDERT';
  c_fehler       CONSTANT VARCHAR2(15) := 'FEHLER';

  -- Laedt ein Medium aus seiner Textdatei. Ergebnis GELADEN, AKTUALISIERT oder
  -- UNVERAENDERT. Wirft bei jedem Fehler und laesst dann alles, wie es war.
  FUNCTION medium(p_tabelle VARCHAR2, p_quelle VARCHAR2, p_textdatei VARCHAR2) RETURN VARCHAR2;

  -- Wie medium; mit p_umhaengen = 'J' auch dann, wenn das Medium bisher eine
  -- andere oder keine Textdatei hat - es haengt danach an dieser (seit C3).
  FUNCTION medium(p_tabelle VARCHAR2, p_quelle VARCHAR2, p_textdatei VARCHAR2, p_umhaengen VARCHAR2)
    RETURN VARCHAR2;

  -- Beginnt einen Ladelauf und nennt seine Nummer.
  FUNCTION lauf_beginnen(p_tabelle VARCHAR2, p_bemerkung VARCHAR2 DEFAULT NULL) RETURN NUMBER;

  -- Laedt eine Textdatei im Lauf und schreibt ihre Zeile ins Ladeprotokoll.
  PROCEDURE lade(p_lauf_id NUMBER, p_quelle VARCHAR2, p_textdatei VARCHAR2);

  -- Schliesst den Lauf ab und zaehlt seine Zeilen.
  PROCEDURE lauf_beenden(p_lauf_id NUMBER);

  -- Holt eine Datei ueber BFILE und speichert sie als BLOB-Fassung des Mediums.
  -- Ergebnis GELADEN, AKTUALISIERT oder UNVERAENDERT (gleiche SHA-256).
  FUNCTION einlagern(p_tabelle     VARCHAR2,
                     p_kennung     VARCHAR2,
                     p_bezeichnung VARCHAR2,
                     p_quelle      VARCHAR2,
                     p_datei       VARCHAR2) RETURN VARCHAR2;

  -- Traegt eine Fassung als URL ein. Ergebnis GELADEN, AKTUALISIERT oder UNVERAENDERT.
  FUNCTION verweisen(p_tabelle     VARCHAR2,
                     p_kennung     VARCHAR2,
                     p_bezeichnung VARCHAR2,
                     p_url         VARCHAR2) RETURN VARCHAR2;

  -- MIME-Typ nach der Dateiendung, sonst application/octet-stream
  FUNCTION mime(p_datei VARCHAR2) RETURN VARCHAR2;

  -- Art eines Mediums nach der Dateiendung: BILD, TON, FILM, DOKUMENT oder SONSTIGES
  FUNCTION art(p_datei VARCHAR2) RETURN VARCHAR2;

END mdb_laden;
/
SHOW ERRORS PACKAGE mediadb.mdb_laden

CREATE OR REPLACE PACKAGE BODY mdb_laden AS

  TYPE t_werte IS TABLE OF VARCHAR2(4000) INDEX BY VARCHAR2(100);

  -- Kopfzeilen, die der feste Kern verbraucht
  c_kern CONSTANT VARCHAR2(200) := ',KENNUNG,MEDIUM,ART,TITEL,SCHLAGWORTE,SPRACHE,DAUER,DAUER_S,';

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

  FUNCTION endung(p_datei VARCHAR2) RETURN VARCHAR2 IS
    l_datei VARCHAR2(4000) := p_datei;
    l_punkt PLS_INTEGER;
  BEGIN
    IF INSTR(l_datei, '?') > 0 THEN
      l_datei := SUBSTR(l_datei, 1, INSTR(l_datei, '?') - 1);
    END IF;
    l_punkt := NVL(INSTR(l_datei, '.', -1), 0);
    IF l_punkt = 0 OR INSTR(l_datei, '/', l_punkt) > 0 THEN
      RETURN NULL;
    END IF;
    RETURN LOWER(SUBSTR(l_datei, l_punkt + 1, 10));
  END endung;

  FUNCTION mime(p_datei VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN CASE endung(p_datei)
             WHEN 'mp4'  THEN 'video/mp4'
             WHEN 'm4v'  THEN 'video/x-m4v'
             WHEN 'mov'  THEN 'video/quicktime'
             WHEN 'avi'  THEN 'video/x-msvideo'
             WHEN 'mkv'  THEN 'video/x-matroska'
             WHEN 'webm' THEN 'video/webm'
             WHEN 'mp3'  THEN 'audio/mpeg'
             WHEN 'wav'  THEN 'audio/wav'
             WHEN 'flac' THEN 'audio/flac'
             WHEN 'ogg'  THEN 'audio/ogg'
             WHEN 'm4a'  THEN 'audio/mp4'
             WHEN 'jpg'  THEN 'image/jpeg'
             WHEN 'jpeg' THEN 'image/jpeg'
             WHEN 'png'  THEN 'image/png'
             WHEN 'gif'  THEN 'image/gif'
             WHEN 'bmp'  THEN 'image/bmp'
             WHEN 'tif'  THEN 'image/tiff'
             WHEN 'tiff' THEN 'image/tiff'
             WHEN 'webp' THEN 'image/webp'
             WHEN 'pdf'  THEN 'application/pdf'
             WHEN 'json' THEN 'application/json'
             WHEN 'txt'  THEN 'text/plain'
             WHEN 'md'   THEN 'text/markdown'
             WHEN 'csv'  THEN 'text/csv'
             WHEN 'htm'  THEN 'text/html'
             WHEN 'html' THEN 'text/html'
             ELSE 'application/octet-stream'
           END;
  END mime;

  FUNCTION art(p_datei VARCHAR2) RETURN VARCHAR2 IS
    l_mime VARCHAR2(100) := mime(p_datei);
  BEGIN
    RETURN CASE
             WHEN l_mime LIKE 'video/%' THEN 'FILM'
             WHEN l_mime LIKE 'audio/%' THEN 'TON'
             WHEN l_mime LIKE 'image/%' THEN 'BILD'
             WHEN l_mime LIKE 'text/%' OR l_mime IN ('application/pdf', 'application/json') THEN 'DOKUMENT'
             ELSE 'SONSTIGES'
           END;
  END art;

  -- Eine Zahl mit Punkt oder Komma, unabhaengig von der Sprache der Sitzung. ORA-20922.
  FUNCTION zahl(p_kopf VARCHAR2, p_wert VARCHAR2) RETURN NUMBER IS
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
        'Kopfzeile ' || p_kopf || ': "' || SUBSTR(p_wert, 1, 60) || '" ist keine Zahl.');
  END zahl;

  -- Ein Datum JJJJ-MM-TT oder TT.MM.JJJJ. ORA-20922.
  FUNCTION datum(p_kopf VARCHAR2, p_wert VARCHAR2) RETURN DATE IS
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
      'Kopfzeile ' || p_kopf || ': "' || SUBSTR(p_wert, 1, 60) || '" ist kein Datum (JJJJ-MM-TT oder TT.MM.JJJJ).');
  END datum;

  -- J oder N aus J, JA, N, NEIN (auch YES, NO, 1, 0). ORA-20922.
  FUNCTION janein(p_kopf VARCHAR2, p_wert VARCHAR2) RETURN VARCHAR2 IS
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
      'Kopfzeile ' || p_kopf || ': "' || SUBSTR(p_wert, 1, 60) || '" ist weder Ja noch Nein.');
  END janein;

  -- Der Schluessel des Mediums mit dieser Kennung, NULL, wenn es keines gibt
  FUNCTION medium_id(p_tabelle VARCHAR2, p_kennung VARCHAR2) RETURN NUMBER IS
    l_id NUMBER;
  BEGIN
    EXECUTE IMMEDIATE 'SELECT MAX(medium_id) FROM ' || LOWER(p_tabelle) || ' WHERE kennung = :1'
      INTO l_id USING p_kennung;
    RETURN l_id;
  END medium_id;

  FUNCTION bezeichnung(p_bezeichnung VARCHAR2) RETURN VARCHAR2 IS
    l_bez VARCHAR2(4000) := TRIM(p_bezeichnung);
  BEGIN
    IF l_bez IS NULL OR LENGTH(l_bez) > 100 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_ungueltig,
        'Die Bezeichnung einer Fassung hat 1 bis 100 Zeichen.');
    END IF;
    RETURN l_bez;
  END bezeichnung;

  -- Legt die BFILE-Fassung eines Mediums an oder bringt sie auf den Stand der Datei.
  -- Eine Fassung dieser Bezeichnung, die nicht mehr BFILE ist, bleibt unberuehrt.
  PROCEDURE fassung_bfile(p_tabelle     VARCHAR2,
                          p_medium_id   NUMBER,
                          p_bezeichnung VARCHAR2,
                          p_haupt       VARCHAR2,
                          p_quelle_id   NUMBER,
                          p_quelle      VARCHAR2,
                          p_datei       VARCHAR2,
                          p_position    NUMBER) IS
    n         VARCHAR2(40) := LOWER(p_tabelle) || '_fassung';
    l_bytes   NUMBER;
    l_sha     VARCHAR2(64);
    l_id      NUMBER;
    l_art     VARCHAR2(5);
    l_alt_sha VARCHAR2(64);
    l_alt_dat VARCHAR2(1020);
    e_fehlt   EXCEPTION;
    PRAGMA EXCEPTION_INIT(e_fehlt, -20904);
  BEGIN
    EXECUTE IMMEDIATE 'SELECT MAX(fassung_id), MAX(speicherart), MAX(sha256), MAX(datei) FROM ' || n ||
                      ' WHERE medium_id = :1 AND bezeichnung = :2'
      INTO l_id, l_art, l_alt_sha, l_alt_dat USING p_medium_id, p_bezeichnung;
    IF l_art <> 'BFILE' THEN
      RETURN;
    END IF;
    BEGIN
      l_bytes := mdb_datei.laenge(p_quelle, p_datei);
    EXCEPTION
      WHEN e_fehlt THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_fassung_fehlt,
          'Die Datei ' || p_datei || ' der Fassung "' || p_bezeichnung || '" gibt es in der Quelle ' ||
          UPPER(TRIM(p_quelle)) || ' nicht.');
    END;
    l_sha := mdb_datei.sha256(p_quelle, p_datei);
    IF l_id IS NULL THEN
      EXECUTE IMMEDIATE
        'INSERT INTO ' || n || ' (medium_id, bezeichnung, hauptfassung, speicherart, quelle_id, datei,' ||
        ' dateiname, mime, bytes, sha256, position)' ||
        ' VALUES (:1, :2, :3, ''BFILE'', :4, :5, :6, :7, :8, :9, :10)'
        USING p_medium_id, p_bezeichnung, p_haupt, p_quelle_id, p_datei, p_datei, mime(p_datei), l_bytes, l_sha,
              p_position;
      EXECUTE IMMEDIATE 'SELECT MAX(fassung_id) FROM ' || n || ' WHERE medium_id = :1 AND bezeichnung = :2'
        INTO l_id USING p_medium_id, p_bezeichnung;
      -- Eigenschaften ueber ORDX (seit E3); ein Lesefehler haelt das Laden nicht auf
      mdb_eigenschaften.inhalt_neu(p_tabelle, l_id);
    ELSE
      EXECUTE IMMEDIATE
        'UPDATE ' || n || ' SET hauptfassung = :1, speicherart = ''BFILE'', inhalt = NULL, quelle_id = :2,' ||
        ' datei = :3, url = NULL, dateiname = :4, mime = :5, bytes = :6, sha256 = :7, position = :8' ||
        ' WHERE fassung_id = :9'
        USING p_haupt, p_quelle_id, p_datei, p_datei, mime(p_datei), l_bytes, l_sha, p_position, l_id;
      IF l_alt_sha IS NULL OR l_alt_sha <> l_sha OR l_alt_dat IS NULL OR l_alt_dat <> p_datei THEN
        mdb_eigenschaften.inhalt_neu(p_tabelle, l_id);
      ELSE
        mdb_eigenschaften.ergaenzen(p_tabelle, l_id);
      END IF;
    END IF;
  END fassung_bfile;

  -- Die Arbeit von medium und lade. Aendert nichts, wenn sie wirft.
  PROCEDURE lade_medium(p_tabelle   IN  VARCHAR2,
                        p_quelle    IN  VARCHAR2,
                        p_textdatei IN  VARCHAR2,
                        p_umhaengen IN  VARCHAR2,
                        p_ergebnis  OUT VARCHAR2,
                        p_kennung   OUT VARCHAR2,
                        p_fassungen OUT NUMBER,
                        p_marken    OUT NUMBER,
                        p_hinweis   OUT VARCHAR2) IS
    t            mdb_mediatabelle%ROWTYPE;
    n            VARCHAR2(30);
    l_quelle     mdb_quelle.name%TYPE;
    l_quelle_id  mdb_quelle.quelle_id%TYPE;
    l_text       CLOB;
    l_sha        VARCHAR2(64);
    l_alt_sha    VARCHAR2(64);
    l_alt_quelle NUMBER;
    l_alt_datei  VARCHAR2(255 CHAR);
    l_alt_art    VARCHAR2(10);
    l_gleich_ort BOOLEAN;
    l_fremd      VARCHAR2(4000);
    l_fq         VARCHAR2(4000);
    l_fq_id      NUMBER;
    l_fd         VARCHAR2(4000);
    l_kopf       t_werte;
    l_kennung    VARCHAR2(4000);
    l_id         NUMBER;
    l_haupt      VARCHAR2(4000);
    l_titel      VARCHAR2(4000);
    l_dauer      NUMBER;
    l_spalten    VARCHAR2(8000);
    l_binder     VARCHAR2(8000);
    l_setzen     VARCHAR2(8000);
    l_sql        VARCHAR2(32000);
    l_cursor     INTEGER;
    l_zeilen     INTEGER;
    l_wert       VARCHAR2(4000);
    l_zahl       NUMBER;
    l_datum      DATE;
    l_ohne       VARCHAR2(4000);
    l_position   PLS_INTEGER := 0;
    i            PLS_INTEGER := 0;
    l_gesichert  BOOLEAN := FALSE;

    -- Der Wert einer Kopfzeile, NULL, wenn es sie nicht gibt
    FUNCTION kopfwert(p_name VARCHAR2) RETURN VARCHAR2 IS
    BEGIN
      IF l_kopf.EXISTS(p_name) THEN
        RETURN l_kopf(p_name);
      END IF;
      RETURN NULL;
    END kopfwert;

    PROCEDURE gib_frei IS
    BEGIN
      IF l_text IS NOT NULL AND DBMS_LOB.ISTEMPORARY(l_text) = 1 THEN
        DBMS_LOB.FREETEMPORARY(l_text);
      END IF;
    END gib_frei;
  BEGIN
    t := tabelle(p_tabelle);
    n := LOWER(t.name);
    l_wert   := mdb_quellen.verzeichnis(p_quelle);      -- ORA-20901, wenn die Quelle unbekannt ist
    l_quelle := UPPER(TRIM(p_quelle));
    SELECT quelle_id INTO l_quelle_id FROM mdb_quelle WHERE name = l_quelle;

    SAVEPOINT mdb_medium;
    l_gesichert := TRUE;
    l_text := mdb_datei.text(p_quelle, p_textdatei);
    IF l_text IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig, 'Die Textdatei ' || p_textdatei || ' ist leer.');
    END IF;
    l_sha := mdb_datei.sha256(p_quelle, p_textdatei);

    FOR k IN (SELECT name, wert FROM TABLE(mdb_text.koepfe(l_text))) LOOP
      l_kopf(k.name) := k.wert;
    END LOOP;
    IF l_kopf.COUNT = 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig,
        'Die Textdatei ' || p_textdatei || ' hat keine Kopfzeilen (NAME: Wert).');
    END IF;

    l_kennung := TRIM(kopfwert('MEDIUM'));
    IF l_kennung IS NULL THEN
      l_kennung := l_quelle || '/' ||
                   NVL(kopfwert('KENNUNG'),
                       CASE WHEN INSTR(p_textdatei, '.', -1) > 1
                            THEN SUBSTR(p_textdatei, 1, INSTR(p_textdatei, '.', -1) - 1)
                            ELSE p_textdatei END);
    END IF;
    IF LENGTH(l_kennung) > 60 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_text_ungueltig,
        'Die Kennung hat mehr als 60 Zeichen: ' || SUBSTR(l_kennung, 1, 80));
    END IF;
    p_kennung := l_kennung;

    EXECUTE IMMEDIATE 'SELECT MAX(medium_id), MAX(text_sha256), MAX(text_quelle_id), MAX(text_datei), MAX(art)' ||
                      ' FROM ' || n || ' WHERE kennung = :1'
      INTO l_id, l_alt_sha, l_alt_quelle, l_alt_datei, l_alt_art USING l_kennung;
    l_gleich_ort := l_alt_datei IS NOT NULL AND l_alt_quelle = l_quelle_id AND l_alt_datei = p_textdatei;

    IF l_id IS NOT NULL AND l_alt_datei IS NOT NULL AND NOT l_gleich_ort AND NVL(UPPER(p_umhaengen), 'N') <> 'J' THEN
      -- das Medium haengt inzwischen an einer anderen Textdatei (seit C3)
      p_ergebnis := c_unveraendert;
      SELECT MAX(name) INTO l_fremd FROM mdb_quelle WHERE quelle_id = l_alt_quelle;
      l_fremd := 'Das Medium ' || l_kennung || ' hat inzwischen die Textdatei ' || l_fremd || '/' || l_alt_datei ||
                 ' - diese Datei wird nicht mehr geladen.';
    ELSIF l_id IS NOT NULL AND l_alt_sha = l_sha AND l_gleich_ort THEN
      p_ergebnis := c_unveraendert;
    ELSE
      p_ergebnis := CASE WHEN l_id IS NULL THEN c_geladen ELSE c_aktualisiert END;
      l_haupt := kopfwert('DATEI');
      l_titel := SUBSTR(NVL(kopfwert('TITEL'), l_kennung), 1, 400);
      l_dauer := ROUND(zahl('DAUER_S', kopfwert('DAUER_S')) * 1000);
      IF l_dauer IS NULL THEN
        l_dauer := mdb_text.ms(kopfwert('DAUER'));
      END IF;

      -- eigene Spalten: Namen fuer INSERT und UPDATE
      FOR s IN (SELECT name
                  FROM mdb_spalte
                 WHERE tabelle_id = t.tabelle_id
                   AND zustand = 'ANGELEGT'
                 ORDER BY position, spalte_id) LOOP
        i := i + 1;
        l_spalten := l_spalten || ', ' || LOWER(s.name);
        l_binder  := l_binder || ', :e' || i;
        l_setzen  := l_setzen || ', ' || LOWER(s.name) || ' = :e' || i;
      END LOOP;

      IF l_id IS NULL THEN
        l_sql := 'INSERT INTO ' || n || ' (kennung, titel, art, schlagworte, sprache, dauer_ms,' ||
                 ' text_quelle_id, text_datei, text, text_sha256, text_geladen_am' || l_spalten || ')' ||
                 ' VALUES (:kennung, :titel, :art, :schlagworte, :sprache, :dauer_ms,' ||
                 ' :text_quelle_id, :text_datei, :text, :text_sha256, SYSDATE' || l_binder || ')';
      ELSE
        l_sql := 'UPDATE ' || n || ' SET kennung = :kennung, titel = :titel, art = :art,' ||
                 ' schlagworte = :schlagworte, sprache = :sprache, dauer_ms = :dauer_ms,' ||
                 ' text_quelle_id = :text_quelle_id, text_datei = :text_datei, text = :text,' ||
                 ' text_sha256 = :text_sha256, text_geladen_am = SYSDATE' || l_setzen ||
                 ' WHERE medium_id = :medium_id';
      END IF;

      l_cursor := DBMS_SQL.OPEN_CURSOR;
      DBMS_SQL.PARSE(l_cursor, l_sql, DBMS_SQL.NATIVE);
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':kennung', l_kennung);
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':titel', l_titel);
      l_wert := SUBSTR(UPPER(TRIM(kopfwert('ART'))), 1, 20);
      IF l_wert IS NULL OR l_wert NOT IN ('BILD', 'TON', 'FILM', 'DOKUMENT', 'SONSTIGES') THEN
        l_wert := CASE WHEN l_haupt IS NULL THEN 'SONSTIGES' ELSE art(l_haupt) END;
      END IF;
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':art', l_wert);
      l_wert := kopfwert('SCHLAGWORTE');
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':schlagworte', l_wert);
      l_wert := SUBSTR(kopfwert('SPRACHE'), 1, 10);
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':sprache', l_wert);
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':dauer_ms', l_dauer);
      l_zahl := l_quelle_id;
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':text_quelle_id', l_zahl);
      l_wert := p_textdatei;
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':text_datei', l_wert);
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':text', l_text);
      DBMS_SQL.BIND_VARIABLE(l_cursor, ':text_sha256', l_sha);
      IF l_id IS NOT NULL THEN
        DBMS_SQL.BIND_VARIABLE(l_cursor, ':medium_id', l_id);
      END IF;

      -- eigene Spalten: Werte aus den gleichnamigen Kopfzeilen, nach Art umgesetzt
      i := 0;
      FOR s IN (SELECT name, art
                  FROM mdb_spalte
                 WHERE tabelle_id = t.tabelle_id
                   AND zustand = 'ANGELEGT'
                 ORDER BY position, spalte_id) LOOP
        i := i + 1;
        IF s.art = 'ZAHL' THEN
          l_zahl := zahl(s.name, kopfwert(s.name));
          DBMS_SQL.BIND_VARIABLE(l_cursor, ':e' || i, l_zahl);
        ELSIF s.art = 'DATUM' THEN
          l_datum := datum(s.name, kopfwert(s.name));
          DBMS_SQL.BIND_VARIABLE(l_cursor, ':e' || i, l_datum);
        ELSIF s.art = 'JANEIN' THEN
          l_wert := janein(s.name, kopfwert(s.name));
          DBMS_SQL.BIND_VARIABLE(l_cursor, ':e' || i, l_wert);
        ELSE
          l_wert := kopfwert(s.name);
          DBMS_SQL.BIND_VARIABLE(l_cursor, ':e' || i, l_wert);
        END IF;
      END LOOP;

      BEGIN
        l_zeilen := DBMS_SQL.EXECUTE(l_cursor);
      EXCEPTION
        WHEN OTHERS THEN
          -- zu lang fuer die Spalte, Pflichtspalte leer, Wert nicht in der Auswahl
          IF SQLCODE IN (-12899, -1400, -1407, -2290) THEN
            RAISE_APPLICATION_ERROR(mdb_fehler.c_wert_ungueltig,
              'Ein Wert der Textdatei passt nicht zur Mediatabelle: ' || einzeilig(SQLERRM));
          END IF;
          RAISE;
      END;
      DBMS_SQL.CLOSE_CURSOR(l_cursor);
      IF l_id IS NULL THEN
        l_id := medium_id(t.name, l_kennung);
      END IF;

      -- Fassungen: jede Kopfzeile, die mit DATEI beginnt
      FOR k IN (SELECT name, wert FROM TABLE(mdb_text.koepfe(l_text))) LOOP
        IF (k.name = 'DATEI' OR SUBSTR(k.name, 1, 6) = 'DATEI_') AND k.wert IS NOT NULL THEN
          l_position := l_position + 1;
          -- QUELLE/datei zeigt in eine andere Quelle als die der Textdatei (seit C3)
          l_fq    := l_quelle;
          l_fq_id := l_quelle_id;
          l_fd    := k.wert;
          IF INSTR(k.wert, '/') > 0 THEN
            l_fq := UPPER(TRIM(SUBSTR(k.wert, 1, INSTR(k.wert, '/') - 1)));
            l_fd := TRIM(SUBSTR(k.wert, INSTR(k.wert, '/') + 1));
            l_wert := mdb_quellen.verzeichnis(l_fq);      -- ORA-20901, wenn die Quelle unbekannt ist
            SELECT quelle_id INTO l_fq_id FROM mdb_quelle WHERE name = l_fq;
          END IF;
          fassung_bfile(t.name, l_id,
                        CASE WHEN k.name = 'DATEI' THEN 'Original'
                             ELSE INITCAP(REPLACE(SUBSTR(k.name, 7), '_', ' ')) END,
                        CASE WHEN k.name = 'DATEI' THEN 'J' ELSE 'N' END,
                        l_fq_id, l_fq, l_fd, l_position);
        END IF;
      END LOOP;

      -- Marken ersetzen
      EXECUTE IMMEDIATE 'DELETE FROM ' || n || '_marke WHERE medium_id = :1' USING l_id;
      EXECUTE IMMEDIATE 'INSERT INTO ' || n || '_marke (medium_id, art, ab_ms, text)' ||
                        ' SELECT :1, m.art, m.ab_ms, m.text FROM TABLE(mdb_text.marken(:2)) m'
        USING l_id, l_text;
    END IF;

    EXECUTE IMMEDIATE 'SELECT (SELECT COUNT(*) FROM ' || n || '_fassung WHERE medium_id = :1),' ||
                      ' (SELECT COUNT(*) FROM ' || n || '_marke WHERE medium_id = :2) FROM dual'
      INTO p_fassungen, p_marken USING l_id, l_id;

    -- Kopfzeilen, die nirgends hingehen
    l_wert := l_kopf.FIRST;
    WHILE l_wert IS NOT NULL LOOP
      SELECT COUNT(*)
        INTO l_zeilen
        FROM mdb_spalte
       WHERE tabelle_id = t.tabelle_id
         AND zustand = 'ANGELEGT'
         AND name = l_wert;
      IF l_zeilen = 0 AND INSTR(c_kern, ',' || l_wert || ',') = 0
         AND l_wert <> 'DATEI' AND SUBSTR(l_wert, 1, 6) <> 'DATEI_' THEN
        l_ohne := l_ohne || CASE WHEN l_ohne IS NOT NULL THEN ', ' END || l_wert;
      END IF;
      l_wert := l_kopf.NEXT(l_wert);
    END LOOP;
    IF l_fremd IS NOT NULL THEN
      p_hinweis := SUBSTR(l_fremd, 1, 4000);
    ELSIF l_ohne IS NOT NULL THEN
      p_hinweis := SUBSTR('Kopfzeilen ohne Spalte: ' || l_ohne, 1, 4000);
    END IF;

    gib_frei;
  EXCEPTION
    WHEN OTHERS THEN
      IF l_cursor IS NOT NULL AND DBMS_SQL.IS_OPEN(l_cursor) THEN
        DBMS_SQL.CLOSE_CURSOR(l_cursor);
      END IF;
      gib_frei;
      IF l_gesichert THEN
        ROLLBACK TO mdb_medium;
      END IF;
      RAISE;
  END lade_medium;

  -- ------------------------------------------------------------- oeffentlich

  FUNCTION medium(p_tabelle VARCHAR2, p_quelle VARCHAR2, p_textdatei VARCHAR2) RETURN VARCHAR2 IS
    l_ergebnis  VARCHAR2(15);
    l_kennung   VARCHAR2(4000);
    l_fassungen NUMBER;
    l_marken    NUMBER;
    l_hinweis   VARCHAR2(4000);
  BEGIN
    lade_medium(p_tabelle, p_quelle, p_textdatei, 'N', l_ergebnis, l_kennung, l_fassungen, l_marken, l_hinweis);
    RETURN l_ergebnis;
  END medium;

  FUNCTION medium(p_tabelle VARCHAR2, p_quelle VARCHAR2, p_textdatei VARCHAR2, p_umhaengen VARCHAR2)
    RETURN VARCHAR2 IS
    l_ergebnis  VARCHAR2(15);
    l_kennung   VARCHAR2(4000);
    l_fassungen NUMBER;
    l_marken    NUMBER;
    l_hinweis   VARCHAR2(4000);
  BEGIN
    lade_medium(p_tabelle, p_quelle, p_textdatei, p_umhaengen, l_ergebnis, l_kennung, l_fassungen, l_marken,
                l_hinweis);
    RETURN l_ergebnis;
  END medium;

  FUNCTION lauf_beginnen(p_tabelle VARCHAR2, p_bemerkung VARCHAR2 DEFAULT NULL) RETURN NUMBER IS
    t      mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    l_lauf NUMBER;
  BEGIN
    INSERT INTO mdb_ladelauf (tabelle, bemerkung, benutzer)
    VALUES (t.name, SUBSTR(p_bemerkung, 1, 400), SYS_CONTEXT('USERENV', 'SESSION_USER'))
    RETURNING lauf_id INTO l_lauf;
    COMMIT;
    RETURN l_lauf;
  END lauf_beginnen;

  -- Der laufende Lauf. ORA-20920, wenn es ihn nicht gibt oder er beendet ist.
  FUNCTION lauf(p_lauf_id NUMBER) RETURN mdb_ladelauf%ROWTYPE IS
    l mdb_ladelauf%ROWTYPE;
  BEGIN
    BEGIN
      SELECT *
        INTO l
        FROM mdb_ladelauf
       WHERE lauf_id = p_lauf_id;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_lauf_unbekannt,
          'Den Ladelauf ' || NVL(TO_CHAR(p_lauf_id), '(leer)') || ' gibt es nicht.');
    END;
    IF l.zustand <> 'LAEUFT' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_lauf_unbekannt, 'Der Ladelauf ' || p_lauf_id || ' ist schon beendet.');
    END IF;
    RETURN l;
  END lauf;

  PROCEDURE lade(p_lauf_id NUMBER, p_quelle VARCHAR2, p_textdatei VARCHAR2) IS
    l           mdb_ladelauf%ROWTYPE := lauf(p_lauf_id);
    l_ergebnis  VARCHAR2(15);
    l_kennung   VARCHAR2(4000);
    l_fassungen NUMBER;
    l_marken    NUMBER;
    l_hinweis   VARCHAR2(4000);
    l_meldung   VARCHAR2(4000);
    l_beginn    NUMBER := DBMS_UTILITY.GET_TIME;
  BEGIN
    BEGIN
      lade_medium(l.tabelle, p_quelle, p_textdatei, 'N', l_ergebnis, l_kennung, l_fassungen, l_marken, l_hinweis);
    EXCEPTION
      WHEN OTHERS THEN
        l_ergebnis  := c_fehler;
        l_meldung   := einzeilig(SQLERRM);
        l_fassungen := NULL;
        l_marken    := NULL;
    END;
    INSERT INTO mdb_ladezeile (lauf_id, quelle, datei, kennung, ergebnis, fassungen, marken, hinweis, meldung, dauer_ms)
    VALUES (p_lauf_id, SUBSTR(UPPER(TRIM(p_quelle)), 1, 30), SUBSTR(p_textdatei, 1, 255), SUBSTR(l_kennung, 1, 60),
            l_ergebnis, l_fassungen, l_marken, l_hinweis, l_meldung, (DBMS_UTILITY.GET_TIME - l_beginn) * 10);
    COMMIT;
  END lade;

  PROCEDURE lauf_beenden(p_lauf_id NUMBER) IS
    l mdb_ladelauf%ROWTYPE := lauf(p_lauf_id);
  BEGIN
    UPDATE mdb_ladelauf
       SET ende = SYSTIMESTAMP,
           zustand = 'FERTIG',
           geladen      = (SELECT COUNT(*) FROM mdb_ladezeile WHERE lauf_id = l.lauf_id AND ergebnis = c_geladen),
           aktualisiert = (SELECT COUNT(*) FROM mdb_ladezeile WHERE lauf_id = l.lauf_id AND ergebnis = c_aktualisiert),
           unveraendert = (SELECT COUNT(*) FROM mdb_ladezeile WHERE lauf_id = l.lauf_id AND ergebnis = c_unveraendert),
           fehler       = (SELECT COUNT(*) FROM mdb_ladezeile WHERE lauf_id = l.lauf_id AND ergebnis = c_fehler)
     WHERE lauf_id = l.lauf_id;
    COMMIT;
  END lauf_beenden;

  FUNCTION einlagern(p_tabelle     VARCHAR2,
                     p_kennung     VARCHAR2,
                     p_bezeichnung VARCHAR2,
                     p_quelle      VARCHAR2,
                     p_datei       VARCHAR2) RETURN VARCHAR2 IS
    t          mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n          VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_bez      VARCHAR2(400) := bezeichnung(p_bezeichnung);
    l_medium   NUMBER := medium_id(t.name, p_kennung);
    l_inhalt   BLOB;
    l_sha      VARCHAR2(64);
    l_bytes    NUMBER;
    l_id       NUMBER;
    l_art      VARCHAR2(5);
    l_alt_sha  VARCHAR2(64);
    l_position NUMBER;
    l_ergebnis VARCHAR2(15);
  BEGIN
    IF l_medium IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
        'Die Mediatabelle ' || t.name || ' hat kein Medium mit der Kennung ' || NVL(SUBSTR(p_kennung, 1, 80), '(leer)') || '.');
    END IF;
    l_inhalt := mdb_datei.inhalt(p_quelle, p_datei);
    l_sha    := mdb_datei.sha256(l_inhalt);
    l_bytes  := DBMS_LOB.GETLENGTH(l_inhalt);

    EXECUTE IMMEDIATE 'SELECT MAX(fassung_id), MAX(speicherart), MAX(sha256) FROM ' || n ||
                      ' WHERE medium_id = :1 AND bezeichnung = :2'
      INTO l_id, l_art, l_alt_sha USING l_medium, l_bez;

    IF l_id IS NOT NULL AND l_art = 'BLOB' AND l_alt_sha = l_sha THEN
      mdb_eigenschaften.ergaenzen(t.name, l_id);
      l_ergebnis := c_unveraendert;
    ELSIF l_id IS NULL THEN
      EXECUTE IMMEDIATE 'SELECT NVL(MAX(position), 0) + 1 FROM ' || n || ' WHERE medium_id = :1'
        INTO l_position USING l_medium;
      EXECUTE IMMEDIATE
        'INSERT INTO ' || n || ' (medium_id, bezeichnung, speicherart, inhalt, dateiname, mime, bytes, sha256, position)' ||
        ' VALUES (:1, :2, ''BLOB'', :3, :4, :5, :6, :7, :8)'
        USING l_medium, l_bez, l_inhalt, p_datei, mime(p_datei), l_bytes, l_sha, l_position;
      EXECUTE IMMEDIATE 'SELECT MAX(fassung_id) FROM ' || n || ' WHERE medium_id = :1 AND bezeichnung = :2'
        INTO l_id USING l_medium, l_bez;
      mdb_eigenschaften.inhalt_neu(t.name, l_id);
      l_ergebnis := c_geladen;
    ELSE
      EXECUTE IMMEDIATE
        'UPDATE ' || n || ' SET speicherart = ''BLOB'', inhalt = :1, quelle_id = NULL, datei = NULL, url = NULL,' ||
        ' dateiname = :2, mime = :3, bytes = :4, sha256 = :5 WHERE fassung_id = :6'
        USING l_inhalt, p_datei, mime(p_datei), l_bytes, l_sha, l_id;
      mdb_eigenschaften.inhalt_neu(t.name, l_id);
      l_ergebnis := c_aktualisiert;
    END IF;
    IF DBMS_LOB.ISTEMPORARY(l_inhalt) = 1 THEN
      DBMS_LOB.FREETEMPORARY(l_inhalt);
    END IF;
    RETURN l_ergebnis;
  END einlagern;

  FUNCTION verweisen(p_tabelle     VARCHAR2,
                     p_kennung     VARCHAR2,
                     p_bezeichnung VARCHAR2,
                     p_url         VARCHAR2) RETURN VARCHAR2 IS
    t          mdb_mediatabelle%ROWTYPE := tabelle(p_tabelle);
    n          VARCHAR2(40) := LOWER(t.name) || '_fassung';
    l_bez      VARCHAR2(400) := bezeichnung(p_bezeichnung);
    l_medium   NUMBER := medium_id(t.name, p_kennung);
    l_url      VARCHAR2(4000) := TRIM(p_url);
    l_name     VARCHAR2(4000);
    l_id       NUMBER;
    l_art      VARCHAR2(5);
    l_alt_url  VARCHAR2(2000);
    l_position NUMBER;
  BEGIN
    IF l_medium IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_medium_unbekannt,
        'Die Mediatabelle ' || t.name || ' hat kein Medium mit der Kennung ' || NVL(SUBSTR(p_kennung, 1, 80), '(leer)') || '.');
    END IF;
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

    EXECUTE IMMEDIATE 'SELECT MAX(fassung_id), MAX(speicherart), MAX(url) FROM ' || n ||
                      ' WHERE medium_id = :1 AND bezeichnung = :2'
      INTO l_id, l_art, l_alt_url USING l_medium, l_bez;

    IF l_id IS NOT NULL AND l_art = 'URL' AND l_alt_url = l_url THEN
      RETURN c_unveraendert;
    ELSIF l_id IS NULL THEN
      EXECUTE IMMEDIATE 'SELECT NVL(MAX(position), 0) + 1 FROM ' || n || ' WHERE medium_id = :1'
        INTO l_position USING l_medium;
      EXECUTE IMMEDIATE
        'INSERT INTO ' || n || ' (medium_id, bezeichnung, speicherart, url, dateiname, mime, position)' ||
        ' VALUES (:1, :2, ''URL'', :3, :4, :5, :6)'
        USING l_medium, l_bez, l_url, l_name, mime(l_name), l_position;
      RETURN c_geladen;
    END IF;
    EXECUTE IMMEDIATE
      'UPDATE ' || n || ' SET speicherart = ''URL'', inhalt = NULL, quelle_id = NULL, datei = NULL, url = :1,' ||
      ' dateiname = :2, mime = :3, bytes = NULL, sha256 = NULL WHERE fassung_id = :4'
      USING l_url, l_name, mime(l_name), l_id;
    -- hinter der neuen Adresse steht ein anderer Inhalt: Das Studio liest ihn neu
    BEGIN
      mdb_eigenschaften.verwerfen(t.name, l_id);
    EXCEPTION
      WHEN OTHERS THEN
        NULL;
    END;
    RETURN c_aktualisiert;
  END verweisen;

END mdb_laden;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_laden
