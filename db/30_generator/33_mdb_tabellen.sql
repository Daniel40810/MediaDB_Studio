-- ===========================================================================
-- MEDIADB - Stufe A2 / 33: Paket MDB_TABELLEN, der Tabellen-Generator
--
-- Erzeugt aus einem Entwurf im Katalog eine Mediatabelle. Aus dem Namen X
-- entstehen (Entscheidung 7 zu Stufe A):
--
--   X          die Medien: Kennung, Titel, Art, Schlagworte, Sprache, Dauer,
--              die Beschreibung (Quelle und Dateiname der Textdatei, der Text
--              als CLOB, SHA-256, geladen am) und die eigenen Spalten
--   X_FASSUNG  die Dateien eines Mediums, je Fassung eine Speicherart:
--              BLOB (Inhalt in der Datenbank), BFILE (Quelle und Dateiname)
--              oder URL
--              dazu ihre Eigenschaften (seit E3): die Antwort von ORDX als
--              JSON, wann und von wem gelesen - siehe MDB_EIGENSCHAFTEN
--   X_MARKE    Sprungmarken: Kapitel und gesprochener Text mit Zeit in ms
--   X_V, X_FASSUNG_V  Sichten mit dem echten BFILE-Wert (Entscheidung 2 zu A2)
--   dazu drei Sequenzen und drei Trigger
--
-- Ablauf (Entscheidung 1 zu A2):
--   mdb_tabellen.entwerfen('FOTO', 'Fotos');
--   mdb_tabellen.spalte('FOTO', 'ORT', 'Aufnahmeort', 'TEXT', 100);
--   SELECT mdb_tabellen.ddl('FOTO') FROM dual;     -- ansehen
--   mdb_tabellen.anlegen('FOTO');                  -- ausfuehren
--
-- Eigene Spalten (Entscheidung 8 zu Stufe A):
--   TEXT    VARCHAR2(n CHAR), n von 1 bis 4000, Vorgabe 200
--   ZAHL    NUMBER
--   DATUM   DATE
--   JANEIN  CHAR(1) mit J oder N
--   AUSWAHL VARCHAR2(100 CHAR) mit Pruefbedingung; die Werte durch | getrennt
--
-- Spaeter (Entscheidung 3 zu A2): spalte fuegt einer angelegten Tabelle eine
-- Spalte hinzu; spalte_entfernen nimmt sie nur weg, solange sie leer ist.
-- entfernen (Entscheidung 5) loescht eine angelegte Tabelle nur, wenn sie leer
-- ist oder p_mit_daten => 'J' gesetzt wird.
--
-- Scheitert das Anlegen, raeumt das Paket die schon erzeugten Objekte ab.
-- Jede ausgefuehrte Anweisung steht in MDB_PROTOKOLL.
--
-- Das Paket schliesst seine Aenderungen selbst ab (COMMIT): DDL tut das
-- ohnehin, und der Katalog soll nie hinter den Tabellen zurueckbleiben.
--
-- Fehler: ORA-20906 Name ungueltig, ORA-20910 Mediatabelle unbekannt,
-- ORA-20911 Name belegt, ORA-20912 falscher Zustand, ORA-20913 nicht leer,
-- ORA-20914 Angaben zur Spalte ungueltig, ORA-20915 Spalte unbekannt,
-- ORA-20916 DDL gescheitert.
--
-- nachruesten (seit E3) bringt eine Mediatabelle aus einem aelteren Stand auf
-- den heutigen Aufbau; der Nachtrag ruft es fuer jede, die es schon gibt.
-- AUTHID DEFINER.
-- ===========================================================================

PROMPT
PROMPT === 33 MEDIADB: Paket MDB_TABELLEN ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_tabellen AUTHID DEFINER AS

  c_entwurf  CONSTANT VARCHAR2(10) := 'ENTWURF';
  c_angelegt CONSTANT VARCHAR2(10) := 'ANGELEGT';

  -- Legt den Entwurf einer Mediatabelle im Katalog an. Erzeugt noch nichts.
  PROCEDURE entwerfen(p_name         VARCHAR2,
                      p_titel        VARCHAR2,
                      p_beschreibung VARCHAR2 DEFAULT NULL);

  -- Eine eigene Spalte: im Entwurf vorgemerkt, bei einer angelegten Tabelle
  -- sofort hinzugefuegt. Eine Pflichtspalte geht nur in eine leere Tabelle.
  PROCEDURE spalte(p_tabelle VARCHAR2,
                   p_name    VARCHAR2,
                   p_titel   VARCHAR2,
                   p_art     VARCHAR2,
                   p_laenge  NUMBER   DEFAULT NULL,
                   p_pflicht VARCHAR2 DEFAULT 'N',
                   p_auswahl VARCHAR2 DEFAULT NULL);

  -- Aendert Titel und Beschreibung einer Mediatabelle, im Entwurf wie danach (seit 0.3.1).
  PROCEDURE titel_aendern(p_name         VARCHAR2,
                          p_titel        VARCHAR2,
                          p_beschreibung VARCHAR2 DEFAULT NULL);

  -- Aendert eine eigene Spalte (seit 0.3.1). Ohne p_art nur den Titel - das geht
  -- immer. Mit p_art gelten Art, Laenge, Pflicht und Auswahl wie angegeben - das
  -- geht nur im Entwurf (sonst ORA-20912). Der Name bleibt.
  PROCEDURE spalte_aendern(p_tabelle VARCHAR2,
                           p_name    VARCHAR2,
                           p_titel   VARCHAR2,
                           p_art     VARCHAR2 DEFAULT NULL,
                           p_laenge  NUMBER   DEFAULT NULL,
                           p_pflicht VARCHAR2 DEFAULT NULL,
                           p_auswahl VARCHAR2 DEFAULT NULL);

  -- Setzt eine eigene Spalte im Entwurf an die Stelle p_position (1 = vorn);
  -- die uebrigen ruecken auf (seit 0.3.1). Nach dem Anlegen ORA-20912.
  PROCEDURE spalte_verschieben(p_tabelle VARCHAR2, p_name VARCHAR2, p_position NUMBER);

  -- Nimmt eine eigene Spalte weg: im Entwurf immer, bei einer angelegten
  -- Tabelle nur, solange die Spalte in keinem Medium einen Wert hat.
  PROCEDURE spalte_entfernen(p_tabelle VARCHAR2, p_name VARCHAR2);

  -- Die Anweisungen, die anlegen ausfuehrt (bei einer angelegten Tabelle: mit
  -- denen sie heute neu entstuende). In SQL*Plus lauffaehig.
  FUNCTION ddl(p_name VARCHAR2) RETURN CLOB;

  -- Erzeugt die Tabellen eines Entwurfs.
  PROCEDURE anlegen(p_name VARCHAR2);

  -- Entfernt einen Entwurf oder eine angelegte Mediatabelle mit allem, was
  -- dazugehoert. Mit Medien darin nur mit p_mit_daten => 'J'.
  PROCEDURE entfernen(p_name VARCHAR2, p_mit_daten VARCHAR2 DEFAULT 'N');

  -- Zahl der Medien; NULL bei einem Entwurf.
  FUNCTION anzahl(p_name VARCHAR2) RETURN NUMBER;

  -- Bringt eine angelegte Mediatabelle, die ein aelterer Stand des Generators
  -- erzeugt hat, auf den heutigen Aufbau (seit E3): gibt X_FASSUNG die Spalten
  -- der Eigenschaften, wenn sie fehlen, und legt Trigger und Sicht der Fassungen
  -- neu an. An den Zeilen aendert sich nichts. Wiederholbar.
  PROCEDURE nachruesten(p_name VARCHAR2);

