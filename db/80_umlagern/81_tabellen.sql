-- ===========================================================================
-- MEDIADB - Stufe F2 / 81: Tabelle des Umlagerns
--
--   MDB_UMLAGERUNG   je umgelagerter Fassung eine Zeile - auch wenn es
--                    scheiterte: von welcher Speicherart nach welcher, woher,
--                    wohin, Groesse und SHA-256. LAUF_ID fasst zusammen, was das
--                    Studio in einem Lauf umgelagert hat.
--
-- Wird eine Mediatabelle entfernt, gehen ihre Zeilen mit.
-- Wiederholbar: legt nur an, was fehlt.
-- ===========================================================================
PROMPT
PROMPT === 81 MEDIADB: Tabelle (Umlagern) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

DECLARE
  PROCEDURE lege_an(p_art VARCHAR2, p_name VARCHAR2, p_ddl VARCHAR2) IS
    n NUMBER;
  BEGIN
    SELECT COUNT(*)
      INTO n
      FROM all_objects
     WHERE owner = 'MEDIADB'
       AND object_type = p_art
       AND object_name = p_name;
    IF n = 0 THEN
      EXECUTE IMMEDIATE p_ddl;
      DBMS_OUTPUT.PUT_LINE('  ' || p_name || ': angelegt');
    ELSE
      DBMS_OUTPUT.PUT_LINE('  ' || p_name || ': schon da');
    END IF;
  END lege_an;
BEGIN
  lege_an('TABLE', 'MDB_UMLAGERUNG',
    'CREATE TABLE mdb_umlagerung (' ||
    '  umlagerung_id  NUMBER(12)          NOT NULL,' ||
    '  lauf_id        NUMBER(10),' ||
    '  tabelle        VARCHAR2(20)        NOT NULL,' ||
    '  fassung_id     NUMBER(10),' ||
    '  medium_id      NUMBER(10),' ||
    '  kennung        VARCHAR2(60 CHAR),' ||
    '  bezeichnung    VARCHAR2(100 CHAR),' ||
    '  von            VARCHAR2(5),' ||
    '  nach           VARCHAR2(5)         NOT NULL,' ||
    '  herkunft       VARCHAR2(2000),' ||
    '  ziel           VARCHAR2(2000),' ||
    '  bytes          NUMBER(15),' ||
    '  sha256         VARCHAR2(64),' ||
    '  ergebnis       VARCHAR2(10)        NOT NULL,' ||
    '  meldung        VARCHAR2(4000),' ||
    '  dauer_ms       NUMBER(10),' ||
    '  zeitpunkt      TIMESTAMP(3)        DEFAULT SYSTIMESTAMP NOT NULL,' ||
    '  benutzer       VARCHAR2(128),' ||
    '  CONSTRAINT mdb_umlagerung_pk      PRIMARY KEY (umlagerung_id),' ||
    '  CONSTRAINT mdb_umlagerung_t_fk    FOREIGN KEY (tabelle)' ||
    '    REFERENCES mdb_mediatabelle (name) ON DELETE CASCADE,' ||
    '  CONSTRAINT mdb_umlagerung_nach_ck CHECK (nach IN (''BLOB'', ''BFILE'')),' ||
    '  CONSTRAINT mdb_umlagerung_erg_ck  CHECK (ergebnis IN (''OK'', ''FEHLER''))' ||
    ')');
  lege_an('INDEX', 'MDB_UMLAGERUNG_T_IX',
    'CREATE INDEX mdb_umlagerung_t_ix ON mdb_umlagerung (tabelle, lauf_id)');
END;
/

COMMENT ON TABLE  mdb_umlagerung          IS 'MediaDB: je umgelagerter Fassung eine Zeile, auch wenn es scheiterte';
COMMENT ON COLUMN mdb_umlagerung.lauf_id  IS 'fasst zusammen, was das Studio in einem Lauf umgelagert hat; leer bei einer einzelnen Fassung';
COMMENT ON COLUMN mdb_umlagerung.von      IS 'Speicherart vorher: BFILE, BLOB oder URL';
COMMENT ON COLUMN mdb_umlagerung.nach     IS 'Speicherart nachher: BLOB (eingelagert) oder BFILE (Verweis)';
COMMENT ON COLUMN mdb_umlagerung.herkunft IS 'wo der Inhalt vorher lag: Quelle/Datei, die Adresse oder "in der Datenbank"';
COMMENT ON COLUMN mdb_umlagerung.ziel     IS 'wo er jetzt liegt: Quelle/Datei oder "in der Datenbank"';
COMMENT ON COLUMN mdb_umlagerung.ergebnis IS 'OK oder FEHLER; bei FEHLER steht in MELDUNG, woran es lag, und die Fassung ist, wie sie war';
