-- ===========================================================================
-- MEDIADB - Stufe F1 / 71: Tabellen des Abgleichs
--
--   MDB_TABELLE_QUELLE   welche Quelle zu welcher Mediatabelle gehoert
--                        (Entscheidung 5 zu Stufe F)
--   MDB_ABGLEICHLAUF     je Abgleich eine Zeile mit den Zahlen (Entscheidung 12);
--                        nicht MDB_ABGLEICH - so heisst das Paket, und Tabellen
--                        und Pakete teilen sich einen Namensraum
--   MDB_ABGLEICH_ZEILE   die Befunde des letzten Abgleichs je Mediatabelle und
--                        Quelle; ein neuer Abgleich ersetzt sie
--
-- Wird eine Mediatabelle entfernt, gehen ihre Zuordnungen und Abgleiche mit -
-- sonst erbte eine neue Tabelle gleichen Namens die Befunde der alten.
--
-- Wiederholbar: legt nur an, was fehlt.
-- ===========================================================================
PROMPT
PROMPT === 71 MEDIADB: Tabellen (Abgleich) ===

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
  lege_an('TABLE', 'MDB_TABELLE_QUELLE',
    'CREATE TABLE mdb_tabelle_quelle (' ||
    '  tabelle        VARCHAR2(20)   NOT NULL,' ||
    '  quelle_id      NUMBER(10)     NOT NULL,' ||
    '  angelegt_am    DATE           DEFAULT SYSDATE NOT NULL,' ||
    '  CONSTRAINT mdb_tabelle_quelle_pk   PRIMARY KEY (tabelle, quelle_id),' ||
    '  CONSTRAINT mdb_tabelle_quelle_t_fk FOREIGN KEY (tabelle)' ||
    '    REFERENCES mdb_mediatabelle (name) ON DELETE CASCADE,' ||
    '  CONSTRAINT mdb_tabelle_quelle_q_fk FOREIGN KEY (quelle_id)' ||
    '    REFERENCES mdb_quelle (quelle_id) ON DELETE CASCADE' ||
    ')');
  lege_an('INDEX', 'MDB_TABELLE_QUELLE_Q_IX',
    'CREATE INDEX mdb_tabelle_quelle_q_ix ON mdb_tabelle_quelle (quelle_id)');

  lege_an('TABLE', 'MDB_ABGLEICHLAUF',
    'CREATE TABLE mdb_abgleichlauf (' ||
    '  abgleich_id    NUMBER(10)     NOT NULL,' ||
    '  tabelle        VARCHAR2(20)   NOT NULL,' ||
    '  quelle         VARCHAR2(30),' ||
    '  art            VARCHAR2(10)   NOT NULL,' ||
    '  gruendlich     CHAR(1)        DEFAULT ''N'' NOT NULL,' ||
    '  zustand        VARCHAR2(12)   DEFAULT ''LAEUFT'' NOT NULL,' ||
    '  beginn         TIMESTAMP(3)   DEFAULT SYSTIMESTAMP NOT NULL,' ||
    '  ende           TIMESTAMP(3),' ||
    '  dateien        NUMBER(8),' ||
    '  verweise       NUMBER(8),' ||
    '  unveraendert   NUMBER(8),' ||
    '  neu            NUMBER(8),' ||
    '  geaendert      NUMBER(8),' ||
    '  fehlt          NUMBER(8),' ||
    '  hinweise       NUMBER(8),' ||
    '  benutzer       VARCHAR2(128),' ||
    '  bemerkung      VARCHAR2(400),' ||
    '  CONSTRAINT mdb_abgleichlauf_pk PRIMARY KEY (abgleich_id),' ||
    '  CONSTRAINT mdb_abgleichlauf_t_fk FOREIGN KEY (tabelle)' ||
    '    REFERENCES mdb_mediatabelle (name) ON DELETE CASCADE,' ||
    '  CONSTRAINT mdb_abgleichlauf_art_ck CHECK (art IN (''ORDNER'', ''VERWEISE'', ''ADRESSEN'')),' ||
    '  CONSTRAINT mdb_abgleichlauf_gr_ck CHECK (gruendlich IN (''J'', ''N'')),' ||
    '  CONSTRAINT mdb_abgleichlauf_zust_ck CHECK (zustand IN (''LAEUFT'', ''FERTIG'', ''ABGEBROCHEN'')),' ||
    '  CONSTRAINT mdb_abgleichlauf_qu_ck CHECK ((art = ''ADRESSEN'' AND quelle IS NULL)' ||
    '    OR (art <> ''ADRESSEN'' AND quelle IS NOT NULL))' ||
    ')');
  lege_an('INDEX', 'MDB_ABGLEICHLAUF_T_IX',
    'CREATE INDEX mdb_abgleichlauf_t_ix ON mdb_abgleichlauf (tabelle, quelle)');

  lege_an('TABLE', 'MDB_ABGLEICH_ZEILE',
    'CREATE TABLE mdb_abgleich_zeile (' ||
    '  zeile_id       NUMBER(12)          NOT NULL,' ||
    '  abgleich_id    NUMBER(10)          NOT NULL,' ||
    '  datei          VARCHAR2(255 CHAR),' ||
    '  adresse        VARCHAR2(2000),' ||
    '  was            VARCHAR2(10)        NOT NULL,' ||
    '  befund         VARCHAR2(15)        NOT NULL,' ||
    '  medium_id      NUMBER(10),' ||
    '  fassung_id     NUMBER(10),' ||
    '  kennung        VARCHAR2(60 CHAR),' ||
    '  bezeichnung    VARCHAR2(400 CHAR),' ||
    '  bytes_soll     NUMBER(15),' ||
    '  bytes_ist      NUMBER(15),' ||
    '  hinweis        VARCHAR2(4000),' ||
    '  CONSTRAINT mdb_abgleich_zeile_pk     PRIMARY KEY (zeile_id),' ||
    '  CONSTRAINT mdb_abgleich_zeile_a_fk   FOREIGN KEY (abgleich_id)' ||
    '    REFERENCES mdb_abgleichlauf (abgleich_id) ON DELETE CASCADE,' ||
    '  CONSTRAINT mdb_abgleich_zeile_was_ck CHECK (was IN' ||
    '    (''DATEI'', ''TEXT'', ''MEDIEN'', ''ADRESSE'', ''ORDNER'', ''SONSTIGES'')),' ||
    '  CONSTRAINT mdb_abgleich_zeile_bef_ck CHECK (befund IN' ||
    '    (''GESEHEN'', ''UNVERAENDERT'', ''NEU'', ''GEAENDERT'', ''FEHLT'', ''EINGELAGERT'', ''ZU_TEXT'', ''HINWEIS''))' ||
    ')');
  lege_an('INDEX', 'MDB_ABGLEICH_ZEILE_A_IX',
    'CREATE INDEX mdb_abgleich_zeile_a_ix ON mdb_abgleich_zeile (abgleich_id, befund)');
