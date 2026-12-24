-- ===========================================================================
-- MEDIADB - Stufe A3 / 43: Paket MDB_TEXT, der Leser der Textdatei
--
-- Zerlegt die Beschreibung eines Mediums (docs/KONZEPT.md, "Die Textdatei"):
--
--   Kopfzeilen   NAME: Wert        Name aus A-Z, 0-9 und _, bis zum ersten
--                                  Abschnitt
--   Abschnitte   == NAME ==        danach freier Text bis zum naechsten
--   Marken       0:42  Text        in den Abschnitten KAPITEL (Art KAPITEL)
--                                  und GESPROCHENER TEXT (Art TEXT); eine
--                                  Zeile ohne Zeit setzt die Marke davor fort
--
--   SELECT * FROM TABLE(mdb_text.koepfe(mdb_datei.text('VIDEOS_CTX', 'e01_ctx_rundgang.txt')));
--   SELECT * FROM TABLE(mdb_text.marken(mdb_datei.text('VIDEOS_CTX', 'e01_ctx_rundgang.txt')));
--   SELECT mdb_text.ms('1:07') FROM dual;      -- 67000
--
-- Liest nur, wirft nicht: Was nicht ins Muster passt, wird uebergangen. Ein
-- BOM am Anfang wird ueberlesen, Zeilenenden duerfen LF oder CRLF sein.
-- Namen werden mit TRANSLATE geprueft, nicht mit regulaeren Ausdruecken
-- (Befund A2: Bereiche wie [A-Z] haengen an NLS_SORT).
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 43 MEDIADB: Paket MDB_TEXT ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_text AUTHID DEFINER AS

  TYPE t_kopf IS RECORD (
    name VARCHAR2(100),
    wert VARCHAR2(4000));
  TYPE t_koepfe IS TABLE OF t_kopf;

  TYPE t_teil IS RECORD (
    name   VARCHAR2(100),
    zeilen NUMBER);               -- Zeilen mit Inhalt
  TYPE t_teile IS TABLE OF t_teil;

  TYPE t_marke IS RECORD (
    art   VARCHAR2(10),           -- KAPITEL oder TEXT
    ab_ms NUMBER,
    text  VARCHAR2(4000));
  TYPE t_marken IS TABLE OF t_marke;

  -- Die Kopfzeilen in der Reihenfolge der Datei
  FUNCTION koepfe(p_text CLOB) RETURN t_koepfe PIPELINED;

  -- Der Wert einer Kopfzeile, NULL, wenn es sie nicht gibt
  FUNCTION kopf(p_text CLOB, p_name VARCHAR2) RETURN VARCHAR2;

  -- Die Abschnitte in der Reihenfolge der Datei
  FUNCTION abschnitte(p_text CLOB) RETURN t_teile PIPELINED;

  -- Der Text eines Abschnitts ohne die Zeile == NAME ==, NULL, wenn es ihn nicht gibt
  FUNCTION abschnitt(p_text CLOB, p_name VARCHAR2) RETURN CLOB;

  -- Die Sprungmarken aus KAPITEL und GESPROCHENER TEXT
  FUNCTION marken(p_text CLOB) RETURN t_marken PIPELINED;

  -- Eine Zeitangabe m:ss oder h:mm:ss in Millisekunden, NULL, wenn es keine ist
  FUNCTION ms(p_zeit VARCHAR2) RETURN NUMBER;

END mdb_text;
/
SHOW ERRORS PACKAGE mediadb.mdb_text

