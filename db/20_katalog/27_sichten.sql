-- ===========================================================================
-- MEDIADB - Stufe A1 / 27: Sichten des Katalogs
--
-- MDB_V_QUELLE  Die Quellen mit dem Ordner hinter dem Verzeichnisobjekt und
--               den Rechten, die MEDIADB darauf hat. Den Zustand (liest die
--               Datenbank wirklich?) nennt die Sicht nicht - er kostet einen
--               Dateizugriff je Quelle: mdb_quellen.zustand(name).
-- ===========================================================================

PROMPT
PROMPT === 27 MEDIADB: Sichten ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE VIEW mdb_v_quelle AS
SELECT q.quelle_id,
       q.name,
       q.titel,
       q.verzeichnis,
       q.art,
       q.probedatei,
       d.directory_path AS pfad,
       (SELECT LISTAGG(p.privilege, ', ') WITHIN GROUP (ORDER BY p.privilege)
          FROM all_tab_privs p
         WHERE p.table_name = q.verzeichnis
           AND p.type = 'DIRECTORY'
           AND p.grantee = 'MEDIADB') AS rechte,
       q.bemerkung,
       q.angelegt_am,
       q.geaendert_am
  FROM mdb_quelle q
  LEFT JOIN all_directories d
    ON d.directory_name = q.verzeichnis;

COMMENT ON TABLE mdb_v_quelle IS 'MediaDB: Quellen mit Ordner und Rechten von MEDIADB am Verzeichnisobjekt';