END mdb_tabellen;
/
SHOW ERRORS PACKAGE mediadb.mdb_tabellen

CREATE OR REPLACE PACKAGE BODY mdb_tabellen AS

  TYPE t_liste IS TABLE OF VARCHAR2(32767) INDEX BY PLS_INTEGER;

  c_nl CONSTANT VARCHAR2(1) := CHR(10);

  -- Spalten des festen Kerns und der Sicht X_V: fuer eigene Spalten gesperrt
  c_gesperrt CONSTANT VARCHAR2(400) :=
    ',MEDIUM_ID,KENNUNG,TITEL,ART,SCHLAGWORTE,SPRACHE,DAUER_MS,TEXT_QUELLE_ID,TEXT_DATEI,TEXT,' ||
    'TEXT_SHA256,TEXT_GELADEN_AM,ANGELEGT_AM,GEAENDERT_AM,TEXT_QUELLE,TEXT_VERZEICHNIS,TEXT_ZEIGER,' ||
    'FASSUNGEN,MARKEN,';

  -- Reservierte Woerter von Oracle SQL, falls V$RESERVED_WORDS nicht lesbar ist
  c_woerter CONSTANT VARCHAR2(1200) :=
    ',ACCESS,ADD,ALL,ALTER,AND,ANY,AS,ASC,AUDIT,BETWEEN,BY,CHAR,CHECK,CLUSTER,COLUMN,COMMENT,' ||
    'COMPRESS,CONNECT,CREATE,CURRENT,DATE,DECIMAL,DEFAULT,DELETE,DESC,DISTINCT,DROP,ELSE,' ||
    'EXCLUSIVE,EXISTS,FILE,FLOAT,FOR,FROM,GRANT,GROUP,HAVING,IDENTIFIED,IMMEDIATE,IN,INCREMENT,' ||
    'INDEX,INITIAL,INSERT,INTEGER,INTERSECT,INTO,IS,LEVEL,LIKE,LOCK,LONG,MAXEXTENTS,MINUS,' ||
    'MLSLABEL,MODE,MODIFY,NOAUDIT,NOCOMPRESS,NOT,NOWAIT,NULL,NUMBER,OF,OFFLINE,ON,ONLINE,OPTION,' ||
    'OR,ORDER,PCTFREE,PRIOR,PUBLIC,RAW,RENAME,RESOURCE,REVOKE,ROW,ROWID,ROWNUM,ROWS,SELECT,' ||
    'SESSION,SET,SHARE,SIZE,SMALLINT,START,SUCCESSFUL,SYNONYM,SYSDATE,TABLE,THEN,TO,TRIGGER,UID,' ||
    'UNION,UNIQUE,UPDATE,USER,VALIDATE,VALUES,VARCHAR,VARCHAR2,VIEW,WHENEVER,WHERE,WITH,';

  -- ------------------------------------------------------------------ Hilfen

  FUNCTION einzeilig(p_text VARCHAR2) RETURN VARCHAR2 IS
  BEGIN
    RETURN SUBSTR(TRIM(REPLACE(REPLACE(p_text, CHR(13), ''), CHR(10), ' ')), 1, 1500);
  END einzeilig;

  -- Schreibt eine Zeile ins Protokoll, unabhaengig von der laufenden Transaktion.
  PROCEDURE protokolliere(p_tabelle   VARCHAR2,
                          p_vorgang   VARCHAR2,
                          p_anweisung VARCHAR2,
                          p_ergebnis  VARCHAR2,
                          p_meldung   VARCHAR2 DEFAULT NULL) IS
    PRAGMA AUTONOMOUS_TRANSACTION;
  BEGIN
    INSERT INTO mdb_protokoll (tabelle, vorgang, anweisung, ergebnis, meldung, benutzer)
    VALUES (p_tabelle, p_vorgang, p_anweisung, p_ergebnis, SUBSTR(p_meldung, 1, 4000),
            SYS_CONTEXT('USERENV', 'SESSION_USER'));
    COMMIT;
  END protokolliere;

  FUNCTION zeile(p_name VARCHAR2) RETURN mdb_mediatabelle%ROWTYPE IS
    r mdb_mediatabelle%ROWTYPE;
  BEGIN
    SELECT *
      INTO r
      FROM mdb_mediatabelle
     WHERE name = UPPER(TRIM(p_name));
    RETURN r;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_tabelle_unbekannt,
        'Die Mediatabelle ' || NVL(UPPER(TRIM(p_name)), '(leer)') || ' steht nicht im Katalog.');
  END zeile;

  -- Ein Name aus A-Z, 0-9 und _, der mit einem Buchstaben beginnt. Mit TRANSLATE
  -- statt REGEXP_LIKE: Bereiche wie [A-Z] richten sich dort nach NLS_SORT.
  FUNCTION ist_name(p_name VARCHAR2) RETURN BOOLEAN IS
  BEGIN
    RETURN p_name IS NOT NULL
       AND TRANSLATE(p_name, '#ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_', '#') IS NULL
       AND TRANSLATE(SUBSTR(p_name, 1, 1), '#0123456789_', '#') IS NOT NULL;
  END ist_name;

  FUNCTION reserviert(p_name VARCHAR2) RETURN BOOLEAN IS
    n PLS_INTEGER := 0;
  BEGIN
    IF INSTR(c_woerter, ',' || p_name || ',') > 0 THEN
      RETURN TRUE;
    END IF;
    BEGIN
      EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM v$reserved_words WHERE keyword = :1 AND reserved = ''Y'''
        INTO n USING p_name;
    EXCEPTION
      WHEN OTHERS THEN
        n := 0;
    END;
    RETURN n > 0;
  END reserviert;

  -- ORA-20906, wenn der Name kein gueltiger, freier Bezeichner ist.
  PROCEDURE pruefe_name(p_name VARCHAR2, p_was VARCHAR2, p_laenge PLS_INTEGER) IS
  BEGIN
    IF p_name IS NULL OR LENGTH(p_name) > p_laenge OR NOT ist_name(p_name) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Der Name ' || p_was || ' beginnt mit einem Buchstaben und besteht aus hoechstens ' || p_laenge ||
        ' Buchstaben, Ziffern und Unterstrichen: ' || NVL(p_name, '(leer)'));
    END IF;
    IF reserviert(p_name) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        p_name || ' ist ein reserviertes Wort von Oracle und taugt nicht als Name ' || p_was || '.');
    END IF;
  END pruefe_name;

  -- Namen im Schema, die eine Mediatabelle dieses Namens braucht und die es
  -- schon gibt; NULL, wenn alles frei ist.
  FUNCTION belegt(p_name VARCHAR2) RETURN VARCHAR2 IS
    l_namen VARCHAR2(4000);
  BEGIN
    SELECT LISTAGG(object_name, ', ') WITHIN GROUP (ORDER BY object_name)
      INTO l_namen
      FROM (SELECT DISTINCT object_name
              FROM user_objects
             WHERE object_name IN (p_name,
                                   p_name || '_FASSUNG',
                                   p_name || '_MARKE',
                                   p_name || '_V',
                                   p_name || '_FASSUNG_V',
                                   p_name || '_SEQ',
                                   p_name || '_FASSUNG_SEQ',
                                   p_name || '_MARKE_SEQ',
                                   p_name || '_BIU',
                                   p_name || '_FASSUNG_BIU',
                                   p_name || '_MARKE_BI',
                                   p_name || '_PK',
                                   p_name || '_KENNUNG_UK',
                                   p_name || '_FASSUNG_PK',
                                   p_name || '_FASSUNG_BEZ_UK',
                                   p_name || '_FASSUNG_HAUPT_UX',
                                   p_name || '_MARKE_PK',
                                   p_name || '_MARKE_M_IX',
                                   p_name || '_SX',
                                   p_name || '_MARKE_SX',
                                   p_name || '_SX_BU'));
    RETURN l_namen;
  END belegt;

  FUNCTION anzahl_von(p_name VARCHAR2) RETURN NUMBER IS
    n NUMBER;
  BEGIN
    EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || DBMS_ASSERT.SIMPLE_SQL_NAME(LOWER(p_name)) INTO n;
    RETURN n;
  END anzahl_von;

  -- ------------------------------------------------------------- DDL bauen

  -- Die Werte einer Auswahl als Liste fuer IN (...): 'a', 'b', 'c'
  FUNCTION werteliste(p_auswahl VARCHAR2) RETURN VARCHAR2 IS
    l_liste VARCHAR2(8000);
    l_wert  VARCHAR2(4000);
    i       PLS_INTEGER := 1;
  BEGIN
    LOOP
      l_wert := TRIM(REGEXP_SUBSTR(p_auswahl, '[^|]+', 1, i));
      EXIT WHEN l_wert IS NULL;
      l_liste := l_liste || CASE WHEN l_liste IS NOT NULL THEN ', ' END ||
                 '''' || REPLACE(l_wert, '''', '''''') || '''';
      i := i + 1;
    END LOOP;
    RETURN l_liste;
  END werteliste;

  -- Die Definition einer eigenen Spalte, wie sie in CREATE TABLE und ALTER TABLE ADD steht
  FUNCTION spaltendef(p_tabelle VARCHAR2, p_spalte mdb_spalte%ROWTYPE) RETURN VARCHAR2 IS
    l_name VARCHAR2(30)   := LOWER(p_spalte.name);
    l_ck   VARCHAR2(100)  := LOWER(p_tabelle || '_' || p_spalte.name || '_ck');
    l_def  VARCHAR2(9000);
  BEGIN
    l_def := CASE WHEN LENGTH(l_name) < 16 THEN RPAD(l_name, 16) ELSE l_name END || ' ' ||
             CASE p_spalte.art
               WHEN 'TEXT'    THEN 'VARCHAR2(' || NVL(p_spalte.laenge, 200) || ' CHAR)'
               WHEN 'ZAHL'    THEN 'NUMBER'
               WHEN 'DATUM'   THEN 'DATE'
               WHEN 'JANEIN'  THEN 'CHAR(1)'
               WHEN 'AUSWAHL' THEN 'VARCHAR2(100 CHAR)'
             END;
    IF p_spalte.pflicht = 'J' THEN
      l_def := l_def || ' NOT NULL';
    END IF;
    IF p_spalte.art = 'JANEIN' THEN
      l_def := l_def || ' CONSTRAINT ' || l_ck || ' CHECK (' || l_name || ' IN (''J'', ''N''))';
    ELSIF p_spalte.art = 'AUSWAHL' THEN
      l_def := l_def || ' CONSTRAINT ' || l_ck || ' CHECK (' || l_name || ' IN (' ||
               werteliste(p_spalte.auswahl) || '))';
    END IF;
    RETURN l_def;
  END spaltendef;

  FUNCTION sicht_medien(p_name VARCHAR2) RETURN VARCHAR2 IS
    n VARCHAR2(30) := LOWER(p_name);
  BEGIN
    RETURN 'CREATE OR REPLACE VIEW ' || n || '_v AS' || c_nl ||
           'SELECT m.*,' || c_nl ||
           '       q.name AS text_quelle,' || c_nl ||
           '       q.verzeichnis AS text_verzeichnis,' || c_nl ||
           '       mdb_datei.verweis(q.verzeichnis, m.text_datei) AS text_zeiger,' || c_nl ||
           '       (SELECT COUNT(*) FROM ' || n || '_fassung f WHERE f.medium_id = m.medium_id) AS fassungen,' || c_nl ||
           '       (SELECT COUNT(*) FROM ' || n || '_marke k WHERE k.medium_id = m.medium_id) AS marken' || c_nl ||
           '  FROM ' || n || ' m' || c_nl ||
           '  LEFT JOIN mdb_quelle q' || c_nl ||
           '    ON q.quelle_id = m.text_quelle_id';
  END sicht_medien;

  FUNCTION sicht_fassung(p_name VARCHAR2) RETURN VARCHAR2 IS
    n VARCHAR2(30) := LOWER(p_name);
  BEGIN
    RETURN 'CREATE OR REPLACE VIEW ' || n || '_fassung_v AS' || c_nl ||
           'SELECT f.fassung_id, f.medium_id, m.kennung, m.titel, f.bezeichnung, f.hauptfassung, f.speicherart,' || c_nl ||
           '       q.name AS quelle,' || c_nl ||
           '       q.verzeichnis,' || c_nl ||
           '       f.datei,' || c_nl ||
           '       mdb_datei.verweis(q.verzeichnis, f.datei) AS zeiger,' || c_nl ||
           '       f.url, f.dateiname, f.mime, f.bytes, f.sha256, f.position, f.angelegt_am, f.geaendert_am,' || c_nl ||
           '       f.eigenschaften, f.eig_gelesen_am, f.eig_gelesen_von,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.status'') AS eig_status,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.art'') AS eig_art,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.format'') AS eig_format,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.kompression'') AS eig_kompression,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.breite'' RETURNING NUMBER) AS eig_breite,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.hoehe'' RETURNING NUMBER) AS eig_hoehe,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.dauer_ms'' RETURNING NUMBER) AS eig_dauer_ms,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.bildrate'' RETURNING NUMBER) AS eig_bildrate,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.seiten'' RETURNING NUMBER) AS eig_seiten,' || c_nl ||
           '       JSON_VALUE(f.eigenschaften, ''$.fehlertext'') AS eig_hinweis' || c_nl ||
           '  FROM ' || n || '_fassung f' || c_nl ||
           '  JOIN ' || n || ' m' || c_nl ||
           '    ON m.medium_id = f.medium_id' || c_nl ||
           '  LEFT JOIN mdb_quelle q' || c_nl ||
           '    ON q.quelle_id = f.quelle_id';
  END sicht_fassung;

  FUNCTION ausloeser(p_trigger VARCHAR2, p_tabelle VARCHAR2, p_schluessel VARCHAR2, p_sequenz VARCHAR2,
                     p_mit_aenderung BOOLEAN) RETURN VARCHAR2 IS
  BEGIN
    IF p_mit_aenderung THEN
      RETURN 'CREATE OR REPLACE TRIGGER ' || p_trigger || c_nl ||
             '  BEFORE INSERT OR UPDATE ON ' || p_tabelle || c_nl ||
             '  FOR EACH ROW' || c_nl ||
             'BEGIN' || c_nl ||
             '  IF INSERTING THEN' || c_nl ||
             '    IF :NEW.' || p_schluessel || ' IS NULL THEN' || c_nl ||
             '      :NEW.' || p_schluessel || ' := ' || p_sequenz || '.NEXTVAL;' || c_nl ||
             '    END IF;' || c_nl ||
             '  ELSE' || c_nl ||
             '    :NEW.geaendert_am := SYSDATE;' || c_nl ||
             '  END IF;' || c_nl ||
             'END ' || p_trigger || ';';
    END IF;
    RETURN 'CREATE OR REPLACE TRIGGER ' || p_trigger || c_nl ||
           '  BEFORE INSERT ON ' || p_tabelle || c_nl ||
           '  FOR EACH ROW' || c_nl ||
           'BEGIN' || c_nl ||
           '  IF :NEW.' || p_schluessel || ' IS NULL THEN' || c_nl ||
           '    :NEW.' || p_schluessel || ' := ' || p_sequenz || '.NEXTVAL;' || c_nl ||
           '  END IF;' || c_nl ||
           'END ' || p_trigger || ';';
  END ausloeser;

  -- Der Trigger der Fassungen (seit E3): wie ausloeser mit Aenderungsdatum, nur
  -- dass geaendert_am bleibt, wenn eine Anweisung die Eigenschaften schreibt.
  -- Was ORDX ueber eine Datei herausfindet, ist keine Aenderung der Fassung.
  FUNCTION ausloeser_fassung(p_name VARCHAR2) RETURN VARCHAR2 IS
    n VARCHAR2(30) := LOWER(p_name);
  BEGIN
    RETURN 'CREATE OR REPLACE TRIGGER ' || n || '_fassung_biu' || c_nl ||
           '  BEFORE INSERT OR UPDATE ON ' || n || '_fassung' || c_nl ||
           '  FOR EACH ROW' || c_nl ||
           'BEGIN' || c_nl ||
           '  IF INSERTING THEN' || c_nl ||
           '    IF :NEW.fassung_id IS NULL THEN' || c_nl ||
           '      :NEW.fassung_id := ' || n || '_fassung_seq.NEXTVAL;' || c_nl ||
           '    END IF;' || c_nl ||
           '  ELSIF NOT UPDATING(''EIGENSCHAFTEN'') THEN' || c_nl ||
           '    :NEW.geaendert_am := SYSDATE;' || c_nl ||
           '  END IF;' || c_nl ||
           'END ' || n || '_fassung_biu;';
  END ausloeser_fassung;

  -- Alle Anweisungen, die eine Mediatabelle erzeugen, in der Reihenfolge der Ausfuehrung
  FUNCTION anweisungen(p_tabelle mdb_mediatabelle%ROWTYPE) RETURN t_liste IS
    n         VARCHAR2(30) := LOWER(p_tabelle.name);
    l_liste   t_liste;
    l_eigene  VARCHAR2(32000);
    l_titel   VARCHAR2(600) := REPLACE(p_tabelle.titel, '''', '''''');
    l_spalte  mdb_spalte%ROWTYPE;
    l_suche   SYS.ODCIVARCHAR2LIST;

    CURSOR c_spalten IS
      SELECT *
        FROM mdb_spalte
       WHERE tabelle_id = p_tabelle.tabelle_id
       ORDER BY position, spalte_id;

    PROCEDURE dazu(p_sql VARCHAR2) IS
    BEGIN
      l_liste(l_liste.COUNT + 1) := p_sql;
    END dazu;
  BEGIN
    OPEN c_spalten;
    LOOP
      FETCH c_spalten INTO l_spalte;
      EXIT WHEN c_spalten%NOTFOUND;
      l_eigene := l_eigene || '  ' || spaltendef(p_tabelle.name, l_spalte) || ',' || c_nl;
    END LOOP;
    CLOSE c_spalten;

    dazu('CREATE SEQUENCE ' || n || '_seq START WITH 1 INCREMENT BY 1 NOCACHE');
    dazu('CREATE SEQUENCE ' || n || '_fassung_seq START WITH 1 INCREMENT BY 1 NOCACHE');
    dazu('CREATE SEQUENCE ' || n || '_marke_seq START WITH 1 INCREMENT BY 1 CACHE 100');

    dazu('CREATE TABLE ' || n || ' (' || c_nl ||
         '  medium_id        NUMBER(10)          NOT NULL,' || c_nl ||
         '  kennung          VARCHAR2(60 CHAR)   NOT NULL,' || c_nl ||
         '  titel            VARCHAR2(400 CHAR)  NOT NULL,' || c_nl ||
         '  art              VARCHAR2(10)        DEFAULT ''SONSTIGES'' NOT NULL,' || c_nl ||
         '  schlagworte      VARCHAR2(4000 CHAR),' || c_nl ||
         '  sprache          VARCHAR2(10),' || c_nl ||
         '  dauer_ms         NUMBER(12),' || c_nl ||
         '  text_quelle_id   NUMBER(10),' || c_nl ||
         '  text_datei       VARCHAR2(255 CHAR),' || c_nl ||
         '  text             CLOB,' || c_nl ||
         '  text_sha256      VARCHAR2(64),' || c_nl ||
         '  text_geladen_am  DATE,' || c_nl ||
         '  angelegt_am      DATE                DEFAULT SYSDATE NOT NULL,' || c_nl ||
         '  geaendert_am     DATE,' || c_nl ||
         l_eigene ||
         '  CONSTRAINT ' || n || '_pk PRIMARY KEY (medium_id),' || c_nl ||
         '  CONSTRAINT ' || n || '_kennung_uk UNIQUE (kennung),' || c_nl ||
         '  CONSTRAINT ' || n || '_art_ck CHECK (art IN (''BILD'', ''TON'', ''FILM'', ''DOKUMENT'', ''SONSTIGES'')),' || c_nl ||
         '  CONSTRAINT ' || n || '_dauer_ck CHECK (dauer_ms IS NULL OR dauer_ms >= 0),' || c_nl ||
         '  CONSTRAINT ' || n || '_text_fk FOREIGN KEY (text_quelle_id) REFERENCES mdb_quelle (quelle_id),' || c_nl ||
         '  CONSTRAINT ' || n || '_text_ck CHECK ((text_quelle_id IS NULL AND text_datei IS NULL)' || c_nl ||
         '    OR (text_quelle_id IS NOT NULL AND text_datei IS NOT NULL))' || c_nl ||
         ')' || c_nl ||
         'LOB (text) STORE AS SECUREFILE');

    dazu('CREATE TABLE ' || n || '_fassung (' || c_nl ||
         '  fassung_id       NUMBER(10)          NOT NULL,' || c_nl ||
         '  medium_id        NUMBER(10)          NOT NULL,' || c_nl ||
         '  bezeichnung      VARCHAR2(100 CHAR)  DEFAULT ''Original'' NOT NULL,' || c_nl ||
         '  hauptfassung     CHAR(1)             DEFAULT ''N'' NOT NULL,' || c_nl ||
         '  speicherart      VARCHAR2(5)         NOT NULL,' || c_nl ||
         '  inhalt           BLOB,' || c_nl ||
         '  quelle_id        NUMBER(10),' || c_nl ||
         '  datei            VARCHAR2(255 CHAR),' || c_nl ||
         '  url              VARCHAR2(2000),' || c_nl ||
         '  dateiname        VARCHAR2(255 CHAR),' || c_nl ||
         '  mime             VARCHAR2(100),' || c_nl ||
         '  bytes            NUMBER(15),' || c_nl ||
         '  sha256           VARCHAR2(64),' || c_nl ||
         '  position         NUMBER(4)           DEFAULT 1 NOT NULL,' || c_nl ||
         '  angelegt_am      DATE                DEFAULT SYSDATE NOT NULL,' || c_nl ||
         '  geaendert_am     DATE,' || c_nl ||
         '  eigenschaften    CLOB,' || c_nl ||
         '  eig_gelesen_am   DATE,' || c_nl ||
         '  eig_gelesen_von  VARCHAR2(10),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_pk PRIMARY KEY (fassung_id),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_m_fk FOREIGN KEY (medium_id) REFERENCES ' || n || ' (medium_id) ON DELETE CASCADE,' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_q_fk FOREIGN KEY (quelle_id) REFERENCES mdb_quelle (quelle_id),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_bez_uk UNIQUE (medium_id, bezeichnung),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_haupt_ck CHECK (hauptfassung IN (''J'', ''N'')),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_art_ck CHECK (speicherart IN (''BLOB'', ''BFILE'', ''URL'')),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_feld_ck CHECK (' || c_nl ||
         '       (speicherart = ''BLOB''  AND inhalt IS NOT NULL AND quelle_id IS NULL     AND datei IS NULL     AND url IS NULL)' || c_nl ||
         '    OR (speicherart = ''BFILE'' AND inhalt IS NULL     AND quelle_id IS NOT NULL AND datei IS NOT NULL AND url IS NULL)' || c_nl ||
         '    OR (speicherart = ''URL''   AND inhalt IS NULL     AND quelle_id IS NULL     AND datei IS NULL     AND url IS NOT NULL)),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_sha_ck CHECK (sha256 IS NULL' || c_nl ||
         '    OR (LENGTH(sha256) = 64 AND TRANSLATE(sha256, ''#0123456789abcdef'', ''#'') IS NULL)),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_bytes_ck CHECK (bytes IS NULL OR bytes >= 0),' || c_nl ||
         '  CONSTRAINT ' || n || '_fassung_eig_ck CHECK (eigenschaften IS JSON)' || c_nl ||
         ')' || c_nl ||
         'LOB (inhalt) STORE AS SECUREFILE' || c_nl ||
         'LOB (eigenschaften) STORE AS SECUREFILE');

    dazu('CREATE TABLE ' || n || '_marke (' || c_nl ||
         '  marke_id         NUMBER(12)          NOT NULL,' || c_nl ||
         '  medium_id        NUMBER(10)          NOT NULL,' || c_nl ||
         '  art              VARCHAR2(10)        NOT NULL,' || c_nl ||
         '  ab_ms            NUMBER(12)          NOT NULL,' || c_nl ||
         '  text             VARCHAR2(4000 CHAR) NOT NULL,' || c_nl ||
         '  CONSTRAINT ' || n || '_marke_pk PRIMARY KEY (marke_id),' || c_nl ||
         '  CONSTRAINT ' || n || '_marke_m_fk FOREIGN KEY (medium_id) REFERENCES ' || n || ' (medium_id) ON DELETE CASCADE,' || c_nl ||
         '  CONSTRAINT ' || n || '_marke_art_ck CHECK (art IN (''KAPITEL'', ''TEXT'')),' || c_nl ||
         '  CONSTRAINT ' || n || '_marke_ab_ck CHECK (ab_ms >= 0)' || c_nl ||
         ')');

    dazu('CREATE UNIQUE INDEX ' || n || '_fassung_haupt_ux ON ' || n ||
         '_fassung (CASE WHEN hauptfassung = ''J'' THEN medium_id END)');
    dazu('CREATE INDEX ' || n || '_marke_m_ix ON ' || n || '_marke (medium_id, art, ab_ms)');

    dazu(ausloeser(n || '_biu', n, 'medium_id', n || '_seq', TRUE));
    dazu(ausloeser_fassung(p_tabelle.name));
    dazu(ausloeser(n || '_marke_bi', n || '_marke', 'marke_id', n || '_marke_seq', FALSE));

    -- Volltextsuche (Stufe E1): Index der Medien, Index der Marken, Trigger
    l_suche := mdb_suche.anweisungen(p_tabelle.name);
    FOR i IN 1 .. l_suche.COUNT LOOP
      dazu(l_suche(i));
    END LOOP;

    dazu(sicht_medien(p_tabelle.name));
    dazu(sicht_fassung(p_tabelle.name));

    dazu('COMMENT ON TABLE ' || n || ' IS ''MediaDB-Mediatabelle: ' || l_titel || '''');
    dazu('COMMENT ON TABLE ' || n || '_fassung IS ''MediaDB: Fassungen (Dateien) zu ' || l_titel || '''');
    dazu('COMMENT ON TABLE ' || n || '_marke IS ''MediaDB: Sprungmarken (Kapitel, gesprochener Text) zu ' || l_titel || '''');
    RETURN l_liste;
  END anweisungen;

  -- Fuehrt eine Anweisung aus und protokolliert sie; ORA-20916, wenn sie scheitert.
  PROCEDURE fuehre_aus(p_tabelle VARCHAR2, p_vorgang VARCHAR2, p_sql VARCHAR2) IS
    l_meldung VARCHAR2(4000);
  BEGIN
    EXECUTE IMMEDIATE p_sql;
    protokolliere(p_tabelle, p_vorgang, p_sql, 'OK');
  EXCEPTION
    WHEN OTHERS THEN
      l_meldung := einzeilig(SQLERRM);
      protokolliere(p_tabelle, p_vorgang, p_sql, 'FEHLER', l_meldung);
      RAISE_APPLICATION_ERROR(mdb_fehler.c_ddl_gescheitert,
        'Die Anweisung ist gescheitert: ' || SUBSTR(einzeilig(p_sql), 1, 200) || ' ... - ' || l_meldung);
  END fuehre_aus;

  -- Entfernt alle Objekte einer Mediatabelle, die es gibt. Wirft nicht: Was sich
  -- nicht entfernen laesst, steht als FEHLER im Protokoll.
  PROCEDURE abraeumen(p_name VARCHAR2, p_vorgang VARCHAR2) IS

    PROCEDURE weg(p_art VARCHAR2, p_objekt VARCHAR2, p_zusatz VARCHAR2 DEFAULT NULL) IS
      n     PLS_INTEGER;
      l_sql VARCHAR2(400);
    BEGIN
      SELECT COUNT(*)
        INTO n
        FROM user_objects
       WHERE object_type = p_art
         AND object_name = p_objekt;
      IF n > 0 THEN
        l_sql := 'DROP ' || p_art || ' ' || LOWER(p_objekt) || p_zusatz;
        EXECUTE IMMEDIATE l_sql;
        protokolliere(p_name, p_vorgang, l_sql, 'OK');
      END IF;
    EXCEPTION
      WHEN OTHERS THEN
        protokolliere(p_name, p_vorgang, l_sql, 'FEHLER', einzeilig(SQLERRM));
    END weg;
  BEGIN
    weg('VIEW', p_name || '_FASSUNG_V');
    weg('VIEW', p_name || '_V');
    weg('TABLE', p_name || '_MARKE', ' CASCADE CONSTRAINTS PURGE');
    weg('TABLE', p_name || '_FASSUNG', ' CASCADE CONSTRAINTS PURGE');
    weg('TABLE', p_name, ' CASCADE CONSTRAINTS PURGE');
    weg('SEQUENCE', p_name || '_MARKE_SEQ');
    weg('SEQUENCE', p_name || '_FASSUNG_SEQ');
    weg('SEQUENCE', p_name || '_SEQ');
    -- Mit den Tabellen sind die beiden Text-Indizes und der Trigger der Suche
    -- gegangen (Stufe E1). Sollte Oracle Text dabei eine seiner Tabellen in den
    -- Papierkorb gelegt haben, kommt sie hier heraus.
    BEGIN
      FOR r IN (SELECT object_name
                  FROM user_recyclebin
                 WHERE type = 'TABLE'
                   AND (original_name LIKE 'DR$' || p_name || '\_SX$%' ESCAPE '\'
                     OR original_name LIKE 'DR$' || p_name || '\_MARKE\_SX$%' ESCAPE '\')) LOOP
        EXECUTE IMMEDIATE 'PURGE TABLE "' || r.object_name || '"';
      END LOOP;
    EXCEPTION
      WHEN OTHERS THEN
        protokolliere(p_name, p_vorgang, 'PURGE TABLE (Papierkorb, Tabellen von Oracle Text)', 'FEHLER', einzeilig(SQLERRM));
    END;
  END abraeumen;

  -- Nach ALTER TABLE: die Sicht der Medien neu anlegen (m.* ist beim Anlegen
  -- aufgeloest worden) und neu uebersetzen, was die Aenderung sonst noch
  -- ungueltig gemacht hat (die Sicht der Fassungen, Trigger).
  PROCEDURE sichten_neu(p_name VARCHAR2) IS
  BEGIN
    fuehre_aus(p_name, 'SICHT', sicht_medien(p_name));
    FOR o IN (SELECT object_type, object_name
                FROM user_objects
               WHERE object_name IN (p_name || '_V', p_name || '_FASSUNG_V', p_name || '_BIU',
                                     p_name || '_FASSUNG_BIU', p_name || '_MARKE_BI', p_name || '_SX_BU')
                 AND object_type IN ('VIEW', 'TRIGGER')
                 AND status <> 'VALID'
               ORDER BY object_type, object_name) LOOP
      fuehre_aus(p_name, 'UEBERSETZEN', 'ALTER ' || o.object_type || ' ' || LOWER(o.object_name) || ' COMPILE');
    END LOOP;
  END sichten_neu;

  -- ------------------------------------------------------------- oeffentlich

  PROCEDURE entwerfen(p_name         VARCHAR2,
                      p_titel        VARCHAR2,
                      p_beschreibung VARCHAR2 DEFAULT NULL) IS
    l_name   VARCHAR2(200) := UPPER(TRIM(p_name));
    l_belegt VARCHAR2(4000);
    n        PLS_INTEGER;
  BEGIN
    pruefe_name(l_name, 'einer Mediatabelle', 20);
    IF SUBSTR(l_name, 1, 4) = 'MDB_' THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Namen, die mit MDB_ beginnen, gehoeren dem Katalog: ' || l_name);
    END IF;
    IF TRIM(p_titel) IS NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig, 'Der Titel der Mediatabelle ' || l_name || ' fehlt.');
    END IF;
    SELECT COUNT(*) INTO n FROM mdb_mediatabelle WHERE name = l_name;
    IF n > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_name_belegt, 'Die Mediatabelle ' || l_name || ' steht schon im Katalog.');
    END IF;
    l_belegt := belegt(l_name);
    IF l_belegt IS NOT NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_name_belegt,
        'Fuer die Mediatabelle ' || l_name || ' sind Namen im Schema schon vergeben: ' || l_belegt);
    END IF;

    INSERT INTO mdb_mediatabelle (name, titel, beschreibung)
    VALUES (l_name, TRIM(p_titel), p_beschreibung);
    COMMIT;
  END entwerfen;

  PROCEDURE spalte(p_tabelle VARCHAR2,
                   p_name    VARCHAR2,
                   p_titel   VARCHAR2,
                   p_art     VARCHAR2,
                   p_laenge  NUMBER   DEFAULT NULL,
                   p_pflicht VARCHAR2 DEFAULT 'N',
                   p_auswahl VARCHAR2 DEFAULT NULL) IS
    t         mdb_mediatabelle%ROWTYPE := zeile(p_tabelle);
    s         mdb_spalte%ROWTYPE;
    l_name    VARCHAR2(200)  := UPPER(TRIM(p_name));
    l_titel   VARCHAR2(4000) := TRIM(p_titel);
    l_art     VARCHAR2(200)  := UPPER(TRIM(p_art));
    l_pflicht VARCHAR2(200)  := NVL(UPPER(TRIM(p_pflicht)), 'N');
    l_laenge  NUMBER;
    l_wert    VARCHAR2(4000);
    l_werte   VARCHAR2(4000);
    i         PLS_INTEGER := 1;
    n         PLS_INTEGER;
  BEGIN
    pruefe_name(l_name, 'einer Spalte', 30);
    IF INSTR(c_gesperrt, ',' || l_name || ',') > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        l_name || ' gehoert zum festen Kern einer Mediatabelle und kann keine eigene Spalte sein.');
    END IF;
    IF l_titel IS NULL OR LENGTH(l_titel) > 200 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Die Spalte ' || l_name || ' braucht einen Titel von hoechstens 200 Zeichen.');
    END IF;
    IF l_art IS NULL OR l_art NOT IN ('TEXT', 'ZAHL', 'DATUM', 'JANEIN', 'AUSWAHL') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Die Art einer Spalte ist TEXT, ZAHL, DATUM, JANEIN oder AUSWAHL, nicht ' ||
        NVL(SUBSTR(l_art, 1, 40), '(leer)') || '.');
    END IF;
    IF l_pflicht NOT IN ('J', 'N') THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Pflicht ist J oder N, nicht ' || SUBSTR(l_pflicht, 1, 40) || '.');
    END IF;

    IF l_art = 'TEXT' THEN
      l_laenge := NVL(p_laenge, 200);
      IF l_laenge <> TRUNC(l_laenge) OR l_laenge < 1 OR l_laenge > 4000 THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
          'Die Laenge einer Textspalte liegt zwischen 1 und 4000 Zeichen, nicht ' || p_laenge || '.');
      END IF;
    ELSIF p_laenge IS NOT NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Eine Laenge gibt es nur bei der Art TEXT, nicht bei ' || l_art || '.');
    END IF;

    s.tabelle_id := t.tabelle_id;
    s.name       := l_name;
    s.titel      := l_titel;
    s.art        := l_art;
    s.pflicht    := l_pflicht;
    s.laenge     := l_laenge;

    IF s.art = 'AUSWAHL' THEN
      LOOP
        l_wert := TRIM(REGEXP_SUBSTR(p_auswahl, '[^|]+', 1, i));
        EXIT WHEN l_wert IS NULL;
        IF LENGTH(l_wert) > 100 THEN
          RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
            'Ein Wert einer Auswahl hat hoechstens 100 Zeichen: ' || SUBSTR(l_wert, 1, 40) || ' ...');
        END IF;
        IF INSTR('|' || l_werte || '|', '|' || l_wert || '|') > 0 THEN
          RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig, 'Der Wert ' || l_wert || ' steht doppelt in der Auswahl.');
        END IF;
        l_werte := l_werte || CASE WHEN l_werte IS NOT NULL THEN '|' END || l_wert;
        i := i + 1;
      END LOOP;
      IF l_werte IS NULL THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
          'Eine Spalte der Art AUSWAHL braucht ihre Werte, getrennt durch |.');
      END IF;
      s.auswahl := l_werte;
    ELSIF p_auswahl IS NOT NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Werte zur Auswahl gibt es nur bei der Art AUSWAHL, nicht bei ' || s.art || '.');
    END IF;

    SELECT COUNT(*) INTO n FROM mdb_spalte WHERE tabelle_id = t.tabelle_id AND name = s.name;
    IF n > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_name_belegt,
        'Die Mediatabelle ' || t.name || ' hat schon eine Spalte ' || s.name || '.');
    END IF;
    SELECT COUNT(*) INTO n FROM mdb_spalte WHERE tabelle_id = t.tabelle_id;
    IF n >= 50 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Eine Mediatabelle hat hoechstens 50 eigene Spalten; ' || t.name || ' hat sie schon.');
    END IF;
    SELECT NVL(MAX(position), 0) + 1 INTO s.position FROM mdb_spalte WHERE tabelle_id = t.tabelle_id;

    IF t.zustand = c_entwurf THEN
      INSERT INTO mdb_spalte (tabelle_id, name, titel, art, laenge, pflicht, auswahl, position, zustand)
      VALUES (s.tabelle_id, s.name, s.titel, s.art, s.laenge, s.pflicht, s.auswahl, s.position, c_entwurf);
      COMMIT;
      RETURN;
    END IF;

    IF s.pflicht = 'J' AND anzahl_von(t.name) > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Eine Pflichtspalte laesst sich nur einer leeren Mediatabelle hinzufuegen; ' || t.name ||
        ' enthaelt schon Medien. Als Spalte ohne Pflicht geht es.');
    END IF;
    fuehre_aus(t.name, 'SPALTE_DAZU', 'ALTER TABLE ' || LOWER(t.name) || ' ADD (' || spaltendef(t.name, s) || ')');
    INSERT INTO mdb_spalte (tabelle_id, name, titel, art, laenge, pflicht, auswahl, position, zustand)
    VALUES (s.tabelle_id, s.name, s.titel, s.art, s.laenge, s.pflicht, s.auswahl, s.position, c_angelegt);
    COMMIT;
    sichten_neu(t.name);
  END spalte;

  PROCEDURE titel_aendern(p_name         VARCHAR2,
                          p_titel        VARCHAR2,
                          p_beschreibung VARCHAR2 DEFAULT NULL) IS
    t       mdb_mediatabelle%ROWTYPE := zeile(p_name);
    l_titel VARCHAR2(4000) := TRIM(p_titel);
  BEGIN
    IF l_titel IS NULL OR LENGTH(l_titel) > 200 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_angabe_ungueltig,
        'Die Mediatabelle ' || t.name || ' braucht einen Titel von hoechstens 200 Zeichen.');
    END IF;
    UPDATE mdb_mediatabelle
       SET titel = l_titel,
           beschreibung = SUBSTR(p_beschreibung, 1, 4000),
           geaendert_am = SYSDATE
     WHERE tabelle_id = t.tabelle_id;
    COMMIT;
  END titel_aendern;

  -- Die eigene Spalte einer Mediatabelle. ORA-20915, wenn es sie nicht gibt.
  FUNCTION spalte_von(p_tabelle mdb_mediatabelle%ROWTYPE, p_name VARCHAR2) RETURN mdb_spalte%ROWTYPE IS
    s      mdb_spalte%ROWTYPE;
    l_name VARCHAR2(200) := UPPER(TRIM(p_name));
  BEGIN
    SELECT *
      INTO s
      FROM mdb_spalte
     WHERE tabelle_id = p_tabelle.tabelle_id
       AND name = l_name;
    RETURN s;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_unbekannt,
        'Die Mediatabelle ' || p_tabelle.name || ' hat keine eigene Spalte ' || NVL(SUBSTR(l_name, 1, 60), '(leer)') || '.');
  END spalte_von;

  PROCEDURE spalte_aendern(p_tabelle VARCHAR2,
                           p_name    VARCHAR2,
                           p_titel   VARCHAR2,
                           p_art     VARCHAR2 DEFAULT NULL,
                           p_laenge  NUMBER   DEFAULT NULL,
                           p_pflicht VARCHAR2 DEFAULT NULL,
                           p_auswahl VARCHAR2 DEFAULT NULL) IS
    t       mdb_mediatabelle%ROWTYPE := zeile(p_tabelle);
    s       mdb_spalte%ROWTYPE := spalte_von(t, p_name);
    l_titel VARCHAR2(4000) := TRIM(p_titel);
  BEGIN
    IF l_titel IS NULL OR LENGTH(l_titel) > 200 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig,
        'Die Spalte ' || s.name || ' braucht einen Titel von hoechstens 200 Zeichen.');
    END IF;
    IF p_art IS NULL THEN
      UPDATE mdb_spalte SET titel = l_titel WHERE spalte_id = s.spalte_id;
      COMMIT;
      RETURN;
    END IF;
    IF t.zustand <> c_entwurf THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || t.name || ' ist angelegt: An der Spalte ' || s.name ||
        ' laesst sich nur noch der Titel aendern.');
    END IF;
    -- im Entwurf: die Spalte neu vormerken, mit denselben Pruefungen wie beim ersten Mal
    SAVEPOINT mdb_spalte_aendern;
    DELETE FROM mdb_spalte WHERE spalte_id = s.spalte_id;
    BEGIN
      spalte(t.name, s.name, l_titel, p_art, p_laenge, NVL(p_pflicht, 'N'), p_auswahl);
    EXCEPTION
      WHEN OTHERS THEN
        ROLLBACK TO mdb_spalte_aendern;
        RAISE;
    END;
    UPDATE mdb_spalte
       SET position = s.position
     WHERE tabelle_id = t.tabelle_id
       AND name = s.name;
    COMMIT;
  END spalte_aendern;

  PROCEDURE spalte_verschieben(p_tabelle VARCHAR2, p_name VARCHAR2, p_position NUMBER) IS
    t      mdb_mediatabelle%ROWTYPE := zeile(p_tabelle);
    s      mdb_spalte%ROWTYPE := spalte_von(t, p_name);
    n      PLS_INTEGER;
    l_ziel PLS_INTEGER;
    i      PLS_INTEGER := 0;
  BEGIN
    IF t.zustand <> c_entwurf THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || t.name || ' ist angelegt: Die Reihenfolge ihrer Spalten steht fest.');
    END IF;
    IF p_position IS NULL OR p_position <> TRUNC(p_position) THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_ungueltig, 'Die Stelle einer Spalte ist eine ganze Zahl ab 1.');
    END IF;
    SELECT COUNT(*) INTO n FROM mdb_spalte WHERE tabelle_id = t.tabelle_id;
    l_ziel := GREATEST(1, LEAST(n, p_position));
    FOR r IN (SELECT spalte_id
                FROM mdb_spalte
               WHERE tabelle_id = t.tabelle_id
                 AND spalte_id <> s.spalte_id
               ORDER BY position, spalte_id) LOOP
      i := i + 1;
      IF i = l_ziel THEN
        i := i + 1;
      END IF;
      UPDATE mdb_spalte SET position = i WHERE spalte_id = r.spalte_id;
    END LOOP;
    UPDATE mdb_spalte SET position = l_ziel WHERE spalte_id = s.spalte_id;
    COMMIT;
  END spalte_verschieben;

  PROCEDURE spalte_entfernen(p_tabelle VARCHAR2, p_name VARCHAR2) IS
    t      mdb_mediatabelle%ROWTYPE := zeile(p_tabelle);
    l_name VARCHAR2(200) := UPPER(TRIM(p_name));
    l_id   mdb_spalte.spalte_id%TYPE;
    n      NUMBER;
  BEGIN
    BEGIN
      SELECT spalte_id
        INTO l_id
        FROM mdb_spalte
       WHERE tabelle_id = t.tabelle_id
         AND name = l_name;
    EXCEPTION
      WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_spalte_unbekannt,
          'Die Mediatabelle ' || t.name || ' hat keine eigene Spalte ' || NVL(l_name, '(leer)') || '.');
    END;

    IF t.zustand = c_angelegt THEN
      EXECUTE IMMEDIATE 'SELECT COUNT(*) FROM ' || LOWER(t.name) || ' WHERE ' || LOWER(l_name) || ' IS NOT NULL'
        INTO n;
      IF n > 0 THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_nicht_leer,
          'Die Spalte ' || l_name || ' hat in ' || n || ' Medien einen Wert und bleibt deshalb stehen.');
      END IF;
      fuehre_aus(t.name, 'SPALTE_WEG', 'ALTER TABLE ' || LOWER(t.name) || ' DROP COLUMN ' || LOWER(l_name));
    END IF;

    DELETE FROM mdb_spalte WHERE spalte_id = l_id;
    COMMIT;
    IF t.zustand = c_angelegt THEN
      sichten_neu(t.name);
    END IF;
  END spalte_entfernen;

  FUNCTION ddl(p_name VARCHAR2) RETURN CLOB IS
    t       mdb_mediatabelle%ROWTYPE := zeile(p_name);
    l_liste t_liste;
    l_text  CLOB;
    l_stueck VARCHAR2(32767);
  BEGIN
    l_liste := anweisungen(t);
    DBMS_LOB.CREATETEMPORARY(l_text, TRUE, DBMS_LOB.SESSION);
    FOR i IN 1 .. l_liste.COUNT LOOP
      IF l_liste(i) LIKE 'CREATE OR REPLACE TRIGGER%' THEN
        l_stueck := l_liste(i) || c_nl || '/' || c_nl || c_nl;
      ELSE
        l_stueck := l_liste(i) || ';' || c_nl || c_nl;
      END IF;
      DBMS_LOB.WRITEAPPEND(l_text, LENGTH(l_stueck), l_stueck);
    END LOOP;
    RETURN l_text;
  END ddl;

  PROCEDURE anlegen(p_name VARCHAR2) IS
    t         mdb_mediatabelle%ROWTYPE := zeile(p_name);
    l_liste   t_liste;
    l_belegt  VARCHAR2(4000);
    l_meldung VARCHAR2(4000);
    n         PLS_INTEGER;
  BEGIN
    IF t.zustand <> c_entwurf THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || t.name || ' ist schon angelegt.');
    END IF;
    l_belegt := belegt(t.name);
    IF l_belegt IS NOT NULL THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_name_belegt,
        'Fuer die Mediatabelle ' || t.name || ' sind Namen im Schema schon vergeben: ' || l_belegt);
    END IF;

    l_liste := anweisungen(t);
    BEGIN
      mdb_suche.einrichten;   -- die gemeinsamen Einstellungen der Suche, wenn sie noch fehlen
      FOR i IN 1 .. l_liste.COUNT LOOP
        fuehre_aus(t.name, 'ANLEGEN', l_liste(i));
      END LOOP;
      SELECT COUNT(*)
        INTO n
        FROM user_objects
       WHERE object_name IN (t.name || '_BIU', t.name || '_FASSUNG_BIU', t.name || '_MARKE_BI',
                             t.name || '_SX_BU', t.name || '_V', t.name || '_FASSUNG_V')
         AND status <> 'VALID';
      IF n > 0 THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_ddl_gescheitert,
          n || ' der erzeugten Trigger und Sichten sind ungueltig.');
      END IF;
    EXCEPTION
      WHEN OTHERS THEN
        l_meldung := einzeilig(SQLERRM);
        abraeumen(t.name, 'ABRAEUMEN');
        RAISE_APPLICATION_ERROR(mdb_fehler.c_ddl_gescheitert,
          'Das Anlegen von ' || t.name || ' ist gescheitert und wurde zurueckgenommen - ' ||
          REGEXP_REPLACE(l_meldung, '^ORA-20916: ', ''));
    END;

    UPDATE mdb_mediatabelle
       SET zustand = c_angelegt,
           erzeugt_am = SYSDATE
     WHERE tabelle_id = t.tabelle_id;
    UPDATE mdb_spalte
       SET zustand = c_angelegt
     WHERE tabelle_id = t.tabelle_id;
    COMMIT;
  END anlegen;

  PROCEDURE entfernen(p_name VARCHAR2, p_mit_daten VARCHAR2 DEFAULT 'N') IS
    t        mdb_mediatabelle%ROWTYPE := zeile(p_name);
    l_belegt VARCHAR2(4000);
    n        NUMBER;
  BEGIN
    IF t.zustand = c_angelegt THEN
      n := anzahl_von(t.name);
      IF n > 0 AND NVL(UPPER(TRIM(p_mit_daten)), 'N') <> 'J' THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_nicht_leer,
          'Die Mediatabelle ' || t.name || ' enthaelt ' || n || ' Medien. Entfernen samt Inhalt nur mit ' ||
          'p_mit_daten => ''J''. Dateien auf der Platte bleiben in jedem Fall.');
      END IF;
      abraeumen(t.name, 'ENTFERNEN');
      l_belegt := belegt(t.name);
      IF l_belegt IS NOT NULL THEN
        RAISE_APPLICATION_ERROR(mdb_fehler.c_ddl_gescheitert,
          'Von der Mediatabelle ' || t.name || ' liess sich nicht alles entfernen: ' || l_belegt ||
          ' - siehe MDB_PROTOKOLL.');
      END IF;
    END IF;
    DELETE FROM mdb_mediatabelle WHERE tabelle_id = t.tabelle_id;
    COMMIT;
  END entfernen;

  FUNCTION anzahl(p_name VARCHAR2) RETURN NUMBER IS
    t mdb_mediatabelle%ROWTYPE := zeile(p_name);
  BEGIN
    IF t.zustand <> c_angelegt THEN
      RETURN NULL;
    END IF;
    RETURN anzahl_von(t.name);
  END anzahl;

  PROCEDURE nachruesten(p_name VARCHAR2) IS
    t mdb_mediatabelle%ROWTYPE := zeile(p_name);
    n VARCHAR2(30) := LOWER(t.name);
    k PLS_INTEGER;
  BEGIN
    IF t.zustand <> c_angelegt THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_zustand_falsch,
        'Die Mediatabelle ' || t.name || ' ist noch ein Entwurf - es gibt nichts nachzuruesten.');
    END IF;
    SELECT COUNT(*)
      INTO k
      FROM user_tab_columns
     WHERE table_name = t.name || '_FASSUNG'
       AND column_name IN ('EIGENSCHAFTEN', 'EIG_GELESEN_AM', 'EIG_GELESEN_VON');
    IF k = 0 THEN
      fuehre_aus(t.name, 'NACHRUESTEN',
        'ALTER TABLE ' || n || '_fassung ADD (' || c_nl ||
        '  eigenschaften    CLOB,' || c_nl ||
        '  eig_gelesen_am   DATE,' || c_nl ||
        '  eig_gelesen_von  VARCHAR2(10)' || c_nl ||
        ')' || c_nl ||
        'LOB (eigenschaften) STORE AS SECUREFILE');
    ELSIF k < 3 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_ddl_gescheitert,
        'Der Tabelle ' || t.name || '_FASSUNG fehlen ' || (3 - k) || ' der drei Spalten der Eigenschaften - ' ||
        'bitte von Hand ansehen (EIGENSCHAFTEN, EIG_GELESEN_AM, EIG_GELESEN_VON).');
    END IF;
    SELECT COUNT(*)
      INTO k
      FROM user_constraints
     WHERE table_name = t.name || '_FASSUNG'
       AND constraint_name = t.name || '_FASSUNG_EIG_CK';
    IF k = 0 THEN
      fuehre_aus(t.name, 'NACHRUESTEN',
        'ALTER TABLE ' || n || '_fassung ADD CONSTRAINT ' || n || '_fassung_eig_ck CHECK (eigenschaften IS JSON)');
    END IF;
    fuehre_aus(t.name, 'NACHRUESTEN', ausloeser_fassung(t.name));
    fuehre_aus(t.name, 'NACHRUESTEN', sicht_fassung(t.name));
    -- die Sicht der Medien und was das ALTER TABLE sonst ungueltig gemacht hat
    sichten_neu(t.name);
    SELECT COUNT(*)
      INTO k
      FROM user_objects
     WHERE object_name IN (t.name || '_BIU', t.name || '_FASSUNG_BIU', t.name || '_MARKE_BI',
                           t.name || '_SX_BU', t.name || '_V', t.name || '_FASSUNG_V')
       AND status <> 'VALID';
    IF k > 0 THEN
      RAISE_APPLICATION_ERROR(mdb_fehler.c_ddl_gescheitert,
        k || ' der Trigger und Sichten von ' || t.name || ' sind nach dem Nachruesten ungueltig.');
    END IF;
  END nachruesten;

END mdb_tabellen;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_tabellen