CREATE OR REPLACE PACKAGE BODY mdb_text AS

  c_nl CONSTANT VARCHAR2(1) := CHR(10);

  -- Erste Stelle des Textes hinter einem BOM
  FUNCTION anfang(p_text CLOB) RETURN NUMBER IS
  BEGIN
    IF p_text IS NOT NULL AND DBMS_LOB.GETLENGTH(p_text) > 0
       AND DBMS_LOB.SUBSTR(p_text, 1, 1) = UNISTR('\FEFF') THEN
      RETURN 2;
    END IF;
    RETURN 1;
  END anfang;

  -- Liest die Zeile ab p_pos (ohne Zeilenende und ohne Leerraum am Ende) und
  -- rueckt p_pos hinter ihr Zeilenende. FALSE, wenn der Text zu Ende ist.
  FUNCTION lies_zeile(p_text CLOB, p_laenge NUMBER, p_pos IN OUT NUMBER, p_zeile OUT VARCHAR2) RETURN BOOLEAN IS
    l_ende NUMBER;
  BEGIN
    p_zeile := NULL;
    IF p_text IS NULL OR p_pos > p_laenge THEN
      RETURN FALSE;
    END IF;
    l_ende := NVL(DBMS_LOB.INSTR(p_text, c_nl, p_pos), 0);
    IF l_ende = 0 THEN
      l_ende := p_laenge + 1;
    END IF;
    IF l_ende > p_pos THEN
      p_zeile := RTRIM(DBMS_LOB.SUBSTR(p_text, LEAST(l_ende - p_pos, 4000), p_pos), ' ' || CHR(9) || CHR(13));
    END IF;
    p_pos := l_ende + 1;
    RETURN TRUE;
  END lies_zeile;

  FUNCTION ist_kopfname(p_name VARCHAR2) RETURN BOOLEAN IS
  BEGIN
    RETURN p_name IS NOT NULL
       AND LENGTH(p_name) <= 100
       AND TRANSLATE(p_name, '#ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_', '#') IS NULL
       AND TRANSLATE(SUBSTR(p_name, 1, 1), '#0123456789_', '#') IS NOT NULL;
  END ist_kopfname;

  -- Der Name aus einer Zeile == NAME ==, NULL, wenn die Zeile keine solche ist
  FUNCTION teilname(p_zeile VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    IF p_zeile LIKE '==%==' AND LENGTH(p_zeile) > 4 THEN
      RETURN SUBSTR(UPPER(TRIM(TRIM(BOTH '=' FROM p_zeile))), 1, 100);
    END IF;
    RETURN NULL;
  END teilname;

  FUNCTION koepfe(p_text CLOB) RETURN t_koepfe PIPELINED IS
    l_laenge  NUMBER := NVL(DBMS_LOB.GETLENGTH(p_text), 0);
    l_pos     NUMBER := anfang(p_text);
    l_zeile   VARCHAR2(32767);
    l_trenner PLS_INTEGER;
    k         t_kopf;
  BEGIN
    WHILE lies_zeile(p_text, l_laenge, l_pos, l_zeile) LOOP
      EXIT WHEN l_zeile LIKE '==%';
      l_trenner := NVL(INSTR(l_zeile, ':'), 0);
      IF l_trenner > 1 AND ist_kopfname(SUBSTR(l_zeile, 1, l_trenner - 1)) THEN
        k.name := SUBSTR(l_zeile, 1, l_trenner - 1);
        k.wert := SUBSTRB(TRIM(SUBSTR(l_zeile, l_trenner + 1)), 1, 4000);
        PIPE ROW (k);
      END IF;
    END LOOP;
    RETURN;
  END koepfe;

  FUNCTION kopf(p_text CLOB, p_name VARCHAR2) RETURN VARCHAR2 IS
    l_name VARCHAR2(200) := SUBSTR(UPPER(TRIM(p_name)), 1, 200);
  BEGIN
    FOR k IN (SELECT name, wert FROM TABLE(mdb_text.koepfe(p_text))) LOOP
      IF k.name = l_name THEN
        RETURN k.wert;
      END IF;
    END LOOP;
    RETURN NULL;
  END kopf;

  FUNCTION abschnitte(p_text CLOB) RETURN t_teile PIPELINED IS
    l_laenge NUMBER := NVL(DBMS_LOB.GETLENGTH(p_text), 0);
    l_pos    NUMBER := anfang(p_text);
    l_zeile  VARCHAR2(32767);
    l_name   VARCHAR2(100);
    t        t_teil;
    l_offen  BOOLEAN := FALSE;
  BEGIN
    WHILE lies_zeile(p_text, l_laenge, l_pos, l_zeile) LOOP
      l_name := teilname(l_zeile);
      IF l_name IS NOT NULL THEN
        IF l_offen THEN
          PIPE ROW (t);
        END IF;
        t.name   := l_name;
        t.zeilen := 0;
        l_offen  := TRUE;
      ELSIF l_offen AND l_zeile IS NOT NULL THEN
        t.zeilen := t.zeilen + 1;
      END IF;
    END LOOP;
    IF l_offen THEN
      PIPE ROW (t);
    END IF;
    RETURN;
  END abschnitte;

  FUNCTION abschnitt(p_text CLOB, p_name VARCHAR2) RETURN CLOB IS
    l_laenge NUMBER := NVL(DBMS_LOB.GETLENGTH(p_text), 0);
    l_pos    NUMBER := anfang(p_text);
    l_zeile  VARCHAR2(32767);
    l_such   VARCHAR2(200) := SUBSTR(UPPER(TRIM(p_name)), 1, 200);
    l_name   VARCHAR2(100);
    l_drin   BOOLEAN := FALSE;
    l_da     BOOLEAN := FALSE;
    l_aus    CLOB;
  BEGIN
    WHILE lies_zeile(p_text, l_laenge, l_pos, l_zeile) LOOP
      l_name := teilname(l_zeile);
      IF l_name IS NOT NULL THEN
        EXIT WHEN l_drin;
        IF l_name = l_such THEN
          l_drin := TRUE;
          l_da   := TRUE;
        END IF;
      ELSIF l_drin THEN
        l_aus := l_aus || l_zeile || c_nl;
      END IF;
    END LOOP;
    IF NOT l_da THEN
      RETURN NULL;
    END IF;
    RETURN RTRIM(l_aus, c_nl);
  END abschnitt;

  FUNCTION marken(p_text CLOB) RETURN t_marken PIPELINED IS
    l_laenge NUMBER := NVL(DBMS_LOB.GETLENGTH(p_text), 0);
    l_pos    NUMBER := anfang(p_text);
    l_zeile  VARCHAR2(32767);
    l_name   VARCHAR2(100);
    l_art    VARCHAR2(10);
    l_leer   PLS_INTEGER;
    l_zeit   NUMBER;
    m        t_marke;
    l_offen  BOOLEAN := FALSE;
  BEGIN
    WHILE lies_zeile(p_text, l_laenge, l_pos, l_zeile) LOOP
      l_name := teilname(l_zeile);
      IF l_name IS NOT NULL THEN
        IF l_offen THEN
          PIPE ROW (m);
          l_offen := FALSE;
        END IF;
        l_art := CASE l_name WHEN 'KAPITEL' THEN 'KAPITEL' WHEN 'GESPROCHENER TEXT' THEN 'TEXT' END;
      ELSIF l_art IS NOT NULL AND TRIM(l_zeile) IS NOT NULL THEN
        l_zeile := TRIM(l_zeile);
        l_leer  := NVL(INSTR(l_zeile, ' '), 0);
        l_zeit  := NULL;
        IF l_leer > 1 THEN
          l_zeit := ms(SUBSTR(l_zeile, 1, l_leer - 1));
        END IF;
        IF l_zeit IS NOT NULL THEN
          IF l_offen THEN
            PIPE ROW (m);
          END IF;
          m.art   := l_art;
          m.ab_ms := l_zeit;
          m.text  := SUBSTRB(TRIM(SUBSTR(l_zeile, l_leer + 1)), 1, 4000);
          l_offen := TRUE;
        ELSIF l_offen THEN
          m.text := SUBSTRB(m.text || ' ' || l_zeile, 1, 4000);
        END IF;
      END IF;
    END LOOP;
    IF l_offen THEN
      PIPE ROW (m);
    END IF;
    RETURN;
  END marken;

  FUNCTION ms(p_zeit VARCHAR2) RETURN NUMBER IS
    l_zeit VARCHAR2(40) := SUBSTR(TRIM(p_zeit), 1, 40);
    l_eins PLS_INTEGER;
    l_zwei PLS_INTEGER;
  BEGIN
    IF l_zeit IS NULL OR LENGTH(l_zeit) > 12 OR TRANSLATE(l_zeit, '#0123456789:', '#') IS NOT NULL THEN
      RETURN NULL;
    END IF;
    l_eins := INSTR(l_zeit, ':');
    IF l_eins < 2 THEN
      RETURN NULL;
    END IF;
    l_zwei := INSTR(l_zeit, ':', l_eins + 1);
    IF l_zwei = 0 THEN
      IF LENGTH(l_zeit) - l_eins <> 2 THEN
        RETURN NULL;
      END IF;
      RETURN (TO_NUMBER(SUBSTR(l_zeit, 1, l_eins - 1)) * 60 + TO_NUMBER(SUBSTR(l_zeit, l_eins + 1))) * 1000;
    END IF;
    IF l_zwei - l_eins <> 3 OR LENGTH(l_zeit) - l_zwei <> 2 THEN
      RETURN NULL;
    END IF;
    RETURN ((TO_NUMBER(SUBSTR(l_zeit, 1, l_eins - 1)) * 60
             + TO_NUMBER(SUBSTR(l_zeit, l_eins + 1, 2))) * 60
             + TO_NUMBER(SUBSTR(l_zeit, l_zwei + 1))) * 1000;
  END ms;

END mdb_text;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_text