END;
/

COMMENT ON TABLE  mdb_tabelle_quelle IS 'MediaDB: welche Quelle zu welcher Mediatabelle gehoert - dorthin gehen neue Dateien der Quelle';

COMMENT ON TABLE  mdb_abgleichlauf          IS 'MediaDB: Laeufe des Abgleichs zwischen Ordner und Mediatabelle';
COMMENT ON COLUMN mdb_abgleichlauf.quelle       IS 'Name der Quelle; leer bei ADRESSEN';
COMMENT ON COLUMN mdb_abgleichlauf.art          IS 'ORDNER: das Studio hat den Ordner gesichtet; VERWEISE: nur die Datenbank hat geprueft; ADRESSEN: das Studio hat die Adressen abgefragt';
COMMENT ON COLUMN mdb_abgleichlauf.gruendlich   IS 'J: auch Mediendateien mit SHA-256 verglichen, nicht nur an der Groesse';
COMMENT ON COLUMN mdb_abgleichlauf.zustand      IS 'LAEUFT bis auswerten oder beenden, dann FERTIG; ABGEBROCHEN, wenn ein neuer Lauf einen offenen abloest';
COMMENT ON COLUMN mdb_abgleichlauf.dateien      IS 'Dateien, die das Studio im Ordner gesehen hat (nur ORDNER)';
COMMENT ON COLUMN mdb_abgleichlauf.verweise     IS 'gepruefte Textdateien, Verweise oder Adressen der Mediatabelle';

COMMENT ON TABLE  mdb_abgleich_zeile             IS 'MediaDB: Befunde des letzten Abgleichs je Mediatabelle und Quelle';
COMMENT ON COLUMN mdb_abgleich_zeile.was         IS 'TEXT Textdatei, MEDIEN Mediendatei, ADRESSE, ORDNER Unterordner, SONSTIGES; DATEI solange nicht ausgewertet';
COMMENT ON COLUMN mdb_abgleich_zeile.befund      IS 'UNVERAENDERT, NEU, GEAENDERT, FEHLT, EINGELAGERT (Inhalt liegt als BLOB vor), ZU_TEXT (gehoert zu einer neuen Textdatei), HINWEIS; GESEHEN solange nicht ausgewertet';
COMMENT ON COLUMN mdb_abgleich_zeile.kennung     IS 'Kennung des Mediums; bei einer neuen Textdatei die Kennung, die es bekaeme';
COMMENT ON COLUMN mdb_abgleich_zeile.bezeichnung IS 'Bezeichnung der Fassung; bei einer neuen Textdatei ihr Titel';
COMMENT ON COLUMN mdb_abgleich_zeile.bytes_soll  IS 'Groesse laut Mediatabelle';
COMMENT ON COLUMN mdb_abgleich_zeile.bytes_ist   IS 'Groesse der Datei im Ordner';
